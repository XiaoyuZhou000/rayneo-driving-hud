package dev.googlemaphud.companion.settings

import android.content.Context
import dev.googlemaphud.companion.core.DistanceUnit
import dev.googlemaphud.companion.core.SpeedUnit

/** Driver settings (data-model.md Settings). An interface so the session logic can be tested. */
interface SettingsStore {
    /** data-model.md Settings.unit — default mph (spec FR-009). */
    var unit: SpeedUnit
    /** data-model.md Settings.nextUnit — distance to the next maneuver; default imperial (spec FR-010b). */
    var nextUnit: DistanceUnit
    /** data-model.md Settings.leftUnit — distance left on the route; default imperial (spec FR-010b). */
    var leftUnit: DistanceUnit
    /** data-model.md Settings.testMode — default off (spec FR-024b). */
    var testMode: Boolean
    /** data-model.md Settings.startAtBoot — default on (research R4). */
    var startAtBoot: Boolean
    /** Test-mode panel entries written into run-start conditions (tasks T044). */
    var travelMode: String
    var separateDriver: Boolean
}

class Settings(context: Context) : SettingsStore {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    override var unit: SpeedUnit
        get() = SpeedUnit.fromWire(prefs.getString(KEY_UNIT, null)) ?: SpeedUnit.DEFAULT
        set(v) = prefs.edit().putString(KEY_UNIT, v.wire).apply()

    override var nextUnit: DistanceUnit
        get() = DistanceUnit.fromWire(prefs.getString(KEY_NEXT_UNIT, null)) ?: DistanceUnit.DEFAULT
        set(v) = prefs.edit().putString(KEY_NEXT_UNIT, v.wire).apply()

    override var leftUnit: DistanceUnit
        get() = DistanceUnit.fromWire(prefs.getString(KEY_LEFT_UNIT, null)) ?: DistanceUnit.DEFAULT
        set(v) = prefs.edit().putString(KEY_LEFT_UNIT, v.wire).apply()

    override var testMode: Boolean
        get() = prefs.getBoolean(KEY_TEST, false)
        set(v) = prefs.edit().putBoolean(KEY_TEST, v).apply()

    override var startAtBoot: Boolean
        get() = prefs.getBoolean(KEY_BOOT, true)
        set(v) = prefs.edit().putBoolean(KEY_BOOT, v).apply()

    override var travelMode: String
        get() = prefs.getString(KEY_TRAVEL, "stationary") ?: "stationary"
        set(v) = prefs.edit().putString(KEY_TRAVEL, v).apply()

    override var separateDriver: Boolean
        get() = prefs.getBoolean(KEY_DRIVER, false)
        set(v) = prefs.edit().putBoolean(KEY_DRIVER, v).apply()

    private companion object {
        const val KEY_UNIT = "unit"
        const val KEY_NEXT_UNIT = "nextUnit"
        const val KEY_LEFT_UNIT = "leftUnit"
        const val KEY_TEST = "testMode"
        const val KEY_BOOT = "startAtBoot"
        const val KEY_TRAVEL = "travelMode"
        const val KEY_DRIVER = "separateDriver"
    }
}
