package dev.googlemaphud.companion.link

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** contracts/hud-link.md → `state` pacing; spec FR-010. */
class StatePacerTest {
    private fun c(value: Int? = 30, fix: Long? = 1000, pct: Int? = 80) =
        StateContent(value, "mph", false, false, pct, null, fix)

    @Test fun firstStateIsSentAtOnce() {
        assertTrue(StatePacer().shouldSend(0, c()))
    }

    @Test fun changeIsSentWhenOutsideTheWindow() {
        val p = StatePacer()
        p.shouldSend(0, c(30)).also { p.markSent(0, c(30)) }
        assertTrue(p.shouldSend(600, c(31)))
    }

    @Test fun newerFixCountsAsAChange() {
        val p = StatePacer()
        p.markSent(0, c(30, fix = 1000))
        assertTrue(p.shouldSend(700, c(30, fix = 1700)))
    }

    @Test fun changeInsideTheWindowIsHeldToTheWindowEnd() {
        val p = StatePacer()
        p.markSent(0, c(30))
        assertFalse(p.shouldSend(200, c(31)))
        assertFalse(p.shouldSend(499, c(31)))
        assertTrue(p.shouldSend(500, c(31)))
    }

    @Test fun unchangedStateGetsAHeartbeatEverySecond() {
        val p = StatePacer()
        p.markSent(0, c())
        assertFalse(p.shouldSend(999, c()))
        assertTrue(p.shouldSend(1000, c()))
    }

    @Test fun neverMoreThanTwoPerSecond() {
        val p = StatePacer()
        var sends = 0
        var v = 0
        var t = 0L
        while (t < 10_000) {
            val content = c(v++, fix = t) // changes every 50 ms
            if (p.shouldSend(t, content)) { p.markSent(t, content); sends++ }
            t += 50
        }
        assertTrue("sent $sends in 10 s", sends <= 20)
    }

    @Test fun batteryChangeIsAChange() {
        val p = StatePacer()
        p.markSent(0, c(pct = 80))
        assertTrue(p.shouldSend(600, c(pct = 79)))
    }

    @Test fun resetForcesAnImmediateSend() {
        val p = StatePacer()
        p.markSent(0, c())
        p.reset()
        assertTrue(p.shouldSend(10, c()))
    }
}
