package dev.googlemaphud.companion.session

import org.json.JSONArray
import org.json.JSONObject

/**
 * Session summaries kept in normal use (spec FR-024a; contracts/session-records.md §1):
 * a JSON array, newest first, at most [MAX] entries. Pure text in, text out, so it can be tested
 * without files. No positions and no speed history, ever.
 */
object SessionSummaryStore {
    const val MAX = 100

    fun add(existing: String, s: SessionSummary): String {
        val old = parse(existing)
        val out = JSONArray().put(toJson(s))
        for (i in 0 until minOf(old.length(), MAX - 1)) out.put(old.get(i))
        return out.toString()
    }

    fun cleared(): String = "[]"

    fun describe(text: String): String {
        val arr = parse(text)
        if (arr.length() == 0) return "No sessions yet."
        return (0 until minOf(arr.length(), 10)).joinToString("\n") { i ->
            val o = arr.getJSONObject(i)
            val min = (o.optInt("durationS") + 30) / 60
            val drops = o.optInt("disconnectCount")
            val unavailable = o.optInt("unavailableS")
            val batt = if (o.isNull("phoneBatteryStartPct") || o.isNull("phoneBatteryEndPct")) "battery ?"
            else "battery ${o.getInt("phoneBatteryStartPct")}→${o.getInt("phoneBatteryEndPct")}%"
            "${o.optString("sessionId")}  $min min  $drops drop${if (drops == 1) "" else "s"}  no GPS ${unavailable}s  $batt"
        }
    }

    private fun parse(text: String): JSONArray = try {
        if (text.isBlank()) JSONArray() else JSONArray(text)
    } catch (e: Exception) {
        JSONArray()
    }

    private fun toJson(s: SessionSummary) = JSONObject().apply {
        put("sessionId", s.sessionId)
        put("startedAt", s.startedAt)
        put("endedAt", s.endedAt)
        put("startedBy", s.startedBy.wire)
        put("endedBy", s.endedBy.wire)
        put("durationS", s.durationS)
        put("disconnectCount", s.disconnectCount)
        put("unavailableS", s.unavailableS)
        put("phoneBatteryStartPct", s.phoneBatteryStartPct ?: JSONObject.NULL)
        put("phoneBatteryEndPct", s.phoneBatteryEndPct ?: JSONObject.NULL)
        put("glassesBatteryStartPct", s.glassesBatteryStartPct ?: JSONObject.NULL)
        put("glassesBatteryEndPct", s.glassesBatteryEndPct ?: JSONObject.NULL)
    }
}
