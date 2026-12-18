package dev.googlemaphud.companion.core

/**
 * Unit system for a distance on the HUD (data-model.md Settings.nextUnit, Settings.leftUnit; spec
 * FR-010b). Each distance has its own setting, independent of the speed unit (owner decision
 * 2026-12-18: e.g. speed in mph with distances in metres). Default imperial, matching the mph default.
 */
enum class DistanceUnit(val wire: String) {
    IMPERIAL("imperial"),
    METRIC("metric");

    companion object {
        val DEFAULT = IMPERIAL
        fun fromWire(value: String?): DistanceUnit? = entries.firstOrNull { it.wire == value }
    }
}
