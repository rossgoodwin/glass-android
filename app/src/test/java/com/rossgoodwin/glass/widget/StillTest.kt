package com.rossgoodwin.glass.widget

import android.content.Context
import android.graphics.Color
import org.robolectric.RuntimeEnvironment
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.sky.Picture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/*
 * The widget's still, drawn by Android's own graphics code on the build machine: the right size, cut to a circle, and
 * with a glass on it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StillTest {
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private val now = 1_796_600_000_000L

    @Test fun theStillIsTheRightSizeAndNotEmpty() {
        Book.of(c).place(40.71, -74.01, now)
        val b = Still.bitmap(c, 220, 2.75f, now)
        assertEquals(220, b.width); assertEquals(220, b.height)
        assertEquals("the corners are cut away", 0, Color.alpha(b.getPixel(2, 2)))
        assertEquals("the middle is solid", 255, Color.alpha(b.getPixel(110, 110)))
        var ground = 0; var ink = 0
        for (y in 0 until 220 step 2) for (x in 0 until 220 step 2) {
            val p = b.getPixel(x, y); if (Color.alpha(p) == 0) continue
            if (p == Picture.GROUND) ground++ else ink++
        }
        assertTrue("the ground shows: $ground", ground > 1000)
        assertTrue("the glass is drawn on it: $ink", ink > 200)
    }

    @Test fun theStillDrawsWithNoPlaceAndIsCappedForTheLauncher() {
        Book.of(c).delete(Book.PLACE)
        val b = Still.bitmap(c, 4000, 3f, now)
        assertEquals(Still.MAX_PX, b.width); assertEquals(Still.MAX_PX, b.height)
        assertTrue(b.byteCount <= 1_000_000)
        val small = Still.bitmap(c, 0, 3f, now)
        assertEquals(1, small.width)
    }

    @Test fun theWidgetsSideIsItsShorterOne() {
        assertEquals(220, GlassWidgetProvider.side(110, 80, 2.75f))
        assertEquals(110, GlassWidgetProvider.side(20, 300, 2.75f))   // never under one cell
        assertEquals(Still.MAX_PX, GlassWidgetProvider.side(400, 400, 3f))
    }

    @Test fun aLargeWidgetGetsALargerStillWhereAndroidCanCarryIt() {
        assertEquals("before Android 12, the small cap", Still.MAX_PX, GlassWidgetProvider.cap(30))
        assertEquals(Still.BIG_PX, GlassWidgetProvider.cap(31)); assertEquals(Still.BIG_PX, GlassWidgetProvider.cap(36))
        // a four-by-four on a tablet's home screen, 320dp at density 2
        assertEquals(640, GlassWidgetProvider.side(320, 320, 2f, Still.BIG_PX))
        assertEquals(Still.MAX_PX, GlassWidgetProvider.side(320, 320, 2f))
        assertEquals(Still.BIG_PX, GlassWidgetProvider.side(900, 900, 2f, Still.BIG_PX))
        val b = Still.bitmap(c, 640, 2f, now, cap = 640)
        assertEquals(640, b.width); assertEquals(0, Color.alpha(b.getPixel(3, 3))); assertEquals(255, Color.alpha(b.getPixel(320, 320)))
        assertEquals("never past the large cap", Still.BIG_PX, Still.bitmap(c, 4000, 2f, now, cap = 4000).width)
    }

    @Test fun onlyTheRecordsTheGlassShowsRedrawIt() {
        assertTrue(Still.shows(Book.PLACE)); assertTrue(Still.shows(Book.RUNES)); assertTrue(Still.shows(Book.SEED)); assertTrue(Still.shows(null))
        assertFalse(Still.shows(Book.PRESSURE)); assertFalse(Still.shows(Book.RISK)); assertFalse(Still.shows(Book.FIRST))
    }

    @Test fun aPressOnTheWidgetOpensGlassAsTheLauncherDoes() {
        val c = RuntimeEnvironment.getApplication() as android.content.Context
        val i = GlassWidgetProvider.opening(c)
        assertEquals(android.content.Intent.ACTION_MAIN, i.action)
        assertTrue(i.hasCategory(android.content.Intent.CATEGORY_LAUNCHER))
        assertEquals(com.rossgoodwin.glass.MainActivity::class.java.name, i.component?.className)
        assertTrue(i.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
