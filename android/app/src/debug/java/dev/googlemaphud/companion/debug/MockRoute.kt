package dev.googlemaphud.companion.debug

import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Debug builds only: simulated drive through Android's mock-location setting, for repeatable
 * bench tests (quickstart V1 step 5). Adapted from the Phase 0 probe's MockRoute, GPS provider only
 * (HarmonyOS refuses to replace the network provider, Phase 0 C06).
 *
 * Route file: Android/data/dev.googlemaphud.companion/files/routes/<name>.json,
 * {"points": [[lat, lng], [lat, lng, speedKmh], ...]}. It stays on the phone; coordinates are never
 * logged. Grant once: adb shell appops set dev.googlemaphud.companion android:mock_location allow
 *
 * Mock fixes carry a satellite count, accuracy and speed accuracy so they pass the validity rules;
 * they are flagged as mock by the system, so the HUD shows the SIM marker.
 */
object MockRoute {
    private const val TAG = "HudMock"
    @Volatile private var thread: Thread? = null
    @Volatile private var status = "idle"

    val running: Boolean get() = thread?.isAlive == true
    fun status(): String = status

    @Synchronized
    fun start(context: Context, routeName: String, speedKmh: Double, holdS: Int): String {
        if (running) return "mock-start: already running ($status)"
        require(speedKmh in 5.0..130.0) { "speedKmh must be 5..130" }
        require(holdS in 0..600) { "holdS must be 0..600" }
        val dir = File(context.getExternalFilesDir(null), "routes").apply { mkdirs() }
        val file = File(dir, "$routeName.json")
        if (!file.exists()) return "mock-start: no route file ${file.name} in $dir"
        val points = parse(file.readText())
        if (points.size < 2) return "mock-start: route needs at least 2 points"
        val lm = context.getSystemService(LocationManager::class.java)
        try {
            addProvider(lm)
        } catch (e: SecurityException) {
            return "mock-start: not the mock-location app (appops set dev.googlemaphud.companion android:mock_location allow)"
        }
        val lengthM = (1 until points.size).sumOf { dist(points[it - 1], points[it]) }
        val t = Thread({ drive(lm, points, speedKmh / 3.6, holdS) }, "mock-route")
        thread = t
        t.start()
        return "mock-start: ${points.size} points, ${lengthM.toInt()} m at ${speedKmh.toInt()} km/h, hold ${holdS}s"
    }

    @Synchronized
    fun stop(context: Context): String {
        val t = thread ?: return "mock-stop: not running"
        t.interrupt()
        t.join(3000)
        thread = null
        val lm = context.getSystemService(LocationManager::class.java)
        runCatching { lm.removeTestProvider(LocationManager.GPS_PROVIDER) }
        status = "idle"
        return "mock-stop: stopped"
    }

    private fun drive(lm: LocationManager, pts: List<DoubleArray>, speedMs: Double, holdS: Int) {
        try {
            val holdUntil = SystemClock.elapsedRealtime() + holdS * 1000L
            while (SystemClock.elapsedRealtime() < holdUntil) {
                status = "holding at start"
                push(lm, pts[0], bearing(pts[0], pts[1]), 0.0)
                Thread.sleep(1000)
            }
            var seg = 0
            var along = 0.0
            var speed = speedMs
            while (seg < pts.size - 1) {
                val a = pts[seg]; val b = pts[seg + 1]
                if (!a[2].isNaN()) speed = a[2] / 3.6
                val segLen = dist(a, b)
                if (along >= segLen) { along -= segLen; seg++; continue }
                val f = if (segLen == 0.0) 1.0 else along / segLen
                status = "driving: segment ${seg + 1} of ${pts.size - 1}"
                push(lm, doubleArrayOf(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f), bearing(a, b), speed)
                Thread.sleep(1000)
                along += speed
            }
            while (true) {
                status = "arrived"
                push(lm, pts.last(), bearing(pts[pts.size - 2], pts.last()), 0.0)
                Thread.sleep(1000)
            }
        } catch (_: InterruptedException) {
        } catch (e: Exception) {
            status = "error: ${e.javaClass.simpleName}"
            Log.w(TAG, status)
        }
    }

    private fun push(lm: LocationManager, p: DoubleArray, bearingDeg: Double, speedMs: Double) {
        val loc = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = p[0]; longitude = p[1]
            altitude = 50.0
            accuracy = 4f
            bearing = bearingDeg.toFloat()
            speed = speedMs.toFloat()
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            bearingAccuracyDegrees = 5f
            speedAccuracyMetersPerSecond = 0.5f
            verticalAccuracyMeters = 5f
            extras = Bundle().apply { putInt("satellites", 9) }
        }
        lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc)
    }

    @Suppress("DEPRECATION")
    private fun addProvider(lm: LocationManager) {
        runCatching { lm.removeTestProvider(LocationManager.GPS_PROVIDER) }
        lm.addTestProvider(LocationManager.GPS_PROVIDER, false, true, false, false, true, true, true,
            Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
        lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    private fun parse(text: String): List<DoubleArray> {
        val arr: JSONArray = JSONObject(text).getJSONArray("points")
        return (0 until arr.length()).map {
            val p = arr.getJSONArray(it)
            val lat = p.getDouble(0); val lng = p.getDouble(1)
            require(lat in -90.0..90.0 && lng in -180.0..180.0) { "point $it out of range" }
            val kmh = if (p.length() > 2) p.getDouble(2) else Double.NaN
            require(kmh.isNaN() || kmh in 5.0..130.0) { "point $it speed must be 5..130 km/h" }
            doubleArrayOf(lat, lng, kmh)
        }
    }

    private fun rad(d: Double) = Math.toRadians(d)

    private fun dist(a: DoubleArray, b: DoubleArray): Double {
        val dLat = rad(b[0] - a[0]); val dLng = rad(b[1] - a[1])
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(rad(a[0])) * cos(rad(b[0])) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * 6_371_000.0 * atan2(sqrt(h), sqrt(1 - h))
    }

    private fun bearing(a: DoubleArray, b: DoubleArray): Double {
        val y = sin(rad(b[1] - a[1])) * cos(rad(b[0]))
        val x = cos(rad(a[0])) * sin(rad(b[0])) - sin(rad(a[0])) * cos(rad(b[0])) * cos(rad(b[1] - a[1]))
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }
}
