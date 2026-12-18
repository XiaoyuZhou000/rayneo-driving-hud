package dev.googlemaphud.companion.notify

import android.os.Handler
import android.os.Looper

/**
 * Hands parsed navigation from the notification listener to [dev.googlemaphud.companion.HudService]
 * on the main thread. Only parsed items pass through, never notification text (spec FR-015).
 */
object NavHub {
    interface Sink {
        fun onRoute(key: String, items: NavItems, iconHash: String?, iconKnown: Boolean)
        fun onRouteRemoved(key: String)
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile var sink: Sink? = null

    fun route(key: String, items: NavItems, iconHash: String?, iconKnown: Boolean) {
        main.post { sink?.onRoute(key, items, iconHash, iconKnown) }
    }

    fun removed(key: String) {
        main.post { sink?.onRouteRemoved(key) }
    }
}
