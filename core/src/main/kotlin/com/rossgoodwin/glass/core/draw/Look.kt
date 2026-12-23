package com.rossgoodwin.glass.core.draw

import kotlin.math.max
import kotlin.math.min

/*
 * The glass's two looks as a Pict's colors: Darkly, the night look, and Brightly, paper and ink, with the mirror's
 * changes. `bright` runs from 0 (Darkly) to 1 (Brightly) and between while one fades into the other. From the Look
 * in GlassKit.swift. The app's own Palette (core/look/Mode.kt) holds the same figures as packed colors for the
 * glass; this one hands a picture written in core its RGBA.
 */
data class Look(
    /** The night ground. */
    val dark: RGBA = NIGHT,
    /** The mirror's look is on: it keeps the night look even by day. */
    val mirror: Boolean = false,
    /** How far toward Brightly: 0 Darkly, 1 Brightly. */
    val bright: Double = 0.0,
) {
    /** Brightly's share as drawn: none in the mirror. */
    val day: Double get() = if (mirror) 0.0 else max(0.0, min(1.0, bright))
    /** The ground. */
    val ground: RGBA get() = mix(dark, PAPER, day)
    /** Every line and letter. */
    val cur: RGBA get() = mix(CUR, INK, day)
    /** The accent: the bodies, the hour ring, the instruments' needles. */
    val acc: RGBA get() = mix(ACC, INK, day)
    val textA: Double get() = if (mirror) 0.78 else mix(0.72, 0.7, day)
    val lineA: Double get() = mix(LINE_A, 0.5, day)
    val faintA: Double get() = mix(FAINT_A, 0.14, day)
    val skg: Double get() = if (mirror) 0.55 else 1.0
    val limbA: Double get() = mix(0.1, 0.07, day)
    fun line(a: Double): RGBA = cur.at(lineA * a)
    fun faint(a: Double): RGBA = cur.at(faintA * a)
    fun text(a: Double): RGBA = cur.at(textA * a)

    companion object {
        val NIGHT = RGBA.rgb(0x0D, 0x0C, 0x0B)
        val BLUE = RGBA.rgb(0x0A, 0x0E, 0x30)
        val CUR = RGBA.rgb(217, 205, 184)
        val ACC = RGBA.rgb(0xD9, 0xA0, 0x66)
        const val LINE_A = 0.46
        const val FAINT_A = 0.16
        val PAPER = RGBA.rgb(0xFB, 0xFB, 0xF8)
        val INK = RGBA.rgb(0x15, 0x17, 0x1F)

        fun mix(a: Double, b: Double, k: Double): Double = a + (b - a) * k
        fun mix(a: RGBA, b: RGBA, k: Double): RGBA =
            if (k <= 0) a else if (k >= 1) b else RGBA(mix(a.r, b.r, k), mix(a.g, b.g, k), mix(a.b, b.b, k), mix(a.a, b.a, k))
    }
}
