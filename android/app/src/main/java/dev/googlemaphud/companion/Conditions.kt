package dev.googlemaphud.companion

import android.content.Context
import android.os.Build
import dev.googlemaphud.companion.settings.SettingsStore

/**
 * Test conditions for the `run-start` record (contracts/session-records.md §2; spec FR-020).
 * Device and app versions only: no identifiers such as serial numbers, and no location.
 */
object Conditions {
    private const val HOST_PACKAGE = "com.rayneo.venus.pub"
    private const val MAPS_PACKAGE = "com.google.android.apps.maps"
    const val SDK = "@rayneo/rapp-pack 1.0.0"

    fun collect(context: Context, settings: SettingsStore): Map<String, Any?> = mapOf(
        "phone" to "${Build.MANUFACTURER} ${Build.MODEL}",
        "os" to osText(),
        "host" to versionOf(context, HOST_PACKAGE),
        "maps" to versionOf(context, MAPS_PACKAGE),
        "sdk" to SDK,
        "companionVersion" to versionOf(context, context.packageName),
        "travelMode" to settings.travelMode,
        "separateDriver" to settings.separateDriver,
        "nextUnit" to settings.nextUnit.wire,
        "leftUnit" to settings.leftUnit.wire,
        "phoneSettings" to phoneSettings(context),
    )

    private fun osText(): String {
        val harmony = systemProperty("hw_sc.build.platform.version")
        val android = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        return if (harmony.isNullOrBlank()) android else "HarmonyOS $harmony, $android"
    }

    private fun phoneSettings(context: Context): String {
        val power = context.getSystemService(android.os.PowerManager::class.java)
        val ignoring = power?.isIgnoringBatteryOptimizations(context.packageName) == true
        return "battery optimisation ${if (ignoring) "off" else "on"} for the companion"
    }

    private fun versionOf(context: Context, pkg: String): String? = try {
        context.packageManager.getPackageInfo(pkg, 0).versionName
    } catch (e: Exception) {
        null
    }

    private fun systemProperty(key: String): String? = try {
        val c = Class.forName("android.os.SystemProperties")
        c.getMethod("get", String::class.java).invoke(null, key) as? String
    } catch (e: Exception) {
        null
    }
}
