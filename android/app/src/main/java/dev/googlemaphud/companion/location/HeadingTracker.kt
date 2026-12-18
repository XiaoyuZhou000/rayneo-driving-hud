package dev.googlemaphud.companion.location

/**
 * 8-point direction of travel from GPS bearing (spec FR-005, FR-007; research R5).
 * Only bearings from accepted fixes while moving at ≥ [MIN_MPS] count; slower fixes keep the last
 * label (the car hasn't turned); unavailable speed clears it. A label changes only once the bearing
 * is [HYSTERESIS_DEG] past the sector edge, so a road near a boundary doesn't flicker.
 * No magnetometer and nothing inferred from positions (constitution §3.4).
 */
class HeadingTracker {
    /** data-model.md HeadingTracker.label */
    var label: String? = null
        private set
    /** data-model.md HeadingTracker.lastBearingDeg (never logged: research R5 privacy) */
    var lastBearingDeg: Double? = null
        private set
    private var sector = -1

    fun onFix(bearingDeg: Double, hasBearing: Boolean, speedMps: Double) {
        if (!hasBearing || speedMps < MIN_MPS) return
        val b = ((bearingDeg % 360) + 360) % 360
        lastBearingDeg = b
        val plain = sectorOf(b)
        if (sector < 0 || plain == sector) {
            sector = plain
        } else {
            // Distance from the centre of the current sector, signed, in -180..180.
            val centre = sector * 45.0
            val off = ((b - centre + 540) % 360) - 180
            if (kotlin.math.abs(off) > 22.5 + HYSTERESIS_DEG) sector = plain
        }
        label = LABELS[sector]
    }

    fun onSpeedUnavailable() {
        label = null
        lastBearingDeg = null
        sector = -1
    }

    companion object {
        const val MIN_MPS = 1.4
        const val HYSTERESIS_DEG = 5.0
        val LABELS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        fun sectorOf(deg: Double): Int = (((deg + 22.5) % 360) / 45).toInt() % 8
    }
}
