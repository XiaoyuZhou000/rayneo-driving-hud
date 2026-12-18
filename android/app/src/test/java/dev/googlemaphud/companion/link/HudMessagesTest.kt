package dev.googlemaphud.companion.link

import dev.googlemaphud.companion.core.SpeedUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** contracts/hud-link.md → Messages. */
class HudMessagesTest {

    @Test fun parsesHello() {
        val m = HudMessages.parse("""{"t":"hello","proto":1,"build":"p1-hud-0.1.0","leaderType":"phone","reason":"reconnect"}""")
        assertTrue(m is Incoming.Hello)
        m as Incoming.Hello
        assertEquals("p1-hud-0.1.0", m.build)
        assertEquals("phone", m.leaderType)
        assertTrue(m.reconnect)
    }

    @Test fun helloDefaultsToOpen() {
        val m = HudMessages.parse("""{"t":"hello","proto":1}""") as Incoming.Hello
        assertFalse(m.reconnect)
    }

    @Test fun helloWithUnknownMajorProtocolIsRejected() {
        val m = HudMessages.parse("""{"t":"hello","proto":2}""")
        assertTrue(m is Incoming.Invalid)
    }

    @Test fun helloWithoutProtoIsRejected() {
        assertTrue(HudMessages.parse("""{"t":"hello"}""") is Incoming.Invalid)
    }

    @Test fun parsesAck() {
        val m = HudMessages.parse("""{"t":"ack","seq":118,"recvMonoMs":88812.1,"visible":true}""") as Incoming.Ack
        assertEquals(118L, m.seq)
        assertTrue(m.visible)
    }

    @Test fun ackMissingRequiredFieldIsRejected() {
        assertTrue(HudMessages.parse("""{"t":"ack","seq":5}""") is Incoming.Invalid)
        assertTrue(HudMessages.parse("""{"t":"ack","visible":true}""") is Incoming.Invalid)
    }

    @Test fun parsesCommands() {
        val unit = HudMessages.parse("""{"t":"cmd","action":"setUnit","unit":"kmh"}""") as Incoming.Cmd
        assertEquals(Command.SetUnit(SpeedUnit.KMH), unit.command)
        val end = HudMessages.parse("""{"t":"cmd","action":"end","reason":"menu"}""") as Incoming.Cmd
        assertEquals(Command.End(EndReason.MENU), end.command)
        val dispose = HudMessages.parse("""{"t":"cmd","action":"end","reason":"dispose"}""") as Incoming.Cmd
        assertEquals(Command.End(EndReason.DISPOSE), dispose.command)
        val start = HudMessages.parse("""{"t":"cmd","action":"start"}""") as Incoming.Cmd
        assertEquals(Command.Start, start.command)
    }

    @Test fun badCommandsAreRejected() {
        assertTrue(HudMessages.parse("""{"t":"cmd","action":"setUnit"}""") is Incoming.Invalid)
        assertTrue(HudMessages.parse("""{"t":"cmd","action":"setUnit","unit":"knots"}""") is Incoming.Invalid)
        assertTrue(HudMessages.parse("""{"t":"cmd","action":"fly"}""") is Incoming.Invalid)
        assertTrue(HudMessages.parse("""{"t":"cmd"}""") is Incoming.Invalid)
    }

    @Test fun unknownFieldsAreIgnored() {
        val m = HudMessages.parse("""{"t":"ack","seq":1,"visible":false,"extra":{"a":1}}""")
        assertTrue(m is Incoming.Ack)
    }

    @Test fun garbageIsRejected() {
        assertTrue(HudMessages.parse("not json") is Incoming.Invalid)
        assertTrue(HudMessages.parse("""{"seq":1}""") is Incoming.Invalid)
        assertTrue(HudMessages.parse("""{"t":"nope"}""") is Incoming.Invalid)
    }

    @Test fun encodesStateWithNullSpeedAsJsonNull() {
        val text = HudMessages.encode(
            StateMessage(
                seq = 7, sessionId = "20261220-101500", value = null, unit = SpeedUnit.MPH,
                simulated = false, testMode = true, phonePct = null, glassesPct = null,
                sentMonoMs = 5123.5, fixAgeMs = null,
            ),
        )
        val o = JSONObject(text)
        assertEquals("state", o.getString("t"))
        assertEquals(7L, o.getLong("seq"))
        val speed = o.getJSONObject("speed")
        assertTrue("value must be present and JSON null", speed.has("value") && speed.isNull("value"))
        assertEquals("mph", speed.getString("unit"))
        assertTrue(o.getBoolean("testMode"))
        val battery = o.getJSONObject("battery")
        assertTrue(battery.isNull("phonePct"))
        assertTrue(battery.isNull("glassesPct"))
        assertTrue(o.isNull("fixAgeMs"))
    }

    @Test fun encodesStateWithZeroSpeed() {
        val o = JSONObject(
            HudMessages.encode(
                StateMessage(1, "s", 0, SpeedUnit.KMH, true, false, 82, null, 1.0, 240),
            ),
        )
        assertEquals(0, o.getJSONObject("speed").getInt("value"))
        assertEquals("kmh", o.getJSONObject("speed").getString("unit"))
        assertTrue(o.getBoolean("simulated"))
        assertEquals(82, o.getJSONObject("battery").getInt("phonePct"))
        assertEquals(240L, o.getLong("fixAgeMs"))
    }

    @Test fun encodesPhase2FieldsWhenSet() {
        val o = JSONObject(
            HudMessages.encode(
                StateMessage(
                    seq = 9, sessionId = "s", value = 37, unit = SpeedUnit.MPH, simulated = false,
                    testMode = false, phonePct = 81, glassesPct = null, sentMonoMs = 1.0, fixAgeMs = 200,
                    view = "navigation", time = "2:05 PM", heading = "NE",
                    nav = FormattedNav(next = "0.3 mi", action = "turn-right", exit = null, left = "6.3 mi", eta = "2:31 PM"),
                ),
            ),
        )
        assertEquals("navigation", o.getString("view"))
        assertEquals("2:05 PM", o.getString("time"))
        assertEquals("NE", o.getString("heading"))
        val nav = o.getJSONObject("nav")
        assertEquals("0.3 mi", nav.getString("next"))
        assertEquals("turn-right", nav.getString("action"))
        assertTrue(nav.has("exit") && nav.isNull("exit"))
        assertEquals("6.3 mi", nav.getString("left"))
        assertEquals("2:31 PM", nav.getString("eta"))
    }

    @Test fun phase2DefaultsAreBasicWithNullHeadingAndNav() {
        val o = JSONObject(HudMessages.encode(StateMessage(1, "s", null, SpeedUnit.KMH, false, false, null, null, 1.0, null)))
        assertEquals("basic", o.getString("view"))
        assertTrue(o.isNull("heading"))
        assertTrue(o.isNull("nav"))
        assertTrue(o.isNull("time"))
    }

    @Test fun encodesSessionEnded() {
        val o = JSONObject(HudMessages.encodeSessionEnded("hud-menu"))
        assertEquals("session", o.getString("t"))
        assertEquals("ended", o.getString("state"))
        assertEquals("hud-menu", o.getString("endedBy"))
        assertNull(o.optString("missing", null))
    }
}
