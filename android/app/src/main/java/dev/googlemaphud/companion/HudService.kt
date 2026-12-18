package dev.googlemaphud.companion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import dev.googlemaphud.companion.alert.DisconnectNotifier
import dev.googlemaphud.companion.battery.BatteryMonitor
import dev.googlemaphud.companion.core.SpeedUnit
import dev.googlemaphud.companion.core.SystemClockSource
import dev.googlemaphud.companion.format.DistanceFormat
import dev.googlemaphud.companion.format.TimeFormat
import dev.googlemaphud.companion.link.FormattedNav
import dev.googlemaphud.companion.nav.NavEvent
import dev.googlemaphud.companion.nav.NavSession
import dev.googlemaphud.companion.notify.NavHub
import dev.googlemaphud.companion.notify.NavItems
import dev.googlemaphud.companion.link.HudLinkServer
import dev.googlemaphud.companion.link.Incoming
import dev.googlemaphud.companion.location.LocationSource
import dev.googlemaphud.companion.log.TestLog
import dev.googlemaphud.companion.session.SessionController
import dev.googlemaphud.companion.session.SessionInfo
import dev.googlemaphud.companion.session.SessionListener
import dev.googlemaphud.companion.session.SessionSummary
import dev.googlemaphud.companion.settings.Settings
import java.io.File

/**
 * Foreground service with two modes (research R4; data-model.md SpeedometerSession states):
 * - **waiting**: the loopback link server listens for the HUD; location is off;
 * - **session**: location, speed and delivery are on.
 * A HUD `hello` starts a session (spec FR-001). The ongoing notification is the session indicator
 * (spec FR-002).
 */
class HudService : Service() {
    private val clock = SystemClockSource
    private val main = Handler(Looper.getMainLooper())
    private lateinit var settings: Settings
    private lateinit var battery: BatteryMonitor
    private lateinit var locationSource: LocationSource
    private lateinit var controller: SessionController
    private var server: HudLinkServer? = null
    private lateinit var disconnectNotifier: DisconnectNotifier
    private var locationNote: String = ""
    private var lastForeground: Boolean? = null
    private val navSession = NavSession()

    /** Parsed navigation from the listener (Phase 2 research R1, R7); no notification text arrives here. */
    private val navSink = object : NavHub.Sink {
        override fun onRoute(key: String, items: NavItems, iconHash: String?, iconKnown: Boolean) {
            val now = clock.monoMs()
            val event = navSession.onRoute(key, items, now)
            controller.recordExtra("icon", mapOf("hash" to iconHash, "known" to iconKnown))
            controller.recordExtra("nav", mapOf(
                "event" to event.name.lowercase(), "postMono" to now, "action" to items.action,
                "nextMetres" to items.nextMetres, "now" to items.now, "leftMetres" to items.leftMetres,
                "eta" to items.eta?.let { TimeFormat.clock(it.hour, it.minute, true) }, "exit" to items.exit,
                "parseFailed" to items.parseFailed.joinToString(","), "starting" to items.starting,
            ))
            when (event) {
                NavEvent.START -> {
                    controller.onNavStart()
                    startInForeground(controller.running)
                }
                NavEvent.IGNORED -> Unit // repost of a guide already held as arrived
                else -> controller.onNavUpdate()
            }
        }

        override fun onRouteRemoved(key: String) {
            val end = navSession.onRemoved(key, clock.monoMs()) ?: return
            controller.recordExtra("nav", mapOf("event" to "end", "arrived" to end.arrived, "postMono" to clock.monoMs()))
            controller.onNavEnd(end.arrived)
            startInForeground(controller.running)
        }
    }

    /** Last fix showing movement; with no fixes (location off) the car counts as stopped. */
    @Volatile private var lastMovingMono = 0L

    /** Arrival while Maps keeps a frozen notification up (spec FR-006a; [NavSession.tick]). */
    private fun checkFrozenArrival() {
        val now = clock.monoMs()
        val end = navSession.tick(now, stoppedMs = now - lastMovingMono) ?: return
        controller.recordExtra("nav", mapOf("event" to "end", "arrived" to end.arrived, "frozen" to true, "postMono" to now))
        controller.onNavEnd(end.arrived)
        startInForeground(controller.running)
    }

    private fun is24Hour() = android.text.format.DateFormat.is24HourFormat(this)

