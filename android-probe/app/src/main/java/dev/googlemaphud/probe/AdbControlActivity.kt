package dev.googlemaphud.probe

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.util.Log
import dev.googlemaphud.probe.mock.MockRoute
import dev.googlemaphud.probe.notify.NavCaptureService

/**
 * Lets a workstation drive runs over adb, so long unattended runs need no taps on the phone.
 *
 * The manifest guards this activity with android.permission.DUMP. The adb shell holds that
 * permission; ordinary apps can't get it, so only adb can send these commands.
 *
 *   am start -n dev.googlemaphud.probe/.AdbControlActivity --es cmd start --es procedure P3 \
 *       --es transport ws --ei rate 2 --es travel stationary --es phoneModel "..."
 *   am start -n dev.googlemaphud.probe/.AdbControlActivity --es cmd note --es text "..."
 *   am start -n dev.googlemaphud.probe/.AdbControlActivity --es cmd stop --es outcome completed
 *   am start -n dev.googlemaphud.probe/.AdbControlActivity --es cmd mock-start --es route demo \
 *       --ei speedKmh 40 --ei holdS 60
 *   am start -n dev.googlemaphud.probe/.AdbControlActivity --es cmd mock-stop
 *
 * The result is logged under the tag ProbeAdb. The activity is invisible and closes at once.
 */
class AdbControlActivity : Activity() {
    private var handled = false

    override fun onResume() {
        super.onResume()
        // Handled in onResume so the app counts as foreground when it starts the foreground service.
        if (!handled) {
            handled = true
            val result = try { handle(intent) } catch (e: Exception) {
                "error: $e at ${e.stackTrace.take(6).joinToString(" < ")}"
            }
            Log.i(TAG, result)
        }
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handled = false
    }

    private fun handle(i: Intent): String = when (i.getStringExtra("cmd")) {
        "start" -> start(i)
        "stop" -> {
            if (!RunState.active) "stop: no run active"
            else {
                val outcome = i.getStringExtra("outcome") ?: "completed"
                require(outcome in OUTCOMES) { "outcome must be one of $OUTCOMES" }
                val run = RunState.runId
                // A simulated drive must not outlive its run and leave the phone at a fake location.
                val mock = if (MockRoute.running) "; ${MockRoute.stop(this)}" else ""
                ProbeService.stop(this, outcome, i.getStringExtra("notes") ?: "")
                "stopped $run ($outcome)$mock"
            }
        }
        "note" -> {
            if (!RunState.active) "note: no run active"
            else { ProbeService.note(i.getStringExtra("text") ?: ""); "note written to ${RunState.runId}" }
        }
        "status" -> "status: run=${RunState.runId ?: "none"} mock=${MockRoute.status()}"
        // Simulated drive (mock/MockRoute.kt). Needs a run active: its foreground service keeps
        // this process alive while Google Maps is in front.
        "mock-start" -> {
            val route = i.getStringExtra("route")
            if (!RunState.active) "mock-start: start a run first"
            else if (route == null) "mock-start: route missing"
            else MockRoute.start(this, route, i.getIntExtra("speedKmh", 40).toDouble(), i.getIntExtra("holdS", 60))
        }
        "mock-stop" -> MockRoute.stop(this)
        else -> "unknown cmd; use start | stop | note | status | mock-start | mock-stop"
    }

    private fun start(i: Intent): String {
        val p = i.getStringExtra("procedure") ?: return "start: procedure missing (P1..P6)"
        val proc = Procedure.entries.firstOrNull { it.name == p || it.id == p }
            ?: return "start: unknown procedure $p"
        // Never driving (spec FR-016): only these travel modes are accepted.
        val travel = i.getStringExtra("travel") ?: "stationary"
        require(travel in TRAVEL_MODES) { "travel must be one of $TRAVEL_MODES" }
        val transport = i.getStringExtra("transport") ?: "ws"
        require(transport in TRANSPORTS) { "transport must be one of $TRANSPORTS" }
        val rate = i.getIntExtra("rate", 2)
        require(rate == 1 || rate == 2) { "rate must be 1 or 2" }
        val locInterval = i.getIntExtra("locInterval", 1000).toLong()
        require(locInterval == 500L || locInterval == 1000L) { "locInterval must be 500 or 1000" }
        if (proc == Procedure.P4 && !notificationAccessGranted()) return "start: notification access not granted"

        val config = RunConfig(
            procedure = proc,
            transport = transport,
            rateHz = rate,
            travelMode = travel,
            sessionMode = i.getStringExtra("session") ?: "driving",
            p2Condition = i.getStringExtra("p2") ?: "P2a",
            locationIntervalMs = locInterval,
            conditions = ProbeActivity.CONDITION_KEYS.associateWith { (i.getStringExtra(it) ?: "").trim() },
        )
        ProbeService.start(this, config)
        return "start requested: ${proc.id} $transport ${rate}Hz $travel"
    }

    private fun notificationAccessGranted(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(this, NavCaptureService::class.java).flattenToString()
        return flat.split(':').any { it == me }
    }

    companion object {
        private const val TAG = "ProbeAdb"
        private val TRAVEL_MODES = setOf("stationary", "walking", "passenger")
        private val TRANSPORTS = setOf("ws", "wss", "sse", "poll")
        private val OUTCOMES = setOf("completed", "blocked", "aborted")
    }
}
