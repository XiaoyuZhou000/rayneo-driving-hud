package dev.googlemaphud.companion.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** data-model.md HeadingTracker.label, HeadingTracker.lastBearingDeg; research R5. */
class HeadingTrackerTest {
    private fun moving(t: HeadingTracker, deg: Double, mps: Double = 10.0) = t.onFix(deg, true, mps)

    @Test fun startsUnknown() {
        assertNull(HeadingTracker().label)
    }

    @Test fun sectorCentres() {
        val t = HeadingTracker()
        val expect = listOf(0.0 to "N", 45.0 to "NE", 90.0 to "E", 135.0 to "SE", 180.0 to "S", 225.0 to "SW", 270.0 to "W", 315.0 to "NW", 359.0 to "N")
        for ((deg, label) in expect) {
            val fresh = HeadingTracker()
            moving(fresh, deg)
            assertEquals("$deg°", label, fresh.label)
        }
        moving(t, 10.0); assertEquals("N", t.label)
        assertEquals(10.0, t.lastBearingDeg!!, 0.0)
    }

    @Test fun firstFixUsesPlainSectorEdges() {
        val t = HeadingTracker()
        moving(t, 22.4); assertEquals("N", t.label)
        val u = HeadingTracker()
        moving(u, 22.6); assertEquals("NE", u.label)
    }

    @Test fun hysteresisAtAnEdge() {
        val t = HeadingTracker()
        moving(t, 10.0); assertEquals("N", t.label)
        moving(t, 25.0); assertEquals("still N inside the 5° margin", "N", t.label)
        moving(t, 27.6); assertEquals("NE", t.label)
        moving(t, 20.0); assertEquals("still NE inside the margin", "NE", t.label)
        moving(t, 17.4); assertEquals("N", t.label)
    }

    @Test fun wrapsAroundNorth() {
        val t = HeadingTracker()
        moving(t, 350.0); assertEquals("N", t.label)
        moving(t, 5.0); assertEquals("N", t.label)
    }

    @Test fun keptWhenSlowOrNoBearing() {
        val t = HeadingTracker()
        moving(t, 90.0); assertEquals("E", t.label)
        t.onFix(180.0, true, 1.0)          // below 1.4 m/s
        assertEquals("E", t.label)
        t.onFix(180.0, false, 10.0)        // no bearing
        assertEquals("E", t.label)
    }

    @Test fun clearsWhenSpeedUnavailable() {
        val t = HeadingTracker()
        moving(t, 90.0)
        t.onSpeedUnavailable()
        assertNull(t.label)
        assertNull(t.lastBearingDeg)
    }
}
