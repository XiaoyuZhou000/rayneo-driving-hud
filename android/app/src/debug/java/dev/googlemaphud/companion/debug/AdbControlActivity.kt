package dev.googlemaphud.companion.debug

import android.app.Activity
import android.content.Intent
import android.util.Log
import dev.googlemaphud.companion.HudService
import dev.googlemaphud.companion.HudStatus
import dev.googlemaphud.companion.core.DistanceUnit
import dev.googlemaphud.companion.core.SpeedUnit
import dev.googlemaphud.companion.settings.Settings

/**
 * Debug builds only: lets the workstation test runner drive the companion over adb (tasks T015,
 * T046). Guarded by android.permission.DUMP, which the adb shell holds and apps can't get.
 *
 *   am start -n dev.googlemaphud.companion/.debug.AdbControlActivity --es cmd status
 *   ... --es cmd session-start | session-end
 *   ... --es cmd test-mode --es value on|off
 *   ... --es cmd unit --es value mph|kmh
 *   ... --es cmd travel --es value stationary|"on foot"|bicycle|passenger --ez separateDriver true
 *   ... --es cmd mock-start --es route demo --ei speedKmh 40 --ei holdS 10
 *   ... --es cmd mock-stop
 *
 * Results are logged under the tag HudAdb. The activity is invisible and closes at once.
 */
class AdbControlActivity : Activity() {
    private var handled = false

    override fun onResume() {
        super.onResume()
        if (!handled) {
            handled = true
            val result = try { handle(intent) } catch (e: Exception) { "error: $e" }
            Log.i(TAG, result)
        }
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handled = false
    }

    private fun handle(i: Intent): String {
        val settings = Settings(this)
        HudService.ensureRunning(this)
        return when (i.getStringExtra("cmd")) {
            "status" -> "status: service=${HudStatus.serviceRunning} session=${HudStatus.sessionId ?: "none"} " +
                "hud=${HudStatus.hudConnected} speed=${HudStatus.speedText} unit=${settings.unit.wire} " +
                "test=${settings.testMode} mock=${MockRoute.status()}"
            "session-start" -> { HudService.send(this, HudService.ACTION_START_SESSION); "session-start requested" }
            "session-end" -> {
                val mock = if (MockRoute.running) "; ${MockRoute.stop(this)}" else ""
                HudService.send(this, HudService.ACTION_END_SESSION)
                "session-end requested$mock"
            }
            "test-mode" -> {
                settings.testMode = i.getStringExtra("value") == "on"
                "test-mode ${if (settings.testMode) "on" else "off"} (from the next session)"
            }
            "unit" -> {
                val u = SpeedUnit.fromWire(i.getStringExtra("value")) ?: return "unit: use mph or kmh"
                settings.unit = u
                HudService.send(this, HudService.ACTION_SET_UNIT, u)
                "unit ${u.wire}"
            }
            // Distance units, one per HUD item (spec FR-010b): --es item next|left --es value imperial|metric
            "distance-unit" -> {
                val item = i.getStringExtra("item")
                val u = DistanceUnit.fromWire(i.getStringExtra("value")) ?: return "distance-unit: use imperial or metric"
                when (item) {
                    "next" -> settings.nextUnit = u
                    "left" -> settings.leftUnit = u
                    else -> return "distance-unit: item must be next or left"
                }
                HudService.send(this, HudService.ACTION_UNITS_CHANGED)
                "distance-unit $item ${u.wire}"
            }
            "travel" -> {
                val v = i.getStringExtra("value") ?: return "travel: value missing"
                require(v in setOf("stationary", "on foot", "bicycle", "passenger")) { "travel must be stationary|on foot|bicycle|passenger" }
                settings.travelMode = v
                settings.separateDriver = i.getBooleanExtra("separateDriver", false)
                "travel $v, separateDriver=${settings.separateDriver}"
            }
            "mock-start" -> {
                val route = i.getStringExtra("route") ?: return "mock-start: route missing"
                MockRoute.start(this, route, i.getIntExtra("speedKmh", 40).toDouble(), i.getIntExtra("holdS", 10))
            }
            "mock-stop" -> MockRoute.stop(this)
            else -> "unknown cmd; use status | session-start | session-end | test-mode | unit | travel | mock-start | mock-stop"
        }
    }

    private companion object {
        const val TAG = "HudAdb"
    }
}
