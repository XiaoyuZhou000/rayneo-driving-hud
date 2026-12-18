package dev.googlemaphud.companion.mode

/** data-model.md OperatingState.state — constitution 2.0.0 §5.1. */
enum class OpState { IDLE, CRUISING, NAVIGATING }

/** data-model.md OperatingState.view — what the HUD shows (contracts/hud-link-v1.1.md `view`). */
enum class View(val wire: String) { STANDBY("standby"), BASIC("basic"), NAVIGATION("navigation"), ARRIVED("arrived") }

/** data-model.md OperatingState.trigger */
enum class Trigger(val wire: String) {
    HUD_HELLO("hudHello"), HUD_ABSENT_GRACE("hudAbsentGrace"), NAV_START("navStart"), NAV_END("navEnd"),
    NAV_ARRIVED("navArrived"), MANUAL_ON("manualOn"), MANUAL_OFF("manualOff"), ARRIVED_TIMEOUT("arrivedTimeout"),
}

/** data-model.md OperatingState.manual */
enum class Manual { NONE, ON, OFF }

data class Transition(val from: OpState, val to: OpState, val trigger: Trigger, val atMonoMs: Long)

/**
 * The operating state machine (constitution 2.0.0 §5.1–§5.3; spec FR-001–FR-006a; research R7).
 * Pure: time comes in with every call. Every method returns the state transition it caused, or
 * null when the state didn't change (the view may still change, for example the arrival overlay).
 *
 * - The HUD decides: a `hello` starts CRUISING (NAVIGATING if a route is active); absence for
 *   [graceMs] returns to IDLE unless the driver turned the display on by hand.
 * - Navigation is tracked in every state; it takes precedence over the foreground app (§5.2).
 * - A manual "off" lasts until a manual "on", or until the HUD is opened again after being away for
 *   the grace period (a new use), so a quick reconnect doesn't undo it.
 */
class ModeMachine(
    private val graceMs: Long = GRACE_MS,
    private val arrivedMs: Long = ARRIVED_MS,
) {
    /** data-model.md OperatingState.state */
    var state = OpState.IDLE
        private set
    /** data-model.md OperatingState.enteredMonoMs */
    var enteredMonoMs = 0L
        private set
    /** data-model.md OperatingState.trigger */
    var trigger: Trigger? = null
        private set
    /** data-model.md OperatingState.hudPresent */
    var hudPresent = false
        private set
    /** data-model.md OperatingState.hudAbsentSinceMonoMs */
    var hudAbsentSinceMonoMs: Long? = null
        private set
    /** data-model.md OperatingState.manual */
    var manual = Manual.NONE
        private set
    /** data-model.md OperatingState.arrivedUntilMonoMs */
    var arrivedUntilMonoMs: Long? = null
        private set
    var navActive = false
        private set

    /** Location runs whenever the display is on (data-model.md: locationOn = state != IDLE). */
    val locationOn: Boolean get() = state != OpState.IDLE

    fun view(nowMono: Long): View = when (state) {
        OpState.IDLE -> View.STANDBY
        OpState.NAVIGATING -> View.NAVIGATION
        OpState.CRUISING -> if ((arrivedUntilMonoMs ?: Long.MIN_VALUE) > nowMono) View.ARRIVED else View.BASIC
    }

    fun onHudHello(now: Long): Transition? {
        val absentFor = hudAbsentSinceMonoMs?.let { now - it }
        hudPresent = true
        hudAbsentSinceMonoMs = null
        if (manual == Manual.OFF && absentFor != null && absentFor >= graceMs) manual = Manual.NONE
        if (manual == Manual.OFF) return null
        return if (state == OpState.IDLE) go(activeState(), Trigger.HUD_HELLO, now) else null
    }

    fun onHudDisconnect(now: Long) {
        if (!hudPresent) return
        hudPresent = false
        hudAbsentSinceMonoMs = now
    }

    fun onManualOn(now: Long): Transition? {
        manual = Manual.ON
        return if (state == OpState.IDLE) go(activeState(), Trigger.MANUAL_ON, now) else null
    }

    fun onManualOff(now: Long): Transition? {
        manual = Manual.OFF
        arrivedUntilMonoMs = null
        return if (state != OpState.IDLE) go(OpState.IDLE, Trigger.MANUAL_OFF, now) else null
    }

    fun onNavStart(now: Long): Transition? {
        if (navActive) return null
        navActive = true
        arrivedUntilMonoMs = null
        return if (state == OpState.CRUISING) go(OpState.NAVIGATING, Trigger.NAV_START, now) else null
    }

    fun onNavEnd(now: Long, arrived: Boolean): Transition? {
        if (!navActive) return null
        navActive = false
        if (state != OpState.NAVIGATING) return null
        if (arrived) arrivedUntilMonoMs = now + arrivedMs
        return go(OpState.CRUISING, if (arrived) Trigger.NAV_ARRIVED else Trigger.NAV_END, now)
    }

    /** Grace period and arrival overlay timers; call often (every 250 ms). */
    fun tick(now: Long): Transition? {
        val until = arrivedUntilMonoMs
        if (until != null && now >= until) {
            arrivedUntilMonoMs = null
            trigger = Trigger.ARRIVED_TIMEOUT
        }
        val since = hudAbsentSinceMonoMs
        if (state != OpState.IDLE && !hudPresent && since != null && manual != Manual.ON && now - since >= graceMs) {
            arrivedUntilMonoMs = null
            return go(OpState.IDLE, Trigger.HUD_ABSENT_GRACE, now)
        }
        return null
    }

    private fun activeState() = if (navActive) OpState.NAVIGATING else OpState.CRUISING

    private fun go(to: OpState, why: Trigger, now: Long): Transition? {
        if (to == state) return null
        val t = Transition(state, to, why, now)
        state = to
        enteredMonoMs = now
        trigger = why
        return t
    }

    companion object {
        const val GRACE_MS = 120_000L
        const val ARRIVED_MS = 5_000L
    }
}
