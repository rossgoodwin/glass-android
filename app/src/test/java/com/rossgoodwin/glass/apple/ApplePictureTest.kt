package com.rossgoodwin.glass.apple

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.apple.AppleShape
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.Scene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/*
 * The drawn apple (ApplePicture), with Android's own graphics: every stage paints where core's AppleShape says it
 * shows and nowhere else; each stage is smaller than the one before; the leaf leans left; it turns with its up; in the
 * glass it stands at the middle at a full-grown rune's size. The seven stages are written to build/apple for the eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ApplePictureTest {
    private val K = 2f                      // pixels to a unit of the apple's box
    private val SIDE = 400

    /** Stage n on clear pixels, its box filling the bitmap. */
    private fun stage(n: Int, upX: Float = 0f, upY: Float = -1f): Bitmap {
        val b = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        ApplePicture.draw(Canvas(b), n, SIDE / 2f, SIDE / 2f, AppleShape.TALL.toFloat() * K, Picture.CUR, Picture.ACC, upX, upY, 1f)
        return b
    }
    private fun painted(b: Bitmap, x: Double, y: Double) = Color.alpha(b.getPixel((x * K).toInt(), (y * K).toInt())) > 0
    private fun count(b: Bitmap): Int { val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); return px.count { Color.alpha(it) > 0 } }

    @Test fun everyStagePaintsWhereItShowsAndNowhereElse() {
        for (n in 0..Apple.bites) {
            val b = stage(n); var checked = 0
            var y = 6.0
            while (y < 196) {
                var x = 6.0
                while (x < 196) {
                    val s = AppleShape.shows(n, x, y)
                    // well inside a region: the same all round, so no edge's line or soft rim is near
                    val steady = listOf(-4.0 to 0.0, 4.0 to 0.0, 0.0 to -4.0, 0.0 to 4.0).all { AppleShape.shows(n, x + it.first, y + it.second) == s }
                    if (steady) {
                        if (s != AppleShape.Shows.NONE) { assertTrue("stage $n paints at $x, $y ($s)", painted(b, x, y)); checked++ }
                        else if (y > 66) { assertFalse("stage $n paints nothing at $x, $y", painted(b, x, y)); checked++ }   // above that, the stem and its leaf
                    }
                    x += 3
                }
                y += 3
            }
            assertTrue("stage $n: points checked", checked > 1500)
        }
    }

    @Test fun eachStageSmallerThanTheOneBefore() {
        val area = (0..Apple.bites).map { count(stage(it)) }
        for (n in 1..Apple.bites) assertTrue("stage $n smaller than stage ${n - 1}: $area", area[n] < area[n - 1])
    }

    @Test fun theLeafGrowsFromTheStemAndLeansLeft() {
        val b = stage(Apple.bites)            // the core: the leaf stays on
        assertTrue("the leaf, left of the stem", painted(b, 78.0, 29.0))
        assertFalse("nothing floats to the right of the stem", painted(b, 135.0, 29.0))
        assertTrue("the stem", painted(b, 96.0, 45.0))
    }

    @Test fun itTurnsWithItsUp() {
        val up = stage(0); val over = stage(0, 1f, 0f)     // up along the screen's right: a quarter turn clockwise
        // the stem's tip stands above the middle upright, and to the right of it turned
        assertTrue(painted(up, 100.0, 40.0)); assertFalse(painted(up, 185.0, 100.0))
        assertTrue(painted(over, 160.0, 100.0)); assertFalse(painted(over, 100.0, 12.0))
    }

    @Test fun noLineGoesUnderItsThinnestHoweverSmall() {
        // at the size it stands in the glass, every stage still leaves ink
        for (n in 0..Apple.bites) {
            val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            ApplePicture.draw(Canvas(b), n, 32f, 32f, 30f * 0.412f * 2.625f, Picture.CUR, Picture.ACC, 0f, -1f, 1f / 2.625f)
            assertTrue("stage $n at the glass's size", count(b) > 60)
        }
    }

    @Test fun inTheGlassItStandsAtTheMiddleAtAFullGrownRunesSize() {
        val w = 1081; val h = 2402; val dens = 2.625f
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val sc = Scene(null, null); sc.glass.tilt(90.0); sc.glass.settle()
        GlassFruit().draw(Canvas(b), w, h, dens, 0, sc)
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
        for (i in px.indices) if (Color.alpha(px[i]) > 0) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        val size = 30f * w / 1000f           // a phone held upright: 30 of the glass's 1000 units
        assertEquals("across the middle", w / 2f, (x0 + x1) / 2f, size * 0.12f)
        assertEquals("its fruit about the middle, the stem above", h / 2f, (y0 + y1) / 2f + size * 0.08f, size * 0.15f)
        assertTrue("no wider than its size", x1 - x0 < size * 1.1f && x1 - x0 > size * 0.8f)
    }

    @Test fun whatTalkBackSays() {
        val res = RuntimeEnvironment.getApplication().resources
        assertEquals("An apple, whole", ApplePicture.describe(res, 0))
        assertEquals("An apple with 1 bite taken", ApplePicture.describe(res, 1))
        assertEquals("An apple with 5 bites taken", ApplePicture.describe(res, 5))
        assertEquals("An apple core", ApplePicture.describe(res, Apple.bites))
        assertEquals("Day 3", res.getString(com.rossgoodwin.glass.R.string.apple_intro_day, 3))
        assertEquals(Apple.bites, Fruits.now.bites)
    }

    @Test fun theSevenStagesForTheEye() {
        val out = File("build/apple").apply { mkdirs() }
        val b = Bitmap.createBitmap(7 * 420, 620, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawColor(Picture.NIGHT)
        for (n in 0..Apple.bites) {
            ApplePicture.draw(c, n, 210f + n * 420f, 220f, 340f, Picture.CUR, Picture.ACC, 0f, -1f, 1f)
            // and at the size it stands in the glass, three times over
            c.save(); c.translate(210f + n * 420f, 520f); c.scale(3f, 3f)
            ApplePicture.draw(c, n, 0f, 0f, 30f * 0.412f * 2.625f, Picture.CUR, Picture.ACC, 0f, -1f, 1f / 2.625f); c.restore()
        }
        FileOutputStream(File(out, "apple.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
