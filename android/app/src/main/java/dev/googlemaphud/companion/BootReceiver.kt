package dev.googlemaphud.companion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.googlemaphud.companion.settings.Settings

/**
 * Starts the waiting service after boot when the driver allows it (research R4; data-model.md
 * Settings.startAtBoot), so opening the HUD alone can start a session.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!Settings(context).startAtBoot) return
        try {
            HudService.ensureRunning(context)
        } catch (e: Exception) {
            // Some systems refuse a foreground-service start at boot; the app starts it when opened.
        }
    }
}
