package dev.googlemaphud.probe.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import dev.googlemaphud.probe.RunState
import dev.googlemaphud.probe.log.JsonlLog
import org.json.JSONObject

/**
 * GPS fixes from the native LocationManager (constitution §3.3, research.md R5).
 * Missing speed is logged as null, never 0 (constitution §3.4).
 */
class LocationProbe(private val context: Context, private val intervalMs: Long) : LocationListener {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    @SuppressLint("MissingPermission") // Permission is requested by ProbeActivity before a run.
    fun start() {
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, 0f, this, Looper.getMainLooper())
            JsonlLog.write("note", JSONObject().put("text", "location: GPS updates requested every $intervalMs ms"))
        } catch (e: Exception) {
            JsonlLog.write("note", JSONObject().put("text", "location: start failed: $e"))
        }
    }

    fun stop() {
        manager.removeUpdates(this)
    }

    override fun onLocationChanged(location: Location) {
        val fixAgeMs = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000
        JsonlLog.write("fix", JSONObject().apply {
            put("provider", location.provider)
            put("hasSpeed", location.hasSpeed())
            put("speedMps", if (location.hasSpeed()) location.speed.toDouble() else JSONObject.NULL)
            put("bearingDeg", if (location.hasBearing()) location.bearing.toDouble() else JSONObject.NULL)
            put("altitudeM", if (location.hasAltitude()) location.altitude else JSONObject.NULL)
            put("accuracyM", if (location.hasAccuracy()) location.accuracy.toDouble() else JSONObject.NULL)
            put("fixAgeMs", fixAgeMs)
            put("background", !RunState.activityInForeground)
            put("screenOn", power.isInteractive)
        })
    }

    override fun onProviderDisabled(provider: String) {
        JsonlLog.write("note", JSONObject().put("text", "location: provider disabled: $provider"))
    }

    override fun onProviderEnabled(provider: String) {
        JsonlLog.write("note", JSONObject().put("text", "location: provider enabled: $provider"))
    }
}
