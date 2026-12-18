package dev.googlemaphud.companion.alert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import dev.googlemaphud.companion.MainActivity

/**
 * "HUD disconnected — reopen when stopped" (spec FR-017; research R7): one short sound with
 * vibration per disconnection, no action required, and cleared when the HUD reconnects.
 */
class DisconnectNotifier(private val context: Context) {
    private val nm = context.getSystemService(NotificationManager::class.java)

    init {
        val channel = NotificationChannel(CHANNEL, "HUD disconnected", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerts once when the glasses lose the HUD, so it can be reopened when stopped"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
        nm.createNotificationChannel(channel)
    }

    fun show() {
        val open = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("HUD disconnected — reopen when stopped")
            .setContentText("The speedometer keeps running on the phone.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setContentIntent(open)
            .build()
        nm.notify(NOTIF_ID, n)
    }

    fun clear() {
        nm.cancel(NOTIF_ID)
    }

    private companion object {
        const val CHANNEL = "hud_disconnected"
        const val NOTIF_ID = 2
    }
}
