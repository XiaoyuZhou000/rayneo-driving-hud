package dev.googlemaphud.companion.format

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

/** data-model.md BasicStats.time; research R6. */
class TimeFormatTest {
    @Test fun twentyFourHour() {
        assertEquals("14:05", TimeFormat.clock(LocalTime.of(14, 5), is24Hour = true))
        assertEquals("00:11", TimeFormat.clock(LocalTime.of(0, 11), is24Hour = true))
    }

    @Test fun twelveHour() {
        assertEquals("2:05 PM", TimeFormat.clock(LocalTime.of(14, 5), is24Hour = false))
        assertEquals("12:11 AM", TimeFormat.clock(LocalTime.of(0, 11), is24Hour = false))
        assertEquals("12:00 PM", TimeFormat.clock(LocalTime.of(12, 0), is24Hour = false))
    }
}
