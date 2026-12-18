package dev.googlemaphud.companion

import android.content.Context
import dev.googlemaphud.companion.session.SessionSummary
import dev.googlemaphud.companion.session.SessionSummaryStore
import java.io.File

/** File-backed session summaries in app-private storage: files/sessions.json (spec FR-024a). */
object SessionHistory {
    private fun file(context: Context) = File(context.filesDir, "sessions.json")

    @Synchronized
    fun add(context: Context, summary: SessionSummary) {
        val f = file(context)
        val text = if (f.exists()) f.readText() else ""
        f.writeText(SessionSummaryStore.add(text, summary))
    }

    @Synchronized
    fun clear(context: Context) {
        file(context).writeText(SessionSummaryStore.cleared())
    }

    fun describe(context: Context): String {
        val f = file(context)
        return SessionSummaryStore.describe(if (f.exists()) f.readText() else "")
    }
}
