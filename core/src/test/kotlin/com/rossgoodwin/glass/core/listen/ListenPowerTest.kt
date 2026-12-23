package com.rossgoodwin.glass.core.listen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Listen held back by Battery Saver: the user can always tell why, and the notice stays long enough to read. */
class ListenPowerTest {
    @Test fun aChoiceInBatterySaverIsHeldBackOtherwiseItGoes() {
        assertEquals(ListenPower.Choice.HELD, ListenPower.choose(low = true))
        assertEquals(ListenPower.Choice.GO, ListenPower.choose(low = false))
    }

    /** On when Battery Saver came: paused, and the notice stands for as long as the pause, however long. */
    @Test fun thePauseShowsTheNoticeForAsLongAsItLasts() {
        for (t in listOf(0.0, 1.0, 6.0, 60.0, 3600.0)) assertTrue(ListenPower.notice(on = true, low = true, heldAt = null, now = t))
        assertFalse(ListenPower.notice(on = true, low = false, heldAt = null, now = 0.0), "Battery Saver off: Listen back, no notice")
        assertFalse(ListenPower.notice(on = false, low = true, heldAt = null, now = 0.0), "Listen off and nothing chosen: nothing to say")
    }

    /** A choice held back: the notice at once, for HOLD seconds, not a split second; a choice again holds it afresh. */
    @Test fun aHeldChoiceShowsTheNoticeForTheHold() {
        assertTrue(ListenPower.HOLD >= 4, "longer than Listen's failed line")
        assertTrue(ListenPower.notice(on = false, low = true, heldAt = 100.0, now = 100.0))
        assertTrue(ListenPower.notice(on = false, low = true, heldAt = 100.0, now = 100 + ListenPower.HOLD - 0.01))
        assertFalse(ListenPower.notice(on = false, low = true, heldAt = 100.0, now = 100 + ListenPower.HOLD))
        assertTrue(ListenPower.notice(on = false, low = true, heldAt = 105.0, now = 100 + ListenPower.HOLD), "chosen again: held afresh")
    }

    /** Battery Saver off during the hold: the notice goes, since it would no longer be true. */
    @Test fun theHoldEndsWhenBatterySaverGoesOff() {
        assertFalse(ListenPower.notice(on = false, low = false, heldAt = 100.0, now = 101.0))
    }
}
