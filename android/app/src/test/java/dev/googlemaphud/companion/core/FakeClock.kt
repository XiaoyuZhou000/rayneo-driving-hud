package dev.googlemaphud.companion.core

/** Manually advanced clock for unit tests. */
class FakeClock(var mono: Long = 1_000_000L, var wall: Long = 1_797_800_000_000L) : Clock {
    override fun monoMs(): Long = mono
    override fun wallMs(): Long = wall
    fun advance(ms: Long) { mono += ms; wall += ms }
}
