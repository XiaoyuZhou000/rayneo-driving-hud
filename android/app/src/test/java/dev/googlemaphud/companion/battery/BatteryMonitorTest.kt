package dev.googlemaphud.companion.battery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** data-model.md BatteryLevel; research R1. */
class BatteryMonitorTest {

    @Test fun reportsAFreshReading() {
        val b = BatteryLevelTracker()
        b.update(82, monoMs = 1000)
        assertEquals(82, b.phonePct(nowMono = 1000 + 299_999))
        assertEquals(82, b.phonePct(nowMono = 1000 + 300_000))
    }

    @Test fun readingOlderThanFiveMinutesIsUnknown() {
        val b = BatteryLevelTracker()
        b.update(82, monoMs = 1000)
        assertNull(b.phonePct(nowMono = 1000 + 300_001))
    }

    @Test fun unreadableIsUnknown() {
        val b = BatteryLevelTracker()
        assertNull(b.phonePct(nowMono = 0))
        b.update(null, monoMs = 10)
        assertNull(b.phonePct(nowMono = 10))
        b.update(150, monoMs = 20) // out of range
        assertNull(b.phonePct(nowMono = 20))
    }

    @Test fun glassesLevelIsAlwaysUnknownInPhase1() {
        val b = BatteryLevelTracker()
        b.update(50, monoMs = 0)
        assertNull(b.glassesPct(nowMono = 0))
    }

    @Test fun levelFromBatteryExtras() {
        assertEquals(50, BatteryLevelTracker.pctFrom(level = 50, scale = 100))
        assertEquals(33, BatteryLevelTracker.pctFrom(level = 1, scale = 3))
        assertNull(BatteryLevelTracker.pctFrom(level = -1, scale = 100))
        assertNull(BatteryLevelTracker.pctFrom(level = 10, scale = 0))
    }
}
