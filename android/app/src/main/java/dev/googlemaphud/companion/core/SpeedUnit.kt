package dev.googlemaphud.companion.core

/** Display unit (data-model.md Settings.unit, SpeedometerSession.unit). Default mph (spec FR-009). */
enum class SpeedUnit(val wire: String, private val perMps: Double) {
    MPH("mph", 2.236936),
    KMH("kmh", 3.6);

    fun fromMps(mps: Double): Double = mps * perMps

    companion object {
        val DEFAULT = MPH
        fun fromWire(value: String?): SpeedUnit? = entries.firstOrNull { it.wire == value }
    }
}
