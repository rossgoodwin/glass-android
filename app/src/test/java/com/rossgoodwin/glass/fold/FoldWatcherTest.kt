package com.rossgoodwin.glass.fold

import android.graphics.Rect
import androidx.activity.ComponentActivity
import com.rossgoodwin.glass.core.fold.FoldShape
import com.rossgoodwin.glass.core.fold.Posture
import com.rossgoodwin.glass.core.fold.Region
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/*
 * The hinge in the app, with made-up postures handed in where the phone's report would come: a cover 1080 by 2092 and
 * an inner screen 2208 by 1840 with the fold down its middle, 100 wide once it has its room. The rules themselves are
 * held in core (FoldTest, TentTest); this holds the watcher's answers in window pixels.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FoldWatcherTest {
    private var now = 50_000L
    private fun watcher(): FoldWatcher {
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        return FoldWatcher(a) { now }
    }
    private val fold = Region(1054.0, 0.0, 100.0, 1840.0)
    private val cover = FoldShape(1080.0, 2092.0, Posture.CLOSED)
    private fun open(half: Boolean) = FoldShape(2208.0, 1840.0, if (half) Posture.PARTLY_OPEN else Posture.FULLY_OPEN, null, fold, half)
    private val card = Rect(804, 600, 1404, 1200)   // a card in the middle of the inner screen, over the fold

    @Test fun aPhoneWithNoHingeHasNothingToAvoid() {
        val w = watcher()
        assertEquals(Posture.FLAT, w.state.posture); assertNull(w.state.hinge); assertNull(w.crease)
        assertEquals(card, w.avoid(card))
        val s = w.side(); assertTrue(s.width() > 0 && s.height() > 0 && s.left == 0 && s.top == 0)
        assertFalse(w.busy())
    }

    @Test fun partOpenACardMovesOffTheCreaseCalmlyAndFullyOpenItMayStay() {
        val w = watcher(); var changes = 0; w.onChange = { changes++ }
        w.take(open(false))
        assertEquals(Posture.FULLY_OPEN, w.state.posture); assertEquals(Rect(1054, 0, 1154, 1840), w.state.hinge); assertFalse(w.state.creased)
        assertEquals("fully open, anything may sit over it", card, w.avoid(card))
        assertEquals(Rect(0, 0, 2208, 1840), w.side())
        assertEquals(1, changes)

        w.take(open(true))
        assertTrue(w.state.creased); assertEquals(Rect(1054, 0, 1154, 1840), w.crease)
        assertEquals("it starts from where it stood", card, w.avoid(card))
        val end = w.avoid(card, settled = true)
        assertEquals(600, end.width()); assertEquals(card.top, end.top)
        assertTrue("clear of the crease, with a little room", end.left >= 1154 + 6)   // its middle is on the fold's: the right on a tie
        var last = card.left
        for (i in 1..60) {
            now += 8; val r = w.avoid(card)
            assertTrue(r.left >= last); assertTrue("no jump", r.left - last < 30); last = r.left
        }
        assertEquals(end, w.avoid(card)); assertFalse(w.busy())
        assertEquals("a whole screen keeps to the left half", Rect(0, 0, 1054, 1840), w.side())
        assertEquals("a card clear of it stays", Rect(100, 100, 700, 700), w.avoid(Rect(100, 100, 700, 700)))

        w.take(open(false)); now += 1000
        assertEquals("fully open again: back where it was", card, w.avoid(card))
    }

    @Test fun withAnimationsRemovedNothingEases() {
        val w = watcher(); w.calm = true
        w.take(open(true))
        assertEquals(w.avoid(card, settled = true), w.avoid(card)); assertFalse(w.busy())
    }

    @Test fun theSkyWidensFromTheCoverAsThePhoneOpens() {
        val w = watcher()
        w.take(cover)
        assertEquals(Posture.CLOSED, w.state.posture); assertEquals(1.0, w.stage().scale, 1e-12); assertNull(w.stage().window)
        w.take(open(true))
        val first = w.stage()
        assertEquals(1080.0 / 1840.0, first.scale, 0.01); assertEquals(1080.0, first.window!!.w, 2.0)
        assertEquals("the glass's middle on the fold", 1104.0, first.cx, 0.0)
        assertTrue(w.busy())
        var prev = first.scale; var frames = 0
        while (w.stage().window != null && frames < 300) { now += 8; val s = w.stage().scale; assertTrue(s >= prev - 1e-9); prev = s; frames++ }
        assertTrue("about half a second: $frames frames", frames in 50..100)
        assertEquals(1.0, w.stage().scale, 1e-12)
        now += 1000; assertFalse(w.busy())
    }

    @Test fun aTentTurnsTheModeOnceAStanding() {
        val w = watcher(); var turns = 0; w.onTent = { turns++ }
        w.take(open(true))
        // Android's gravity, m/s²: a book held open, the screen toward the reader (+z toward the face)
        w.gravity(1f, 5.9f, 7.6f); w.moved(0.3)
        now += 5000; w.gravity(1f, 5.9f, 7.6f)
        assertEquals("a book in the hand", 0, turns)
        // stood as a tent: the screen leans face down, so Android's z goes negative
        w.gravity(8.8f, 0f, -4.1f); w.moved(0.1)
        now += 2900; w.gravity(8.8f, 0f, -4.1f); assertEquals(0, turns)
        now += 100; w.gravity(8.8f, 0f, -4.1f); assertEquals(1, turns)
        now += 30000; w.gravity(8.8f, 0f, -4.1f); assertEquals("left standing: one turn", 1, turns)
        w.take(open(false)); now += 500
        w.take(open(true)); w.gravity(8.8f, 0f, -4.1f); w.moved(0.1)
        now += 3000; w.gravity(8.8f, 0f, -4.1f); assertEquals("again after leaving the tent", 2, turns)
        // a nudge starts the count again
        w.take(open(false)); w.take(open(true)); w.gravity(8.8f, 0f, -4.1f); w.moved(0.1)
        now += 2000; w.moved(2.5); now += 100; w.moved(0.1); now += 2500; w.gravity(8.8f, 0f, -4.1f)
        assertEquals(2, turns)
        now += 500; w.gravity(8.8f, 0f, -4.1f); assertEquals(3, turns)
    }

    @Test fun acrossTheScreenACardGoesUpOrDown() {
        val w = watcher()
        w.take(FoldShape(1840.0, 2208.0, Posture.PARTLY_OPEN, null, Region(0.0, 1054.0, 1840.0, 100.0), true))
        assertTrue(w.state.across)
        val r = w.avoid(Rect(600, 900, 1200, 1100), settled = true)
        assertEquals(600, r.left); assertTrue("up: the half standing", r.bottom <= 1054 - 6)
        assertEquals(Rect(0, 0, 1840, 1054), w.side())
    }
}
