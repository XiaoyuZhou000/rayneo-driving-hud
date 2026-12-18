package dev.googlemaphud.companion.location

import dev.googlemaphud.companion.core.SpeedUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/** One report from the GPS provider (data-model.md LocationFix). No coordinates: they are not needed here. */
data class LocationFix(
    /** data-model.md LocationFix.fixMonoMs — `elapsedRealtimeNanos / 1e6`. */
    val fixMonoMs: Long,
    /** data-model.md LocationFix.speedMps — null when the fix has no speed. */
    val speedMps: Double?,
    /** data-model.md LocationFix.speedAccuracyMps */
    val speedAccuracyMps: Double?,
    /** data-model.md LocationFix.accuracyM */
    val accuracyM: Double?,
    /** data-model.md LocationFix.satellites — used in fix; null when unknown. */
    val satellites: Int?,
    /** data-model.md LocationFix.simulated */
    val simulated: Boolean,
    /** data-model.md LocationFix.provider */
    val provider: String,
    /** Phase 2 direction of travel (research R5); null when the fix has no bearing. Never logged. */
    val bearingDeg: Double? = null,
)

/** Outcome of the validity check, with the log reason code (data-model.md LocationFix validity table). */
enum class FixResult(val code: String) {
    ACCEPTED("accepted"),
    PROVIDER("provider"),
    NO_SATELLITES("noSatellites"),
    NO_SPEED("noSpeed"),
    ACCURACY("accuracy"),
    SPEED_ACCURACY("speedAccuracy"),
    IMPLAUSIBLE("implausible"),
}

/** What the HUD should show now (data-model.md SpeedState). */
data class SpeedState(
    /** data-model.md SpeedState.value — null = unavailable; a valid 0 is 0 (§3.4). */
    val value: Int?,
    val unit: SpeedUnit,
    val simulated: Boolean,
    /** data-model.md SpeedState.newestFixMonoMs */
    val newestFixMonoMs: Long?,
)

/** Starts and stops location updates; implemented by [LocationSource]. */
interface LocationPort {
    fun start()
    fun stop()
}

/**
 * Turns GPS fixes into the displayed speed (research R5, R6; spec FR-006–FR-008a).
 * Pure: time comes from the fixes and from the `nowMono` passed to [state].
 */
class SpeedNormalizer {
    private data class Reading(val mono: Long, val mps: Double, val simulated: Boolean)

    private val window = ArrayDeque<Reading>()
    /** The previous fix that passed rules 1–5, for the jump check (data-model.md rule 6). */
    private var prevCandidate: Reading? = null

    fun offer(fix: LocationFix): FixResult {
        val result = validate(fix)
        if (result != FixResult.ACCEPTED) return result
        val reading = Reading(fix.fixMonoMs, fix.speedMps!!, fix.simulated)
        val newest = window.lastOrNull()
        // Never mix readings across a gap where speed was unavailable (FR-008a).
        if (newest != null && reading.mono - newest.mono > EXPIRY_MS) window.clear()
        window.addLast(reading)
        while (window.size > 1 && window.first().mono < reading.mono - WINDOW_MS) window.removeFirst()
        return FixResult.ACCEPTED
    }

    private fun validate(f: LocationFix): FixResult {
        if (f.provider != GPS) return FixResult.PROVIDER
        if ((f.satellites ?: 0) < MIN_SATELLITES) return FixResult.NO_SATELLITES
        val mps = f.speedMps ?: return FixResult.NO_SPEED
        val acc = f.accuracyM
        if (acc == null || acc > MAX_ACCURACY_M) return FixResult.ACCURACY
        val sAcc = f.speedAccuracyMps
        if (sAcc != null && sAcc > MAX_SPEED_ACCURACY_MPS) return FixResult.SPEED_ACCURACY
        if (mps > MAX_MPS || mps < 0) return FixResult.IMPLAUSIBLE

        val prev = prevCandidate
        prevCandidate = Reading(f.fixMonoMs, mps, f.simulated)
        if (prev != null) {
            val dtMs = f.fixMonoMs - prev.mono
            if (dtMs in 1..JUMP_LOOKBACK_MS) {
                val limit = MAX_ACCEL_MPS2 * max(dtMs, 100L) / 1000.0
                if (abs(mps - prev.mps) > limit) return FixResult.IMPLAUSIBLE
            }
        }
        return FixResult.ACCEPTED
    }

    fun state(nowMono: Long, unit: SpeedUnit): SpeedState {
        val newest = window.lastOrNull()
        if (newest == null || nowMono - newest.mono > EXPIRY_MS) {
            window.clear()
            return SpeedState(null, unit, false, null)
        }
        val simulated = window.any { it.simulated }
        if (newest.mps < STANDSTILL_MPS) return SpeedState(0, unit, simulated, newest.mono)
        val inWindow = window.filter { it.mono >= newest.mono - WINDOW_MS }
        val mean = inWindow.sumOf { it.mps } / inWindow.size
        return SpeedState(roundHalfUp(unit.fromMps(mean)), unit, simulated, newest.mono)
    }

    fun reset() {
        window.clear()
        prevCandidate = null
    }

    companion object {
        const val GPS = "gps"
        const val MIN_SATELLITES = 4
        const val MAX_ACCURACY_M = 25.0
        const val MAX_SPEED_ACCURACY_MPS = 2.0
        const val MAX_MPS = 70.0
        const val MAX_ACCEL_MPS2 = 12.0
        const val JUMP_LOOKBACK_MS = 2000L
        const val EXPIRY_MS = 3000L
        const val WINDOW_MS = 2000L
        const val STANDSTILL_MPS = 0.83

        /** Half-up rounding; the epsilon keeps x.5 from falling to x.49999 after unit conversion. */
        fun roundHalfUp(x: Double): Int = floor(x + 0.5 + 1e-9).toInt()
    }
}
