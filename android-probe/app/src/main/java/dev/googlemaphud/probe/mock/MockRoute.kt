package dev.googlemaphud.probe.mock

import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import dev.googlemaphud.probe.log.JsonlLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Simulated drive for P4 (spec FR-008, Phase 0): moves the phone's GPS and network location
 * along a route at a set speed through Android's mock-location setting, so Google Maps advances
 * through driving maneuvers while the phone stays on the desk. No root, no cloud service.
 *
 * The route is a local JSON file, files/routes/<name>.json: {"points": [[lat, lng], ...]}, with a
 * point at every turn; straight lines are drawn between them. A point may carry a third value,
 * [lat, lng, speedKmh], which sets the speed from that point on (e.g. highway vs city streets);
 * otherwise the speed given to mock-start applies. It holds at the first point for
 * holdS seconds (time to start navigation in Maps), drives to the last point, then stays there
 * until stopped.
 *
 * The probe must be the mock-location app:
 *   adb shell appops set dev.googlemaphud.probe android:mock_location allow
 *
 * Only progress is logged (record `mock`), never coordinates: the route may be near the tester.
 */
object MockRoute {
    private val PROVIDERS = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)

    @Volatile private var thread: Thread? = null
    /** Providers actually replaced for this drive: GPS always, network when the platform allows. */
    @Volatile private var active: List<String> = emptyList()
    @Volatile private var status = "idle"

    val running: Boolean get() = thread?.isAlive == true

    fun status(): String = status

    fun routesDir(context: Context): File =
        File(context.getExternalFilesDir(null), "routes").apply { mkdirs() }

    /** Starts the drive. Returns a one-line result for the adb log. */
    @Synchronized
    fun start(context: Context, routeName: String, speedKmh: Double, holdS: Int): String {
        if (running) return "mock-start: already running ($status)"
        require(speedKmh in 5.0..130.0) { "speedKmh must be 5..130" }
        require(holdS in 0..600) { "holdS must be 0..600" }
        val file = File(routesDir(context), "$routeName.json")
        if (!file.exists()) return "mock-start: no route file ${file.name} in ${routesDir(context)}"
        val points = parse(file.readText())
        if (points.size < 2) return "mock-start: route needs at least 2 points"

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            addProvider(lm, LocationManager.GPS_PROVIDER)
        } catch (e: SecurityException) {
            return "mock-start: not the mock-location app (run: appops set dev.googlemaphud.probe android:mock_location allow)"
        }
        // HarmonyOS 4.2 sometimes refuses to replace the network provider (IllegalStateException
        // from the location service, seen while com.huawei.lbs held a network request). GPS is what
        // Maps navigates by, so retry a few times and otherwise drive with GPS only.
        var networkError: String? = null
        for (attempt in 1..3) {
            networkError = runCatching { addProvider(lm, LocationManager.NETWORK_PROVIDER) }
                .exceptionOrNull()?.toString()
            if (networkError == null) break
            runCatching { lm.removeTestProvider(LocationManager.NETWORK_PROVIDER) }
            Thread.sleep(500)
        }
        active = if (networkError == null) PROVIDERS else listOf(LocationManager.GPS_PROVIDER)

        val lengthM = (1 until points.size).sumOf { dist(points[it - 1], points[it]) }
        log("start", JSONObject().put("route", routeName).put("points", points.size)
            .put("lengthM", lengthM.toInt()).put("speedKmh", speedKmh).put("holdS", holdS)
            .put("providers", active.joinToString(",")).put("networkError", networkError ?: ""))

        val t = Thread({ drive(lm, points, speedKmh / 3.6, holdS, lengthM) }, "mock-route")
        thread = t
        t.start()
        return "mock-start: ${points.size} points, ${lengthM.toInt()} m at ${speedKmh.toInt()} km/h, holding ${holdS}s at the start; providers ${active.joinToString(",")}" +
            (networkError?.let { " (network refused: $it)" } ?: "")
    }

    @Synchronized
    fun stop(context: Context): String {
        val t = thread ?: return "mock-stop: not running"
        t.interrupt()
        t.join(3000)
        thread = null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        PROVIDERS.forEach { runCatching { lm.removeTestProvider(it) } }
        log("stop", JSONObject().put("status", status))
        status = "idle"
        return "mock-stop: stopped"
    }

    private fun drive(lm: LocationManager, pts: List<DoubleArray>, speedMs: Double, holdS: Int, lengthM: Double) {
        try {
            val holdUntil = SystemClock.elapsedRealtime() + holdS * 1000L
            while (SystemClock.elapsedRealtime() < holdUntil) {
                status = "holding at start"
                push(lm, pts[0], bearing(pts[0], pts[1]), 0.0)
                Thread.sleep(1000)
            }
            log("drive", JSONObject().put("lengthM", lengthM.toInt()))
            var seg = 0
            var along = 0.0 // metres along the current segment
            var done = 0.0
            var speed = speedMs
            while (seg < pts.size - 1) {
                val a = pts[seg]; val b = pts[seg + 1]
                if (!a[2].isNaN()) speed = a[2] / 3.6
                val segLen = dist(a, b)
                if (along >= segLen) {
                    along -= segLen; done += segLen; seg++
                    log("turn-point", JSONObject().put("reached", seg).put("of", pts.size - 1).put("doneM", done.toInt()))
                    continue
                }
                val f = if (segLen == 0.0) 1.0 else along / segLen
                val p = doubleArrayOf(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f)
                status = "driving: segment ${seg + 1} of ${pts.size - 1}, ${(done + along).toInt()} of ${lengthM.toInt()} m"
                push(lm, p, bearing(a, b), speed)
                Thread.sleep(1000)
                along += speed
            }
            log("arrived", JSONObject().put("doneM", lengthM.toInt()))
            while (true) {
                status = "arrived; holding at the last point"
                push(lm, pts.last(), bearing(pts[pts.size - 2], pts.last()), 0.0)
                Thread.sleep(1000)
            }
        } catch (_: InterruptedException) {
            // stopped
        } catch (e: Exception) {
            status = "error: $e"
            log("error", JSONObject().put("error", e.toString()))
        }
    }

    private fun push(lm: LocationManager, p: DoubleArray, bearingDeg: Double, speedMs: Double) {
        for (provider in active) {
            val loc = Location(provider).apply {
                latitude = p[0]; longitude = p[1]
                altitude = 50.0
                accuracy = if (provider == LocationManager.GPS_PROVIDER) 4f else 20f
                bearing = bearingDeg.toFloat()
                speed = speedMs.toFloat()
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                bearingAccuracyDegrees = 5f
                speedAccuracyMetersPerSecond = 0.5f
                verticalAccuracyMeters = 5f
            }
            lm.setTestProviderLocation(provider, loc)
        }
    }

    @Suppress("DEPRECATION")
    private fun addProvider(lm: LocationManager, provider: String) {
        runCatching { lm.removeTestProvider(provider) }
        val gps = provider == LocationManager.GPS_PROVIDER
        lm.addTestProvider(
            provider, !gps, gps, false, false, true, true, true,
            Criteria.POWER_LOW, if (gps) Criteria.ACCURACY_FINE else Criteria.ACCURACY_COARSE,
        )
        lm.setTestProviderEnabled(provider, true)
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

    private fun log(event: String, fields: JSONObject) = JsonlLog.write("mock", fields.put("event", event))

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
