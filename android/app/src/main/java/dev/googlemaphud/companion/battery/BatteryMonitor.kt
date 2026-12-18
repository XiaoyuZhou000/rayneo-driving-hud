package dev.googlemaphud.companion.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import dev.googlemaphud.companion.core.Clock

/** Battery levels for the HUD marker (data-model.md BatteryLevel). */
interface BatteryPort {
    /** data-model.md BatteryLevel.phonePct — null when unknown or older than 5 minutes. */
    fun phonePct(nowMono: Long): Int?
    /** data-model.md BatteryLevel.glassesPct — always null in Phase 1 (research R1). */
    fun glassesPct(nowMono: Long): Int?
}

/** Pure part: holds the last reading and applies the 5-minute staleness rule. */
class BatteryLevelTracker : BatteryPort {
    @Volatile private var pct: Int? = null
    @Volatile private var readAt: Long? = null
    @Volatile var charging: Boolean = false
        private set

    fun update(pct: Int?, monoMs: Long, charging: Boolean = false) {
        this.pct = pct?.takeIf { it in 0..100 }
        this.readAt = monoMs
        this.charging = charging
    }

    override fun phonePct(nowMono: Long): Int? {
        val at = readAt ?: return null
        if (nowMono - at > STALE_MS) return null
        return pct
    }

    /** No supported way to read the glasses' battery in SDK 1.0.0 (research R1). */
    override fun glassesPct(nowMono: Long): Int? = null

    companion object {
        const val STALE_MS = 300_000L

        fun pctFrom(level: Int, scale: Int): Int? {
            if (level < 0 || scale <= 0) return null
            return (level * 100 / scale).coerceIn(0, 100)
        }
    }
}

/**
 * Reads the phone battery from the sticky ACTION_BATTERY_CHANGED broadcast: on every broadcast
 * and at least every 60 s (data-model.md BatteryLevel.phoneReadMonoMs). No permission needed.
 */
class BatteryMonitor(
    private val context: Context,
    private val clock: Clock,
    val tracker: BatteryLevelTracker = BatteryLevelTracker(),
    private val onReading: (pct: Int?, charging: Boolean) -> Unit = { _, _ -> },
) : BatteryPort by tracker {
    private val handler = Handler(Looper.getMainLooper())
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = apply(intent)
    }
    private val poll = object : Runnable {
        override fun run() {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { apply(it) }
            handler.postDelayed(this, POLL_MS)
        }
    }
    private var started = false

    fun start() {
        if (started) return
        started = true
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        handler.post(poll)
    }

    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacks(poll)
        try { context.unregisterReceiver(receiver) } catch (_: Exception) { }
    }

    private fun apply(intent: Intent) {
        val pct = BatteryLevelTracker.pctFrom(
            intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
        )
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        tracker.update(pct, clock.monoMs(), charging)
        onReading(pct, charging)
    }

    private companion object {
        const val POLL_MS = 60_000L
    }
}
