package dev.googlemaphud.companion.notify

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.googlemaphud.companion.settings.Settings
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Follows the navigation app's route notification (Phase 2 research R1–R3).
 *
 * The notification's text is parsed in memory and dropped: it is never stored, logged or sent
 * (spec FR-015). Only [NavItems] and the icon hash leave this class. In test mode an unknown icon's
 * PNG (a plain arrow, no personal data) is saved so the table can be extended (research R3).
 */
class MapsNotificationListener : NotificationListenerService() {
    private val provider: NavProvider = GoogleMapsProvider
    private val table by lazy {
        ManeuverTable.parse(assets.open("maneuver-icons.json").bufferedReader().use { it.readText() })
    }

    override fun onListenerConnected() {
        // Navigation may already be running when the listener (re)connects.
        try { activeNotifications?.forEach { handle(it) } } catch (_: Exception) { }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == provider.packageName) NavHub.removed(sbn.key)
    }

    private fun handle(sbn: StatusBarNotification) {
        if (sbn.packageName != provider.packageName) return
        val n = sbn.notification
        val ongoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0
        if (!provider.isRouteNotification(n.channelId, n.category, ongoing)) return
        val extras = n.extras
        val parsed = provider.parse(
            extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
        )
        val (hash, png) = iconHash(n)
        val action = table.lookup(hash)
        val known = action != ManeuverTable.UNKNOWN
        if (!known && png != null && hash != null && Settings(this).testMode) saveUnknown(hash, png)
        NavHub.route(sbn.key, parsed.copy(action = action), hash, known)
    }

    /** SHA-256 of the large icon re-encoded as PNG, as the Phase 0 probe did (research R3). */
    private fun iconHash(n: Notification): Pair<String?, ByteArray?> = try {
        val d = n.getLargeIcon()?.loadDrawable(this)
        if (d == null) Pair(null, null) else {
            val png = ByteArrayOutputStream().also { toBitmap(d).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            Pair(MessageDigest.getInstance("SHA-256").digest(png).joinToString("") { "%02x".format(it) }, png)
        }
    } catch (e: Exception) {
        Pair(null, null)
    }

    private fun saveUnknown(hash: String, png: ByteArray) {
        try {
            val dir = File(getExternalFilesDir(null), "testlogs/icons").apply { mkdirs() }
            val f = File(dir, "$hash.png")
            if (!f.exists()) f.writeBytes(png)
        } catch (_: Exception) { }
    }

    private fun toBitmap(d: Drawable): Bitmap {
        if (d is BitmapDrawable && d.bitmap != null) return d.bitmap
        val w = d.intrinsicWidth.takeIf { it > 0 } ?: 96
        val h = d.intrinsicHeight.takeIf { it > 0 } ?: 96
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).also { d.setBounds(0, 0, w, h); d.draw(it) }
        return bmp
    }
}
