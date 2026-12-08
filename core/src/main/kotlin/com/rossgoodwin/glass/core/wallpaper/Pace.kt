package com.rossgoodwin.glass.core.wallpaper

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * When the live wallpaper draws, as plain rules with no Android in them, so a test can hold each one.
 *
 * A wallpaper is on screen far longer than any app, so it earns every frame. Four ways to run:
 *   off     out of view (an app open, the screen off): no sensors, no timers, no frames.
 *   awake   in view and the phone moving: the sensors at twenty readings a second, a frame for each reading that is a
 *           real turn. A hand's tremor is not movement: a reading counts only past SEND_DEG from the last one that
 *           counted, or with a jolt past SHAKE.
 *   asleep  nothing has counted for SETTLE_MS and no finger is down: the balls have come to rest, so drawing stops and
 *           only the orientation sensor runs, slowly and batched on its own chip. A turn past WAKE_DEG wakes it.
 *   frozen  Battery Saver is on, or the battery is at LOW_PCT or under and not charging: no sensors at all.
 * Asleep or frozen, the glass draws for a moment as each minute turns, so the sky keeps time, and for a few seconds
 * after a touch, so the labels can come and go.
 */
object Pace {
    const val FRAME_MS = 50L          // awake: the sensors' readings are looked at this often
    const val RATE_US = 50_000        // awake: the sensors' own rate
    const val SLEEP_US = 200_000      // asleep: the orientation sensor's rate
    const val BATCH_US = 1_000_000    // asleep: its readings wait on the sensor's chip for up to a second
    const val SETTLE_MS = 3_000L      // still this long, and the wallpaper sleeps
    const val HOLD_MS = 9_000L        // a touch keeps it drawing this long (the labels fade after seven seconds)
    const val MOMENT_MS = 1_500L      // a minute's moment of drawing
    const val SEND_DEG = 0.8
    const val WAKE_DEG = 2.5
    const val SHAKE = 0.5             // m/s²: the glass ignores a jolt under this
    const val LOW_PCT = 20
    const val SKY_MS = 5_000L         // awake: the sky a little further on
    const val SLOW_MS = 100L          // a slow fade's frames

    enum class Mode { OFF, AWAKE, ASLEEP, FROZEN }

    /** What the next frame waits for: the screen's next refresh, a slow timer, or nothing at all. */
    enum class Next { VSYNC, SLOW, NONE }

    /** A battery at LOW_PCT or under, and not charging. No reading counts as not low. */
    fun low(level: Int, scale: Int, plugged: Boolean): Boolean = level >= 0 && scale > 0 && !plugged && level * 100 <= LOW_PCT * scale

    /** Degrees between two orientations given as rotation vectors (x, y, z, and w where the sensor gives it). */
    fun turned(a: FloatArray, b: FloatArray): Double {
        val dot = a[0].toDouble() * b[0] + a[1].toDouble() * b[1] + a[2].toDouble() * b[2] + w(a) * w(b)
        return Math.toDegrees(2 * acos(min(1.0, abs(dot))))
    }
    private fun w(v: FloatArray): Double {
        if (v.size > 3) return v[3].toDouble()
        val s = 1.0 - v[0] * v[0] - v[1] * v[1] - v[2] * v[2]
        return if (s > 0) sqrt(s) else 0.0
    }
    private fun size(x: Float, y: Float, z: Float) = sqrt(x.toDouble() * x + y.toDouble() * y + z.toDouble() * z)

    /** Awake: whether a reading goes to the glass. q: the orientation now; sent: the last that went; lin: the jolt. */
    fun sends(q: FloatArray?, sent: FloatArray?, lin: FloatArray?): Boolean =
        (q != null && (sent == null || turned(q, sent) > SEND_DEG)) || (lin != null && size(lin[0], lin[1], lin[2]) > SHAKE)

    /** Asleep: whether the phone has turned far enough from where it fell asleep. */
    fun wakes(q: FloatArray, ref: FloatArray): Boolean = turned(q, ref) > WAKE_DEG

