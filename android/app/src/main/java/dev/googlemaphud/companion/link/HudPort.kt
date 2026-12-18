package dev.googlemaphud.companion.link

/** Sends a frame to the HUD; implemented by [HudLinkServer]. Returns false when no HUD is connected. */
fun interface HudPort {
    fun send(text: String): Boolean
}
