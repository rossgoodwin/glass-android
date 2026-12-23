package com.rossgoodwin.glass.transit

import android.content.Intent
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.runes.RuneKeys
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Trip's gate: when its card comes, what closing it keeps, and what the declaration's deletes undo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransitDoorGateTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = Book.of(app).prefs

    @Before fun setUp() { prefs.edit().clear().commit(); TransitGate.deck = null }
    @After fun tearDown() { TransitGate.drop() }

    @Test fun itComesAtTheOpenThatBeginsWithLinesMetAndNeverBefore() {
        val g = TransitDoorGate(app)
        g.opened(linesMet = false)
        assertFalse(g.due); g.rise(); assertFalse(g.card); assertFalse(g.holding)
        g.opened(linesMet = true)
        assertTrue(g.due); assertTrue("every other card waits", g.holding); assertFalse(g.card)
        g.rise()
        assertTrue(g.card); assertFalse(g.met)
    }

    @Test fun laterKeepsItMetAndLeavesTheScreenDown() {
        val g = TransitDoorGate(app)
        g.opened(true); g.rise(); g.close(open = false)
        assertTrue(g.met); assertFalse(g.card); assertFalse(g.due)
        assertTrue(TransitBook.met(prefs))
        assertNull(g.screen)
        // the next open has nothing to bring
        val next = TransitDoorGate(app)
        next.opened(true)
        assertTrue(next.met); assertFalse(next.due); assertFalse(next.holding)
    }

    @Test fun openPutsTheViewUpOverTheEarthAndKeepsTheFlight() {
        val g = TransitDoorGate(app)
        g.opened(true); g.rise(); g.close(open = true)
        val deck = g.screen
        assertNotNull(deck)
        assertTrue("holding, with no plan", deck!!.flight.plan.legs.isEmpty())
        assertNotNull("a new flight is kept at once", TransitBook.flight(prefs))
        assertTrue(g.holding)
        g.shut()
        assertNull(g.screen)
        assertNotNull(TransitBook.flight(prefs))
    }

    @Test fun theDeclarationsDeletesUndoIt() {
        val g = TransitDoorGate(app)
        g.opened(true); g.rise(); g.close(open = true)
        TransitBook.forgetFlight(prefs)
        g.forgot(setOf("trip"))
        assertNull("the screen comes down", g.screen)
        assertNull("and leaving it keeps nothing again", TransitBook.flight(prefs))
        assertTrue(g.met)
        TransitBook.forgetMet(prefs)
        g.forgot(setOf("tripMet"))
        assertFalse(g.met)
        g.opened(true)
        assertTrue("the card comes back at the next open", g.due)
    }

    @Test fun theDebugExtrasWorkInADebugBuildOnly() {
        val i = Intent().putExtra("transit.door", true)
        val g = TransitDoorGate(app)
        g.debug(i, debug = false); assertFalse(g.met)
        g.debug(i, debug = true); assertTrue(g.met); assertTrue(TransitBook.met(prefs))
        val h = TransitDoorGate(app)
        h.debug(Intent().putExtra("transit.come", true), debug = true)
        assertTrue(h.due)
    }

    @Test fun theDoorHasARuneForEveryTier() {
        val g = TransitDoorGate(app)
        val keys = RuneKeys.of(app)
        for (t in GoatTier.entries) assertEquals(g.rune(keys, t).code, g.rune(keys, t).code)
    }

    @Test fun theFlagsBuildTheFlightsTheyName() {
        val crash = TransitFlags.deck(Intent().putExtra("transit.crash", "moon").putExtra("transit.crash.in", 20f), app)
        assertFalse(crash.flight.crashed)
        crash.flight.advance(crash.flight.craft.t + 60, crash.sky)
        assertTrue(crash.flight.crashed)
        val plan = TransitFlags.deck(Intent().putExtra("transit.plan", "jupiter!,neptune").putExtra("transit.warp", "60"), app)
        assertEquals(2, plan.flight.plan.legs.size)
        assertEquals(60.0, plan.warp, 0.0)
        TransitFlags.apply(Intent().putExtra("transit.screen", true), app, debug = false)
        assertNull(TransitGate.deck)
        TransitFlags.apply(Intent().putExtra("transit.screen", true).putExtra("transit.warning", 5), app, debug = true)
        assertNotNull(TransitGate.deck)
    }
}