    /** The guide as the HUD shows it (contracts/hud-link-v1.1.md `nav`; research R4, R6). */
    private fun formattedNav(): FormattedNav? {
        val items = navSession.items
        if (items == null) {
            // Arrival overlay or "starting navigation": only the action, if any.
            val action = navSession.lastAction ?: return if (navSession.active) FormattedNav(null, "unknown", null, null, null) else null
            return FormattedNav(null, action, null, null, null)
        }
        return FormattedNav(
            next = DistanceFormat.next(items.nextMetres, items.now, settings.nextUnit),
            action = items.action,
            exit = items.exit,
            left = items.leftMetres?.let { DistanceFormat.format(it, settings.leftUnit) },
            eta = items.eta?.let { TimeFormat.clock(it.hour, it.minute, is24Hour()) },
        )
    }

    /** Screen on/off for the test log (contracts/session-records.md §2, `screen`; SC-005, SC-006). */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val on = intent.action == Intent.ACTION_SCREEN_ON
            controller.recordExtra("screen", mapOf("on" to on))
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            checkFrozenArrival()
            controller.tick()
            recordForeground()
            HudStatus.update(controller, server?.hasClient == true, locationNote)
            main.postDelayed(this, TICK_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        ensureChannels()
        disconnectNotifier = DisconnectNotifier(this)
        startInForeground(running = false)

        battery = BatteryMonitor(this, clock) { pct, charging ->
            if (::controller.isInitialized) controller.recordExtra("battery", mapOf("phonePct" to pct, "charging" to charging))
        }
        locationSource = LocationSource(
            context = this,
            clock = clock,
            onFix = {
                if ((it.speedMps ?: 0.0) >= MOVING_MPS) lastMovingMono = clock.monoMs()
                controller.onFix(it)
                scheduleExpiryCheck()
            },
            onGnss = { used, visible -> controller.recordGnss(used, visible) },
            onAvailability = { available, reason -> onLocationAvailability(available, reason) },
        )
        controller = SessionController(
            clock = clock,
            settings = settings,
            hud = { text -> server?.send(text) ?: false },
            location = locationSource,
            battery = battery,
            recordsFor = { id -> TestLog.open(File(getExternalFilesDir(null), "testlogs"), id) },
            conditions = { Conditions.collect(this, settings) },
            listener = sessionListener,
            timeText = { TimeFormat.clock(java.time.LocalTime.now(), is24Hour()) },
            navInfo = { formattedNav() },
        )
        NavHub.sink = navSink
        battery.start()
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        })
        startServer()
        main.post(ticker)
    }

    private val sessionListener = object : SessionListener {
        override fun onSessionStarted(session: SessionInfo) {
            startInForeground(running = true)
        }

        override fun onDisconnectAlert(show: Boolean) {
            if (show) disconnectNotifier.show() else disconnectNotifier.clear()
        }

        override fun onSessionEnded(summary: SessionSummary) {
            locationNote = ""
            startInForeground(running = false)
            SessionHistory.add(this@HudService, summary)
        }
    }

    private fun startServer() {
        val s = HudLinkServer(
            listener = object : HudLinkServer.Listener {
                override fun onConnected() = controller.onHudConnected()
                override fun onMessage(message: Incoming, receivedMonoMs: Long) = controller.onHudMessage(message, receivedMonoMs)
                override fun onDisconnected(detail: String) = controller.onHudDisconnected(detail)
                override fun onServerError(detail: String) { HudStatus.serverError = detail }
            },
            callbacks = { r -> main.post(r) },
            monoMs = { clock.monoMs() },
        )
        try {
            s.start()
            server = s
            HudStatus.serverError = null
        } catch (e: Exception) {
            HudStatus.serverError = e.toString()
        }
    }

    private val expiryCheck = Runnable { controller.tick() }

    /** Re-checks speed the moment the newest fix turns 3 s old, so "--" is never late (SC-003). */
    private fun scheduleExpiryCheck() {
        val due = controller.expiryDueAtMono() ?: return
        main.removeCallbacks(expiryCheck)
        main.postDelayed(expiryCheck, (due - clock.monoMs()).coerceAtLeast(0))
    }

    /** Logs when the companion comes to or leaves the front; no other app is named (privacy). */
    private fun recordForeground() {
        val front = appInFront
        if (front == lastForeground) return
        lastForeground = front
        controller.recordExtra("foreground", mapOf("app" to if (front) "companion" else "other"))
    }

    private fun onLocationAvailability(available: Boolean, reason: String) {
        locationNote = if (available) "" else reason
        controller.recordExtra("link", mapOf("event" to if (available) "locationOn" else "locationOff", "detail" to reason))
        if (controller.running) startInForeground(running = true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SESSION -> controller.startFromPhone()
            ACTION_END_SESSION -> controller.endFromPhone()
            ACTION_SET_UNIT -> SpeedUnit.fromWire(intent.getStringExtra(EXTRA_UNIT))?.let { controller.setUnitFromPhone(it) }
            // Distance units are read from settings at each send; resend now so the HUD follows at once.
            ACTION_UNITS_CHANGED -> controller.onNavUpdate()
            ACTION_SHUTDOWN -> {
                controller.endFromPhone()
                stopSelf()
            }
        }
        HudStatus.update(controller, server?.hasClient == true, locationNote)
        return START_STICKY
    }

    override fun onDestroy() {
        NavHub.sink = null
        main.removeCallbacks(ticker)
        main.removeCallbacks(expiryCheck)
        if (controller.running) controller.endFromPhone()
        locationSource.stop()
        battery.stop()
        disconnectNotifier.clear()
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) { }
        server?.shutdown()
        server = null
        HudStatus.reset()
        super.onDestroy()
    }

    // ---- notifications ----

    private fun startInForeground(running: Boolean) {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
        if (running) {
            b.setContentTitle(if (::controller.isInitialized && controller.mode.navActive) "HUD: navigation" else "HUD: speed and basic stats")
            b.setContentText(if (locationNote.isNotEmpty()) "Speed unavailable: $locationNote" else "Speed is shown on the HUD")
            val end = PendingIntent.getService(
                this, 1, Intent(this, HudService::class.java).setAction(ACTION_END_SESSION), PendingIntent.FLAG_IMMUTABLE,
            )
            b.addAction(0, "End", end)
        } else {
            b.setContentTitle("Standby")
            b.setContentText("Open the HUD on your glasses to show speed and navigation")
        }
        val n: Notification = b.build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (running && hasLocationPermission()) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            startForeground(NOTIF_SERVICE, n, type)
        } else {
            startForeground(NOTIF_SERVICE, n)
        }
    }

    private fun hasLocationPermission(): Boolean =
        checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_SERVICE, "Speedometer", NotificationManager.IMPORTANCE_LOW))
    }

    companion object {
        const val ACTION_START_SESSION = "dev.googlemaphud.companion.START_SESSION"
        const val ACTION_END_SESSION = "dev.googlemaphud.companion.END_SESSION"
        const val ACTION_SET_UNIT = "dev.googlemaphud.companion.SET_UNIT"
        const val ACTION_UNITS_CHANGED = "dev.googlemaphud.companion.UNITS_CHANGED"
        const val ACTION_SHUTDOWN = "dev.googlemaphud.companion.SHUTDOWN"
        const val EXTRA_UNIT = "unit"

        /** Set by MainActivity on resume/pause, for the `foreground` test-log record. */
        @Volatile var appInFront = false
        private const val CHANNEL_SERVICE = "service"
        private const val NOTIF_SERVICE = 1
        private const val TICK_MS = 250L
        /** Below this GPS speed the car counts as stopped for the frozen-arrival rule (~3.6 km/h). */
        private const val MOVING_MPS = 1.0

        /** Starts the service in waiting mode (no-op if running). Call from a foreground context or at boot. */
        fun ensureRunning(context: Context) {
            context.startForegroundService(Intent(context, HudService::class.java))
        }

        fun send(context: Context, action: String, unit: SpeedUnit? = null) {
            val i = Intent(context, HudService::class.java).setAction(action)
            if (unit != null) i.putExtra(EXTRA_UNIT, unit.wire)
            context.startForegroundService(i)
        }
    }
}

/** Snapshot of the service for the app screen (polled once a second). */
object HudStatus {
    @Volatile var serviceRunning = false
    @Volatile var sessionId: String? = null
    @Volatile var hudConnected = false
    @Volatile var speedText = "--"
    @Volatile var unit = SpeedUnit.DEFAULT
    @Volatile var testMode = false
    @Volatile var locationNote = ""
    @Volatile var serverError: String? = null

    fun update(c: SessionController, connected: Boolean, note: String) {
        serviceRunning = true
        sessionId = c.session?.sessionId
        hudConnected = connected
        speedText = c.lastState?.value?.toString() ?: "--"
        unit = c.session?.unit ?: unit
        testMode = c.session?.testMode ?: false
        locationNote = note
    }

    fun reset() {
        serviceRunning = false
        sessionId = null
        hudConnected = false
        speedText = "--"
    }
}
