package com.rossgoodwin.glass.core.fares

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The pass's clock in the middle of the sphere (PassLine): where it stands against the rune and the clock, and the tap
 * that shows a pass's end. Ported from Glass for iOS (PassLineTests.swift), as far as the arithmetic goes; the drawing
 * is the app's (PassClockDrawerTest).
 */
class PassLineTest {
    private val t0 = 1_800_000_000_000L
    private val day = 86_400_000L

    /** The glass's clock on a phone held upright, as the app's sky/Clock.kt lays it: a sign's glyph 20, a body's 30. */
    private fun places(flight: Boolean = false): PassLine.Places {
        val f = 20.0; val fg = 30.0; val cf = 36.0; val lf = 21.0
        val y = 500 + fg * 0.5 + f * 0.5 + cf * 0.74; val ey = y + cf * 0.3 + lf * 1.05
        return PassLine.Places(flight, y, ey, cf, lf, 500 - cf * 0.95, 500 + cf * 0.95)
    }
    private fun line(c: PassClock, flight: Boolean = false) = PassLine().also { it.clock = c; it.today = { t0 }; it.lay(places(flight), 30.0) }

    @Test fun eachPassShowsItsOwnClock() {
        assertEquals("P-05:42", line(PassClock.Down(5 * 3600.0 + 42 * 60)).figures)
        assertEquals("P+3d 01:00", line(PassClock.Up(t0 - 3 * day - 3_600_000, t0 + day)).figures)
        assertNull(line(PassClock.Supporter).figures, "forever counts nothing")
        assertNull(line(PassClock.None).figures)
        assertNull(line(PassClock.None).mark(1.0)); assertNull(line(PassClock.Down(9.0)).mark(1.0))
    }

    @Test fun theLineStandsInTheClocksOwnPlace() {
        // no flight up (the app as it runs): the clock's place is empty and the line takes its first row, inside the
        // box everything already keeps clear of
        val c = places(); val p = line(PassClock.Down(3600.0)); val box = p.box()!!
        val reserve = doubleArrayOf(c.x0, c.y - c.cf * 0.8, c.x1, c.ey + 4)
        assertEquals(0.0, p.under)
        assertTrue(box[1] >= reserve[1] - 0.01); assertTrue(box[3] <= reserve[3])
        assertTrue(box[1] > 500 + 30.0 / 2 - 0.01, "under the rune at its largest, never on it")
        assertEquals(c.x0, box[0]); assertEquals(c.x1, box[2])
        // a flight up: a third row under the time aloft, and the row the clock's box would grow by
        val fl = line(PassClock.Down(3600.0), flight = true)
        assertTrue(fl.y > places(true).ey + fl.size * 0.9, "clear of the time aloft")
        assertTrue(fl.under > 0)
        // with nothing to count nothing grows, flight or no flight
        assertEquals(0.0, line(PassClock.Supporter, flight = true).under)
        assertEquals(0.0, line(PassClock.None, flight = true).under)
        assertNull(line(PassClock.Supporter).box())
    }

    @Test fun itShowsFaintAndComesUpWithTheNames() {
        val p = line(PassClock.Down(3600.0))
        assertEquals(PassLine.layout.rest, p.alpha(0.0) / p.alpha(1.0), 1e-9)
        assertTrue(p.alpha(0.0) > 0.2, "always there to be read")
        assertEquals(1.0, p.alpha(7.0)); assertEquals(PassLine.layout.rest, p.alpha(-1.0))
        assertEquals(21.0, p.size, "the time aloft's size")
    }

    @Test fun aTapShowsTheEndThenTheCountAgain() {
        val p = line(PassClock.Up(t0 - day, t0 + 6 * day))
        p.endText = "UNTIL DEC 18, 2027"
        assertEquals(0.0, p.endMix(5000))
        assertTrue(p.flip(5000))
        assertEquals(0.0, p.endMix(5000), "nothing jumps: it crosses over")
        val mid = p.endMix(5000 + PassLine.FADE_MS / 2)
        assertTrue(mid > 0 && mid < 1); assertTrue(p.moving(5000 + PassLine.FADE_MS / 2))
        assertEquals(1.0, p.endMix(5000 + PassLine.FADE_MS))
        assertEquals(1.0, p.endMix(5000 + PassLine.SHOW_MS / 2)); assertFalse(p.moving(5000 + PassLine.SHOW_MS / 2))
        p.flip(5000 + 1000)   // a second tap while it shows changes nothing
        assertEquals(0.0, p.endMix(5000 + PassLine.SHOW_MS), "and back by itself")
        assertFalse(p.moving(5000 + PassLine.SHOW_MS + 1))
        assertTrue(p.flip(5000 + PassLine.SHOW_MS + 1), "one tap away again")
        assertEquals("P+1d 00:00", p.figures)
    }

    @Test fun onlyAPassOnTheCalendarHasAnEndToShow() {
        val down = line(PassClock.Down(3600.0)); down.endText = "UNTIL NEVER"
        assertFalse(down.flip(1000)); assertEquals(0.0, down.endMix(1500))
        val up = line(PassClock.Up(t0, t0 + day))
        assertFalse(up.flip(1000), "no words for the end yet: nothing shows")
        assertFalse(line(PassClock.Supporter).flip(1000))
    }

    @Test fun foreverUnderlinesTheRune() {
        val p = line(PassClock.Supporter); val m = assertNotNull(p.mark(1.5))
        assertEquals(500.0, (m.x0 + m.x1) / 2, "level, under the middle")
        assertTrue(m.y > 500 + 30.0 / 2, "under the rune at its largest, so it never moves as the rune grows")
        val c = places()
        assertTrue(m.y + m.weight / 2 < c.y - c.cf * 0.8, "and over the clock's place, never in it")
        assertEquals(1.5, m.weight, "in the rune's own stroke")
        assertTrue(abs((m.x1 - m.x0) - 30.0 * PassLine.layout.markLength) < 1e-9)
    }
}
