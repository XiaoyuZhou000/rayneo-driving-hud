package dev.googlemaphud.companion.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** data-model.md HudLinkState rules; research R7; spec FR-017. */
class LinkMonitorTest {

    private fun connected(now: Long = 0): LinkMonitor = LinkMonitor().also { it.onHello(now, "b1") }

    @Test fun helloConnectsAndRecordsTheBuild() {
        val m = connected()
        assertTrue(m.connected)
        assertEquals("b1", m.hudBuild)
        assertEquals(0L, m.lastAckMonoMs)
    }

    @Test fun socketCloseDisconnects() {
        val m = connected()
        m.onClose(1000, running = true)
        assertFalse(m.connected)
        assertEquals(1000L, m.disconnectedSinceMonoMs)
        assertEquals(1, m.disconnectCount)
    }

    @Test fun noAckForFiveSecondsDisconnects() {
        val m = connected()
        assertNull(m.tick(5000, running = true))
        assertTrue(m.connected)
        assertEquals(LinkEvent.ACK_TIMEOUT, m.tick(5001, running = true))
        assertFalse(m.connected)
        assertEquals(5001L, m.disconnectedSinceMonoMs)
    }

    @Test fun acksKeepItConnected() {
        val m = connected()
        var t = 0L
        repeat(20) { t += 1000; m.onAck(t); assertNull(m.tick(t, running = true)) }
        assertTrue(m.connected)
    }

    @Test fun alertsOnceAfterFiveSecondsDisconnected() {
        val m = connected()
        m.onClose(1000, running = true)
        assertNull(m.tick(5999, running = true))
        assertEquals(LinkEvent.ALERT, m.tick(6000, running = true))
        assertTrue(m.alerted)
        assertNull(m.tick(7000, running = true))
        assertNull(m.tick(60_000, running = true))
    }

    @Test fun shortBlipGivesNoAlert() {
        val m = connected()
        m.onClose(1000, running = true)
        m.tick(4000, running = true)
        assertNull(m.onHello(4500, "b1")) // back within 5 s: nothing to clear
        assertNull(m.tick(9_000, running = true)) // 4.5 s after the hello, still inside the ack window
        assertFalse(m.alerted)
    }

    @Test fun reconnectClearsTheAlert() {
        val m = connected()
        m.onClose(1000, running = true)
        assertEquals(LinkEvent.ALERT, m.tick(6000, running = true))
        assertEquals(LinkEvent.ALERT_CLEARED, m.onHello(9000, "b1"))
        assertFalse(m.alerted)
        assertTrue(m.connected)
        assertNull(m.disconnectedSinceMonoMs)
    }

    @Test fun anAckAfterAnAckTimeoutAlsoReconnects() {
        val m = connected()
        m.tick(6000, running = true)          // ack timeout
        assertEquals(LinkEvent.ALERT, m.tick(11_001, running = true))
        assertEquals(LinkEvent.ALERT_CLEARED, m.onAck(12_000))
        assertTrue(m.connected)
    }

    @Test fun noAlertWhenNoSessionRuns() {
        val m = connected()
        m.onClose(1000, running = false)
        assertNull(m.tick(10_000, running = false))
        assertEquals(0, m.disconnectCount)
    }

    @Test fun noAlertIfTheHudNeverConnected() {
        val m = LinkMonitor()
        assertNull(m.tick(60_000, running = true))
        assertFalse(m.alerted)
    }

    @Test fun disconnectCountOnlyCountsWhileRunning() {
        val m = connected()
        m.onClose(1000, running = true)
        m.onHello(2000, "b1")
        m.onClose(3000, running = false)
        m.onHello(4000, "b1")
        m.onClose(5000, running = true)
        assertEquals(2, m.disconnectCount)
    }

    @Test fun newSessionResetsCountersButKeepsTheLink() {
        val m = connected()
        m.onClose(1000, running = true)
        m.tick(6000, running = true)
        m.onHello(7000, "b2")
        m.resetForSession()
        assertEquals(0, m.disconnectCount)
        assertFalse(m.alerted)
        assertTrue(m.connected)
    }
}
