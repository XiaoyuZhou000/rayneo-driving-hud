package dev.googlemaphud.companion.session

import dev.googlemaphud.companion.battery.BatteryPort
import dev.googlemaphud.companion.core.FakeClock
import dev.googlemaphud.companion.core.SpeedUnit
import dev.googlemaphud.companion.link.Command
import dev.googlemaphud.companion.link.EndReason
import dev.googlemaphud.companion.link.HudPort
import dev.googlemaphud.companion.link.Incoming
import dev.googlemaphud.companion.location.LocationFix
import dev.googlemaphud.companion.location.LocationPort
import dev.googlemaphud.companion.log.RecordSink
import dev.googlemaphud.companion.settings.SettingsStore
import dev.googlemaphud.companion.core.DistanceUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** data-model.md SpeedometerSession states and transitions; spec FR-001–FR-003, FR-009a. */
class SessionControllerTest {

    class FakeSettings : SettingsStore {
        override var unit = SpeedUnit.MPH
        override var nextUnit = DistanceUnit.IMPERIAL
        override var leftUnit = DistanceUnit.IMPERIAL
        override var testMode = false
        override var startAtBoot = true
        override var travelMode = "stationary"
        override var separateDriver = false
    }

    class FakeHud : HudPort {
        val frames = mutableListOf<JSONObject>()
        var connected = true
        override fun send(text: String): Boolean {
            if (!connected) return false
            frames += JSONObject(text); return true
        }
        fun states() = frames.filter { it.getString("t") == "state" }
        fun last() = frames.last()
    }

    class FakeLocation : LocationPort {
        var running = false
        override fun start() { running = true }
        override fun stop() { running = false }
    }

    class FakeBattery : BatteryPort {
        var pct: Int? = 77
        override fun phonePct(nowMono: Long): Int? = pct
        override fun glassesPct(nowMono: Long): Int? = null
    }

    class FakeSink : RecordSink {
        val recs = mutableListOf<Pair<String, Map<String, Any?>>>()
        var closed = false
        override fun record(rec: String, mono: Long, fields: Map<String, Any?>) { recs += rec to fields }
        override fun close() { closed = true }
    }

    private lateinit var clock: FakeClock
    private lateinit var settings: FakeSettings
    private lateinit var hud: FakeHud
    private lateinit var location: FakeLocation
    private lateinit var battery: FakeBattery
    private val sinks = mutableListOf<FakeSink>()
    private val ended = mutableListOf<SessionSummary>()
    private val alerts = mutableListOf<Boolean>()

    private fun controller(disposeEnds: Boolean = true) = SessionController(
        clock = clock,
        settings = settings,
        hud = hud,
        location = location,
        battery = battery,
        recordsFor = { FakeSink().also { sinks += it } },
        conditions = { mapOf("phone" to "test") },
        listener = object : SessionListener {
            override fun onSessionEnded(summary: SessionSummary) { ended += summary }
            override fun onDisconnectAlert(show: Boolean) { alerts += show }
        },
        disposeEndsSession = disposeEnds,
    )

    @Before fun setUp() {
        clock = FakeClock()
        settings = FakeSettings()
        hud = FakeHud()
        location = FakeLocation()
        battery = FakeBattery()
        sinks.clear(); ended.clear(); alerts.clear()
    }

    private fun hello(reconnect: Boolean = false) = Incoming.Hello("p1-hud-0.1.0", "phone", reconnect)
    private fun goodFix(mps: Double, mono: Long = clock.mono) = LocationFix(mono, mps, 0.5, 5.0, 9, false, "gps")

    @Test fun helloWhileWaitingStartsASessionFromTheHud() {
        val c = controller()
        assertFalse(c.running)
        c.onHudConnected()
        c.onHudMessage(hello(), clock.mono)
        assertTrue(c.running)
        assertEquals(StartedBy.HUD, c.session!!.startedBy)
        assertTrue("location starts with the session", location.running)
        // A state goes out at once (FR-001, FR-018), unavailable until a fix arrives.
        val s = hud.last()
        assertEquals("state", s.getString("t"))
        assertTrue(s.getJSONObject("speed").isNull("value"))
        assertEquals("mph", s.getJSONObject("speed").getString("unit"))
    }

