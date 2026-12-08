package com.rossgoodwin.glass.goat

import android.graphics.Bitmap
import android.graphics.Canvas
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.Scene
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * A tier's sky in small, for "Ask the Pilot": the screen shows no tier's name, so each choice is a picture of what that
 * sky draws. The same Picture the glass draws, at the tier, onto a bitmap; never a painter of its own.
 *
 * The sky in it is nobody's: a fixed place and moment chosen so every layer stands on the sphere, since the preview
 * must not wait on a sensor or a place. Nothing about the user goes into it: no place, no rune, no fruit, no clock, no
 * instruments. The card faces north.
 *
 * Main thread only, like every draw of the glass: Picture keeps its paints between draws.
 */
object GoatPreview {
    /** 2026-11-15 14:00 UTC at 30° N on the prime meridian: the Sun, the Moon and the galaxy's centre all up, well
     *  inside the sphere's rim and well apart from each other, so the smaller skies read at a glance. */
    const val MOMENT = 1_794_751_200_000L
    const val LAT = 30.0
    const val LON = 0.0
    /** The screen leaning back as a phone held to look at it, so the sphere reads as a sphere, not a disc. */
    const val TILT = 55.0
    /** How much of the box the sphere's width takes. */
    const val FILL = 0.8

    /** A scene for the tier, settled: the card facing north, its breath held full. */
    fun scene(tier: GoatTier): Scene {
        val sc = Scene(null, null)
        sc.tier = tier.ordinal
        sc.place(LAT, LON, MOMENT)
        sc.glass.tilt(TILT); sc.glass.aim = 0.0; sc.glass.settle()
        sc.glass.calm = true            // a still picture
        return sc
    }

    /** The tier's sky on a canvas, in a square `side` pixels across at its top left: the glass's own square scaled so
     *  the sphere fills FILL of it, with the phone's sizes for the bodies, so a small picture still shows them. */
    fun draw(c: Canvas, side: Int, dens: Float, tier: GoatTier, scene: Scene = scene(tier)) {
        if (side <= 0) return
        val v = max(1, (FILL * side * 1000 / (2 * scene.DR)).roundToInt())   // the glass's whole square, most of it outside the box
        val d = max(dens, v / 600f)                                          // so Picture reads it as a phone held upright
        val f = Picture.Frame(MOMENT, d, null, scene)
        c.save(); c.clipRect(0, 0, side, side)
        c.translate(-(v - side) / 2f, -(v + 2 - side) / 2f)
        Picture.draw(c, v, v + 2, f)      // the places chosen
        Picture.draw(c, v, v + 2, f)
        c.restore()
    }

    fun bitmap(tier: GoatTier, side: Int, dens: Float): Bitmap {
        val b = Bitmap.createBitmap(max(1, side), max(1, side), Bitmap.Config.ARGB_8888)
        draw(Canvas(b), side, dens, tier)
        return b
    }
}
