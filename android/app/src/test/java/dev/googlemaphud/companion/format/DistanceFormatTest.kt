package dev.googlemaphud.companion.format

import dev.googlemaphud.companion.core.DistanceUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** contracts/nav-parsing.md → Distance formatting; data-model.md FormattedNav.next, FormattedNav.left; research R4. */
class DistanceFormatTest {
    private fun mi(m: Double) = DistanceFormat.format(m, DistanceUnit.IMPERIAL)
    private fun km(m: Double) = DistanceFormat.format(m, DistanceUnit.METRIC)

    @Test fun imperial() {
        assertEquals("80 ft", mi(24.4))          // 80.05 ft → nearest 10
        assertEquals("90 ft", mi(27.0))          // 88.6 ft
        assertEquals("150 ft", mi(45.0))         // 147.6 ft → nearest 50
        assertEquals("500 ft", mi(152.4))
        assertEquals("0.1 mi", mi(161.0))
        assertEquals("0.3 mi", mi(482.8))
        assertEquals("9.9 mi", mi(15_950.0))
        assertEquals("10 mi", mi(16_100.0))
        assertEquals("25 mi", mi(40_300.0))
    }

    @Test fun metric() {
        assertEquals("40 m", km(43.0))
        assertEquals("90 m", km(94.0))
        assertEquals("150 m", km(140.0))
        assertEquals("950 m", km(950.0))
        assertEquals("1.0 km", km(1000.0))
        assertEquals("1.2 km", km(1230.0))
        assertEquals("9.9 km", km(9940.0))
        assertEquals("10 km", km(10_000.0))
        assertEquals("63 km", km(63_400.0))
    }

    @Test fun nowAndNull() {
        assertEquals("now", DistanceFormat.next(null, now = true, unit = DistanceUnit.IMPERIAL))
        assertNull(DistanceFormat.next(null, now = false, unit = DistanceUnit.IMPERIAL))
        assertEquals("0.3 mi", DistanceFormat.next(482.8, now = false, unit = DistanceUnit.IMPERIAL))
    }

    @Test fun eachDistanceHasItsOwnUnit() {
        // Owner decision 2026-12-18: speed in mph, distances in metres, chosen per item.
        assertEquals("250 m", DistanceFormat.next(250.0, now = false, unit = DistanceUnit.METRIC))
        assertEquals("0.2 mi", DistanceFormat.next(250.0, now = false, unit = DistanceUnit.IMPERIAL))
        assertEquals("1.3 km", DistanceFormat.format(1300.0, DistanceUnit.METRIC))
        assertEquals("0.8 mi", DistanceFormat.format(1300.0, DistanceUnit.IMPERIAL))
        assertEquals(DistanceUnit.IMPERIAL, DistanceUnit.DEFAULT)
        assertEquals(DistanceUnit.METRIC, DistanceUnit.fromWire("metric"))
    }
}
