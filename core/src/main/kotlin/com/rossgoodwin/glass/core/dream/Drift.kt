package com.rossgoodwin.glass.core.dream

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The screensaver's slow drift. A picture that stands in one place for hours can leave its mark on an OLED screen, so
 * the whole glass wanders a few pixels round its middle, too slowly to see: two swings of different lengths, so the
 * path takes hours to repeat. It moves only when the screensaver draws anyway (the sky's own step), in whole pixels,
 * so the drift never costs a frame of its own.
 */
object Drift {
    const val REACH_DP = 4.0              // the most it strays from the middle, either way
    const val ACROSS_MS = 23 * 60_000L    // one swing across and back
    const val DOWN_MS = 31 * 60_000L      // one swing up and down
    const val STEP_MS = 30_000L           // the screensaver's step: the sky moves about half a pixel in it

    /** Where the glass stands, in whole pixels from the middle, ms after the screensaver began. */
    fun at(ms: Long, density: Float): IntArray {
        val r = REACH_DP * density; val t = if (ms < 0) 0L else ms
        return intArrayOf((r * sin(2 * PI * t / ACROSS_MS)).roundToInt(), (r * sin(2 * PI * t / DOWN_MS)).roundToInt())
    }

    /** From a wall-clock time, how long until the next step, so the steps fall on the clock's own half minutes. */
    fun wait(wallMs: Long): Long = STEP_MS - Math.floorMod(wallMs, STEP_MS) + 50L
}
