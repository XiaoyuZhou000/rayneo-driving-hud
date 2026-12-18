package dev.googlemaphud.companion.format

import dev.googlemaphud.companion.core.DistanceUnit
import java.util.Locale
import kotlin.math.floor

/**
 * Distances in the driver's unit system, rounded the way car HUDs do (contracts/nav-parsing.md →
 * Distance formatting; spec FR-010b; research R4). Pure, Latin digits.
 */
object DistanceFormat {
    private const val FT_PER_M = 1 / 0.3048
    private const val M_PER_MI = 1609.344

    fun next(metres: Double?, now: Boolean, unit: DistanceUnit): String? = when {
        now -> "now"
        metres == null -> null
        else -> format(metres, unit)
    }

    fun format(metres: Double, unit: DistanceUnit): String = if (unit == DistanceUnit.IMPERIAL) imperial(metres) else metric(metres)

    private fun imperial(m: Double): String {
        val ft = m * FT_PER_M
        return when {
            m < 30.48 -> "${roundTo(ft, 10)} ft"
            m < 160.9 -> "${roundTo(ft, 50)} ft"
            m < 16_093.0 -> "${oneDecimal(m / M_PER_MI)} mi"
            else -> "${halfUp(m / M_PER_MI)} mi"
        }
    }

    private fun metric(m: Double): String = when {
        m < 100 -> "${roundTo(m, 10)} m"
        m < 1000 -> "${roundTo(m, 50)} m"
        m < 10_000 -> "${oneDecimal(m / 1000)} km"
        else -> "${halfUp(m / 1000)} km"
    }

    private fun halfUp(x: Double): Long = floor(x + 0.5 + 1e-9).toLong()
    private fun roundTo(x: Double, step: Int): Long = halfUp(x / step) * step
    private fun oneDecimal(x: Double): String = String.format(Locale.US, "%.1f", halfUp(x * 10) / 10.0)
}
