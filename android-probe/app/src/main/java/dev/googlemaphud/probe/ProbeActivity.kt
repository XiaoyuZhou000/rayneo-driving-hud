package dev.googlemaphud.probe

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import dev.googlemaphud.probe.link.LinkServer
import dev.googlemaphud.probe.notify.NavCaptureService
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Start/stop runs and record test conditions (data-model.md TestConditions; quickstart.md).
 * The UI is built in code to keep the throwaway probe small (spec FR-015).
 */
class ProbeActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("probe", MODE_PRIVATE) }
    private lateinit var status: TextView

    private lateinit var procedure: Spinner
    private lateinit var transport: Spinner
    private lateinit var rate: Spinner
    // Travel mode has no "driver" option: tests are never run while driving (spec FR-016).
    private lateinit var travelMode: Spinner
    private lateinit var sessionMode: Spinner
    private lateinit var p2Condition: Spinner
    private lateinit var locationInterval: Spinner
    private val conditionFields = linkedMapOf<String, EditText>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        status = TextView(this)
        root.addView(status)

        procedure = spinner(root, "Procedure", Procedure.entries.map { it.id }, "procedure")
        transport = spinner(root, "Transport", listOf("ws", "sse", "poll", "wss"), "transport")
        rate = spinner(root, "Rate (Hz)", listOf("2", "1"), "rate")
        travelMode = spinner(root, "Travel mode", listOf("stationary", "walking", "passenger"), "travelMode")
        p2Condition = spinner(
            root, "P2 condition",
            listOf("P2a phone probe in front", "P2b Maps in front, no route", "P2c Maps navigating"), "p2",
        )
        sessionMode = spinner(root, "P4 session mode", listOf("driving", "walking"), "sessionMode")
        locationInterval = spinner(root, "Location interval (ms)", listOf("1000", "500"), "locInterval")

        for ((key, label) in CONDITION_LABELS) {
            root.addView(TextView(this).apply { text = label })
            val field = EditText(this).apply {
                setText(prefs.getString(key, ""))
                isSingleLine = true
            }
            conditionFields[key] = field
            root.addView(field)
        }

        root.addView(button("Start") { startRun() })
        root.addView(button("Stop") { stopRun() })
        root.addView(button("Add note") { addNote() })
        root.addView(button("Battery mark") { batteryMark() })
        root.addView(button("Notification access settings") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(button("Battery / app launch settings") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(android.net.Uri.parse("package:$packageName")))
        })

        setContentView(ScrollView(this).apply { addView(root) })
        requestPermissions()
    }

    override fun onResume() {
        super.onResume()
        RunState.activityInForeground = true
        refreshStatus()
    }

    override fun onPause() {
        RunState.activityInForeground = false
        saveChoices()
        super.onPause()
    }

    private fun startRun() {
        saveChoices()
        val proc = Procedure.entries[procedure.selectedItemPosition]
        if (proc == Procedure.P4 && !notificationAccessGranted()) {
            toastDialog("Grant notification access first (Notification access settings).")
            return
        }
        val config = RunConfig(
            procedure = proc,
            transport = transport.selectedItem as String,
            rateHz = (rate.selectedItem as String).toInt(),
            travelMode = travelMode.selectedItem as String,
            sessionMode = sessionMode.selectedItem as String,
            p2Condition = (p2Condition.selectedItem as String).substringBefore(' '),
            locationIntervalMs = (locationInterval.selectedItem as String).toLong(),
            conditions = conditionFields.mapValues { it.value.text.toString().trim() },
        )
        ProbeService.start(this, config)
        status.postDelayed({ refreshStatus() }, 500)
    }

    private fun stopRun() {
        val notes = EditText(this)
        AlertDialog.Builder(this)
            .setTitle("Stop run")
            .setMessage("Notes for this run (optional)")
            .setView(notes)
            .setPositiveButton("Completed") { _, _ -> ProbeService.stop(this, "completed", notes.text.toString()); refreshLater() }
            .setNeutralButton("Blocked") { _, _ -> ProbeService.stop(this, "blocked", notes.text.toString()); refreshLater() }
            .setNegativeButton("Aborted") { _, _ -> ProbeService.stop(this, "aborted", notes.text.toString()); refreshLater() }
            .show()
    }

    private fun addNote() {
        if (!RunState.active) { toastDialog("No run is active."); return }
        val input = EditText(this)
        AlertDialog.Builder(this)
            .setTitle("Add note")
            .setView(input)
            .setPositiveButton("Save") { _, _ -> ProbeService.note(input.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun batteryMark() {
        if (!RunState.active) { toastDialog("No run is active."); return }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Glasses battery % from the RayNeo AI app"
        }
        AlertDialog.Builder(this)
            .setTitle("Battery mark")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                BatteryRecorder(this).recordPhone()
                input.text.toString().toIntOrNull()?.let { BatteryRecorder.recordGlasses(it) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun refreshLater() = status.postDelayed({ refreshStatus() }, 500)

    private fun refreshStatus() {
        val ips = ipv4Addresses().ifEmpty { listOf("none") }.joinToString(", ")
        val fingerprint = LinkServer.certificateSha256() ?: "unavailable"
        status.text = buildString {
            appendLine("Run: ${RunState.runId ?: "none"}")
            appendLine("Phone IPv4: $ips")
            appendLine("  (add the LAN address to manifest.json networkHosts for LAN tests)")
            appendLine("Ports: ws 8765, wss 8766, http/sse 8780")
            appendLine("wss SHA-256: $fingerprint")
            appendLine("Notification access: ${if (notificationAccessGranted()) "granted" else "NOT granted"}")
            appendLine("Never run tests while driving.")
        }
    }

    private fun notificationAccessGranted(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(this, NavCaptureService::class.java).flattenToString()
        return flat.split(':').any { it == me }
    }

    private fun ipv4Addresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().map { "${it.hostAddress} (${nif.name})" } }
    } catch (e: Exception) { emptyList() }

    private fun requestPermissions() {
        val wanted = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1)
        } else if (Build.VERSION.SDK_INT >= 29 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            // Must be requested separately after foreground location ("Allow all the time").
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 2)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1) requestPermissions()
    }

    private fun spinner(root: LinearLayout, label: String, items: List<String>, prefKey: String): Spinner {
        root.addView(TextView(this).apply { text = label })
        val s = Spinner(this)
        s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        s.setSelection(prefs.getInt(prefKey, 0).coerceIn(0, items.size - 1))
        s.tag = prefKey
        root.addView(s)
        return s
    }

    private fun saveChoices() {
        val e = prefs.edit()
        listOf(procedure, transport, rate, travelMode, p2Condition, sessionMode, locationInterval)
            .forEach { e.putInt(it.tag as String, it.selectedItemPosition) }
        conditionFields.forEach { (k, f) -> e.putString(k, f.text.toString()) }
        e.apply()
    }

    private fun button(label: String, onClick: (View) -> Unit) = Button(this).apply {
        text = label
        setOnClickListener(onClick)
    }

    private fun toastDialog(message: String) {
        AlertDialog.Builder(this).setMessage(message).setPositiveButton("OK", null).show()
    }

    companion object {
        /** data-model.md TestConditions fields typed in by the tester. */
        private val CONDITION_LABELS = linkedMapOf(
            "phoneModel" to "Phone model",
            "phoneOs" to "Phone OS (e.g. HarmonyOS 4.2 + microG x.y)",
            "glassesModel" to "Glasses model",
            "glassesFirmware" to "Glasses firmware",
            "hostAppVersion" to "RayNeo AI app version",
            "sdkVersion" to "rapp SDK version (@rayneo/rapp-pack 1.0.0)",
            "mapsVersion" to "Google Maps version",
            "phoneSettings" to "Phone settings changed for this run (battery, launch)",
        )

        /** Condition keys AdbControlActivity accepts as string extras. */
        val CONDITION_KEYS: List<String> get() = CONDITION_LABELS.keys.toList()
    }
}
