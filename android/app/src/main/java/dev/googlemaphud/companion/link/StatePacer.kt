package dev.googlemaphud.companion.link

/**
 * The parts of a `state` message whose change triggers a send (contracts/hud-link.md → pacing).
 * `newestFixMonoMs` is included so every newer accepted fix reaches the HUD at once (SC-002).
 */
data class StateContent(
    val value: Int?,
    val unit: String,
    val simulated: Boolean,
    val testMode: Boolean,
    val phonePct: Int?,
    val glassesPct: Int?,
    val newestFixMonoMs: Long?,
    // Phase 2 (contracts/hud-link-v1.1.md): any change of these is a change for pacing.
    val view: String = "basic",
    val time: String? = null,
    val heading: String? = null,
    val nav: FormattedNav? = null,
)

/**
 * Decides when to send a `state` (spec FR-010):
 * - on any change, but never within 500 ms of the previous send (at most 2 per second);
 * - otherwise a heartbeat 1000 ms after the previous send, which also keeps the HUD's
 *   3 s staleness rule from firing while the state is steady (FR-012).
 */
class StatePacer {
    private var lastSentAt: Long? = null
    private var lastSent: StateContent? = null

    fun shouldSend(nowMono: Long, content: StateContent): Boolean {
        val at = lastSentAt ?: return true
        val since = nowMono - at
        if (since < MIN_GAP_MS) return false
        return content != lastSent || since >= HEARTBEAT_MS
    }

    fun markSent(nowMono: Long, content: StateContent) {
        lastSentAt = nowMono
        lastSent = content
    }

    /** Forget the last send so the next state goes out at once (after a HUD hello). */
    fun reset() {
        lastSentAt = null
        lastSent = null
    }

    companion object {
        const val MIN_GAP_MS = 500L
        const val HEARTBEAT_MS = 1000L
    }
}
