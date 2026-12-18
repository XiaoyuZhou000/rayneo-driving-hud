package dev.googlemaphud.companion.notify

/** ETA as a 24-hour clock time (data-model.md NavItems.eta). */
data class Eta(val hour: Int, val minute: Int)

/**
 * Parsed guide items (data-model.md NavItems). Holds only numbers, an exit number and a maneuver id:
 * no road names, destinations or other text (spec FR-015).
 */
data class NavItems(
    /** data-model.md NavItems.nextMetres — null when missing or unparsed. */
    val nextMetres: Double?,
    /** Empty distance at a maneuver point means "now" (Phase 0 decision). */
    val now: Boolean,
    /** Maps' "starting navigation" placeholder: navigation is starting, no items yet. */
    val starting: Boolean,
    /** data-model.md NavItems.exit — digits plus an optional letter. */
    val exit: String?,
    /** data-model.md NavItems.leftMetres */
    val leftMetres: Double?,
    /** data-model.md NavItems.eta */
    val eta: Eta?,
    /** data-model.md NavItems.remainingMinutes — parsed, not shown in Phase 2. */
    val remainingMinutes: Int?,
    /** data-model.md NavItems.action — maneuver id from the icon table, set by the listener. */
    val action: String,
    /** Item names that could not be parsed (for the test log; never the text itself). */
    val parseFailed: List<String>,
)

/**
 * Reads Google Maps' route notification extras into [NavItems] (contracts/nav-parsing.md → Fields;
 * research R2). Pure. Chinese and English formats; anything else gives null items, never wrong ones.
 */
object NavParser {
    private val DIST = Regex("""([0-9]+(?:[.,][0-9]+)?)\s*(公里|英里|英尺|米|km|mi|ft|m)(?![A-Za-z])""", RegexOption.IGNORE_CASE)
    private val EXIT_ZH = Regex("""(\d+[A-Za-z]?)\s*号出口""")
    private val EXIT_EN = Regex("""\bexit\s+(\d+[A-Za-z]?)\b""", RegexOption.IGNORE_CASE)
    private val CLOCK = Regex("""(\d{1,2}):(\d{2})""")
    private val AMPM = Regex("""\b(AM|PM)\b|(上午|下午)""", RegexOption.IGNORE_CASE)
    private val HOURS = Regex("""(\d+)\s*(小时|hours?|hrs?|h)(?![A-Za-z])""", RegexOption.IGNORE_CASE)
    private val MINUTES = Regex("""(\d+)\s*(分钟|minutes?|mins?)(?![A-Za-z])""", RegexOption.IGNORE_CASE)
    private val STARTING = listOf("正在启动导航", "Starting navigation")

    fun parse(title: String?, text: String?, subText: String?): NavItems {
        val failed = mutableListOf<String>()
        val t = title?.trim().orEmpty()
        if (STARTING.any { t.contains(it, ignoreCase = true) || (text ?: "").contains(it, ignoreCase = true) }) {
            return NavItems(null, false, true, null, null, null, null, "unknown", emptyList())
        }
        var now = false
        val next = if (t.isEmpty()) { now = true; null } else metres(t).also { if (it == null) failed += "next" }

        val exit = text?.let { EXIT_ZH.find(it)?.groupValues?.get(1) ?: EXIT_EN.find(it)?.groupValues?.get(1) }

        var left: Double? = null
        var eta: Eta? = null
        var remaining: Int? = null
        var subFailed = false
        subText?.split('·', '•')?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { part ->
            val clock = CLOCK.find(part)
            when {
                clock != null -> eta = etaOf(clock, part)
                HOURS.containsMatchIn(part) || MINUTES.containsMatchIn(part) -> remaining = minutesOf(part)
                DIST.containsMatchIn(part) -> left = metres(part)
                else -> subFailed = true
            }
        }
        if (subFailed) failed += "subtext"
        return NavItems(next, now, false, exit, left, eta, remaining, "unknown", failed)
    }

    /** Metres from the first distance in [s], or null. */
    fun metres(s: String): Double? {
        val m = DIST.find(s) ?: return null
        val value = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val factor = when (m.groupValues[2].lowercase()) {
            "米", "m" -> 1.0
            "公里", "km" -> 1000.0
            "英尺", "ft" -> 0.3048
            "英里", "mi" -> 1609.344
            else -> return null
        }
        return value * factor
    }

    private fun etaOf(clock: MatchResult, part: String): Eta? {
        var h = clock.groupValues[1].toIntOrNull() ?: return null
        val min = clock.groupValues[2].toIntOrNull() ?: return null
        val marker = AMPM.find(part)?.value?.uppercase()
        if (marker == "PM" || marker == "下午") { if (h < 12) h += 12 }
        if (marker == "AM" || marker == "上午") { if (h == 12) h = 0 }
        if (h !in 0..23 || min !in 0..59) return null
        return Eta(h, min)
    }

    private fun minutesOf(part: String): Int? {
        val h = HOURS.find(part)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val m = MINUTES.find(part)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return if (HOURS.containsMatchIn(part) || MINUTES.containsMatchIn(part)) h * 60 + m else null
    }
}
