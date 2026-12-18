package dev.googlemaphud.companion.location

import dev.googlemaphud.companion.core.SpeedUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** data-model.md LocationFix validity table and SpeedState computation; research R5, R6. */
class SpeedNormalizerTest {

    private fun fix(
        mono: Long,
        mps: Double? = 10.0,
        sats: Int? = 8,
        acc: Double? = 5.0,
        speedAcc: Double? = 0.5,
        simulated: Boolean = false,
        provider: String = "gps",
    ) = LocationFix(mono, mps, speedAcc, acc, sats, simulated, provider)

    // ---- validity, in order ----

    @Test fun acceptsAGoodFix() {
        assertEquals(FixResult.ACCEPTED, SpeedNormalizer().offer(fix(1000)))
    }

    @Test fun rejectsNonGpsProviderFirst() {
        assertEquals(FixResult.PROVIDER, SpeedNormalizer().offer(fix(1000, provider = "network", sats = 0, mps = null)))
    }

    @Test fun rejectsTooFewSatellitesOrUnknownCount() {
        val n = SpeedNormalizer()
        assertEquals(FixResult.NO_SATELLITES, n.offer(fix(1000, sats = 3)))
        assertEquals(FixResult.NO_SATELLITES, n.offer(fix(2000, sats = null)))
        assertEquals(FixResult.ACCEPTED, n.offer(fix(3000, sats = 4)))
    }

    @Test fun phase0QuickGpsFixIsNeverZero() {
        // HarmonyOS assisted fix seen in Phase 0 (C07): 0 satellites, accuracy 30 m, speed 0.
        val n = SpeedNormalizer()
        assertEquals(FixResult.NO_SATELLITES, n.offer(fix(1000, mps = 0.0, sats = 0, acc = 30.0, speedAcc = null)))
        assertNull(n.state(1000, SpeedUnit.MPH).value)
    }

    @Test fun rejectsMissingSpeed() {
        assertEquals(FixResult.NO_SPEED, SpeedNormalizer().offer(fix(1000, mps = null)))
    }

    @Test fun rejectsPoorAccuracy() {
        val n = SpeedNormalizer()
        assertEquals(FixResult.ACCURACY, n.offer(fix(1000, acc = 25.1)))
        assertEquals(FixResult.ACCURACY, n.offer(fix(2000, acc = null)))
        assertEquals(FixResult.ACCEPTED, n.offer(fix(3000, acc = 25.0)))
    }

    @Test fun rejectsPoorSpeedAccuracyButAllowsUnknown() {
        val n = SpeedNormalizer()
        assertEquals(FixResult.SPEED_ACCURACY, n.offer(fix(1000, speedAcc = 2.1)))
        assertEquals(FixResult.ACCEPTED, n.offer(fix(2000, speedAcc = null)))
    }

    @Test fun rejectsImpossibleSpeed() {
        assertEquals(FixResult.IMPLAUSIBLE, SpeedNormalizer().offer(fix(1000, mps = 70.1)))
    }

    @Test fun rejectsAJumpOnceThenAcceptsAGenuineChange() {
        val n = SpeedNormalizer()
        assertEquals(FixResult.ACCEPTED, n.offer(fix(1000, mps = 5.0)))
        // +20 m/s in 1 s is more than 12 m/s per second: rejected.
        assertEquals(FixResult.IMPLAUSIBLE, n.offer(fix(2000, mps = 25.0)))
        // The next fix agrees with the previous candidate, so a real change is not locked out.
        assertEquals(FixResult.ACCEPTED, n.offer(fix(3000, mps = 25.5)))
    }

    @Test fun noJumpCheckAfterMoreThanTwoSeconds() {
        val n = SpeedNormalizer()
        assertEquals(FixResult.ACCEPTED, n.offer(fix(1000, mps = 5.0)))
        assertEquals(FixResult.ACCEPTED, n.offer(fix(3500, mps = 30.0)))
    }

    @Test fun firstFixHasNoJumpCheck() {
        assertEquals(FixResult.ACCEPTED, SpeedNormalizer().offer(fix(1000, mps = 33.0)))
    }

    // ---- freshness ----

