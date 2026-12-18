package dev.googlemaphud.probe.notify

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.googlemaphud.probe.RunState
import dev.googlemaphud.probe.log.JsonlLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Captures Google Maps notifications while a P4 or P5 run is active (research.md R6).
 * Raw samples (data-model.md NotificationSample) stay on the device and in git-ignored
 * probe-data/ (spec FR-018).
 */
class NavCaptureService : NotificationListenerService() {
    private var seq = 0L
    private var seqRun: String? = null

    override fun onNotificationPosted(sbn: StatusBarNotification) = capture(sbn, null)

    override fun onNotificationRemoved(sbn: StatusBarNotification) = capture(sbn, "removed")

    private fun capture(sbn: StatusBarNotification, forcedEvent: String?) {
        if (sbn.packageName != MAPS_PACKAGE) return
        val config = RunState.config ?: return
        val runId = RunState.runId ?: return
        if (!config.procedure.capturesNotifications) return

        if (seqRun != runId) { seqRun = runId; seq = 0; seen.clear() }
        val key = sbn.key
        val event = forcedEvent ?: if (seen.add(key)) "posted" else "updated"
        if (forcedEvent == "removed") seen.remove(key)
        seq += 1

        val n = sbn.notification
        val record = JSONObject().apply {
            put("seq", seq)
            put("event", event)
            put("sessionMode", config.sessionMode)
            put("key", key)
            put("id", sbn.id)
            put("tag", sbn.tag ?: JSONObject.NULL)
            put("postTimeMs", sbn.postTime)
            put("channel", n.channelId ?: JSONObject.NULL)
            put("category", n.category ?: JSONObject.NULL)
            put("ongoing", (n.flags and Notification.FLAG_ONGOING_EVENT) != 0)
            put("template", n.extras?.getString(Notification.EXTRA_TEMPLATE) ?: JSONObject.NULL)
            put("extras", extrasJson(n))
            put("actions", JSONArray().apply { n.actions?.forEach { put(it.title?.toString() ?: "") } })
            put("iconHashes", JSONObject().apply {
                put("small", iconInfo(n.smallIcon, save = false) ?: JSONObject.NULL)
                put("large", iconInfo(n.getLargeIcon(), save = true) ?: JSONObject.NULL)
            })
        }
        JsonlLog.write("notif", record)
    }

    /** Every string-like extras key; other value types are recorded by type name only. */
    private fun extrasJson(n: Notification): JSONObject {
        val out = JSONObject()
        val extras = n.extras ?: return out
        for (k in extras.keySet()) {
            @Suppress("DEPRECATION")
            when (val v = extras.get(k)) {
                null -> {}
                is CharSequence -> out.put(k, v.toString())
                is Array<*> -> if (v.all { it is CharSequence }) {
                    out.put(k, JSONArray(v.map { it.toString() }))
                } else out.put(k, "<${v.javaClass.simpleName}>")
                is Number, is Boolean -> out.put(k, v)
                else -> out.put(k, "<${v.javaClass.simpleName}>")
            }
        }
        return out
    }

    private fun iconInfo(icon: Icon?, save: Boolean): JSONObject? {
        icon ?: return null
        return try {
            val drawable = icon.loadDrawable(this) ?: return null
            val bitmap = toBitmap(drawable)
            val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            val hash = MessageDigest.getInstance("SHA-256").digest(png).joinToString("") { "%02x".format(it) }
            if (save) {
                val file = File(JsonlLog.iconsDir(this), "$hash.png")
                if (!file.exists()) file.writeBytes(png)
            }
            JSONObject().apply {
                put("sha256", hash)
                put("width", bitmap.width)
                put("height", bitmap.height)
                put("bytes", png.size)
            }
        } catch (e: Exception) {
            JSONObject().put("error", e.toString())
        }
    }

    private fun toBitmap(d: Drawable): Bitmap {
        if (d is BitmapDrawable && d.bitmap != null) return d.bitmap
        val w = d.intrinsicWidth.takeIf { it > 0 } ?: 96
        val h = d.intrinsicHeight.takeIf { it > 0 } ?: 96
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        d.setBounds(0, 0, w, h)
        d.draw(canvas)
        return bmp
    }

    companion object {
        const val MAPS_PACKAGE = "com.google.android.apps.maps"
        private val seen = HashSet<String>()
    }
}
