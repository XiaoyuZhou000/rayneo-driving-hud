package dev.googlemaphud.companion.session

import dev.googlemaphud.companion.battery.BatteryPort
import dev.googlemaphud.companion.core.Clock
import dev.googlemaphud.companion.core.SpeedUnit
import dev.googlemaphud.companion.link.Command
import dev.googlemaphud.companion.link.EndReason
import dev.googlemaphud.companion.link.FormattedNav
import dev.googlemaphud.companion.link.HudMessages
import dev.googlemaphud.companion.link.HudPort
import dev.googlemaphud.companion.link.Incoming
import dev.googlemaphud.companion.link.LinkEvent
import dev.googlemaphud.companion.link.LinkMonitor
import dev.googlemaphud.companion.link.StateContent
import dev.googlemaphud.companion.link.StateMessage
import dev.googlemaphud.companion.link.StatePacer
import dev.googlemaphud.companion.location.FixResult
import dev.googlemaphud.companion.location.HeadingTracker
import dev.googlemaphud.companion.location.LocationFix
import dev.googlemaphud.companion.location.LocationPort
import dev.googlemaphud.companion.location.SpeedNormalizer
import dev.googlemaphud.companion.location.SpeedState
import dev.googlemaphud.companion.log.NoRecords
import dev.googlemaphud.companion.log.RecordSink
import dev.googlemaphud.companion.mode.ModeMachine
import dev.googlemaphud.companion.mode.OpState
import dev.googlemaphud.companion.mode.Transition
import dev.googlemaphud.companion.mode.Trigger
import dev.googlemaphud.companion.mode.View
import dev.googlemaphud.companion.settings.SettingsStore
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** data-model.md SpeedometerSession.startedBy */
enum class StartedBy(val wire: String) { HUD("hud"), PHONE("phone") }

/** data-model.md SpeedometerSession.endedBy — never set by a disconnection (FR-001a). */
enum class EndedBy(val wire: String) {
    PHONE("phone"), HUD_MENU("hud-menu"), HUD_DISPOSE("hud-dispose"),
    /** Phase 2: the HUD was absent for the grace period (constitution 2.0.0 §1.3). */
    HUD_ABSENT("hud-absent"),
}

/** The running session (data-model.md SpeedometerSession). */
data class SessionInfo(
    val sessionId: String,
    val startedAtWallMs: Long,
    val startedBy: StartedBy,
    val unit: SpeedUnit,
    val testMode: Boolean,
)

/** Record kept for each session in normal use (data-model.md SessionSummary; contracts/session-records.md §1). */
data class SessionSummary(
    val sessionId: String,
    val startedAt: String,
    val endedAt: String,
    val startedBy: StartedBy,
    val endedBy: EndedBy,
    val durationS: Int,
    val disconnectCount: Int,
    val unavailableS: Int,
    val phoneBatteryStartPct: Int?,
    val phoneBatteryEndPct: Int?,
    val glassesBatteryStartPct: Int?,
    val glassesBatteryEndPct: Int?,
)

interface SessionListener {
    fun onSessionStarted(session: SessionInfo) {}
    fun onSessionEnded(summary: SessionSummary) {}
    /** Show (true) or clear (false) the "HUD disconnected" alert (spec FR-017). */
    fun onDisconnectAlert(show: Boolean) {}
}

/**
 * Owns the speedometer session (data-model.md SpeedometerSession; spec FR-001–FR-012).
 * Single-threaded: every call comes from the service's main thread.
 */
