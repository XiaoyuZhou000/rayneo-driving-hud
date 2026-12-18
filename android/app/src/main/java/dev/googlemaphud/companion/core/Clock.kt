package dev.googlemaphud.companion.core

import android.os.SystemClock

/**
 * Time source, injected so the pure logic can be unit-tested (plan.md → Testing).
 * `monoMs` is the device's monotonic clock (`elapsedRealtime`), compared only with itself;
 * `wallMs` is wall-clock time, used only for ids and timestamps in records.
 */
interface Clock {
    fun monoMs(): Long
    fun wallMs(): Long
}

object SystemClockSource : Clock {
    override fun monoMs(): Long = SystemClock.elapsedRealtime()
    override fun wallMs(): Long = System.currentTimeMillis()
}
