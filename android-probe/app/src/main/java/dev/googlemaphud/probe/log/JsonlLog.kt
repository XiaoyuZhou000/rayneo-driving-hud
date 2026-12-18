package dev.googlemaphud.probe.log

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileWriter

/**
 * Append-only JSONL writer (contracts/log-records.md).
 * Files go to the app-specific external folder so `adb pull` works without root:
 * /sdcard/Android/data/dev.googlemaphud.probe/files/runs/<runId>.jsonl
 */
object JsonlLog {
    private var writer: FileWriter? = null
    private var runId: String? = null

    @Synchronized
    fun open(context: Context, runId: String): File {
        close()
        val dir = File(context.getExternalFilesDir(null), "runs").apply { mkdirs() }
        val file = File(dir, "$runId.jsonl")
        writer = FileWriter(file, true)
        this.runId = runId
        return file
    }

    /** Writes one record. Every line carries `rec`, `run` and `atMs`. No-op when no run is open. */
    @Synchronized
    fun write(rec: String, fields: JSONObject = JSONObject()) {
        val w = writer ?: return
        fields.put("rec", rec)
        fields.put("run", runId)
        fields.put("atMs", System.currentTimeMillis())
        w.write(fields.toString())
        w.write("\n")
        w.flush()
    }

    @Synchronized
    fun close() {
        writer?.close()
        writer = null
        runId = null
    }

    fun iconsDir(context: Context): File =
        File(context.getExternalFilesDir(null), "icons").apply { mkdirs() }
}
