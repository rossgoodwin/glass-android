package com.rossgoodwin.glass.core.lines

import kotlin.math.abs
import kotlin.math.floor

// Lines: the dancing's arithmetic, ported from the iOS app's GlassCore, which ported it from the page's dance: its
// sample(), mediaTime() and now(), under their names and in their order. The twin (dance.json) holds every frame here
// to what the page's dance gave.
//
// How it follows a song: it doesn't listen. A song's figures (Bands) are three numbers, low, middle and high, for
// every 25th of a second of it, worked out before it plays; this looks up the frame the player has reached. While a
// song plays it alone moves the frame: it takes over across RISE seconds and hands back across FALL, the only seconds
// both have a share, and a beat arrives over ATTACK. With the switch off nothing dances. With no song, `room` is the
// user's own sound, which moves the frame while no song has it and stands by while one does.
//
// Left out, as the page's own browser work: which players count, the fetch of a bands file, the note under the
// player, the switch's words, and reduced motion (the caller's, which says whether to ask at all). Kept from the
// page: the gain, and the player's rate.
class LinesDance {
    /**
     * A song's figures, as the page's tool writes them: a version byte (1), frames a second, then low, middle and
     * high for each frame, a byte each. The bytes are unsigned (Swift's UInt8): read here with `and 0xff`.
     */
    class Bands(val d: ByteArray) {
        val ok: Boolean = d.size >= 5 && d[0].toInt() == 1 && d[1].toInt() != 0
        val fps: Int = if (d.size > 1) d[1].toInt() and 0xff else 0
        val n: Int = if (d.size >= 2) (d.size - 2) / 3 else 0
        internal fun at(i: Int, k: Int): Double = (d[2 + 3 * i + k].toInt() and 0xff).toDouble()
    }

    /** The player, as the page reads its element: the song's figures, where it has got to (s), and its state. */
    class Playing(val bands: Bands, var currentTime: Double = 0.0) {
        var paused = false
        var ended = false
        var seeking = false
        /** The player's rate; 0 reads as 1, as on the page. */
        var rate = 1.0
    }

    companion object {
        /** Seconds for the song to take the frame over, and to hand it back. */
        const val RISE = 1.6
        const val FALL = 0.9
        /** Seconds for a beat to arrive. */
        const val ATTACK = 0.06

        // Swift's max and min, as its standard library writes them: with a NaN they give another answer than
        // kotlin.math's (max(0, NaN) is 0 there), so the comparisons are kept as they are.
        private fun mx(x: Double, y: Double): Double = if (y >= x) y else x
        private fun mn(x: Double, y: Double): Double = if (y < x) y else x
    }

    /** The one song that plays (the page keeps a list of players and dances to the last that plays). */
    var playing: Playing? = null
        private set
    /** The Dancing switch: false and nothing dances. */
    var allowed: () -> Boolean = { true }
    /** The page's gain, 0 to 1 (NaN reads as 1): scales the three bands for everything that asks. */
    var gain = 1.0
    /**
     * The user's own sound (the page's microphone reader), or null. `held` says a song has the frame: the sound
     * keeps being read and goes unused, and its own hand-over starts again once the song lets go.
     */
    var room: ((held: Boolean) -> LinesPrint.Song?)? = null

    internal var depth = 0.0
    private var holdB = 0.0
    private var holdM = 0.0
    private var holdH = 0.0
    internal var out: LinesPrint.Song? = null
    internal var at = 0.0
    /** Swift's (el, m, t) tuple: the player, its time and the clock's when the two were last in line. */
    private class Anchor(val el: Playing, val m: Double, val t: Double)
    private var anchor: Anchor? = null

    // ---- the players: started() and stopped() (play, playing; pause, ended, emptied). Each drops the clock's anchor.
    fun started(el: Playing) { playing = el; anchor = null }
    fun stopped(el: Playing) { if (playing === el) playing = null; anchor = null }

    internal fun current(): Playing? {
        val el = playing ?: return null
        return if (el.bands.ok && !el.paused && !el.ended) el else null
    }

    // Where the player has got to. A player may report the time in coarse steps, so between reports the clock
    // runs on by itself, and falls back in line whenever the two part by more than a third of a second.
    internal fun mediaTime(el: Playing, t: Double): Double {
        val ct = el.currentTime
        val a = anchor
        if (a == null || a.el !== el || el.seeking) { anchor = Anchor(el, ct, t); return ct }
        val guess = a.m + (t - a.t) / 1000 * (if (el.rate != 0.0 && !el.rate.isNaN()) el.rate else 1.0)
        if (abs(guess - ct) > 0.33) { anchor = Anchor(el, ct, t); return ct }
        return guess
    }

    /** The three bands at the frame the player has reached: a DoubleArray of low, middle, high (Swift's (b, m, h)). */
    internal fun sample(el: Playing, t: Double): DoubleArray {
        val B = el.bands
        val x = mx(0.0, mediaTime(el, t) * B.fps.toDouble())
        // past the Int's range Swift would stop; here the frame is the last one
        val i = minOf(B.n - 1, floor(x).toInt())
        val j = minOf(B.n - 1, i + 1)
        val u = x - floor(x)
        fun v(k: Int): Double = (B.at(i, k) * (1 - u) + B.at(j, k) * u) / 255
        return doubleArrayOf(v(0), v(1), v(2))
    }

    /**
     * The song's share and its three bands this frame, or null when nothing dances. `t` is a clock in
     * milliseconds (the page's own clock).
     */
    fun now(t: Double): LinesPrint.Song? {
        if (at != 0.0 && t - at < 8) return out                 // several things ask in one frame
        val real = if (at != 0.0) (t - at) / 1000 else 0.016
        val dt = mn(0.1, real)
        at = t
        val c = current()
        val want = c != null && allowed()
        // The way down runs on the time that really passed (a frame left undrawn still counts).
        depth = mx(0.0, mn(1.0, depth + (if (want) dt / RISE else -real / FALL)))
        if (c != null) {                                         // once the song stops, its last figures fade with the depth
            // A beat arrives over ATTACK, so nothing jumps; the way down rings off slowly in the figures themselves.
            val raw = sample(c, t)
            val k = mn(1.0, dt / ATTACK)
            holdB = if (raw[0] > holdB) holdB + (raw[0] - holdB) * k else raw[0]
            holdM = if (raw[1] > holdM) holdM + (raw[1] - holdM) * k else raw[1]
            holdH = if (raw[2] > holdH) holdH + (raw[2] - holdH) * k else raw[2]
        }
        val x = if (gain.isNaN()) 1.0 else mx(0.0, mn(1.0, gain))
        // While a song has the frame the user's sound stands by. It is heard only where the switch allows
        // (the page asks the switch first), so with the switch off nothing dances at all.
        val r = room
        val listening = r != null && allowed()
        if (depth > 0 && listening) r?.invoke(true)
        if (depth <= 0) {
            // No song: the user's own sound, if any, moves the frame, through its own hand-over.
            out = (if (listening) r?.invoke(false) else null)?.let { LinesPrint.Song(g = it.g, b = it.b * x, m = it.m * x, h = it.h * x) }
            return out
        }
        val g = depth * depth * (3 - 2 * depth)
        out = LinesPrint.Song(g = g, b = holdB * g * x, m = holdM * g * x, h = holdH * g * x)   // g: how far the song has taken over
        return out
    }

    /** Whether a song has the frame, or is about to (for what keeps drawing through a silence). */
    fun on(): Boolean = depth > 0 || (current() != null && allowed())
}
