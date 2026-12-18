package dev.googlemaphud.companion.nav

import dev.googlemaphud.companion.notify.Eta
import dev.googlemaphud.companion.notify.NavItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** data-model.md NavSession.active, NavSession.startedMonoMs, NavSession.items, NavSession.lastUpdateMonoMs, NavSession.lastAction, NavSession.lastLeftMetres. */
class NavSessionTest {
    private val STOPPED = 60_000L // car stopped long enough
    private fun items(action: String = "turn-right", left: Double? = 6300.0, next: Double? = 280.0) =
        NavItems(nextMetres = next, now = false, starting = false, exit = null, leftMetres = left,
            eta = Eta(0, 11), remainingMinutes = 5, action = action, parseFailed = emptyList())

    @Test fun startUpdateEnd() {
        val s = NavSession()
        assertEquals(NavEvent.START, s.onRoute("k1", items(), 1000))
        assertTrue(s.active)
        assertEquals(1000L, s.startedMonoMs)
        assertEquals(NavEvent.UPDATE, s.onRoute("k1", items(next = 100.0), 2000))
        assertEquals(100.0, s.items!!.nextMetres!!, 0.0)
        assertEquals(2000L, s.lastUpdateMonoMs)
        val end = s.onRemoved("k1", 3000)!!
        assertEquals(NavEvent.END, end.event)
        assertFalse(end.arrived)
        assertFalse(s.active)
        assertNull(s.items)
    }

    @Test fun arrivalByIcon() {
        for (a in listOf("arrive-left", "arrive-right", "destination-ahead")) {
            val s = NavSession()
            s.onRoute("k", items(action = a, left = 400.0), 1)
            assertEquals(a, s.lastAction)
            assertTrue(a, s.onRemoved("k", 2)!!.arrived)
        }
    }

    @Test fun arrivalByDistanceLeft() {
        val s = NavSession()
        s.onRoute("k", items(action = "turn-left", left = 40.0), 1)
        assertEquals(40.0, s.lastLeftMetres!!, 0.0)
        assertTrue(s.onRemoved("k", 2)!!.arrived)
    }

    @Test fun removalOfAnotherKeyIsIgnored() {
        val s = NavSession()
        s.onRoute("k1", items(), 1)
        assertNull(s.onRemoved("other", 2))
        assertTrue(s.active)
    }

    @Test fun removalWhenInactiveIsIgnored() {
        assertNull(NavSession().onRemoved("k", 1))
    }

    // ---- frozen notification at the destination (spec FR-006a; run 20261218-004323) ----

    @Test fun frozenArriveNotificationCountsAsArrivedAfterFiveSeconds() {
        val s = NavSession()
        s.onRoute("k", items(action = "arrive-right", left = 90.0, next = 90.0), 10_000)
        assertNull(s.tick(14_999, STOPPED))
        val end = s.tick(15_000, STOPPED)!!
        assertEquals(NavEvent.END, end.event)
        assertTrue(end.arrived)
        assertTrue(s.heldArrived)
        assertNull(s.items)
        assertEquals("arrive-right", s.lastAction)
        assertNull("only once", s.tick(30_000, STOPPED))
    }

    @Test fun noFrozenArrivalBeyondOneHundredMetres() {
        val s = NavSession()
        s.onRoute("k", items(action = "destination-ahead", left = 101.0), 0)
        assertNull(s.tick(60_000, STOPPED))
    }

    @Test fun noFrozenArrivalWithoutAnArriveIcon() {
        val s = NavSession()
        s.onRoute("k", items(action = "turn-right", left = 40.0), 0)
        assertNull(s.tick(60_000, STOPPED))
    }

    @Test fun repostOfTheFrozenGuideIsIgnoredAndRemovalEndsQuietly() {
        val s = NavSession()
        val frozen = items(action = "arrive-left", left = 60.0, next = 60.0)
        s.onRoute("k", frozen, 0)
        s.tick(5_000, STOPPED)
        assertEquals(NavEvent.IGNORED, s.onRoute("k", frozen, 6_000))
        assertTrue(s.heldArrived)
        assertNull("already ended", s.onRemoved("k", 7_000))
        assertFalse(s.active)
        assertFalse(s.heldArrived)
        assertEquals(NavEvent.START, s.onRoute("k2", items(), 8_000))
    }

    @Test fun aNewGuideAfterAFrozenArrivalResumesTheRoute() {
        val s = NavSession()
        s.onRoute("k", items(action = "destination-ahead", left = 80.0, next = 80.0), 0)
        s.tick(5_000, STOPPED)
        // Moving again after waiting at a light: Maps updates the distance.
        assertEquals(NavEvent.START, s.onRoute("k", items(action = "destination-ahead", left = 50.0, next = 50.0), 9_000))
        assertFalse(s.heldArrived)
        assertEquals(50.0, s.items!!.leftMetres!!, 0.0)
        assertTrue(s.onRemoved("k", 10_000)!!.arrived)
    }

    @Test fun noFrozenArrivalWhileStillMoving() {
        // V3 run 20261218-012329: at 7 km/h Maps reposts only every ~5 s (10 m steps).
        val s = NavSession()
        s.onRoute("k", items(action = "destination-ahead", left = 90.0, next = 90.0), 0)
        assertNull("moving: no arrival", s.tick(5_000, stoppedMs = 0))
        assertNull("stopped only 4 s", s.tick(9_000, stoppedMs = 4_000))
        assertTrue(s.tick(10_000, stoppedMs = 5_000)!!.arrived)
    }

    @Test fun crawlingToTheDestinationNeverFlaps() {
        val s = NavSession()
        var t = 0L
        for (left in listOf(110.0, 100.0, 90.0, 80.0, 70.0, 60.0, 50.0, 40.0, 30.0, 20.0, 10.0)) {
            val event = s.onRoute("k", items(action = "destination-ahead", left = left, next = left), t)
            assertEquals(if (t == 0L) NavEvent.START else NavEvent.UPDATE, event)
            assertNull(s.tick(t + 5_500, stoppedMs = 0))
            t += 5_500
        }
        assertFalse(s.heldArrived)
    }

    @Test fun transientZeroLeftIsIgnoredAndIsNoArrival() {
        // Maps at a route start or reroute: 1100 m → "0 m" → 1100 m within a second.
        val s = NavSession()
        s.onRoute("k", items(action = "straight", left = 1100.0), 0)
        assertEquals(NavEvent.IGNORED, s.onRoute("k", items(action = "straight", left = 0.0, next = 0.0), 100))
        assertEquals(1100.0, s.lastLeftMetres!!, 0.0)
        assertEquals(1100.0, s.items!!.leftMetres!!, 0.0)
        assertFalse("removed mid-route: not arrived", s.onRemoved("k", 200)!!.arrived)
    }

    @Test fun zeroLeftAfterAnApproachIsARealArrival() {
        val s = NavSession()
        s.onRoute("k", items(action = "turn-left", left = 30.0), 0)
        assertEquals(NavEvent.UPDATE, s.onRoute("k", items(action = "turn-left", left = 0.0, next = 0.0), 1_000))
        assertTrue(s.onRemoved("k", 2_000)!!.arrived)
    }
}
