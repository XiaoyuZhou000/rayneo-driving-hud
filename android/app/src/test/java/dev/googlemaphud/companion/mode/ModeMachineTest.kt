package dev.googlemaphud.companion.mode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** data-model.md OperatingState transitions; constitution 2.0.0 §5.2; spec FR-006, FR-006a. */
class ModeMachineTest {
    private fun m() = ModeMachine()

    @Test fun startsIdleInStandbyWithLocationOff() {
        val m = m()
        assertEquals(OpState.IDLE, m.state)
        assertEquals(View.STANDBY, m.view(0))
        assertFalse(m.locationOn)
    }

    @Test fun hudHelloGivesCruisingBasic() {
        val m = m()
        val t = m.onHudHello(1000)!!
        assertEquals(OpState.IDLE, t.from)
        assertEquals(OpState.CRUISING, t.to)
        assertEquals(Trigger.HUD_HELLO, t.trigger)
        assertEquals(View.BASIC, m.view(1000))
        assertTrue(m.locationOn)
        assertTrue(m.hudPresent)
        assertEquals(1000L, m.enteredMonoMs)
    }

    @Test fun hudHelloWhileNavigatingGivesNavigation() {
        val m = m()
        m.onNavStart(500)
        assertEquals(OpState.IDLE, m.state) // tracked, no HUD
        m.onHudHello(1000)
        assertEquals(OpState.NAVIGATING, m.state)
        assertEquals(View.NAVIGATION, m.view(1000))
    }

    @Test fun shortDisconnectChangesNothing() {
        val m = m()
        m.onHudHello(0)
        m.onHudDisconnect(1000)
        assertEquals(1000L, m.hudAbsentSinceMonoMs)
        assertNull(m.tick(1000 + 119_999))
        assertEquals(OpState.CRUISING, m.state)
        m.onHudHello(1000 + 119_999)
        assertNull(m.hudAbsentSinceMonoMs)
        assertNull(m.tick(1000 + 500_000))
        assertEquals(OpState.CRUISING, m.state)
    }

    @Test fun graceExpiryGivesStandby() {
        val m = m()
        m.onHudHello(0)
        m.onHudDisconnect(1000)
        val t = m.tick(1000 + 120_000)!!
        assertEquals(OpState.IDLE, t.to)
        assertEquals(Trigger.HUD_ABSENT_GRACE, t.trigger)
        assertFalse(m.locationOn)
        assertEquals(View.STANDBY, m.view(121_000))
    }

    @Test fun graceExpiryDuringNavigationKeepsTrackingNavigation() {
        val m = m()
        m.onHudHello(0)
        m.onNavStart(10)
        m.onHudDisconnect(1000)
        m.tick(121_000)
        assertEquals(OpState.IDLE, m.state)
        assertTrue(m.navActive)
        m.onHudHello(200_000)
        assertEquals(OpState.NAVIGATING, m.state)
    }

    @Test fun manualOnSurvivesHudAbsence() {
        val m = m()
        val t = m.onManualOn(0)!!
        assertEquals(Trigger.MANUAL_ON, t.trigger)
        assertEquals(OpState.CRUISING, m.state)
        assertEquals(Manual.ON, m.manual)
        m.onHudHello(10); m.onHudDisconnect(20)
        assertNull(m.tick(1_000_000))
        assertEquals(OpState.CRUISING, m.state)
    }

    @Test fun manualOffGivesStandbyEvenWithHudPresent() {
        val m = m()
        m.onHudHello(0)
        val t = m.onManualOff(10)!!
        assertEquals(OpState.IDLE, t.to)
        assertEquals(View.STANDBY, m.view(10))
        assertFalse(m.locationOn)
        // A quick reconnect does not undo a manual off...
        m.onHudDisconnect(20); m.onHudHello(30)
        assertEquals(OpState.IDLE, m.state)
        // ...but opening the HUD again after it was away for the grace period does.
        m.onHudDisconnect(40); m.onHudHello(40 + 120_000)
        assertEquals(OpState.CRUISING, m.state)
        assertEquals(Manual.NONE, m.manual)
    }

    @Test fun manualOnClearsOff() {
        val m = m()
        m.onHudHello(0); m.onManualOff(1)
        m.onManualOn(2)
        assertEquals(OpState.CRUISING, m.state)
    }

    @Test fun navStartWhileCruisingGivesNavigating() {
        val m = m()
        m.onHudHello(0)
        val t = m.onNavStart(100)!!
        assertEquals(OpState.NAVIGATING, t.to)
        assertEquals(Trigger.NAV_START, t.trigger)
        assertEquals(View.NAVIGATION, m.view(100))
    }

    @Test fun arrivalShowsArrivedForFiveSecondsThenBasic() {
        val m = m()
        m.onHudHello(0); m.onNavStart(10)
        val t = m.onNavEnd(1000, arrived = true)!!
        assertEquals(OpState.CRUISING, t.to)
        assertEquals(Trigger.NAV_ARRIVED, t.trigger)
        assertEquals(View.ARRIVED, m.view(1000))
        assertEquals(View.ARRIVED, m.view(5999))
        assertEquals(6000L, m.arrivedUntilMonoMs)
        m.tick(6000)
        assertEquals(View.BASIC, m.view(6000))
        assertNull(m.arrivedUntilMonoMs)
    }

    @Test fun earlyStopGoesStraightToBasic() {
        val m = m()
        m.onHudHello(0); m.onNavStart(10)
        val t = m.onNavEnd(1000, arrived = false)!!
        assertEquals(Trigger.NAV_END, t.trigger)
        assertEquals(View.BASIC, m.view(1000))
    }

    @Test fun navigationStartingDuringArrivalOverlayWins() {
        val m = m()
        m.onHudHello(0); m.onNavStart(10); m.onNavEnd(1000, arrived = true)
        m.onNavStart(2000)
        assertEquals(View.NAVIGATION, m.view(2000))
        assertNull(m.arrivedUntilMonoMs)
    }

    @Test fun rapidChangesSettleOnTheLatest() {
        val m = m()
        m.onHudHello(0)
        m.onNavStart(100); m.onNavEnd(200, arrived = false); m.onNavStart(300)
        assertEquals(OpState.NAVIGATING, m.state)
        assertEquals(View.NAVIGATION, m.view(300))
    }

    @Test fun repeatedEventsGiveNoTransition() {
        val m = m()
        m.onHudHello(0)
        assertNull(m.onHudHello(10))
        m.onNavStart(20)
        assertNull(m.onNavStart(30))
        org.junit.Assert.assertNotNull("the first end is a transition", m.onNavEnd(40, arrived = false))
        assertNull("a second end changes nothing", m.onNavEnd(50, arrived = false))
    }
}
