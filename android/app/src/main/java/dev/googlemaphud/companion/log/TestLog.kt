package dev.googlemaphud.companion.log

import org.json.JSONObject
import java.io.File
import java.io.FileWriter

/**
 * Where session records go (contracts/session-records.md §2). The session logic writes through
 * this interface so it can be tested without files.
 */
interface RecordSink {
    fun record(rec: String, mono: Long, fields: Map<String, Any?> = emptyMap())
    fun close() {}
}

/** Used when test mode is off: nothing is written (spec FR-024a). */
object NoRecords : RecordSink {
    override fun record(rec: String, mono: Long, fields: Map<String, Any?>) {}
}

/**
 * Test-mode JSONL log, one file per session (spec FR-024b):
 * `Android/data/dev.googlemaphud.companion/files/testlogs/<sessionId>.jsonl`, readable over adb.
 *
 * Positions are refused: a record with any of [FORBIDDEN] keys throws, so a coordinate can never
 * reach a log by mistake (spec FR-024).
 */
class TestLog private constructor(private val writer: FileWriter) : RecordSink {

    @Synchronized
    override fun record(rec: String, mono: Long, fields: Map<String, Any?>) {
        val bad = fields.keys.firstOrNull { it.lowercase() in FORBIDDEN }
        require(bad == null) { "test log refuses position field '$bad'" }
        val o = JSONObject()
        o.put("rec", rec)
        o.put("mono", mono)
        for ((k, v) in fields) o.put(k, toJson(v))
        writer.write(o.toString())
        writer.write("\n")
        writer.flush()
    }

    @Synchronized
    override fun close() {
        try { writer.close() } catch (_: Exception) { }
    }

    companion object {
        /** Positions (Phase 1) and notification text (Phase 2 FR-015, FR-019) are refused. */
        val FORBIDDEN = setOf(
            "lat", "lon", "lng", "latitude", "longitude", "altitude", "bearing", "address",
            "title", "text", "subtext", "road", "destination", "email",
        )

        fun open(dir: File, sessionId: String): TestLog {
            dir.mkdirs()
            return TestLog(FileWriter(File(dir, "$sessionId.jsonl"), true))
        }

        internal fun toJson(v: Any?): Any = when (v) {
            null -> JSONObject.NULL
            is Map<*, *> -> JSONObject().apply { v.forEach { (k, x) -> put(k.toString(), toJson(x)) } }
            is Double -> if (v.isNaN() || v.isInfinite()) JSONObject.NULL else v
            is Float -> if (v.isNaN() || v.isInfinite()) JSONObject.NULL else v.toDouble()
            is Enum<*> -> v.name.lowercase()
            else -> v
        }
    }
}
