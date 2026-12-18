package dev.googlemaphud.companion.session

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** data-model.md SessionSummary; contracts/session-records.md §1; spec FR-024a. */
class SessionSummaryStoreTest {

    private fun summary(i: Int) = SessionSummary(
        sessionId = "20261220-1015%02d".format(i % 60),
        startedAt = "2026-12-20T18:15:00Z",
        endedAt = "2026-12-20T18:52:41Z",
        startedBy = StartedBy.HUD,
        endedBy = EndedBy.HUD_MENU,
        durationS = 2261 + i,
        disconnectCount = 1,
        unavailableS = 48,
        phoneBatteryStartPct = 91,
        phoneBatteryEndPct = 84,
        glassesBatteryStartPct = null,
        glassesBatteryEndPct = null,
    )

    @Test fun writesAllFieldsWithoutPositions() {
        val text = SessionSummaryStore.add("", summary(1))
        val o = JSONArray(text).getJSONObject(0)
        for (k in listOf("sessionId", "startedAt", "endedAt", "startedBy", "endedBy", "durationS",
            "disconnectCount", "unavailableS", "phoneBatteryStartPct", "phoneBatteryEndPct",
            "glassesBatteryStartPct", "glassesBatteryEndPct")) {
            assertTrue("missing $k", o.has(k))
        }
        assertEquals("hud", o.getString("startedBy"))
        assertEquals("hud-menu", o.getString("endedBy"))
        assertTrue(o.isNull("glassesBatteryStartPct"))
        assertTrue(o.isNull("glassesBatteryEndPct"))
        val keys = o.keys().asSequence().toList()
        assertTrue(keys.none { it.lowercase() in setOf("lat", "lon", "latitude", "longitude", "speed", "speeds") })
    }

    @Test fun newestFirst() {
        var text = SessionSummaryStore.add("", summary(1))
        text = SessionSummaryStore.add(text, summary(2))
        val arr = JSONArray(text)
        assertEquals(2263, arr.getJSONObject(0).getInt("durationS")) // summary(2), the newest
        assertEquals(2262, arr.getJSONObject(1).getInt("durationS")) // summary(1)
    }

    @Test fun keepsTheNewest100() {
        var text = ""
        for (i in 1..105) text = SessionSummaryStore.add(text, summary(i))
        val arr = JSONArray(text)
        assertEquals(100, arr.length())
        assertEquals(2261 + 105, arr.getJSONObject(0).getInt("durationS"))
        assertEquals(2261 + 6, arr.getJSONObject(99).getInt("durationS"))
    }

    @Test fun survivesACorruptFile() {
        val text = SessionSummaryStore.add("{not json", summary(1))
        assertEquals(1, JSONArray(text).length())
    }

    @Test fun clearRemovesAll() {
        assertEquals("[]", SessionSummaryStore.cleared())
    }

    @Test fun describesForTheScreen() {
        val text = SessionSummaryStore.add("", summary(1))
        val lines = SessionSummaryStore.describe(text)
        assertTrue(lines.contains("38 min"))
        assertTrue(lines.contains("1 drop"))
    }
}
