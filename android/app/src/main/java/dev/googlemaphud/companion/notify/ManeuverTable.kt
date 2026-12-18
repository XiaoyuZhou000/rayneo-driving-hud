package dev.googlemaphud.companion.notify

import org.json.JSONObject

/**
 * Maneuver icon hash → maneuver id (contracts/nav-parsing.md → Icon table; research R3).
 * Unknown hashes give `unknown`, which the HUD draws as a neutral marker, never a guessed arrow.
 */
class ManeuverTable private constructor(val entries: Map<String, String>) {
    val size: Int get() = entries.size

    fun lookup(sha256: String?): String = sha256?.let { entries[it] } ?: UNKNOWN

    companion object {
        const val UNKNOWN = "unknown"

        /** data-model.md ManeuverId */
        val IDS = setOf(
            "straight", "turn-left", "turn-right", "slight-left", "slight-right", "sharp-left", "sharp-right",
            "uturn-left", "uturn-right", "keep-left", "keep-right", "merge", "exit-left", "exit-right",
            "roundabout-left", "roundabout-straight", "roundabout-right", "roundabout-uturn",
            "destination-ahead", "arrive-left", "arrive-right", UNKNOWN,
        )

        fun parse(json: String): ManeuverTable = try {
            val icons = JSONObject(json).getJSONObject("icons")
            ManeuverTable(icons.keys().asSequence().associateWith { icons.getString(it) }.filterValues { it in IDS })
        } catch (e: Exception) {
            ManeuverTable(emptyMap())
        }
    }
}
