package dev.googlemaphud.probe

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import dev.googlemaphud.probe.link.HttpLinkServer
import dev.googlemaphud.probe.link.LinkHub
import dev.googlemaphud.probe.link.LinkServer
import dev.googlemaphud.probe.link.UpdateSender
import dev.googlemaphud.probe.location.LocationProbe
import dev.googlemaphud.probe.log.JsonlLog
import org.json.JSONArray
import org.json.JSONObject

/**
 * Foreground service that owns one run at a time (data-model.md TestRun):
 * writes run-start / run-end, starts the link server, sender, location and battery recorders.
 */
class ProbeService : Service() {
    private var wsServer: LinkServer? = null
    private var httpServer: HttpLinkServer? = null
    private var sender: UpdateSender? = null
    private var locationProbe: LocationProbe? = null
    private var battery: BatteryRecorder? = null
    private val handler = Handler(Looper.getMainLooper())
    private val reminder = object : Runnable {
        override fun run() {
            notifyReminder()
            handler.postDelayed(this, REMINDER_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> pendingConfig?.let { startRun(it) }
            ACTION_STOP -> {
                stopRun(intent.getStringExtra(EXTRA_OUTCOME) ?: "completed", intent.getStringExtra(EXTRA_NOTES) ?: "")
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startRun(config: RunConfig) {
        if (RunState.active) stopRun("aborted", "replaced by a new run")
        ensureChannels()
        val runId = RunState.newRunId(config.procedure)
        startInForeground(runId)

        JsonlLog.open(this, runId)
        LinkHub.reset()
        RunState.config = config
        RunState.runId = runId
        JsonlLog.write("run-start", JSONObject().apply {
            put("procedure", config.procedure.id)
            put("capabilityIds", JSONArray(config.procedure.capabilityIds))
            put("conditions", config.conditionsJson())
            put("startedAt", isoNow())
        })

        if (config.procedure.usesLink) startLink(config.transport)
        if (config.procedure.sendsUpdates) {
            sender = UpdateSender(runId, config.rateHz, config.transport).also { it.start() }
        }
        if (config.procedure.recordsLocation) {
            locationProbe = LocationProbe(this, config.locationIntervalMs).also { it.start() }
        }
        if (config.procedure.recordsBattery) {
            battery = BatteryRecorder(this).also { it.start() }
        }
        if (config.procedure.remindsToCheckGlasses) handler.postDelayed(reminder, REMINDER_MS)
    }

    private fun startLink(transport: String) {
        try {
            when (transport) {
                "ws" -> wsServer = LinkServer.plain().also { it.start() }
                "wss" -> wsServer = LinkServer.tls().also { it.start() }
                "sse", "poll" -> httpServer = HttpLinkServer(transport).also { it.begin() }
            }
        } catch (e: Exception) {
            LinkHub.logLink("error", transport, "server start failed: $e")
        }
    }

    private fun stopRun(outcome: String, notes: String) {
        if (!RunState.active) return
        handler.removeCallbacks(reminder)
        sender?.stop(); sender = null
        locationProbe?.stop(); locationProbe = null
        battery?.stop(); battery = null
        wsServer?.shutdown(); wsServer = null
        httpServer?.shutdown(); httpServer = null
        JsonlLog.write("run-end", JSONObject().apply {
            put("outcome", outcome)
            put("notes", notes)
            put("endedAt", isoNow())
            put("conditionsUpdate", JSONObject().put("leaderType", LinkHub.leaderType))
        })
        JsonlLog.close()
        RunState.runId = null
        RunState.config = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopRun("aborted", "service destroyed")
        super.onDestroy()
    }

    private fun startInForeground(runId: String) {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, ProbeActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_RUN)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Phase 0 probe running")
            .setContentText(runId)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_RUN, n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIF_RUN, n)
        }
    }

    private fun notifyReminder() {
        val n = NotificationCompat.Builder(this, CHANNEL_REMIND)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Check the glasses")
            .setContentText("If the display is gone, open the probe and tap Add note.")
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIF_REMIND, n)
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_RUN, "Probe run", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_REMIND, "Check reminders", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun isoNow(): String = java.time.OffsetDateTime.now().toString()

    companion object {
        private const val ACTION_START = "dev.googlemaphud.probe.START"
        private const val ACTION_STOP = "dev.googlemaphud.probe.STOP"
        private const val EXTRA_OUTCOME = "outcome"
        private const val EXTRA_NOTES = "notes"
        private const val CHANNEL_RUN = "run"
        private const val CHANNEL_REMIND = "remind"
        private const val NOTIF_RUN = 1
        private const val NOTIF_REMIND = 2
        private const val REMINDER_MS = 10 * 60 * 1000L

        @Volatile private var pendingConfig: RunConfig? = null

        fun start(context: Context, config: RunConfig) {
            pendingConfig = config
            context.startForegroundService(Intent(context, ProbeService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context, outcome: String, notes: String) {
            context.startService(
                Intent(context, ProbeService::class.java).setAction(ACTION_STOP)
                    .putExtra(EXTRA_OUTCOME, outcome).putExtra(EXTRA_NOTES, notes),
            )
        }

        fun note(text: String) {
            JsonlLog.write("note", JSONObject().put("text", text))
        }
    }
}
