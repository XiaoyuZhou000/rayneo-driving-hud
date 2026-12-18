package dev.googlemaphud.companion.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import dev.googlemaphud.companion.core.Clock

/**
 * Native GPS fixes from LocationManager, no Google Play Services (constitution §3.3; research R5;
 * spec FR-004, FR-005). Adapted from the Phase 0 probe's LocationProbe.
 *
 * Coordinates never leave this class: each Location is reduced to a [LocationFix] without them.
 */
class LocationSource(
    context: Context,
    private val clock: Clock,
    private val onFix: (LocationFix) -> Unit,
    private val onGnss: (usedInFix: Int, visible: Int) -> Unit,
    private val onAvailability: (available: Boolean, reason: String) -> Unit,
) : LocationPort, LocationListener {

    private val manager = context.getSystemService(LocationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    @Volatile private var gnssUsed = -1
    @Volatile private var gnssAtMono = 0L
    private var lastGnssLogMono = 0L

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
            gnssUsed = used
            val now = clock.monoMs()
            gnssAtMono = now
            if (now - lastGnssLogMono >= 1000) {
                lastGnssLogMono = now
                onGnss(used, status.satelliteCount)
            }
        }
    }

    @SuppressLint("MissingPermission") // MainActivity requests location permission before sessions.
    override fun start() {
        if (running) return
        running = true
        try {
            if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                onAvailability(false, "location is turned off")
            }
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, REQUEST_INTERVAL_MS, 0f, this, Looper.getMainLooper())
            manager.registerGnssStatusCallback(gnssCallback, handler)
        } catch (e: SecurityException) {
            running = false
            onAvailability(false, "location permission missing")
        } catch (e: Exception) {
            running = false
            onAvailability(false, "location start failed: ${e.javaClass.simpleName}")
        }
    }

    override fun stop() {
        if (!running) return
        running = false
        try { manager.removeUpdates(this) } catch (_: Exception) { }
        try { manager.unregisterGnssStatusCallback(gnssCallback) } catch (_: Exception) { }
        gnssUsed = -1
    }

    override fun onLocationChanged(location: Location) {
        onFix(toFix(location))
    }

    override fun onProviderDisabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) onAvailability(false, "location is turned off")
    }

    override fun onProviderEnabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) onAvailability(true, "")
    }

    @Deprecated("Deprecated in API 29; still called on API 26–28")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}

    private fun toFix(l: Location): LocationFix {
        val fromExtras = l.extras?.let { if (it.containsKey("satellites")) it.getInt("satellites", -1) else -1 } ?: -1
        val fromGnss = if (gnssUsed >= 0 && clock.monoMs() - gnssAtMono <= GNSS_MAX_AGE_MS) gnssUsed else -1
        val sats = when {
            fromExtras >= 0 -> fromExtras
            fromGnss >= 0 -> fromGnss
            else -> null
        }
        val simulated = if (Build.VERSION.SDK_INT >= 31) l.isMock else @Suppress("DEPRECATION") l.isFromMockProvider
        return LocationFix(
            fixMonoMs = l.elapsedRealtimeNanos / 1_000_000,
            speedMps = if (l.hasSpeed()) l.speed.toDouble() else null,
            speedAccuracyMps = if (l.hasSpeedAccuracy()) l.speedAccuracyMetersPerSecond.toDouble() else null,
            accuracyM = if (l.hasAccuracy()) l.accuracy.toDouble() else null,
            satellites = sats,
            simulated = simulated,
            provider = l.provider ?: "",
            bearingDeg = if (l.hasBearing()) l.bearing.toDouble() else null,
        )
    }

    companion object {
        const val REQUEST_INTERVAL_MS = 500L
        const val GNSS_MAX_AGE_MS = 2000L
    }
}
