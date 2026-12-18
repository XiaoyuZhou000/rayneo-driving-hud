package dev.googlemaphud.companion.nav

import dev.googlemaphud.companion.notify.NavItems

/** IGNORED: a repost of a notification that is held as arrived (see [NavSession.tick]). */
enum class NavEvent { START, UPDATE, END, IGNORED }

data class NavEnd(val event: NavEvent, val arrived: Boolean)

/**
 * Whether Google Maps navigation is active and its latest items (data-model.md NavSession;
 * research R1, R7). Pure: fed by the notification listener.
 */
class NavSession {
    /** data-model.md NavSession.active */
    var active = false
        private set
    /** data-model.md NavSession.startedMonoMs */
    var startedMonoMs: Long? = null
        private set
    /** data-model.md NavSession.items */
    var items: NavItems? = null
        private set
    /** data-model.md NavSession.lastUpdateMonoMs */
    var lastUpdateMonoMs: Long? = null
        private set
    /** data-model.md NavSession.lastAction */
    var lastAction: String? = null
        private set
    /** data-model.md NavSession.lastLeftMetres */
    var lastLeftMetres: Double? = null
        private set
    /**
     * True after [tick] inferred arrival from a frozen notification that is still on the phone
     * (spec FR-006a): the route stays [active] until Maps removes it, but the HUD has left it.
     */
    var heldArrived = false
        private set
    private var frozenItems: NavItems? = null
    private var key: String? = null

    fun onRoute(notificationKey: String, parsed: NavItems, now: Long): NavEvent {
        if (heldArrived) {
            // Maps reposting the frozen guide changes nothing; anything new resumes the route.
            if (parsed == frozenItems) return NavEvent.IGNORED
            heldArrived = false
            frozenItems = null
            items = if (parsed.starting) null else parsed
            lastUpdateMonoMs = now
            if (!parsed.starting && parsed.action != "unknown") lastAction = parsed.action
            parsed.leftMetres?.let { lastLeftMetres = it }
            return NavEvent.START
        }
        // Maps briefly posts "0 m left" while a route starts or reroutes (1100 m → 0 → 1100 m in the
        // same second, V3 run 20261218-012329); taken at face value it would count as arrival.
        val prevLeft = lastLeftMetres
        if (active && parsed.leftMetres == 0.0 && prevLeft != null && prevLeft > LEFT_JUMP_M) return NavEvent.IGNORED
        val event = if (active) NavEvent.UPDATE else NavEvent.START
        if (!active) {
            active = true
            startedMonoMs = now
            key = notificationKey
            lastAction = null
            lastLeftMetres = null
        }
        items = if (parsed.starting) null else parsed
        lastUpdateMonoMs = now
        if (!parsed.starting && parsed.action != "unknown") lastAction = parsed.action
        parsed.leftMetres?.let { lastLeftMetres = it }
        return event
    }

    /**
     * Arrival while the notification stays up (spec FR-006a): at the destination Google Maps shows
     * its arrival screen and stops updating the notification, sometimes ~90 m out, until the driver
     * exits. An arrive or destination icon, at most [FROZEN_ARRIVAL_WITHIN_M] left, no update for
     * [FROZEN_ARRIVAL_SILENCE_MS] **and** the car stopped for as long count as arrived; the frozen
     * notification is then ignored. The standstill condition matters: Maps only reposts when the
     * shown distance changes, so at a crawl (7 km/h, 10 m steps) it is silent for 5 s while still
     * approaching (V3 run 20261218-012329 flapped Arrived/Navigation 7 times without it).
     *
     * @param stoppedMs how long the phone's GPS has shown no movement (see HudService).
     */
    fun tick(now: Long, stoppedMs: Long): NavEnd? {
        if (!active || heldArrived) return null
        val last = lastUpdateMonoMs ?: return null
        val left = lastLeftMetres ?: return null
        if (lastAction !in ARRIVE || left > FROZEN_ARRIVAL_WITHIN_M) return null
        if (now - last < FROZEN_ARRIVAL_SILENCE_MS || stoppedMs < FROZEN_ARRIVAL_SILENCE_MS) return null
        heldArrived = true
        frozenItems = items
        items = null
        return NavEnd(NavEvent.END, arrived = true)
    }

    fun onRemoved(notificationKey: String, now: Long): NavEnd? {
        if (!active || notificationKey != key) return null
        if (heldArrived) {
            // Already ended as arrived; the driver has now closed Maps' arrival screen.
            heldArrived = false
            frozenItems = null
            active = false
            items = null
            key = null
            lastUpdateMonoMs = now
            return null
        }
        val arrived = lastAction in ARRIVE || (lastLeftMetres ?: Double.MAX_VALUE) <= ARRIVED_WITHIN_M
        active = false
        items = null
        key = null
        lastUpdateMonoMs = now
        return NavEnd(NavEvent.END, arrived)
    }

    companion object {
        val ARRIVE = setOf("arrive-left", "arrive-right", "destination-ahead")
        const val ARRIVED_WITHIN_M = 50.0
        /** Owner decision 2026-12-18: 100 m (Maps froze at 90 m in run 20261218-004323). */
        const val FROZEN_ARRIVAL_WITHIN_M = 100.0
        const val FROZEN_ARRIVAL_SILENCE_MS = 5_000L
        /** A drop to 0 m left from more than this is a Maps glitch, not an arrival. */
        const val LEFT_JUMP_M = 200.0
    }
}
