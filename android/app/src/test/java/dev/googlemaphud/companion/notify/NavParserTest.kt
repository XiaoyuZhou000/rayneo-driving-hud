package dev.googlemaphud.companion.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * contracts/nav-parsing.md → Fields; data-model.md NavItems.nextMetres, NavItems.exit,
 * NavItems.leftMetres, NavItems.eta, NavItems.remainingMinutes.
 * Fixtures follow the Phase 0 formats with PLACE standing in for real road names.
 */
class NavParserTest {
    private fun p(title: String?, text: String?, sub: String?) = NavParser.parse(title, text, sub)

    @Test fun chineseDrivingNotification() {
        val r = p("280 米", "驶向PLACE", "5 分钟 · 6.3 公里 · 预计00:11到达")
        assertEquals(280.0, r.nextMetres!!, 0.01)
        assertEquals(6300.0, r.leftMetres!!, 0.01)
        assertEquals(Eta(0, 11), r.eta)
        assertEquals(5, r.remainingMinutes)
        assertNull(r.exit)
        assertTrue(r.parseFailed.isEmpty())
        assertTrue(!r.now)
    }

    @Test fun englishDrivingNotification() {
        val r = p("0.3 mi", "Turn right onto PLACE", "12 min · 4.1 mi · 2:31 PM ETA")
        assertEquals(482.8, r.nextMetres!!, 0.1)
        assertEquals(6598.3, r.leftMetres!!, 0.1)
        assertEquals(Eta(14, 31), r.eta)
        assertEquals(12, r.remainingMinutes)
    }

    @Test fun allDistanceUnits() {
        assertEquals(1200.0, p("1.2 公里", null, null).nextMetres!!, 0.01)
        assertEquals(200.0, p("200 m", null, null).nextMetres!!, 0.01)
        assertEquals(1500.0, p("1.5 km", null, null).nextMetres!!, 0.01)
        assertEquals(152.4, p("500 ft", null, null).nextMetres!!, 0.01)
        assertEquals(152.4, p("500 英尺", null, null).nextMetres!!, 0.01)
        assertEquals(482.8, p("0.3 英里", null, null).nextMetres!!, 0.1)
        assertEquals(1200.0, p("1,2 km", null, null).nextMetres!!, 0.01) // comma decimal
    }

    @Test fun emptyTitleAtAManeuverPointIsNow() {
        val r = p("", "PLACE", "1 分钟 · 950 米 · 预计00:12到达")
        assertTrue(r.now)
        assertNull(r.nextMetres)
        assertEquals(950.0, r.leftMetres!!, 0.01)
    }

    @Test fun exitNumbersOnly() {
        assertEquals("17", p("1.2 公里", "17 号出口  / PLACE", null).exit)
        assertEquals("17A", p("0.5 mi", "Exit 17A toward PLACE", null).exit)
        assertEquals("5", p("0.5 mi", "exit 5", null).exit)
        assertNull(p("0.5 mi", "PLACE", null).exit)
    }

    @Test fun subTextPartsInAnyOrder() {
        val r = p("100 m", null, "ETA 12:11 PM • 3.2 km • 1 hr 25 min")
        assertEquals(Eta(12, 11), r.eta)
        assertEquals(3200.0, r.leftMetres!!, 0.01)
        assertEquals(85, r.remainingMinutes)
    }

    @Test fun etaForms() {
        assertEquals(Eta(0, 11), p(null, null, "预计00:11到达").eta)
        assertEquals(Eta(0, 11), p(null, null, "00:11 ETA").eta)
        assertEquals(Eta(0, 11), p(null, null, "12:11 AM ETA").eta)
        assertEquals(Eta(23, 5), p(null, null, "arrive at 23:05").eta)
        assertEquals(Eta(13, 0), p(null, null, "1 小时 25 分钟 · 预计13:00到达").eta)
        assertEquals(85, p(null, null, "1 小时 25 分钟 · 预计13:00到达").remainingMinutes)
    }

    @Test fun startingPlaceholderGivesNoItems() {
        val r = p("正在启动导航…", null, null)
        assertTrue(r.starting)
        assertNull(r.nextMetres)
        assertTrue(!r.now)
        val e = p("Starting navigation…", null, null)
        assertTrue(e.starting)
    }

    @Test fun unparseablePartsAreNullAndNamed() {
        val r = p("about here", "PLACE", "something odd · 4 km")
        assertNull(r.nextMetres)
        assertTrue(!r.now)
        assertTrue("next" in r.parseFailed)
        assertEquals(4000.0, r.leftMetres!!, 0.01)
        assertTrue("subtext" in r.parseFailed)
    }

    @Test fun outputHoldsNoTextBesidesTheExit() {
        val r = p("280 米", "17 号出口  / PLACE", "5 分钟 · 6.3 公里 · 预计00:11到达")
        val dump = r.toString()
        assertTrue("no place text in the result", !dump.contains("PLACE"))
    }
}