    /** From a wall-clock time, how long until just after the minute turns. */
    fun minuteWait(wallMs: Long): Long = 60_000L - Math.floorMod(wallMs, 60_000L) + 300L

    /**
     * After a frame, what the next one waits for. moving: something that needs every refresh (a ball off its rest, the
     * labels or a body's look fading). easing: something slow that ends by itself (an instrument's needle, a new rune).
     * loops: the card's breath and the needle's sway, which never end, so they run only while the pacer says to draw
     * (Pacer.drawing) and hold where they are otherwise.
     */
    fun next(moving: Boolean, easing: Boolean, loops: Boolean, drawing: Boolean): Next = when {
        moving -> Next.VSYNC
        easing || (loops && drawing) -> Next.SLOW
        else -> Next.NONE
    }
}

/*
 * The wallpaper's way of running, kept as a small machine: the engine tells it what happened and when (a clock that
 * only counts up, in milliseconds), and reads back the mode and whether to draw. It holds no Android object.
 */
class Pacer {
    var mode = Pace.Mode.OFF
        private set
    private var saver = false
    private var low = false
    private var lastSend = 0L
    private var holdUntil = 0L
    private var momentUntil = 0L

    /** Battery Saver or a low battery holds the glass frozen. */
    val held: Boolean get() = saver || low

    /** Whether frames may start now: awake, or within a moment (a minute's turn, a touch, a change) asleep or frozen. */
    fun drawing(now: Long): Boolean = mode == Pace.Mode.AWAKE || (mode != Pace.Mode.OFF && now < momentUntil)

    /** The wallpaper came into view or left it. */
    fun shown(on: Boolean, now: Long) {
        if (!on) { mode = Pace.Mode.OFF; momentUntil = 0L; holdUntil = 0L; return }
        if (mode != Pace.Mode.OFF) return
        if (held) freeze(now) else wake(now)
    }

    /** Battery Saver, and a battery low and not charging. Noted out of view too, for when the wallpaper comes back. */
    fun power(saver: Boolean, low: Boolean, now: Long) {
        this.saver = saver; this.low = low
        if (mode == Pace.Mode.OFF) return
        if (held) { if (mode != Pace.Mode.FROZEN) freeze(now) } else if (mode == Pace.Mode.FROZEN) wake(now)
    }

    /** A finger on the wallpaper: asleep it wakes; frozen it draws long enough for the labels to come and go. */
    fun touched(now: Long) {
        if (mode == Pace.Mode.OFF) return
        holdUntil = now + Pace.HOLD_MS
        if (mode == Pace.Mode.ASLEEP) wake(now) else if (mode == Pace.Mode.FROZEN) momentUntil = max(momentUntil, holdUntil)
    }

    /** Awake: a reading went to the glass. */
    fun sent(now: Long) { if (mode == Pace.Mode.AWAKE) lastSend = now }

    /** Awake, every FRAME_MS: still for SETTLE_MS and untouched, it sleeps. True if it just fell asleep. */
    fun tick(now: Long): Boolean {
        if (mode != Pace.Mode.AWAKE || now - lastSend <= Pace.SETTLE_MS || now <= holdUntil) return false
        mode = Pace.Mode.ASLEEP; momentUntil = 0L
        return true
    }

    /** Asleep: the phone turned past WAKE_DEG. */
    fun stirred(now: Long) { if (mode == Pace.Mode.ASLEEP) wake(now) }

    /** Asleep or frozen: a minute turned, or something the glass shows changed. Draw for a moment. */
    fun moment(now: Long) {
        if (mode == Pace.Mode.ASLEEP || mode == Pace.Mode.FROZEN) momentUntil = max(momentUntil, now + Pace.MOMENT_MS)
    }

    private fun wake(now: Long) { mode = Pace.Mode.AWAKE; lastSend = now; momentUntil = 0L }
    private fun freeze(now: Long) { mode = Pace.Mode.FROZEN; momentUntil = now + Pace.MOMENT_MS }   // a moment on the way in, so the glass isn't stale
}
