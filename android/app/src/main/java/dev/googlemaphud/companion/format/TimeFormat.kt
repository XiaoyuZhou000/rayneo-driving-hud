package dev.googlemaphud.companion.format

import java.time.LocalTime
import java.util.Locale

/** Phone clock text for the HUD (spec FR-005, FR-010c; research R6). Pure: the 12/24 h flag comes in. */
object TimeFormat {
    fun clock(t: LocalTime, is24Hour: Boolean): String = clock(t.hour, t.minute, is24Hour)

    fun clock(hour: Int, minute: Int, is24Hour: Boolean): String {
        // Fixed Latin digits whatever the phone language (the HUD font is Latin, research R6).
        if (is24Hour) return String.format(Locale.US, "%02d:%02d", hour, minute)
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        return String.format(Locale.US, "%d:%02d %s", h12, minute, if (hour < 12) "AM" else "PM")
    }
}
