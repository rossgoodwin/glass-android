package com.rossgoodwin.glass.goat

import android.graphics.Bitmap
import android.graphics.Canvas
import com.rossgoodwin.glass.core.goat.GoatBank
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.sky.Labels
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.Scene
import com.rossgoodwin.glass.sky.Sky
import org.junit.Assert.assertArrayEquals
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
 * The glass drawn at each of the sky test's tiers (Scene.tier), with Android's own graphics. A scene nobody sized
 * draws everything, pixel for pixel what tier 5 draws; each tier draws more than the one below it; a layer past the
 * tier draws nothing and names nothing; the card stands at every tier. And the small pictures "Ask the Pilot" shows
 * (GoatPreview), one a tier, each different, written to build/goat for the eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TierPictureTest {
    companion object { const val T = GoatPreview.MOMENT; const val W = 1081; const val H = 2402; const val DENS = 2.625f }

    private fun picture(tier: Int?, labels: Boolean): Pair<IntArray, Scene> {
        Picture.mono = android.graphics.Typeface.createFromFile(File("src/main/assets/" + Picture.MONO_ASSET))
        val sc = Scene(null, null)
        if (tier != null) sc.tier = tier
        sc.place(30.0, 0.0, T); sc.glass.tilt(55.0); sc.glass.aim = 0.0; sc.glass.settle(); sc.glass.calm = true
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
        val f = Picture.Frame(T, DENS, null, sc)
        Picture.draw(c, W, H, f)
        if (labels) sc.touched(T - Labels.IN_MS)
        Picture.draw(c, W, H, f); Picture.draw(c, W, H, f)
        val px = IntArray(W * H); bmp.getPixels(px, 0, W, 0, 0, W, H)
        return px to sc
    }
    private fun hash(px: IntArray): Long { var h = 1125899906842597L; for (p in px) h = 31 * h + p; return h }
    private fun inked(px: IntArray) = px.count { it != Picture.GROUND }

    @Test fun aSceneNobodySizedDrawsEverything() {
        assertEquals(GoatTier.universe.ordinal, Scene(null, null).tier)
        for (labels in listOf(false, true)) {
            val plain = picture(null, labels).first; val all = picture(GoatTier.universe.ordinal, labels).first
            assertArrayEquals("labels $labels: the default is the whole sky", plain, all)
            println("TIER-HASH labels=$labels ${hash(plain)}")
        }
    }

    @Test fun eachTierDrawsMoreThanTheOneBelow() {
        for (labels in listOf(false, true)) {
            var last = -1
            for (t in GoatTier.entries) {
                val n = inked(picture(t.ordinal, labels).first)
                assertTrue("labels $labels: ${t.name} adds to the sky below it ($n, after $last)", n > last)
                last = n
            }
        }
    }

    @Test fun aLayerPastTheTierNamesNothing() {
        val n = Sky.PL.size
        val galaxy = listOf(Labels.GC, Labels.NM, Labels.PN, Labels.AP); val near = (Labels.NG until Labels.NG + Labels.NG_N) + Labels.DW; val far = listOf(Labels.SG, Labels.HD)
        for (t in GoatTier.entries) {
            val m = picture(t.ordinal, true).second.labels.marks
            fun on(ids: List<Int>) = ids.map { m[it].on }
            assertEquals("${t.name}: the Sun and the Moon", List(2) { t >= GoatTier.sunAndMoon }, on(listOf(0, 1)))
            assertEquals("${t.name}: the planets", List(n - 2) { t >= GoatTier.solarSystem }, on((2 until n).toList()))
            assertEquals("${t.name}: the galaxy's names", List(galaxy.size) { t >= GoatTier.galaxy }, on(galaxy))
            assertEquals("${t.name}: the nearest galaxies' names", List(near.size) { t >= GoatTier.localGroup }, on(near))
            assertEquals("${t.name}: the largest structures' names", List(far.size) { t >= GoatTier.universe }, on(far))
        }
    }

    @Test fun theCompassStillDrawsTheCard() {
        val (px, sc) = picture(GoatTier.compass.ordinal, true)
        assertTrue("the card, the sphere's lines and N E S W", inked(px) > 5000)
        assertTrue(sc.labels.marks.none { it.on })
    }

    @Test fun thePilotsPicturesOneATierEachDifferent() {
        val out = File("build/goat").apply { mkdirs() }
        var last: IntArray? = null
        for (t in GoatTier.entries) {
            val b = GoatPreview.bitmap(t, 336, 2.625f)
            FileOutputStream(File(out, "${t.ordinal}-${t.name}.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val px = IntArray(336 * 336); b.getPixels(px, 0, 336, 0, 0, 336, 336)
            assertTrue("${t.name}: something drawn", inked(px) > 300)
            if (last != null) assertFalse("${t.name} differs from the sky below it", px.contentEquals(last))
            last = px
        }
    }

    @Test fun everyKeyTheTestShowsHasItsWords() {
        val res = RuntimeEnvironment.getApplication().resources
        for (q in GoatBank.draft) {
            assertTrue(q.key, res.getString(GoatWords.question(q)).isNotBlank())
            for (i in 0 until q.options) assertTrue(q.optionKey(i), res.getString(GoatWords.option(q, i)).isNotBlank())
        }
        for (t in GoatTier.entries) assertTrue(t.skyKey, res.getString(GoatWords.sky(t)).isNotBlank())
        // the words of Glass for iOS, unchanged: one of each kind
        assertEquals("Ask the Pilot", res.getString(com.rossgoodwin.glass.R.string.goat_ask))
        assertEquals("Pick any sky you like. I'll sign off on it.", res.getString(com.rossgoodwin.glass.R.string.goat_pilot))
        assertEquals("Jupiter", res.getString(GoatWords.option(GoatBank.draft[2], GoatBank.draft[2].right)))
    }
}
