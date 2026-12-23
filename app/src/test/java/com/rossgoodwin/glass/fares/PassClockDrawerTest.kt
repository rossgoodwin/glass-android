package com.rossgoodwin.glass.fares

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.rossgoodwin.glass.core.fares.PassClock
import com.rossgoodwin.glass.core.fares.PassLine
import com.rossgoodwin.glass.sky.Scene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pass's clock drawn over the glass: where its ink lands for each pass, and the tap that shows a pass's end. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class PassClockDrawerTest {
    private val w = 400; private val h = 800          // a phone held upright
    private val t0 = 1_800_000_000_000L
    private val day = 86_400_000L
    private val view = View(RuntimeEnvironment.getApplication()).also { it.layout(0, 0, w, h) }
    private val scene = Scene(null, null).also { it.records({ null }, 7L, null, null, 0L); it.youLay(true, 0L) }
    private val drawer = PassClockDrawer(view, scene).also { it.line.today = { t0 } }

    /** The rows of the picture that hold any ink, top to bottom. */
    private fun inked(now: Long = 1000L, apple: Boolean = false): List<Int> {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawer.draw(Canvas(b), now, apple)
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        return (0 until h).filter { y -> (0 until w).any { x -> px[y * w + x] ushr 24 != 0 } }
    }

    @Test fun noPassDrawsNothing() {
        assertTrue(inked().isEmpty())
        assertNull(drawer.frame())
        assertFalse(drawer.tap(w / 2f, h / 2f + 20, 1000))
    }

    @Test fun hoursOfUseCountDownUnderTheRune() {
        drawer.set(PassClock.Down(5 * 3600.0 + 42 * 60), null)
        assertEquals("P-05:42", drawer.line.figures)
        val rows = inked(); val f = drawer.frame()!!
        assertTrue(rows.isNotEmpty())
        val s = w / 1000f; val middle = h / 2f
        assertTrue("under the rune at its largest, never on it", rows.first() > middle + 15 * s)
        assertTrue("inside its own frame", rows.first() >= f[1] - 1 && rows.last() <= f[3])
        assertTrue("and inside the clock's own place", rows.last() <= middle + (scene.clock.reserve()[3] - 500) * s + 1)
        assertTrue("a finger's size", f[3] - f[1] >= PassClockDrawer.FINGER_DP.toInt())
        assertTrue("the rune keeps the taps above it", f[1] > middle)
        // a tap on it is its own, and hours of use have no end to show
        assertTrue(drawer.tap(w / 2f, (f[1] + f[3]) / 2f, 5000))
        assertEquals(0.0, drawer.line.endMix(5000 + PassLine.FADE_MS), 0.0)
        assertTrue("the names come up, as for a tap anywhere on the sky", scene.labShowing(5000))
        assertFalse("a tap on the rune is not the count's", drawer.tap(w / 2f, middle, 5000))
    }

    @Test fun aPassOnTheCalendarCountsUpWithItsEndOneTapAway() {
        drawer.set(PassClock.Up(t0 - 3 * day - 3_600_000, t0 + 4 * day), "UNTIL DEC 18, 2027")
        assertEquals("P+3d 01:00", drawer.line.figures)
        val before = inked(now = 1000)
        val f = drawer.frame()!!
        assertTrue(drawer.tap(w / 2f, f[1] + 2f, 5000))
        assertEquals(1.0, drawer.line.endMix(5000 + PassLine.FADE_MS), 0.0)
        assertTrue(inked(now = 5000 + PassLine.FADE_MS).isNotEmpty())
        assertEquals("and the count again by itself", 0.0, drawer.line.endMix(5000 + PassLine.SHOW_MS), 0.0)
        assertTrue(before.isNotEmpty())
    }

    @Test fun foreverUnderlinesTheRuneAndCountsNothing() {
        drawer.set(PassClock.Supporter, null)
        assertNull("nothing to tap", drawer.frame())
        val rows = inked(); val s = w / 1000f; val middle = h / 2f
        assertTrue(rows.isNotEmpty())
        assertTrue("one short line, under the rune at its largest", rows.first() > middle + 15 * s && rows.last() - rows.first() < 6)
        assertTrue("and over the clock's place", rows.last() < middle + (scene.clock.reserve()[1] - 500) * s + 1)
        // with no rune and no apple there is nothing to underline
        val bare = Scene(null, null); val d = PassClockDrawer(view, bare); d.set(PassClock.Supporter, null)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); d.draw(Canvas(b), 1000)
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        assertTrue(px.all { it ushr 24 == 0 })
        d.draw(Canvas(b), 1000, apple = true); b.getPixels(px, 0, w, 0, 0, w, h)
        assertTrue("under the apple too, while it stands in the rune's place", px.any { it ushr 24 != 0 })
    }

    @Test fun theWordsForTalkBack() {
        assertEquals("5 hours, 42 minutes", PassWords.span(5 * 3600.0 + 41 * 60 + 1))
        assertEquals("1 minute", PassWords.span(1.0))
        assertEquals("3 days, 1 hour", PassWords.run(3 * day + 3_600_000))
        assertEquals("4 hours, 15 minutes", PassWords.run(4 * 3_600_000L + 15 * 60_000))
        val until = PassWords.until(RuntimeEnvironment.getApplication(), 1_829_088_000_000L)
        assertTrue(until, until.startsWith("UNTIL ") && until.contains("2027"))
        assertEquals("in capitals, as the glass's names are", until.uppercase(), until)
        assertNotNull(PassWords.day(t0))
    }
}
