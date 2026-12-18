package dev.googlemaphud.companion.notify

/**
 * A navigation app the HUD can follow (constitution §4.6, spec FR-016). Only the parts that differ
 * between apps live here; the state machine and the HUD don't change when one is added.
 */
interface NavProvider {
    val packageName: String

    /** Whether a posted notification is the app's live route notification (contracts/nav-parsing.md → Detection). */
    fun isRouteNotification(channelId: String?, category: String?, ongoing: Boolean): Boolean

    /** Parses the route notification's title, text and sub-text (research R2). */
    fun parse(title: String?, text: String?, subText: String?): NavItems
}

/** Google Maps (Phase 0 C05/C06: category `navigation`, ongoing, channel `1_foreground_1`). */
object GoogleMapsProvider : NavProvider {
    override val packageName = "com.google.android.apps.maps"
    private const val ROUTE_CHANNEL = "1_foreground_1"

    override fun isRouteNotification(channelId: String?, category: String?, ongoing: Boolean): Boolean =
        ongoing && category == "navigation" && channelId == ROUTE_CHANNEL

    override fun parse(title: String?, text: String?, subText: String?): NavItems = NavParser.parse(title, text, subText)
}