    @Test fun unavailableWithNoFix() {
        assertNull(SpeedNormalizer().state(1000, SpeedUnit.MPH).value)
    }

    @Test fun unavailableAfterThreeSeconds() {
        val n = SpeedNormalizer()
        n.offer(fix(1000, mps = 10.0))
        assertEquals(22, n.state(4000, SpeedUnit.MPH).value) // exactly 3000 ms old: still valid
        val s = n.state(4001, SpeedUnit.MPH)
        assertNull(s.value)
        assertNull(s.newestFixMonoMs)
    }

    @Test fun newestFixTimeIsReported() {
        val n = SpeedNormalizer()
        n.offer(fix(1000)); n.offer(fix(2000))
        assertEquals(2000L, n.state(2100, SpeedUnit.KMH).newestFixMonoMs)
    }

    // ---- standstill ----

    @Test fun zeroAtOnceBelowStandstillThreshold() {
        val n = SpeedNormalizer()
        n.offer(fix(1000, mps = 10.0))
        n.offer(fix(2000, mps = 0.8)) // the window mean would be 5.4 m/s; standstill wins
        val s = n.state(2000, SpeedUnit.KMH)
        assertEquals(0, s.value)
    }

    @Test fun standstillThresholdBoundary() {
        val n = SpeedNormalizer()
        n.offer(fix(1000, mps = 0.83))
        assertEquals(3, n.state(1000, SpeedUnit.KMH).value) // 0.83 m/s = 2.99 km/h, not below the threshold
    }

    // ---- smoothing ----

    @Test fun meanOverTwoSecondWindow() {
        val n = SpeedNormalizer()
        n.offer(fix(1000, mps = 10.0))
        n.offer(fix(2000, mps = 11.0))
        n.offer(fix(3000, mps = 12.0))
        // Window [1000, 3000] → mean 11.0 m/s = 39.6 km/h → 40
        assertEquals(40, n.state(3000, SpeedUnit.KMH).value)
        n.offer(fix(4000, mps = 12.0))
        // Window [2000, 4000] → 11.667 m/s = 42.0 km/h
        assertEquals(42, n.state(4000, SpeedUnit.KMH).value)
    }

    @Test fun windowIsClearedAcrossAGap() {
        val n = SpeedNormalizer()
        n.offer(fix(1000, mps = 30.0))
        assertNull(n.state(5000, SpeedUnit.KMH).value)
        n.offer(fix(5500, mps = 10.0))
        assertEquals(36, n.state(5500, SpeedUnit.KMH).value) // not mixed with the old 30 m/s
    }

    @Test fun gapClearsWindowEvenWithoutAStateCall() {
        val n = SpeedNormalizer()
        n.offer(fix(1000, mps = 30.0))
        n.offer(fix(4500, mps = 10.0)) // 3.5 s later, no state() in between
        assertEquals(36, n.state(4500, SpeedUnit.KMH).value)
    }

    // ---- units and rounding ----

    @Test fun mphAndKmhRoundHalfUp() {
        val n = SpeedNormalizer()
        n.offer(fix(1000, mps = 12.5)) // 45.0 km/h, 27.96 mph
        assertEquals(45, n.state(1000, SpeedUnit.KMH).value)
        assertEquals(28, n.state(1000, SpeedUnit.MPH).value)
        val m = SpeedNormalizer()
        m.offer(fix(1000, mps = 2.5 / 3.6 + 10.0)) // 38.5 km/h
        assertEquals(39, m.state(1000, SpeedUnit.KMH).value)
    }

    // ---- simulated ----

    @Test fun simulatedPropagates() {
        val n = SpeedNormalizer()
        n.offer(fix(1000, simulated = true))
        assertTrue(n.state(1000, SpeedUnit.MPH).simulated)
        val m = SpeedNormalizer()
        m.offer(fix(1000))
        assertFalse(m.state(1000, SpeedUnit.MPH).simulated)
    }

    @Test fun resetForgetsEverything() {
        val n = SpeedNormalizer()
        n.offer(fix(1000))
        n.reset()
        assertNull(n.state(1000, SpeedUnit.MPH).value)
    }
}
