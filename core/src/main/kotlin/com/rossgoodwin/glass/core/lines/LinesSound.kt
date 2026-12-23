package com.rossgoodwin.glass.core.lines

// Lines: what the dancing hears, ported from the iOS app's GlassCore. LinesDance is the page's dance, its arithmetic;
// this is what feeds it, the part the page leaves to its players and to its microphone reader:
//
//   LinesSound   the song: the piece that Listen plays, named and placed each frame, its figures from the piece's
//                bands file, as the page's player hands the dance a song with play, pause and ended. A piece that
//                follows another is a new song, as on the page.
//   LinesRoom    the user's own sound: Listen's microphone, as Glass already hears it, handed over to the frame as
//                the page's microphone reader hands the page the visitor's sound: it takes the frame across RISE once
//                a sound counts, holds through HOLD seconds of nothing, and hands back across FALL; a beat arrives
//                over ATTACK. While a song has the frame it stands by (`held`).
//
// The room takes Glass's low band as the page's low, the louder of the two middles as its middle, and the highs as
// its high.

/** Feeds LinesDance from the piece Listen plays and from the room. One per Lines screen. */
class LinesSound(
    /** A piece's figures by its name (its bands file), or null when it has none: that piece plays and nothing dances. */
    internal val bands: (String) -> LinesDance.Bands?,
) {
    /** The player as it stands: Swift's (name, time) tuple. The piece and how far into it, in seconds. */
    data class Now(val name: String, val time: Double)

    val dance = LinesDance()
    private val cache = HashMap<String, LinesDance.Bands?>()
    private var el: LinesDance.Playing? = null
    var piece: String? = null
        private set

    /**
     * The player as it stands this frame: the piece and how far into it (seconds), or null when nothing plays
     * (Listen off, on the microphone, paused, between pieces). A new piece, or one coming back after nothing, is the
     * page's play; nothing after a piece is its pause or ended.
     */
    fun player(now: Now?) {
        if (now == null) {
            val e = el
            if (e != null) { e.paused = true; dance.stopped(e); el = null; piece = null }
            return
        }
        if (piece == now.name) { el?.currentTime = now.time; return }
        el?.let { e -> e.ended = true; dance.stopped(e) }
        piece = now.name
        if (!cache.containsKey(now.name)) cache[now.name] = bands(now.name)
        val B = cache[now.name]
        if (B == null) { el = null; return }
        val e = LinesDance.Playing(bands = B, currentTime = now.time)
        el = e
        dance.started(e)
    }

    /** The frame's share and bands at `t` (ms), or null. */
    fun now(t: Double): LinesPrint.Song? = dance.now(t)
}

/**
 * The page's microphone reader, its now(): the user's own sound handed to the frame while no song has it. `reading`
 * gives the ear's four figures (boosted, lifted and gated as the graph gets them) and its gate, or null while Listen
 * isn't hearing the microphone.
 */
class LinesRoom(var reading: () -> Reading?) {
    /** What the ear gives: Swift's (figures, gate) tuple. */
    data class Reading(val figures: List<Double>, val gate: Double)

    companion object {
        const val RISE = 0.8
        const val FALL = 0.9
        const val HOLD = 2.0
        const val ATTACK = 0.06
        const val FRAME = 0.04

        /** Glass's four bands as the page's three: the lows, the louder middle, the highs. */
        fun three(f: List<Double>): List<Double> {
            if (f.size < 4) return listOf(0.0, 0.0, 0.0)
            return listOf(f[0], mx(f[1], f[2]), f[3])
        }

        // Swift's max and min, as its standard library writes them (they part from kotlin.math's on a NaN).
        private fun mx(x: Double, y: Double): Double = if (y >= x) y else x
        private fun mn(x: Double, y: Double): Double = if (y < x) y else x
    }

    internal var depth = 0.0
    internal var at = 0.0
    internal var read = 0.0
    internal var heardAt = -1e9
    internal val hold = doubleArrayOf(0.0, 0.0, 0.0)
    internal var out: LinesPrint.Song? = null

    /**
     * `held`: a song has the frame; the room keeps reading, gives nothing back, and its own hand-over starts
     * again from nothing. `t`: the clock in ms.
     */
    fun now(t: Double, held: Boolean): LinesPrint.Song? {
        val r = reading()
        if (r == null) { depth = 0.0; out = null; at = 0.0; return null }
        if (held) { depth = 0.0; out = null }
        if (!held && at != 0.0 && t - at < 8) return out
        val dt = if (at != 0.0) mn(0.1, (t - at) / 1000) else 0.016
        at = t
        if (t - read >= FRAME * 1000 - 4) {
            val rt = if (read != 0.0) mn(0.2, (t - read) / 1000) else FRAME
            read = t
            val raw = three(r.figures)
            // once a sound has counted, a gate a little less open still counts
            if (r.gate > (if (t - heardAt < HOLD * 1000) 0.1 else 0.2)) heardAt = t
            val k = mn(1.0, rt / ATTACK)
            for (j in 0 until 3) hold[j] = if (raw[j] > hold[j]) hold[j] + (raw[j] - hold[j]) * k else raw[j]
        }
        if (held) return null
        depth = mx(0.0, mn(1.0, depth + (if (t - heardAt < HOLD * 1000) dt / RISE else -dt / FALL)))
        if (depth <= 0) { out = null; return null }
        val g = depth * depth * (3 - 2 * depth)
        out = LinesPrint.Song(g = g, b = hold[0] * g, m = hold[1] * g, h = hold[2] * g)
        return out
    }
}
