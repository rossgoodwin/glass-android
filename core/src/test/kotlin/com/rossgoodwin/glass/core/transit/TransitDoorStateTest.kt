package com.rossgoodwin.glass.core.transit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// The flight's door on the glass: when its card comes up and what it holds back. From TransitDoorStateTests.swift.
// (That file's two tests of the card's turn among the layers and of where the doors stand over the corner need the
// layer order's flight card and the corner's layout, which this module did not hold when this was written.)
class TransitDoorStateTest {
    @Test fun itComesUpAtTheFirstOpenThatBeganWithLinesMet() {
        val s = DoorState(met = false)
        // Lines not yet met: nothing
        s.opened(linesMet = false, met = false)
        assertFalse(s.due); assertFalse(s.holding(screenUp = false))
        // Lines comes up and is met in this sitting: no new open, so still nothing, and rise does nothing
        s.rise()
        assertFalse(s.card); assertFalse(s.due)
        // the next open begins with Lines met: the flight is due, and the open is its own
        s.opened(linesMet = true, met = false)
        assertTrue(s.due); assertFalse(s.card); assertFalse(s.met)
        assertTrue(s.holding(screenUp = false), "the other first-time cards wait")
        s.rise()
        assertTrue(s.card)
        s.close()
        assertTrue(s.met); assertFalse(s.due); assertFalse(s.card)
        assertTrue(s.holding(screenUp = false), "one introduction an open: the open stays the flight's after the card")
        // the open after: the door stands, nothing is due, nothing is held
        s.opened(linesMet = true, met = true)
        assertTrue(s.met); assertFalse(s.due); assertFalse(s.holding(screenUp = false))
        assertTrue(s.holding(screenUp = true), "held while the flight's screen is up")
    }

    @Test fun anOpenLeftWithTheCardUnansweredBringsItBack() {
        val s = DoorState(met = false)
        s.opened(linesMet = true, met = false); s.rise()
        assertTrue(s.card)
        // the app went to the background with the card up and came back: still unmet, so still due, the card standing
        s.opened(linesMet = true, met = false)
        assertTrue(s.due); assertTrue(s.card); assertFalse(s.met)
    }

    @Test fun theDeclarationsDeleteTakesTheDoorOffAndTheCardComesBackAtTheNextOpen() {
        val s = DoorState(met = true)
        s.forgot()
        assertFalse(s.met); assertFalse(s.due); assertFalse(s.card, "never in the same sitting")
        s.opened(linesMet = true, met = false)
        assertTrue(s.due)
        // with Lines' own record deleted too, the flight waits for Lines again
        val t = DoorState(met = true)
        t.forgot(); t.opened(linesMet = false, met = false)
        assertFalse(t.due)
    }

    @Test fun theDebugFlags() {
        val s = DoorState(met = false)
        s.opened(linesMet = false, met = false); s.come()
        assertTrue(s.due); assertTrue(s.holding(screenUp = false))
        s.meet()
        assertTrue(s.met); assertFalse(s.due); assertFalse(s.holding(screenUp = false))
    }

    @Test fun aCopyStandsApart() {
        val s = DoorState(met = false)
        s.opened(linesMet = true, met = false)
        val c = s.copy()
        assertEquals(s, c)
        c.rise()
        assertFalse(s.card); assertTrue(c.card)
    }
}
