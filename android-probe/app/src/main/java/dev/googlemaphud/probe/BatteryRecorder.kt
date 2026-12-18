package dev.googlemaphud.probe

import android.content.Context
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import dev.googlemaphud.probe.log.JsonlLog
import org.json.JSONObject

/**
 * Battery records (contracts/log-records.md → battery; data-model.md Measurement.device).
 * Phone levels come from BatteryManager; glasses levels are typed in by the tester.
 */
class BatteryRecorder(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            recordPhone()
            handler.postDelayed(this, PERIOD_MS)
        }
    }

    fun start() {
        recordPhone()
        handler.postDelayed(tick, PERIOD_MS)
    }

    fun stop() {
        handler.removeCallbacks(tick)
        recordPhone()
    }

    fun recordPhone() {
        val bm = context.getSystemService(BatteryManager::class.java)
        JsonlLog.write("battery", JSONObject().apply {
            put("device", "phone")
            put("levelPct", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
            put("chargeCounterUAh", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER))
            put("source", "BatteryManager")
        })
    }

    companion object {
        private const val PERIOD_MS = 5 * 60 * 1000L

        fun recordGlasses(levelPct: Int) {
            JsonlLog.write("battery", JSONObject().apply {
                put("device", "glasses")
                put("levelPct", levelPct)
                put("source", "manual")
            })
        }
    }
}
