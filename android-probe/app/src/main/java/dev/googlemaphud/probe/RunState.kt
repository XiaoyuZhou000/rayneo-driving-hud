package dev.googlemaphud.probe

import android.os.SystemClock
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Test procedures (data-model.md TestRun.procedure). */
enum class Procedure(val id: String, val capabilityIds: List<String>) {
    P1("P1-static", listOf("C01")),
    P2("P2-persist", listOf("C01", "C02", "C09", "C11")),
    P3("P3-link", listOf("C03", "C04")),
    P4("P4-notify", listOf("C05", "C06")),
    P5("P5-platform", listOf("C07", "C08", "C10")),
    P6("P6-battery", listOf("C11"));

    val usesLink get() = this != P4
    val sendsUpdates get() = this == P3 || this == P5 || this == P6 // P5: updates keep running with the screen off (quickstart P5 step 2)
    val recordsLocation get() = this == P5 || this == P6
    val recordsBattery get() = this == P2 || this == P6
    val capturesNotifications get() = this == P4 || this == P5
    val remindsToCheckGlasses get() = this == P2
}

/** Settings chosen in the activity for one run (data-model.md TestConditions + run options). */
data class RunConfig(
    val procedure: Procedure,
    val transport: String,          // ws | wss | sse | poll | none
    val rateHz: Int,                // 1 | 2
    val travelMode: String,         // stationary | walking | passenger (never driver, FR-016)
    val sessionMode: String,        // driving | walking (P4)
    val p2Condition: String,        // P2a | P2b | P2c
    val locationIntervalMs: Long,   // 500 | 1000
    val conditions: Map<String, String>,
) {
    fun conditionsJson(): JSONObject = JSONObject().apply {
        conditions.forEach { (k, v) -> put(k, v) }
        put("transport", if (procedure.usesLink) transport else "none")
        put("travelMode", travelMode)
        put("leaderType", "unknown")
        if (procedure == Procedure.P4) put("sessionMode", sessionMode)
        if (procedure == Procedure.P2) put("p2Condition", p2Condition)
    }
}

/** Process-wide state of the current run, shared by the service, servers and listener. */
object RunState {
    @Volatile var config: RunConfig? = null
    @Volatile var runId: String? = null
    @Volatile var activityInForeground = false

    val active get() = runId != null

    fun newRunId(p: Procedure): String =
        SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + "-" + p.id

    fun monoMs(): Double = SystemClock.elapsedRealtimeNanos() / 1e6
}
