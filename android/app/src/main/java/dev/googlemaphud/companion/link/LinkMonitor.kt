package dev.googlemaphud.companion.link

/** What the session must do after a link change (data-model.md HudLinkState rules). */
enum class LinkEvent { ACK_TIMEOUT, ALERT, ALERT_CLEARED }

/**
 * Tracks whether the HUD is really there and when to alert the driver (data-model.md
 * HudLinkState; research R7; spec FR-017). Pure, driven by the session's clock.
 *
 * - Disconnected: the socket closed, or no ack for [ACK_TIMEOUT_MS] while connected.
 * - Alert: once per disconnection, after [ALERT_AFTER_MS] disconnected, only while a session runs
 *   and only if the HUD had connected; a shorter blip passes silently.
 * - A `hello` or an ack reconnects and clears the alert.
 */
class LinkMonitor {
    /** data-model.md HudLinkState.connected */
    var connected = false
        private set
    /** data-model.md HudLinkState.lastAckMonoMs */
    var lastAckMonoMs: Long? = null
        private set
    /** data-model.md HudLinkState.disconnectedSinceMonoMs */
    var disconnectedSinceMonoMs: Long? = null
        private set
    /** data-model.md HudLinkState.alerted */
    var alerted = false
        private set
    /** data-model.md HudLinkState.disconnectCount */
    var disconnectCount = 0
        private set
    /** data-model.md HudLinkState.hudBuild */
    var hudBuild: String? = null
        private set

    fun onHello(now: Long, build: String?): LinkEvent? {
        hudBuild = build
        return reconnect(now)
    }

    fun onAck(now: Long): LinkEvent? = reconnect(now)

    fun onClose(now: Long, running: Boolean) {
        if (!connected) return
        connected = false
        disconnectedSinceMonoMs = now
        if (running) disconnectCount++
    }

    fun tick(now: Long, running: Boolean): LinkEvent? {
        val lastAck = lastAckMonoMs
        if (connected && lastAck != null && now - lastAck > ACK_TIMEOUT_MS) {
            onClose(now, running)
            return LinkEvent.ACK_TIMEOUT
        }
        val since = disconnectedSinceMonoMs
        if (running && !connected && since != null && !alerted && now - since >= ALERT_AFTER_MS) {
            alerted = true
            return LinkEvent.ALERT
        }
        return null
    }

    /** A new session: counters restart; the link itself is unchanged. */
    fun resetForSession() {
        disconnectCount = 0
        alerted = false
        if (connected) disconnectedSinceMonoMs = null
    }

    private fun reconnect(now: Long): LinkEvent? {
        lastAckMonoMs = now
        val wasAlerted = alerted
        connected = true
        disconnectedSinceMonoMs = null
        alerted = false
        return if (wasAlerted) LinkEvent.ALERT_CLEARED else null
    }

    companion object {
        const val ACK_TIMEOUT_MS = 5000L
        const val ALERT_AFTER_MS = 5000L
    }
}
