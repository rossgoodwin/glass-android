package com.rossgoodwin.glass.apple

import android.content.res.Resources
import android.graphics.Canvas
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.Scene
import kotlin.math.min
import kotlin.math.sqrt

/*
 * The fruit at the middle of the glass, behind one small door: something drawn in the glass's own lines that loses a
 * bite a day until only its middle is left. Today that is the apple (ApplePicture), as on Glass for iOS. Whether
 * Android keeps the apple or gets a fruit of its own is the author's call (docs/words/apple.md); another fruit takes
 * its place by implementing this and being set as Fruits.now. The record, the week and the introduction's script don't
 * change with the fruit.
 */
interface Fruit {
    /** Bites from whole to what's left at the end. The record counts to Apple.bites, so a fruit draws that many. */
    val bites: Int

    /**
     * The fruit after `taken` bites (0 whole, `bites` what's left at the end) on a canvas, its middle at x, y, its body
     * (stem and leaf left out) `size` tall in the canvas's own units, its up along (upX, upY), a unit vector, y down.
     * cur and acc: the glass's ink and its accent. ppu: density-independent pixels to one of the canvas's units, so no
     * line goes thinner than the eye can find.
     */
    fun draw(c: Canvas, taken: Int, x: Float, y: Float, size: Float, cur: Int = Picture.CUR, acc: Int = Picture.ACC,
             upX: Float = 0f, upY: Float = -1f, ppu: Float = 1f)

    /** What TalkBack says of it after `taken` bites. */
    fun describe(res: Resources, taken: Int): String
}

object Fruits {
    /** The fruit the app draws. Main thread only. */
    @JvmField var now: Fruit = ApplePicture
}

/*
 * The fruit as the glass draws it: at the glass's middle, at a full-grown rune's size (30 of the glass's 1000 units on
 * a phone held upright, 19 otherwise), standing as the rune stands (its up follows the phone's lean, and flat it keeps
 * the last up it had). GlassView calls draw after Picture.draw, on the same canvas, in the screen's own pixels.
 */
class GlassFruit {
    private var upX = 0f
    private var upY = -1f

    /** taken: bites so far (AppleBook.taken). w, h: the view's size; dens: device pixels to a density-independent one. */
    fun draw(c: Canvas, w: Int, h: Int, dens: Float, taken: Int, scene: Scene?) {
        if (w == 0 || h == 0) return
        val big = scene?.glass?.big
        if (big != null) {   // the rune's own up (You.draw): where straight up lands across and up the screen
            val x = big.tx; val y = -big.ty; val m = min(1.0, sqrt(x * x + y * y))
            if (m > 0.05) { upX = (x / m).toFloat(); upY = (y / m).toFloat() }
        }
        val s = min(w, h) / 1000f
        val size = (if (Picture.phone(w, h, dens)) 30f else 19f) * s
        Fruits.now.draw(c, taken, w / 2f, h / 2f, size, Picture.CUR, Picture.ACC, upX, upY, 1f / dens)
    }
}
