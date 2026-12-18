package dev.googlemaphud.companion.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** contracts/nav-parsing.md → Icon table; data-model.md NavItems.action, ManeuverId. */
class ManeuverTableTest {
    private val asset = File("src/main/assets/maneuver-icons.json").readText()

    @Test fun phase0IconsMapToTheirIds() {
        val t = ManeuverTable.parse(asset)
        assertEquals(10, t.size)
        val byPrefix = t.entries.mapKeys { it.key.take(12) }
        assertEquals("turn-right", byPrefix["ca320cb517ef"])
        assertEquals("turn-left", byPrefix["dd0f0d243f72"])
        assertEquals("roundabout-straight", byPrefix["a717ced8d0bf"])
        assertEquals("exit-right", byPrefix["e4352bcc6384"])
    }

    @Test fun unknownHashIsUnknown() {
        val t = ManeuverTable.parse(asset)
        assertEquals("unknown", t.lookup("0".repeat(64)))
        assertEquals("unknown", t.lookup(null))
    }

    @Test fun everyIdIsAKnownManeuver() {
        val t = ManeuverTable.parse(asset)
        assertTrue(t.entries.values.all { it in ManeuverTable.IDS })
    }

    @Test fun badJsonGivesAnEmptyTable() {
        assertEquals(0, ManeuverTable.parse("{not json").size)
    }
}
