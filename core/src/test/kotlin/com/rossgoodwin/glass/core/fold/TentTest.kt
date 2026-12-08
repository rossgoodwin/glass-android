package com.rossgoodwin.glass.core.fold

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/* The tent: half open, the screen facing down, still, for three seconds, turns the mode once a standing; with no
   motion sensor the hinge alone. */
class TentTest {
    private val down = doubleArrayOf(0.9, 0.0, 0.42)        // a tent's gravity
    private val held = doubleArrayOf(0.1, -0.6, -0.78)      // a book's, facing the reader

    @Test fun aTentNeedsTheHingeHalfOpen() {
        for (p in listOf(Posture.FLAT, Posture.CLOSED, Posture.FULLY_OPEN)) assertFalse(Tent.stands(p, down, 0.0))
        assertTrue(Tent.stands(Posture.PARTLY_OPEN, down, 0.0))
    }

    @Test fun withASensorTheScreenFacesDownAndThePhoneStandsStill() {
        assertFalse(Tent.stands(Posture.PARTLY_OPEN, held, 0.0), "a book held open faces the reader")
        assertFalse(Tent.stands(Posture.PARTLY_OPEN, doubleArrayOf(0.0, 0.0, -1.0), 0.0), "open on a table, face up")
        assertFalse(Tent.stands(Posture.PARTLY_OPEN, down, 1.5), "a phone in a moving hand")
        assertFalse(Tent.stands(Posture.PARTLY_OPEN, doubleArrayOf(0.0, 0.0, 0.01), 0.0), "no gravity to read")
        assertTrue(Tent.stands(Posture.PARTLY_OPEN, doubleArrayOf(-0.92, 0.05, 0.39), 0.2), "the other half's frame")
        assertFalse(Tent.stands(Posture.PARTLY_OPEN, doubleArrayOf(0.97, 0.0, 0.24), 0.0), "just short of facing down")
        assertTrue(Tent.stands(Posture.PARTLY_OPEN, down, 0.59)); assertFalse(Tent.stands(Posture.PARTLY_OPEN, down, 0.6))
    }

    @Test fun withNoSensorTheHingeAloneDecides() {
        assertTrue(Tent.stands(Posture.PARTLY_OPEN, null, null))
        assertFalse(Tent.stands(Posture.FULLY_OPEN, null, null))
    }

    @Test fun theModeTurnsOnceAfterThreeSecondsAndAgainOnlyAfterLeaving() {
        val t = Tent()
        assertFalse(t.update(true, 1000))
        assertEquals(2000, t.left(2000))
        assertFalse(t.update(true, 3999))
        assertTrue(t.update(true, 4000), "turned at 3 s")
        assertNull(t.left(4000))
        assertFalse(t.update(true, 9000), "one turn a standing")
        assertFalse(t.update(false, 9100))
        assertNull(t.left(9100))
        assertFalse(t.update(true, 9200))
        assertTrue(t.update(true, 12200), "again after leaving the tent")
    }

    @Test fun leavingTheTentEarlyStartsTheCountAgain() {
        val t = Tent()
        t.update(true, 0); t.update(false, 2500)
        assertFalse(t.update(true, 2600))
        assertFalse(t.update(true, 5000))
        assertTrue(t.update(true, 5600))
    }

    @Test fun aMadeUpEveningWithAFoldable() {
        // opened like a book and read for a while, stood as a tent, nudged, left standing, picked up, stood again
        val t = Tent(); var turns = 0; var now = 0L
        fun run(ms: Long, p: Posture, g: DoubleArray?, moving: Double?) {
            val end = now + ms
            while (now < end) { if (t.update(Tent.stands(p, g, moving), now)) turns++; now += 100 }
        }
        run(8000, Posture.PARTLY_OPEN, held, 0.3); assertEquals(0, turns, "a book in the hand")
        run(2000, Posture.PARTLY_OPEN, down, 0.1); run(300, Posture.PARTLY_OPEN, down, 2.0); assertEquals(0, turns)
        run(2900, Posture.PARTLY_OPEN, down, 0.1); assertEquals(0, turns, "the nudge started the count again")
        run(200, Posture.PARTLY_OPEN, down, 0.1); assertEquals(1, turns)
        run(60000, Posture.PARTLY_OPEN, down, 0.05); assertEquals(1, turns, "left standing: one turn")
        run(1000, Posture.FULLY_OPEN, held, 1.0)
        run(3100, Posture.PARTLY_OPEN, down, 0.1); assertEquals(2, turns)
    }
}