    @Test fun phoneStartIsStartedByPhone() {
        val c = controller()
        c.startFromPhone()
        assertTrue(c.running)
        assertEquals(StartedBy.PHONE, c.session!!.startedBy)
    }

    @Test fun sessionIdFormat() {
        val c = controller()
        c.startFromPhone()
        assertTrue(c.session!!.sessionId.matches(Regex("""\d{8}-\d{6}""")))
    }

    @Test fun menuEndEndsTheSession() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        c.onHudMessage(Incoming.Cmd(Command.End(EndReason.MENU)), clock.mono)
        assertFalse(c.running)
        assertFalse(location.running)
        assertEquals(EndedBy.HUD_MENU, ended.single().endedBy)
        // Phase 2: the HUD gets view "standby" instead of a separate "session ended" message.
        assertEquals("state", hud.last().getString("t"))
        assertEquals("standby", hud.last().getString("view"))
        assertTrue(hud.last().getJSONObject("speed").isNull("value"))
    }

    @Test fun phoneEndEndsTheSession() {
        val c = controller()
        c.startFromPhone()
        c.endFromPhone()
        assertFalse(c.running)
        assertEquals(EndedBy.PHONE, ended.single().endedBy)
    }

    @Test fun disposeEndIsHonouredOnlyWhenEnabled() {
        val on = controller(disposeEnds = true)
        on.onHudMessage(hello(), clock.mono)
        on.onHudMessage(Incoming.Cmd(Command.End(EndReason.DISPOSE)), clock.mono)
        assertFalse(on.running)
        assertEquals(EndedBy.HUD_DISPOSE, ended.single().endedBy)

        val off = controller(disposeEnds = false)
        off.onHudMessage(hello(), clock.mono)
        off.onHudMessage(Incoming.Cmd(Command.End(EndReason.DISPOSE)), clock.mono)
        assertTrue("dispose ignored when the H2 check disables it", off.running)
    }

    @Test fun stopsGpsLossAndDisconnectsNeverEndTheSession() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        c.onFix(goodFix(12.0)); c.tick()
        clock.advance(1000); c.onFix(goodFix(0.0)); c.tick()    // stop
        clock.advance(10_000); c.tick()                         // GPS lost
        hud.connected = false
        c.onHudDisconnected("close 1006")                       // HUD gone
        clock.advance(60_000); c.tick()
        assertTrue(c.running)
        assertTrue(location.running)
        assertTrue(ended.isEmpty())
    }

    @Test fun secondHelloJoinsTheRunningSessionAndSendsAtOnce() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        val id = c.session!!.sessionId
        hud.frames.clear()
        clock.advance(100) // inside the pacing window
        c.onHudMessage(hello(reconnect = true), clock.mono)
        assertEquals(id, c.session!!.sessionId)
        assertEquals("state", hud.last().getString("t"))
    }

    @Test fun setUnitFromHudUpdatesSessionAndSettings() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        clock.advance(600)
        c.onHudMessage(Incoming.Cmd(Command.SetUnit(SpeedUnit.KMH)), clock.mono)
        assertEquals(SpeedUnit.KMH, c.session!!.unit)
        assertEquals(SpeedUnit.KMH, settings.unit)
        assertEquals("kmh", hud.last().getJSONObject("speed").getString("unit"))
    }

    @Test fun setUnitFromPhoneReachesTheHudWithinTwoSeconds() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        clock.advance(100)
        c.setUnitFromPhone(SpeedUnit.KMH)
        var t = 0L
        while (t < 2000 && hud.last().getJSONObject("speed").getString("unit") != "kmh") {
            clock.advance(250); t += 250; c.tick()
        }
        assertEquals("kmh", hud.last().getJSONObject("speed").getString("unit"))
        assertTrue(t <= 2000)
    }

    @Test fun seqRestartsPerConnectionNotPerSession() {
        val c = controller()
        c.onHudConnected()
        c.onHudMessage(hello(), clock.mono)
        clock.advance(600); c.tick()
        c.endFromPhone()
        c.startFromPhone()
        val seqs = hud.states().map { it.getLong("seq") }
        assertEquals("seq keeps rising across sessions on one connection", seqs.sorted(), seqs)
        assertEquals(seqs.size, seqs.toSet().size)
        c.onHudDisconnected("close")
        c.onHudConnected()
        hud.frames.clear()
        c.onHudMessage(hello(reconnect = true), clock.mono)
        assertEquals(1L, hud.states().first().getLong("seq"))
    }

    @Test fun disconnectAlertsOnceAfterFiveSecondsAndClearsOnReconnect() {
        val c = controller()
        c.onHudConnected()
        c.onHudMessage(hello(), clock.mono)
        hud.connected = false
        c.onHudDisconnected("close 1006")
        repeat(19) { clock.advance(250); c.tick() }      // 4.75 s
        assertTrue("no alert before 5 s", alerts.isEmpty())
        repeat(30) { clock.advance(250); c.tick() }      // well past 5 s
        assertEquals(listOf(true), alerts)                // once
        assertTrue("session keeps running", c.running)
        assertTrue("location keeps running", location.running)
        hud.connected = true
        c.onHudConnected()
        c.onHudMessage(hello(reconnect = true), clock.mono)
        assertEquals(listOf(true, false), alerts)
        assertEquals("state", hud.last().getString("t"))
    }

    @Test fun missingAcksCountAsADisconnection() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        repeat(60) { clock.advance(250); c.tick() }      // 15 s, states sent, no acks back
        assertEquals(listOf(true), alerts)
        c.onHudMessage(Incoming.Ack(hud.states().last().getLong("seq"), null, true), clock.mono)
        assertEquals(listOf(true, false), alerts)
    }

    @Test fun endingTheSessionClearsAnOpenAlert() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        c.onHudDisconnected("close")
        repeat(30) { clock.advance(250); c.tick() }
        c.endFromPhone()
        assertEquals(listOf(true, false), alerts)
    }

    @Test fun expiryCheckAtTheDueTimeSendsUnavailableWithinThreeSeconds() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        clock.advance(600)
        val fixAt = clock.mono
        c.onFix(goodFix(10.0))
        val due = c.expiryDueAtMono()!!
        assertEquals(fixAt + 3001, due)
        clock.mono = due
        c.tick()
        val last = hud.last()
        assertTrue("unavailable at the due time", last.getJSONObject("speed").isNull("value"))
        assertNull(c.expiryDueAtMono())
    }

    @Test fun hudAbsentForTheGracePeriodEndsTheSession() {
        val c = controller()
        c.onHudConnected()
        c.onHudMessage(hello(), clock.mono)
        hud.connected = false
        c.onHudDisconnected("close 1006")
        repeat(479) { clock.advance(250); c.tick() }      // 119.75 s
        assertTrue("still running inside the grace period", c.running)
        repeat(2) { clock.advance(250); c.tick() }        // past 120 s
        assertFalse(c.running)
        assertFalse(location.running)
        assertEquals(EndedBy.HUD_ABSENT, ended.single().endedBy)
    }

    @Test fun reopeningTheHudAfterStandbyStartsAgain() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        c.onHudDisconnected("close")
        clock.advance(121_000); c.tick()
        assertFalse(c.running)
        c.onHudConnected()
        c.onHudMessage(hello(reconnect = false), clock.mono)
        assertTrue(c.running)
        assertEquals("basic", hud.last().getString("view"))
    }

    @Test fun phoneOffShowsStandbyAndKeepsHeartbeats() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        c.endFromPhone()
        assertFalse(c.running)
        hud.frames.clear()
        repeat(8) { clock.advance(250); c.tick() }        // 2 s
        val states = hud.states()
        assertTrue("heartbeats continue in standby", states.size >= 2)
        assertTrue(states.all { it.getString("view") == "standby" && it.getJSONObject("speed").isNull("value") })
    }

    @Test fun viewFollowsNavigation() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        assertEquals("basic", hud.last().getString("view"))
        clock.advance(600); c.onNavStart()
        assertEquals("navigation", hud.last().getString("view"))
        clock.advance(600); c.onNavEnd(arrived = true)
        assertEquals("arrived", hud.last().getString("view"))
        repeat(21) { clock.advance(250); c.tick() }       // 5.25 s
        assertEquals("basic", hud.last().getString("view"))
        assertTrue("navigation never ends the session", c.running)
    }

    @Test fun phase2FieldsComeFromProviders() {
        val c = SessionController(
            clock, settings, hud, location, battery, { FakeSink() }, { emptyMap() },
            object : SessionListener {},
            timeText = { "14:05" }, headingText = { "NE" },
            navInfo = { dev.googlemaphud.companion.link.FormattedNav("0.3 mi", "turn-left", "17A", "6.3 mi", "14:31") },
        )
        c.onHudMessage(hello(), clock.mono)
        var s = hud.last()
        assertEquals("14:05", s.getString("time"))
        assertEquals("NE", s.getString("heading"))
        assertTrue("no guide outside navigation", s.isNull("nav"))
        clock.advance(600); c.onNavStart()
        s = hud.last()
        assertEquals("turn-left", s.getJSONObject("nav").getString("action"))
        assertEquals("17A", s.getJSONObject("nav").getString("exit"))
    }

    @Test fun headingComesFromMovingFixesAndClearsWithSpeed() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        clock.advance(600)
        c.onFix(LocationFix(clock.mono, 10.0, 0.5, 5.0, 9, false, "gps", bearingDeg = 92.0))
        assertEquals("E", hud.last().getString("heading"))
        clock.advance(4000); c.tick()                       // speed expired
        assertTrue(hud.last().isNull("heading"))
    }

    @Test fun startCommandStartsWhenWaiting() {
        val c = controller()
        c.onHudMessage(Incoming.Cmd(Command.Start), clock.mono)
        assertTrue(c.running)
        assertEquals(StartedBy.HUD, c.session!!.startedBy)
    }

    @Test fun speedFromFixesReachesTheHud() {
        settings.unit = SpeedUnit.KMH
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        clock.advance(600)
        c.onFix(goodFix(10.0)) // 36 km/h
        val s = hud.last()
        assertEquals(36, s.getJSONObject("speed").getInt("value"))
        assertEquals(77, s.getJSONObject("battery").getInt("phonePct"))
        assertNotNull(s.opt("fixAgeMs"))
    }

    @Test fun testModeOpensARecordSinkAndWritesRunStartAndEnd() {
        settings.testMode = true
        val c = controller()
        c.startFromPhone()
        c.onFix(goodFix(5.0))
        c.endFromPhone()
        val sink = sinks.single()
        assertEquals("run-start", sink.recs.first().first)
        assertTrue(sink.recs.any { it.first == "fix" && it.second["result"] == "accepted" })
        assertTrue(sink.recs.any { it.first == "state" })
        assertEquals("run-end", sink.recs.last().first)
        assertTrue(sink.closed)
        // No position fields anywhere.
        assertTrue(sink.recs.none { r -> r.second.keys.any { it in setOf("lat", "lon", "latitude", "longitude") } })
    }

    @Test fun startingAndEndingModeChangesAreBothInTheSessionLog() {
        settings.testMode = true
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        c.endFromPhone()
        val modes = sinks.single().recs.filter { it.first == "mode" }.map { it.second["from"] to it.second["to"] }
        assertEquals(listOf("IDLE" to "CRUISING", "CRUISING" to "IDLE"), modes)
    }

    @Test fun noRecordSinkWhenTestModeIsOff() {
        val c = controller()
        c.startFromPhone()
        assertTrue(sinks.isEmpty())
        assertFalse(c.session!!.testMode)
    }

    @Test fun summaryCountsUnavailableTimeAndDisconnects() {
        val c = controller()
        c.onHudMessage(hello(), clock.mono)
        repeat(8) { clock.advance(250); c.tick() }        // 2 s with no fix: unavailable
        c.onFix(goodFix(10.0))
        repeat(4) { clock.advance(250); c.onFix(goodFix(10.0)); c.tick() }
        c.onHudDisconnected("close")
        c.endFromPhone()
        val s = ended.single()
        assertEquals(1, s.disconnectCount)
        assertTrue("unavailable ${s.unavailableS}", s.unavailableS in 1..3)
        assertEquals(77, s.phoneBatteryStartPct)
        assertNull(s.glassesBatteryStartPct)
    }
}
