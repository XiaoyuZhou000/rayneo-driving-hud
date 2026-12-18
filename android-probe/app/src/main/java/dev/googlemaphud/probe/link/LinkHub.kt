package dev.googlemaphud.probe.link

import dev.googlemaphud.probe.RunState
import dev.googlemaphud.probe.log.JsonlLog
import org.json.JSONObject

/**
 * Shared message handling for every transport (contracts/link-protocol.md).
 * Servers call [onClientText] for incoming text and register a broadcaster for outgoing updates.
 */
object LinkHub {
    fun interface Broadcaster { fun broadcast(text: String) }

    private val broadcasters = mutableMapOf<String, Broadcaster>()

    @Volatile var latestUpdate: JSONObject? = null
        private set

    @Volatile var leaderType: String = "unknown"
        private set

    @Synchronized
    fun register(transport: String, b: Broadcaster) { broadcasters[transport] = b }

    @Synchronized
    fun unregister(transport: String) { broadcasters.remove(transport) }

    /** Sends an update on every registered transport (only the selected one is started per run). */
    fun publish(update: JSONObject) {
        latestUpdate = update
        val text = update.toString()
        val targets = synchronized(this) { broadcasters.values.toList() }
        targets.forEach { it.broadcast(text) }
    }

    fun onClientText(text: String, transport: String) {
        val ackMonoMs = RunState.monoMs()
        val msg = try { JSONObject(text) } catch (e: Exception) { null }
        if (msg == null || !msg.has("t")) {
            logInvalid(transport, "not JSON or missing t", text)
            return
        }
        when (msg.getString("t")) {
            "ack" -> {
                if (!msg.has("seq") || !msg.has("visible")) {
                    logInvalid(transport, "ack missing seq/visible", text); return
                }
                JsonlLog.write("ack", JSONObject().apply {
                    put("seq", msg.getLong("seq"))
                    put("ackMonoMs", ackMonoMs)
                    put("visible", msg.getBoolean("visible"))
                    put("recvMonoMs", msg.opt("recvMonoMs"))
                    put("appliedMonoMs", msg.opt("appliedMonoMs"))
                    put("transport", transport)
                })
            }
            "event" -> {
                if (!msg.has("kind")) { logInvalid(transport, "event missing kind", text); return }
                if (msg.getString("kind") == "hello") {
                    leaderType = msg.optString("leaderType", "unknown")
                }
                msg.remove("t")
                msg.put("transport", transport)
                JsonlLog.write("glasses-event", msg)
            }
            else -> logInvalid(transport, "unknown t", text)
        }
    }

    fun logLink(state: String, transport: String, detail: String) {
        JsonlLog.write("link", JSONObject().apply {
            put("state", state); put("transport", transport); put("detail", detail)
        })
    }

    private fun logInvalid(transport: String, reason: String, text: String) {
        logLink("invalid", transport, "$reason: ${text.take(200)}")
    }

    fun reset() {
        latestUpdate = null
        leaderType = "unknown"
    }
}