class SessionController(
    private val clock: Clock,
    private val settings: SettingsStore,
    private val hud: HudPort,
    private val location: LocationPort,
    private val battery: BatteryPort,
    private val recordsFor: (sessionId: String) -> RecordSink,
    private val conditions: () -> Map<String, Any?>,
    private val listener: SessionListener,
    /** Whether `cmd end reason:dispose` ends the session; decided by hardware check H2 (research R3). */
    private val disposeEndsSession: Boolean = DISPOSE_ENDS_SESSION,
    /** Phase 2 basic stats and guide (research R5, R6, R8); defaults keep Phase 1 behaviour. */
    private val timeText: () -> String? = { null },
    /** Overrides the built-in direction tracker (tests); null uses it (research R5). */
    private val headingText: (() -> String?)? = null,
    private val navInfo: () -> FormattedNav? = { null },
) {
    /** Phase 2 operating modes (constitution 2.0.0 §5): a session is the time with location on. */
    val mode = ModeMachine()

    private val normalizer = SpeedNormalizer()
    private val heading = HeadingTracker()
    private val pacer = StatePacer()
    private var records: RecordSink = NoRecords
    private var seq = 0L
    private val sentAt = HashMap<Long, Long>()

    var session: SessionInfo? = null
        private set
    val running: Boolean get() = session != null

    private val link = LinkMonitor()
    val hudConnected: Boolean get() = link.connected
    var lastState: SpeedState? = null
        private set

    private var hudBuild: String? = null

    // Summary counters (data-model.md SessionSummary).
    private var startedMono = 0L
    private var lastTickMono = 0L
    private var unavailableMs = 0L
    private var batteryStart: Int? = null
    private var glassesStart: Int? = null

    // ---- HUD link events ----

    fun onHudConnected() {
        // seq restarts with every connection (contracts/hud-link.md → state.seq); the HUD resets
        // its last seq when the socket opens, before any message arrives.
        seq = 0
        sentAt.clear()
        records.record("link", clock.monoMs(), mapOf("event" to "open"))
    }

    fun onHudDisconnected(detail: String) {
        val now = clock.monoMs()
        records.record("link", now, mapOf("event" to "close", "detail" to detail))
        link.onClose(now, running)
        mode.onHudDisconnect(now)
    }

    fun onHudMessage(message: Incoming, receivedMono: Long) {
        when (message) {
            is Incoming.Hello -> onHello(message)
            is Incoming.Ack -> {
                handle(link.onAck(receivedMono))
                val sent = sentAt.remove(message.seq)
                records.record("ack", receivedMono, mapOf(
                    "seq" to message.seq, "ackMono" to receivedMono, "visible" to message.visible,
                    "rttMs" to sent?.let { receivedMono - it },
                ))
            }
            is Incoming.Cmd -> onCommand(message.command)
            is Incoming.Invalid -> records.record("link", receivedMono, mapOf("event" to "invalid", "detail" to message.reason))
        }
    }

    private fun onHello(h: Incoming.Hello) {
        val now = clock.monoMs()
        records.record("link", now, mapOf("event" to "hello", "detail" to (h.build ?: ""), "reconnect" to h.reconnect))
        handle(link.onHello(now, h.build))
        hudBuild = h.build
        applyMode(mode.onHudHello(now), StartedBy.HUD, EndedBy.PHONE)
        // Send the current state immediately (FR-001, FR-018).
        pacer.reset()
        sentAt.clear()
        publish()
    }

    private fun onCommand(c: Command) {
        records.record("cmd", clock.monoMs(), when (c) {
            is Command.SetUnit -> mapOf("action" to "setUnit", "unit" to c.unit.wire)
            is Command.End -> mapOf("action" to "end", "reason" to c.reason.wire)
            Command.Start -> mapOf("action" to "start")
        })
        when (c) {
            is Command.SetUnit -> setUnit(c.unit)
            is Command.End -> when (c.reason) {
                EndReason.MENU -> applyMode(mode.onManualOff(clock.monoMs()), StartedBy.HUD, EndedBy.HUD_MENU)
                EndReason.DISPOSE -> if (disposeEndsSession) applyMode(mode.onManualOff(clock.monoMs()), StartedBy.HUD, EndedBy.HUD_DISPOSE)
            }
            Command.Start -> applyMode(mode.onManualOn(clock.monoMs()), StartedBy.HUD, EndedBy.PHONE)
        }
    }

    // ---- phone app actions ----

    /** Phone app "speed on" (spec FR-004): manual on, kept until turned off. */
    fun startFromPhone() = applyMode(mode.onManualOn(clock.monoMs()), StartedBy.PHONE, EndedBy.PHONE)

    /** Phone app "speed off": manual off, the HUD shows Standby. */
    fun endFromPhone() = applyMode(mode.onManualOff(clock.monoMs()), StartedBy.PHONE, EndedBy.PHONE)

    /** Navigation started, updated or ended (Phase 2 research R1, R7). */
    fun onNavStart() = applyMode(mode.onNavStart(clock.monoMs()), StartedBy.HUD, EndedBy.PHONE)

    fun onNavEnd(arrived: Boolean) = applyMode(mode.onNavEnd(clock.monoMs(), arrived), StartedBy.HUD, EndedBy.PHONE)

    /** A navigation update changes only the guide; send it at once if pacing allows (FR-010d). */
    fun onNavUpdate() = publish()

    /**
     * Starts or ends the location session to match the mode machine, records the change, and sends
     * the new view at once.
     */
    private fun applyMode(t: Transition?, startedBy: StartedBy, endedBy: EndedBy) {
        if (t != null) {
            // Start first, so the record lands in the new session's log (the IDLE → CRUISING change
            // was lost when it was written before the log opened).
            if (t.to != OpState.IDLE && session == null) start(startedBy, hudBuild)
            records.record("mode", t.atMonoMs, mapOf(
                "from" to t.from.name, "to" to t.to.name, "view" to mode.view(t.atMonoMs).wire, "trigger" to t.trigger.wire,
            ))
            if (t.to == OpState.IDLE && session != null) {
                end(if (t.trigger == Trigger.HUD_ABSENT_GRACE) EndedBy.HUD_ABSENT else endedBy)
            }
        }
        pacer.reset()
        publish()
    }

    fun setUnitFromPhone(unit: SpeedUnit) = setUnit(unit)

    private fun setUnit(unit: SpeedUnit) {
        settings.unit = unit
        session = session?.copy(unit = unit)
        publish()
    }

    // ---- location ----

    fun onFix(fix: LocationFix) {
        if (!running) return
        val result = normalizer.offer(fix)
        records.record("fix", clock.monoMs(), mapOf(
            "fixMono" to fix.fixMonoMs, "speedMps" to fix.speedMps, "speedAccMps" to fix.speedAccuracyMps,
            "accM" to fix.accuracyM, "sats" to fix.satellites, "simulated" to fix.simulated,
            "result" to result.code,
        ))
        if (result == FixResult.ACCEPTED) {
            heading.onFix(fix.bearingDeg ?: 0.0, fix.bearingDeg != null, fix.speedMps ?: 0.0)
            publish()
        }
    }

    fun recordGnss(usedInFix: Int, visible: Int) {
        records.record("gnss", clock.monoMs(), mapOf("usedInFix" to usedInFix, "visible" to visible))
    }

    fun recordExtra(rec: String, fields: Map<String, Any?>) = records.record(rec, clock.monoMs(), fields)

    /**
     * When the newest accepted fix turns stale (3 s old), so the service can check at that exact
     * moment instead of up to one tick later (spec SC-003). Null when speed is already unavailable.
     */
    fun expiryDueAtMono(): Long? = lastState?.newestFixMonoMs?.let { it + SpeedNormalizer.EXPIRY_MS + 1 }

    /** Called every 250 ms by the service: expiry, held changes and heartbeats. */
    fun tick() {
        val now = clock.monoMs()
        handle(link.tick(now, running))
        val t = mode.tick(now)
        if (t != null) applyMode(t, StartedBy.HUD, EndedBy.HUD_ABSENT) else publish()
    }

    private fun handle(event: LinkEvent?) {
        when (event) {
            null -> return
            LinkEvent.ACK_TIMEOUT -> records.record("link", clock.monoMs(), mapOf("event" to "ackTimeout"))
            LinkEvent.ALERT -> {
                records.record("link", clock.monoMs(), mapOf("event" to "alert"))
                listener.onDisconnectAlert(true)
            }
            LinkEvent.ALERT_CLEARED -> {
                records.record("link", clock.monoMs(), mapOf("event" to "alertCleared"))
                listener.onDisconnectAlert(false)
            }
        }
    }

    // ---- lifecycle ----

    private fun start(by: StartedBy, hudBuild: String? = null) {
        val now = clock.monoMs()
        val wall = clock.wallMs()
        val info = SessionInfo(newSessionId(wall), wall, by, settings.unit, settings.testMode)
        session = info
        records = if (info.testMode) recordsFor(info.sessionId) else NoRecords
        normalizer.reset()
        pacer.reset()
        startedMono = now
        lastTickMono = now
        unavailableMs = 0
        link.resetForSession()
        batteryStart = battery.phonePct(now)
        glassesStart = battery.glassesPct(now)
        records.record("run-start", now, mapOf(
            "sessionId" to info.sessionId,
            "startedAt" to iso(wall),
            "startedBy" to by.wire,
            "conditions" to conditions() + mapOf("unit" to info.unit.wire, "hudBuild" to hudBuild),
        ))
        location.start()
        listener.onSessionStarted(info)
    }

    private fun end(by: EndedBy) {
        val info = session ?: return
        val now = clock.monoMs()
        accumulate(now)
        location.stop()
        if (link.alerted) listener.onDisconnectAlert(false)
        val durationS = ((now - startedMono) / 1000.0).roundToInt()
        records.record("run-end", now, mapOf("endedBy" to by.wire, "durationS" to durationS))
        records.close()
        records = NoRecords
        val summary = SessionSummary(
            sessionId = info.sessionId,
            startedAt = iso(info.startedAtWallMs),
            endedAt = iso(clock.wallMs()),
            startedBy = info.startedBy,
            endedBy = by,
            durationS = durationS,
            disconnectCount = link.disconnectCount,
            unavailableS = (unavailableMs / 1000.0).roundToInt(),
            phoneBatteryStartPct = batteryStart,
            phoneBatteryEndPct = battery.phonePct(now),
            glassesBatteryStartPct = glassesStart,
            glassesBatteryEndPct = battery.glassesPct(now),
        )
        session = null
        lastState = null
        normalizer.reset()
        heading.onSpeedUnavailable()
        pacer.reset()
        sentAt.clear()
        listener.onSessionEnded(summary)
    }

    // ---- sending ----

    private fun publish() {
        val now = clock.monoMs()
        val info = session
        val unit = info?.unit ?: settings.unit
        val view = mode.view(now)
        val state = if (info != null) {
            accumulate(now)
            normalizer.state(now, unit).also { lastState = it }
        } else {
            SpeedState(null, unit, false, null)
        }
        if (state.value == null) heading.onSpeedUnavailable()
        val headingLabel = if (info == null) null else (headingText?.invoke() ?: heading.label)
        val nav = if (view == View.NAVIGATION || view == View.ARRIVED) navInfo() else null
        val content = StateContent(
            value = state.value, unit = unit.wire, simulated = state.simulated,
            testMode = info?.testMode ?: settings.testMode, phonePct = battery.phonePct(now), glassesPct = battery.glassesPct(now),
            newestFixMonoMs = state.newestFixMonoMs,
            view = view.wire, time = timeText(), heading = headingLabel, nav = nav,
        )
        if (!pacer.shouldSend(now, content)) return
        val fixAge = state.newestFixMonoMs?.let { now - it }
        val msg = StateMessage(
            seq = seq + 1, sessionId = info?.sessionId ?: "", value = content.value, unit = unit,
            simulated = content.simulated, testMode = content.testMode, phonePct = content.phonePct,
            glassesPct = content.glassesPct, sentMonoMs = now.toDouble(), fixAgeMs = fixAge,
            view = content.view, time = content.time, heading = content.heading, nav = content.nav,
        )
        // Pace even when no HUD is connected, so a reconnect doesn't get a burst.
        pacer.markSent(now, content)
        if (!hud.send(HudMessages.encode(msg))) return
        seq = msg.seq
        sentAt[msg.seq] = now
        if (sentAt.size > 64) sentAt.keys.sorted().take(sentAt.size - 64).forEach { sentAt.remove(it) }
        records.record("state", now, mapOf(
            "seq" to msg.seq, "value" to msg.value, "unit" to msg.unit.wire, "simulated" to msg.simulated,
            "phonePct" to msg.phonePct, "fixAgeMs" to fixAge, "view" to msg.view, "heading" to msg.heading,
            "next" to msg.nav?.next, "action" to msg.nav?.action, "exit" to msg.nav?.exit,
            "left" to msg.nav?.left, "eta" to msg.nav?.eta,
        ))
    }

    /** Adds the time since the last check to the unavailable total if speed was unavailable. */
    private fun accumulate(now: Long) {
        val dt = now - lastTickMono
        if (dt > 0 && lastState?.value == null) unavailableMs += dt
        lastTickMono = now
    }

    private fun newSessionId(wallMs: Long): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(wallMs))

    private fun iso(wallMs: Long): String = Instant.ofEpochMilli(wallMs).atOffset(ZoneOffset.UTC).toString()

    companion object {
        /** Default until hardware check H2 (quickstart) decides it; see research R3. */
        const val DISPOSE_ENDS_SESSION = true
    }
}
