package com.rossgoodwin.glass.look

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import com.rossgoodwin.glass.sky.Labels
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.Scene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.awt.image.BufferedImage
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.TimeZone
import javax.imageio.ImageIO

/*
 * Darkly stays the picture it was. The pictures in src/test/resources/look/ were drawn by the glass before it had two
 * looks (colors as constants), with Android's own graphics on the computer; this draws the same scenes with the look
 * at Darkly and holds every pixel equal.
 *
 * The pictures were drawn on the machine named in look/drawn-on.txt. Another machine's graphics may round a curve's
 * edge differently, so there the comparison is skipped and says so.
 *
 * To draw them again (only from a glass known to be right): GLASS_LOOK_WRITE=1 ./gradlew :app:testDebugUnitTest
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class DarklyPictureTest {
    companion object {
        val DIR = File("src/test/resources/look")
        val MACHINE: String get() = System.getProperty("os.name") + " " + System.getProperty("os.arch")

        fun fonts() {
            Picture.mono = Typeface.createFromFile(File("src/main/assets/" + Picture.MONO_ASSET))
            Picture.cond = Typeface.createFromFile(File("src/main/assets/" + Picture.COND_ASSET))
            Picture.cond300 = Typeface.createFromFile(File("src/main/assets/" + Picture.COND300_ASSET))
        }

        /** The two scenes: a phone upright with the names up, and a phone on its side, the glass leaning and turned. */
        fun scene(n: Int): Triple<Scene, Long, IntArray> {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC")); Locale.setDefault(Locale.US)
            val t = Instant.parse(if (n == 0) "2026-06-21T05:00:54.000Z" else "2026-12-07T22:10:00.000Z").toEpochMilli()
            val sc = if (n == 0) Scene(69.65, 18.96) else Scene(40.71, -74.0)
            sc.instruments.whole = true
            sc.chart(false, "", "", "")
            sc.records({ null }, 20261124L, null, null, t)
            if (n == 0) { sc.glass.aim = 0.0; sc.glass.tilt(90.0) } else { sc.glass.aim = 40.0; sc.glass.tilt(58.0) }
            sc.glass.settle()
            sc.touched(t - Labels.IN_MS)
            return Triple(sc, t, if (n == 0) intArrayOf(412, 915) else intArrayOf(915, 412))
        }

        /** The scene drawn until it has settled, as pixels. */
        fun draw(n: Int): Pair<IntArray, IntArray> {
            fonts()
            val (sc, t, wh) = scene(n); val w = wh[0]; val h = wh[1]
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            repeat(3) { bmp.eraseColor(0); Picture.draw(Canvas(bmp), w, h, Picture.Frame(t, 1f, null, sc)) }
            val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
            return px to wh
        }

        fun save(px: IntArray, wh: IntArray, f: File) {
            val img = BufferedImage(wh[0], wh[1], BufferedImage.TYPE_INT_ARGB); img.setRGB(0, 0, wh[0], wh[1], px, 0, wh[0])
            f.parentFile?.mkdirs(); ImageIO.write(img, "png", f)
        }
        fun load(f: File): IntArray { val img = ImageIO.read(f); return img.getRGB(0, 0, img.width, img.height, null, 0, img.width) }
    }

    @Test fun darklyIsThePictureItWas() {
        if (System.getenv("GLASS_LOOK_WRITE") == "1") {
            for (n in 0..1) { val (px, wh) = draw(n); save(px, wh, File(DIR, "darkly-$n.png")) }
            File(DIR, "drawn-on.txt").writeText(MACHINE + "\n")
            return
        }
        val on = File(DIR, "drawn-on.txt")
        assertTrue("the pictures are kept in ${DIR.path}", on.exists())
        for (n in 0..1) {
            val (a, wh) = draw(n); val (b, _) = draw(n)
            assertTrue("the same scene draws the same picture twice", a.contentEquals(b))
            assertTrue("the glass drew something", a.toSet().size > 50)
            if (on.readText().trim() != MACHINE) continue
            val was = load(File(DIR, "darkly-$n.png"))
            assertEquals(was.size, a.size)
            var off = 0; var first = -1
            for (i in a.indices) if (a[i] != was[i]) { off++; if (first < 0) first = i }
            assertEquals("scene $n: pixels that differ from the picture drawn before the two looks (the first at ${first % wh[0]}, ${first / wh[0]})", 0, off)
        }
        assumeTrue("drawn on ${on.readText().trim()}, this is $MACHINE: the pixel comparison was skipped", on.readText().trim() == MACHINE)
    }
}
