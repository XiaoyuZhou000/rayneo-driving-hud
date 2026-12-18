package dev.googlemaphud.companion

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.view.View
import android.widget.Button
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.AdapterView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import dev.googlemaphud.companion.core.DistanceUnit
import dev.googlemaphud.companion.core.SpeedUnit
import dev.googlemaphud.companion.settings.Settings

/**
 * Setup and control screen (tasks T029, T033, T044, T051):
 * permissions, HarmonyOS background settings, session start/end, unit, test mode and its
 * conditions, start at boot, and session summaries. Built in code to keep the project small.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var settings: Settings
    private lateinit var status: TextView
    private lateinit var permissions: TextView
    private lateinit var startEnd: Button
    private lateinit var summaries: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        HudService.appInFront = true
        if (hasFineLocation()) HudService.ensureRunning(this)
        handler.post(refresher)
    }

    override fun onPause() {
        HudService.appInFront = false
        handler.removeCallbacks(refresher)
        super.onPause()
    }

    // ---- UI ----

    private fun buildUi(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        fun header(text: String) = col.addView(TextView(this).apply {
            this.text = text
            setTypeface(typeface, Typeface.BOLD)
            textSize = 16f
            setPadding(0, dp(18), 0, dp(6))
        })
        fun button(text: String, onClick: () -> Unit) = Button(this).apply {
            this.text = text
            setOnClickListener { onClick() }
        }.also { col.addView(it) }
        /** One row per HUD item: its label and two unit choices; `onChange(true)` means the second. */
        fun unitChoice(label: String, first: String, second: String, secondChecked: Boolean, onChange: (Boolean) -> Unit) {
            col.addView(TextView(this).apply { text = label; setPadding(0, dp(6), 0, 0) })
            val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
            val a = RadioButton(this).apply { text = first; id = View.generateViewId() }
            val b = RadioButton(this).apply { text = second; id = View.generateViewId() }
            group.addView(a); group.addView(b)
            group.check(if (secondChecked) b.id else a.id)
            group.setOnCheckedChangeListener { _, checked -> onChange(checked == b.id) }
            col.addView(group)
        }

        status = TextView(this).apply { textSize = 18f }
        col.addView(status)

        header("Speed")
        startEnd = button("Speed on") {
            HudService.send(this, if (HudStatus.sessionId == null) HudService.ACTION_START_SESSION else HudService.ACTION_END_SESSION)
        }
        col.addView(TextView(this).apply {
            text = "Opening the HUD turns speed on by itself, and closing it returns to Standby after 2 minutes. " +
                "Use this switch only to force speed on without the HUD, or off while the HUD is open."
        })

        header("Units")
        col.addView(TextView(this).apply { text = "Each item on the HUD has its own unit. Time follows the phone's 12/24-hour setting." })
        unitChoice("Speed", "mph", "km/h", settings.unit == SpeedUnit.KMH) { second ->
            val u = if (second) SpeedUnit.KMH else SpeedUnit.MPH
            settings.unit = u
            if (HudStatus.serviceRunning) HudService.send(this, HudService.ACTION_SET_UNIT, u)
        }
        unitChoice("Distance to next turn", "ft / mi", "m / km", settings.nextUnit == DistanceUnit.METRIC) { second ->
            settings.nextUnit = if (second) DistanceUnit.METRIC else DistanceUnit.IMPERIAL
            if (HudStatus.serviceRunning) HudService.send(this, HudService.ACTION_UNITS_CHANGED)
        }
        unitChoice("Distance left", "mi", "km", settings.leftUnit == DistanceUnit.METRIC) { second ->
            settings.leftUnit = if (second) DistanceUnit.METRIC else DistanceUnit.IMPERIAL
            if (HudStatus.serviceRunning) HudService.send(this, HudService.ACTION_UNITS_CHANGED)
        }

        header("Permissions and background")
        permissions = TextView(this)
        col.addView(permissions)
        button("Allow location") { requestFineLocation() }
        button("Allow location all the time") { requestBackgroundLocation() }
        if (Build.VERSION.SDK_INT >= 33) button("Allow notifications") { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF) }
        col.addView(TextView(this).apply {
            text = "On HarmonyOS, open the launch settings and allow this app to: auto-launch, " +
                "be launched by other apps, and run in the background. Otherwise the system may stop " +
                "the speedometer while the phone is locked."
        })
        button("Open HarmonyOS launch settings") { openLaunchSettings() }
        button("Allow notification access (navigation guide)") {
            startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        button("Open battery optimisation settings") { startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        col.addView(switch("Start waiting for the HUD after reboot", settings.startAtBoot) { settings.startAtBoot = it })

        header("Test mode")
        col.addView(switch("Test mode (detailed log for validation runs)", settings.testMode) { settings.testMode = it })
        col.addView(TextView(this).apply { text = "Applies from the next session. Travel mode for the log:" })
        col.addView(Spinner(this).apply {
            val modes = TRAVEL_MODES
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, modes)
            setSelection(modes.indexOf(settings.travelMode).coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { settings.travelMode = modes[pos] }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })
        col.addView(switch("A separate person is driving", settings.separateDriver) { settings.separateDriver = it })

        header("Recent sessions")
        summaries = TextView(this).apply { typeface = Typeface.MONOSPACE; textSize = 12f }
        col.addView(summaries)
        button("Clear session history") { SessionHistory.clear(this); refresh() }

        return ScrollView(this).apply { addView(col) }
    }

    private fun switch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = SwitchCompat(this).apply {
        text = label
        isChecked = checked
        setOnCheckedChangeListener { _: CompoundButton, on: Boolean -> onChange(on) }
    }

    private fun refresh() {
        val s = HudStatus
        status.text = buildString {
            when {
                !s.serviceRunning -> append("Not running. Allow location to start.")
                s.sessionId == null -> append("Standby")
                else -> append("Session ${s.sessionId}\nSpeed ${s.speedText} ${if (s.unit == SpeedUnit.KMH) "km/h" else "mph"}")
            }
            append("\nHUD ${if (s.hudConnected) "connected" else "not connected"}")
            if (s.testMode) append("\nTEST MODE ON")
            if (s.locationNote.isNotEmpty()) append("\nSpeed unavailable: ${s.locationNote}")
            s.serverError?.let { append("\nLink error: $it") }
        }
        startEnd.text = if (s.sessionId == null) "Speed on" else "Speed off"
        permissions.text = buildString {
            append("Location: ${if (hasFineLocation()) "allowed" else "MISSING"}\n")
            append("Location all the time: ${if (hasBackgroundLocation()) "allowed" else "missing (needed to start from the HUD in the background)"}\n")
            if (Build.VERSION.SDK_INT >= 33) append("Notifications: ${if (granted(Manifest.permission.POST_NOTIFICATIONS)) "allowed" else "MISSING"}\n")
            append("Notification access: ${if (notificationAccess()) "allowed" else "MISSING (no navigation guide; the HUD stays on basic stats)"}\n")
        }
        summaries.text = SessionHistory.describe(this)
    }

    // ---- permissions and settings ----

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun hasFineLocation() = granted(Manifest.permission.ACCESS_FINE_LOCATION)
    private fun hasBackgroundLocation() = granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    /** Whether this app's notification listener is enabled (spec FR-014). */
    private fun notificationAccess(): Boolean {
        val flat = AndroidSettings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(this, dev.googlemaphud.companion.notify.MapsNotificationListener::class.java).flattenToString()
        return flat.split(':').any { it == me }
    }

    private fun requestFineLocation() {
        requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQ_FINE)
    }

    private fun requestBackgroundLocation() {
        if (!hasFineLocation()) { requestFineLocation(); return }
        // Android 11+ grants "all the time" only from the system settings page.
        requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), REQ_BG)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (hasFineLocation()) HudService.ensureRunning(this)
        refresh()
    }

    private fun openLaunchSettings() {
        val huawei = Intent().setComponent(
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        )
        try {
            startActivity(huawei)
        } catch (e: Exception) {
            startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val REQ_FINE = 1
        const val REQ_BG = 2
        const val REQ_NOTIF = 3
        val TRAVEL_MODES = listOf("stationary", "on foot", "bicycle", "passenger")
    }
}
