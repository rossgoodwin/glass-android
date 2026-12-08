package com.rossgoodwin.glass.sky

import android.graphics.Canvas

/*
 * Something drawn on the native glass besides the page's glass, kept apart from it so the port of the page stays
 * a port. Today: the hypercube that answers the music the phone plays (Hyper.kt, Ear.kt; its notes).
 *
 * The firewall (the author, 2026-11-28, voice ruling FC 52; Stage.kt has the rule): an Extra is the music's side of the
 * glass. It is handed a Stage to draw by, never the glass itself, and everything it hands back here is a yes or
 * no about frames or a length of time. It draws on its own layer and changes nothing the glass draws.
 */
interface Extra {
    /** The wallpaper came into view or left it. */
    fun shown(on: Boolean)
    /** Whether it wants frames now, and the phone's readings kept coming meanwhile (NativeGlass asks at each frame). */
    fun moving(now: Long): Boolean
    /** Whether it wants a few frames without keeping the phone awake for them (a notice fading in or out on a frozen
     *  glass). */
    fun fading(now: Long): Boolean = false
    /** While nothing else on the glass asks for frames: the least nanoseconds between two of this one's, or 0 for a
     *  frame at every refresh of the screen. */
    fun every(now: Long): Long
    /** The phone's own movement from Senses: linear acceleration (m/s², device axes) and the gyroscope's rates
     *  (degrees a second: alpha, beta, gamma), either or both null. */
    fun sensed(lin: FloatArray?, gyro: DoubleArray?)
    /** Drawn in the glass's 1000-unit square, before the sphere and the instruments, so it lies behind them (over is
     *  always false now; it once marked a second pass over the instruments). */
    fun draw(c: Canvas, stage: Stage, now: Long, phone: Boolean, over: Boolean)
    fun close()
}
