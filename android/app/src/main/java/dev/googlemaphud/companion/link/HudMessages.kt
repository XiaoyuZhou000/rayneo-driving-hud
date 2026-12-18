package dev.googlemaphud.companion.link

import dev.googlemaphud.companion.core.SpeedUnit
import org.json.JSONObject

/** Why the HUD asked to end the session (contracts/hud-link.md → `cmd`). */
enum class EndReason(val wire: String) { MENU("menu"), DISPOSE("dispose") }

/** Commands from the HUD (contracts/hud-link.md → `cmd`). */
sealed interface Command {
    data class SetUnit(val unit: SpeedUnit) : Command
    data class End(val reason: EndReason) : Command
    data object Start : Command
}

/** A parsed message from the HUD. */
sealed interface Incoming {
    data class Hello(val build: String?, val leaderType: String?, val reconnect: Boolean) : Incoming
    data class Ack(val seq: Long, val recvMonoMs: Double?, val visible: Boolean) : Incoming
    data class Cmd(val command: Command) : Incoming
    data class Invalid(val reason: String) : Incoming
}

/**
 * Navigation guide items, already formatted by the phone (Phase 2 contracts/hud-link-v1.1.md `nav`;
 * data-model.md FormattedNav.next, FormattedNav.action, FormattedNav.exit, FormattedNav.left,
 * FormattedNav.eta). Each may be null, which the HUD hides.
 */
data class FormattedNav(
    val next: String?,
    val action: String,
    val exit: String?,
    val left: String?,
    val eta: String?,
)

/** Phone → HUD speed state (contracts/hud-link.md → `state`; data-model.md SpeedState, BatteryLevel). */
data class StateMessage(
    val seq: Long,
    val sessionId: String,
    /** data-model.md SpeedState.value: null = unavailable, never sent as 0 (§3.4). */
    val value: Int?,
    val unit: SpeedUnit,
    val simulated: Boolean,
    val testMode: Boolean,
    val phonePct: Int?,
    val glassesPct: Int?,
    val sentMonoMs: Double,
    val fixAgeMs: Long?,
    /** Phase 2 (contracts/hud-link-v1.1.md): standby | basic | navigation | arrived. */
    val view: String = "basic",
    /** Phone clock, preformatted in the phone's 12/24-hour setting. */
    val time: String? = null,
    /** 8-point direction of travel, or null (shown as "--"). */
    val heading: String? = null,
    val nav: FormattedNav? = null,
)

/** JSON encoding and decoding for the HUD link, protocol version 1. */
object HudMessages {
    const val PROTO = 1

    fun parse(text: String): Incoming {
        val o = try { JSONObject(text) } catch (e: Exception) { return Incoming.Invalid("not JSON") }
        val t = o.optString("t", "")
        return when (t) {
            "hello" -> parseHello(o)
            "ack" -> parseAck(o)
            "cmd" -> parseCmd(o)
            "" -> Incoming.Invalid("missing t")
            else -> Incoming.Invalid("unknown t: $t")
        }
    }

    private fun parseHello(o: JSONObject): Incoming {
        if (!o.has("proto")) return Incoming.Invalid("hello missing proto")
        val proto = o.optInt("proto", -1)
        if (proto != PROTO) return Incoming.Invalid("unsupported proto $proto")
        return Incoming.Hello(
            build = o.optStringOrNull("build"),
            leaderType = o.optStringOrNull("leaderType"),
            reconnect = o.optString("reason", "open") == "reconnect",
        )
    }

    private fun parseAck(o: JSONObject): Incoming {
        if (!o.has("seq") || !o.has("visible")) return Incoming.Invalid("ack missing seq/visible")
        return Incoming.Ack(
            seq = o.getLong("seq"),
            recvMonoMs = if (o.has("recvMonoMs") && !o.isNull("recvMonoMs")) o.getDouble("recvMonoMs") else null,
            visible = o.getBoolean("visible"),
        )
    }

    private fun parseCmd(o: JSONObject): Incoming {
        val command = when (val action = o.optString("action", "")) {
            "setUnit" -> SpeedUnit.fromWire(o.optStringOrNull("unit"))?.let { Command.SetUnit(it) }
                ?: return Incoming.Invalid("setUnit needs unit mph|kmh")
            "end" -> Command.End(if (o.optString("reason") == EndReason.DISPOSE.wire) EndReason.DISPOSE else EndReason.MENU)
            "start" -> Command.Start
            "" -> return Incoming.Invalid("cmd missing action")
            else -> return Incoming.Invalid("unknown action: $action")
        }
        return Incoming.Cmd(command)
    }

    fun encode(s: StateMessage): String = JSONObject().apply {
        put("t", "state")
        put("seq", s.seq)
        put("sessionId", s.sessionId)
        put("speed", JSONObject().apply {
            put("value", s.value ?: JSONObject.NULL)
            put("unit", s.unit.wire)
        })
        put("simulated", s.simulated)
        put("testMode", s.testMode)
        put("battery", JSONObject().apply {
            put("phonePct", s.phonePct ?: JSONObject.NULL)
            put("glassesPct", s.glassesPct ?: JSONObject.NULL)
        })
        put("sentMonoMs", s.sentMonoMs)
        put("fixAgeMs", s.fixAgeMs ?: JSONObject.NULL)
        put("view", s.view)
        put("time", s.time ?: JSONObject.NULL)
        put("heading", s.heading ?: JSONObject.NULL)
        put("nav", s.nav?.let { n ->
            JSONObject().apply {
                put("next", n.next ?: JSONObject.NULL)
                put("action", n.action)
                put("exit", n.exit ?: JSONObject.NULL)
                put("left", n.left ?: JSONObject.NULL)
                put("eta", n.eta ?: JSONObject.NULL)
            }
        } ?: JSONObject.NULL)
    }.toString()

    fun encodeSessionEnded(endedBy: String): String = JSONObject().apply {
        put("t", "session")
        put("state", "ended")
        put("endedBy", endedBy)
    }.toString()

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null
}
