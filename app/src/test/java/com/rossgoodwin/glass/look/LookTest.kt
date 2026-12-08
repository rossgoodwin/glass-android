package com.rossgoodwin.glass.look

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.look.Mode
import com.rossgoodwin.glass.core.look.Palette
import com.rossgoodwin.glass.sky.Picture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/*
 * Darkly or Brightly in the app: the word the book keeps, the glass easing between the looks, the Quick Settings tile,
 * and Brightly's picture itself: paper in every corner and nothing on the glass left in Darkly's colors.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LookTest {
    private val c: Context get() = org.robolectric.RuntimeEnvironment.getApplication()
    private val book: Book get() = Book.of(c)
    private var now = 10_000L

    @Before fun fresh() { book.prefs.edit().clear().commit(); Picture.palette.brightly = 0.0 }
    @After fun darkly() { Picture.palette.brightly = 0.0; Picture.palette.mirror = false }

    @Test fun darklyUntilSomethingTurnsIt() {
        assertEquals(Mode.DARKLY, Look.read(book))
        val look = Look(book) { now }
        assertEquals(Mode.DARKLY, look.mode); assertFalse(look.brightly); assertEquals(0.0, look.amount, 0.0)
        assertFalse("reading keeps nothing", book.prefs.contains(Book.MODE))
    }

    @Test fun theModeIsOneWordInTheBook() {
        val look = Look(book) { now }; look.start()
        look.turn()
        assertEquals("brightly", book.prefs.getString(Book.MODE, null))
        assertEquals(Mode.BRIGHTLY, Look(book).mode)
        look.turn()
        assertEquals("darkly", book.prefs.getString(Book.MODE, null))
        book.prefs.edit().putString(Book.MODE, "noon").commit()
        assertEquals("a word it can't read is Darkly", Mode.DARKLY, Look.read(book))
        look.stop()
    }

    @Test fun theGlassEasesOverASecondAndTellsItsListener() {
        val look = Look(book) { now }; var redraws = 0; look.onRedraw = { redraws++ }
        look.start(); redraws = 0
        look.turn()
        assertTrue("the chrome turns at once", look.brightly)
        assertEquals(0.0, Picture.palette.brightly, 0.0); assertTrue(look.moving); assertEquals(1, redraws)
        var last = 0.0
        for (i in 1..62) {
            now += 16; look.step()
            assertTrue("only toward Brightly", Picture.palette.brightly >= last); assertTrue(Picture.palette.brightly - last < 0.03)
            last = Picture.palette.brightly
        }
        assertTrue(last > 0.99 && last < 1.0)
        now += 16; look.step()
        assertEquals(1.0, Picture.palette.brightly, 0.0); assertFalse(look.moving)
        assertEquals(64, redraws)
        // turned back half way through: from where it stands
        look.turn(); now += 500; look.step(); assertEquals(0.5, look.amount, 1e-9)
        look.turn(); assertEquals(0.5, look.amount, 1e-9)
        now += 1000; look.step(); assertEquals(1.0, look.amount, 0.0)
        look.stop()
    }

    @Test fun withAnimationsRemovedItTurnsAtOnce() {
        val look = Look(book) { now }; look.calm = true; look.start()
        look.turn()
        assertEquals(1.0, Picture.palette.brightly, 0.0); assertFalse(look.moving)
        look.stop()
    }

    @Test fun itFollowsTheBookWhoeverWrites() {
        val look = Look(book) { now }; var redraws = 0; look.onRedraw = { redraws++; now += 16 }   // each frame takes its 16 ms
        look.start(); redraws = 0
        Look.flip(book)   // the tile
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(Mode.BRIGHTLY, look.mode); assertTrue(redraws > 0); assertTrue(look.brightly)
        now += 2000; look.step()
        book.delete(Book.MODE)   // the declaration's delete: Glass goes back to Darkly
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(Mode.DARKLY, look.mode); assertFalse(look.brightly)
        now += 1000; look.step(); assertEquals(0.0, Picture.palette.brightly, 0.0)
        look.stop()
        Look.flip(book); shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("stopped, it hears nothing", Mode.DARKLY, look.mode)
        look.start()
        assertEquals("and shows the kept mode at once when it starts again", 1.0, Picture.palette.brightly, 0.0)
        look.stop()
    }

    // ---------------------------------------------------------------- the tile
    @Test fun theTileTurnsTheModeAndShowsIt() {
        val tile = Robolectric.setupService(BrightlyTile::class.java)
        tile.onStartListening()
        tile.onClick()
        assertEquals(Mode.BRIGHTLY, Look.read(book))
        tile.qsTile?.let { assertEquals(Tile.STATE_ACTIVE, it.state); assertEquals("Brightly", it.label.toString()) }
        tile.onClick()
        assertEquals(Mode.DARKLY, Look.read(book))
        tile.qsTile?.let { assertEquals(Tile.STATE_INACTIVE, it.state) }
    }

    @Test fun theTileIsInTheManifestWithItsWords() {
        val info = c.packageManager.getServiceInfo(ComponentName(c, BrightlyTile::class.java), PackageManager.GET_META_DATA)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", info.permission)
        assertTrue(info.exported)
        assertEquals("Brightly", c.getString(info.labelRes))
        assertEquals("Opens Glass in Brightly, or back in Darkly.", c.getString(info.descriptionRes))
        assertTrue(info.icon != 0)
        val found = c.packageManager.queryIntentServices(Intent(TileService.ACTION_QS_TILE).setPackage(c.packageName), 0)
        assertTrue("it answers Quick Settings", found.any { it.serviceInfo.name == BrightlyTile::class.java.name })
        assertNotNull(c.getDrawable(info.icon))
        assertNull("the tile keeps nothing of its own", c.getSharedPreferences("tile", 0).all.keys.firstOrNull())
    }

    // ---------------------------------------------------------------- Brightly's picture
    private fun draw(n: Int, brightly: Double): Pair<IntArray, IntArray> {
        Picture.palette.brightly = brightly
        return DarklyPictureTest.draw(n)
    }

    @Test fun brightlyIsPaperAndInkWithNothingLeftInDarklysColors() {
        for (n in 0..1) {
            val (px, wh) = draw(n, 1.0)
            DarklyPictureTest.save(px, wh, File("build/look/brightly-$n.png"))
            val w = wh[0]; val h = wh[1]
            for (i in intArrayOf(0, w - 1, (h - 1) * w, h * w - 1)) assertEquals("paper in every corner", Palette.PAPER, px[i])
            var inked = 0
            for (p in px) {
                val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
                // paper is FB FB F8 and ink 15 17 1F: anything mixed of the two has red within a few of blue
                assertTrue("a pixel in neither paper nor ink: ${Integer.toHexString(p)}", r - b in -12..5 && g - b in -10..5)
                assertTrue(r >= 0x15 - 2 && r <= 0xFB)
                if (r < 0xE0) inked++
            }
            assertTrue("the glass is drawn in ink: $inked inked pixels", inked > 2000)
        }
    }

    @Test fun halfWayThePictureIsBetweenTheTwo() {
        val (px, _) = draw(0, 0.5)
        val corner = px[0]
        assertEquals(Palette.mix(Palette.NIGHT, Palette.PAPER, 0.5), corner)
        assertTrue(px.toSet().size > 50)
    }

    @Test fun theMirrorKeepsTheNightGround() {
        Picture.palette.mirror = true; Picture.palette.brightly = 1.0
        assertEquals(Palette.NIGHT, Picture.palette.ground)
        // and a draw with no camera on puts the day look back
        val bmp = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        Picture.draw(Canvas(bmp), 40, 40, Picture.Frame(0L, 1f, null, null))
        assertEquals(Palette.PAPER, bmp.getPixel(0, 0))
    }
}
