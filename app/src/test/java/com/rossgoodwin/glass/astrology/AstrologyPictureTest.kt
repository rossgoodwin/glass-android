package com.rossgoodwin.glass.astrology

import android.graphics.Bitmap
import android.graphics.Canvas
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.astrology.Astrology
import com.rossgoodwin.glass.core.astrology.AstrologyRecord
import com.rossgoodwin.glass.core.astrology.BirthDate
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.sky.Labels
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.Scene
import com.rossgoodwin.glass.sky.Sky
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/*
 * The zodiac drawn, not only switched (from Glass for iOS, AstrologyTests): at every tier of the sky test the signs
 * stand on the glass once Astrology's record gives a chart, with a place (the hoop) and without one (the flat ring
 * stands in), and no body comes with them that the tier doesn't show.
 *
 * Ignored until the glass's own drawing lets the zodiac through below the planets' tier (Picture.zodiacDraw; the
 * change is in docs/port/astrology-wiring.patch). With that change in, take the @Ignore off: the test passes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AstrologyPictureTest {
    companion object { const val NOW = 1_796_000_000_000L; const val W = 1081; const val H = 2402; const val DENS = 2.625f }
    private val book get() = Book.of(RuntimeEnvironment.getApplication())

    @Before fun clear() { book.prefs.edit().clear().commit() }

    private fun scene(tier: GoatTier, place: Boolean): Scene {
        Picture.mono = android.graphics.Typeface.createFromFile(File("src/main/assets/" + Picture.MONO_ASSET))
        val sc = Scene(null, null); sc.tier = tier.ordinal
        if (place) sc.place(40.7, -74.0, NOW)
        sc.glass.tilt(55.0); sc.glass.aim = 0.0; sc.glass.settle(); sc.glass.calm = true
        return sc
    }
    /** The glass drawn at rest with the names up, as a touch brings them (the signs' glyphs are labels). */
    private fun inked(sc: Scene): IntArray {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
        val f = Picture.Frame(NOW, DENS, null, sc)
        Picture.draw(c, W, H, f)
        sc.touched(NOW - Labels.IN_MS)
        Picture.draw(c, W, H, f); Picture.draw(c, W, H, f)
        val px = IntArray(W * H); bmp.getPixels(px, 0, W, 0, 0, W, H)
        return px
    }

    @Ignore("until Picture.zodiacDraw stops gating the zodiac by the tier: docs/port/astrology-wiring.patch")
    @Test fun everyTierDrawsTheZodiacOnItsSwitch() {
        val n = Sky.PL.size
        for (t in GoatTier.entries) for (place in listOf(true, false)) {
            val what = "${t.name}, place $place"
            val bare = inked(scene(t, place))
            AstrologyBook.keep(book, AstrologyRecord(on = true, birth = BirthDate(1984, 3, 14), houses = true))
            val sc = scene(t, place); AstrologyBook.hand(sc, book)
            val drawn = inked(sc)
            assertFalse("$what: the zodiac's lines and signs drawn", drawn.contentEquals(bare))
            assertEquals("$what: the hoop with a place", place, sc.zodiac.hoop); assertEquals("$what: the flat ring without one", !place, sc.zodiac.flat)
            assertEquals("$what: the flat ring narrows the sphere", if (place) 272.0 else 232.0, sc.DR, 0.0)
            assertTrue("$what: the signs laid out", sc.zodiac.signs.size >= 12 && sc.zodiac.signs.any { it.op > 0f })
            assertEquals("$what: houses only with a place", place, sc.zodiac.houses.isNotEmpty())
            // only the bodies the tier's sky shows, on the sphere and as marks on the ring
            val m = sc.labels.marks; val shows = t.bodies(Sky.PL.map { it.first })
            for (j in 0 until n) {
                if (!shows[j]) assertTrue("$what: ${Sky.PL[j].first} shows past its sky", !m[j].on)
                if (!shows[j]) assertTrue("$what: ${Sky.PL[j].first}'s mark on the ring past its sky", !m[n + j].on)
            }
            // the switch off: the glass as it was
            AstrologyBook.keep(book, Astrology.switched(AstrologyBook.record(book), false, 0, 2026))
            val off = scene(t, place); AstrologyBook.hand(off, book)
            assertArrayEquals("$what: the switch off, the bare glass", bare, inked(off))
            AstrologyBook.forget(book)
        }
    }
}
