package com.rossgoodwin.glass.core.runes

import kotlin.math.abs
import kotlin.math.sqrt

/*
 * A rune on the move, as the page draws its runes dancing: one rune becoming another (RuneMorph.between), or a kept
 * rune going over its own lines like a pen with the whole rune showing faintly under it (RuneMorph.tracing), and one
 * frame of either at t from 0 to 1 (frame), as geometry the app can draw or as the page's SVG text (Frame.svg), which
 * is how the twin test checks it (twins/runedance.json). Ported from GlassCore's RuneMorph.swift.
 *
 * The page's way: each line of the new rune takes the nearest line of the old one, turned round if that brings its
 * ends closer, and glides there (overshooting a little and settling); a line with no partner near enough draws itself
 * out from one end, and an old one left over draws itself back in. The ring and the dot glide, or swell and shrink
 * where one side has none. While it moves a rune is drawn from plain lines with their meeting ends squared off.
 *
 * Ends: anything but round (mix too) moves with plain ends and a square dot; a trace's faint copy is the engine's own
 * drawing in the ends asked for.
 */
class RuneMorph private constructor(
    val layout: Layout, val lines: List<Line>, val ring: Mark?, val dot: Mark?, val ends: RuneEnds,
    /** A trace's rune, drawn faintly under the pen; null for a morph. */
    val traced: Rune?,
    /** The weight the trace's faint copy is drawn at (0 means the default, 6). */
    val weight: Double,
) {
    /** The page's dancing figures, for the app's own driving of the waves (KeyDance). */
    object Figures {
        /** How far above its recent level the low band has to jump to send a wave. */
        const val RISE = 0.1
        /** Cells a frame, at a quiet beat and at a full one, times the sound's energy. */
        const val SPEED_QUIET = 0.3; const val SPEED_LOUD = 1.1
        /** How much of a wave survives each cell, in a quiet passage and a loud one. */
        const val FADE_QUIET = 0.955; const val FADE_LOUD = 0.995
        /** A wave weaker than this has died. */
        const val LEAST = 0.18
        /** How far a move gets each frame (of t), by the sound's energy. */
        const val PACE_QUIET = 0.025; const val PACE_LOUD = 0.09
        /** How far a rune swells (a share of its size) and turns (degrees) as a wave passes, at full strength. */
        const val LIFT = 0.14
        const val TURN = 7.0
    }

    /** Where a rune's points sit in its 100-unit box, as the engine's drawing puts them, and the stroke's width. */
    class Layout(grid: RuneGrid, weight: Double) {
        val cols = grid.cols
        val step = 60.0 / maxOf(grid.cols - 1, grid.rows - 1)
        val x0 = 50 - step * (grid.cols - 1) / 2
        val y0 = 50 - step * (grid.rows - 1) / 2
        val width = (if (weight == 0.0) 6.0 else weight) * sqrt(step / 30)

        fun point(p: Int): RunePoint = if (p == Rune.CENTRE) RunePoint(50.0, 50.0) else RunePoint(x0 + (p % cols) * step, y0 + (p / cols) * step)
    }

    /** A line going from one place to another: its ends a and b, its bend c (a share of its length the middle is
     *  pushed aside, 0 straight), and p, how much of it is drawn (0 none, 1 all), at the start and at the end. */
    data class Line(val a0: RunePoint, val b0: RunePoint, val c0: Double, val p0: Double, val a1: RunePoint, val b1: RunePoint, val c1: Double, val p1: Double)

    /** The ring or the dot going from a to b, its size k (0 none, 1 full) from k0 to k1. */
    data class Mark(val a: RunePoint, val b: RunePoint, val k0: Double, val k1: Double)

    val isTrace: Boolean get() = traced != null

    /** A rune as lines that can move. */
    private class Shape(rune: Rune, weight: Double) {
        class L(val a: RunePoint, val b: RunePoint, val c: Double)
        val layout = Layout(rune.grid, weight)
        val lines = rune.strokes.map { s -> L(layout.point(s.from), layout.point(s.to), if (s.bend == 0) 0.0 else if (s.bend == 1) 0.42 else -0.42) }
        val ring = if (rune.ring >= 0) layout.point(rune.ring) else null
        val dot = if (rune.dot >= 0) layout.point(rune.dot) else null
    }

    /** One frame: what to draw, in the rune's 100-unit box. */
    data class Frame(
        val width: Double,
        /** Round caps on the lines (round ends); otherwise plain cut ends. */
        val round: Boolean,
        /** A trace's faint copy of the whole rune, to lay down at GHOST_ALPHA under the rest. */
        val ghost: RuneDrawing?,
        /** The lines, each a quadratic curve (the part drawn so far), stroked at width. */
        val strokes: List<RuneSegment>,
        /** Where two ends meet with plain ends: a square width across round each, filled. */
        val corners: List<RunePoint>,
        /** The ring: a circle stroked at width. */
        val ring: RuneRing?,
        val mark: RuneMark?,
    ) {
        /** As the page writes it, character for character. */
        val svg: String
            get() {
                val f = RuneDrawing::f
                val out = StringBuilder()
                if (ghost != null) out.append("<g opacity=\"0.22\">").append(ghost.svg).append("</g>")
                val cap = if (round) "round" else "butt"
                for (s in strokes) {
                    val q = s.control ?: s.start
                    out.append("<path d=\"M${f(s.start.x)} ${f(s.start.y)}Q${f(q.x)} ${f(q.y)} ${f(s.end.x)} ${f(s.end.y)}\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"${f(width)}\" stroke-linecap=\"$cap\"/>")
                }
                for (a in corners) out.append("<rect x=\"${f(a.x - width / 2)}\" y=\"${f(a.y - width / 2)}\" width=\"${f(width)}\" height=\"${f(width)}\" fill=\"currentColor\"/>")
                ring?.let { out.append("<circle cx=\"${f(it.centre.x)}\" cy=\"${f(it.centre.y)}\" r=\"${f(it.radius)}\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"${f(width)}\"/>") }
                out.append(RuneDrawing.markSvg(mark))
                return out.toString()
            }

        companion object {
            /** The strength the page draws a trace's faint copy at. */
            const val GHOST_ALPHA = 0.22
        }
    }

    /** The move at t (0 the start, 1 the end; outside that it stands at the nearer one). */
    fun frame(t: Double): Frame {
        val g = glide(t); val w = layout.width; val round = ends == RuneEnds.ROUND
        val strokes = ArrayList<RuneSegment>(); val meet = ArrayList<RunePoint>()
        val n = lines.size
        for ((k, m) in lines.withIndex()) {
            val p = if (isTrace) smooth((t - 0.55 * k / maxOf(1, n)) / 0.45)   // one line after another, like a pen
            else lerp(m.p0, m.p1, smooth(t))
            if (p <= 0.04) continue
            val a = lp(m.a0, m.a1, g); val b = lp(m.b0, m.b1, g); val c = lerp(m.c0, m.c1, g)
            val mx = (a.x + b.x) / 2; val my = (a.y + b.y) / 2
            val q = RunePoint(mx - (b.y - a.y) * c, my + (b.x - a.x) * c)
            // the part drawn so far, from the first end (de Casteljau)
            val q1 = lp(a, q, p); val e = lp(q1, lp(q, b, p), p)
            strokes.add(RuneSegment(a, q1, e))
            meet.add(a)
            if (p > 0.99) meet.add(b)
        }
        // where two ends meet, fill the corner, as the engine does
        val corners = ArrayList<RunePoint>()
        if (!round) for ((i, a) in meet.withIndex()) {
            var hit = false
            for (j in i + 1 until meet.size) if (dist(a, meet[j]) < w * 0.6) { hit = true; break }
            if (hit) corners.add(a)
        }
        var outRing: RuneRing? = null; var outMark: RuneMark? = null
        ring?.let { r ->
            val k = lerp(r.k0, r.k1, smooth(t)); val at = lp(r.a, r.b, g)
            if (k > 0.02) outRing = RuneRing(at, layout.step * 0.5 * k)
        }
        dot?.let { d ->
            val k = lerp(d.k0, d.k1, smooth(t)); val at = lp(d.a, d.b, g); val r = w * k
            if (k > 0.02) outMark = if (round) RuneMark.Disc(at, r * 1.05) else RuneMark.Square(RunePoint(at.x - r, at.y - r), r * 2)
        }
        return Frame(w, round, traced?.drawing(weight = weight, ends = ends), strokes, corners, outRing, outMark)
    }

    /** The frame at t as the page's SVG text. */
    fun svg(t: Double): String = frame(t).svg

    companion object {
        private fun dist(a: RunePoint, b: RunePoint) = abs(a.x - b.x) + abs(a.y - b.y)
        internal fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
        internal fun lp(a: RunePoint, b: RunePoint, t: Double) = RunePoint(lerp(a.x, b.x, t), lerp(a.y, b.y, t))

        /** Where the ends are at t: eases in, passes a little, settles. */
        fun glide(t0: Double): Double {
            var t = minOf(1.0, maxOf(0.0, t0))
            val s = 1.4
            t -= 1
            return t * t * ((s + 1) * t + s) + 1
        }

        /** How far a line has drawn itself out, or a mark grown, at t. */
        fun smooth(t0: Double): Double {
            val t = minOf(1.0, maxOf(0.0, t0))
            return t * t * (3 - 2 * t)
        }

        /** One rune becoming another (on the page, a rune and the engine's near relative of it, on the same grid). */
        fun between(from: Rune, to: Rune, weight: Double = 6.0, ends: RuneEnds = RuneEnds.SQUARE): RuneMorph {
            val A = Shape(from, weight); val B = Shape(to, weight)
            val free = A.lines.toMutableList(); val moves = ArrayList<Line>()
            for (t in B.lines) {
                var best = -1; var cost = 1e9; var flip = false
                for ((k, f) in free.withIndex()) {
                    val c1 = dist(f.a, t.a) + dist(f.b, t.b); val c2 = dist(f.a, t.b) + dist(f.b, t.a)
                    if (c1 < cost) { cost = c1; best = k; flip = false }
                    if (c2 < cost) { cost = c2; best = k; flip = true }
                }
                if (best >= 0 && cost < 3 * B.layout.step) {
                    val f = free.removeAt(best)
                    moves.add(Line(if (flip) f.b else f.a, if (flip) f.a else f.b, if (flip) -f.c else f.c, 1.0, t.a, t.b, t.c, 1.0))
                } else {
                    moves.add(Line(t.a, t.b, t.c, 0.0, t.a, t.b, t.c, 1.0))
                }
            }
            for (f in free) moves.add(Line(f.a, f.b, f.c, 1.0, f.a, f.b, f.c, 0.0))
            fun mark(m0: RunePoint?, m1: RunePoint?): Mark? {
                val a = m0 ?: m1 ?: return null; val b = m1 ?: m0 ?: return null
                return Mark(a, b, if (m0 == null) 0.0 else 1.0, if (m1 == null) 0.0 else 1.0)
            }
            return RuneMorph(B.layout, moves, mark(A.ring, B.ring), mark(A.dot, B.dot), ends, null, weight)
        }

        /** A kept rune going over its own lines, one after another, with the whole rune showing faintly under the pen. */
        fun tracing(rune: Rune, weight: Double = 6.0, ends: RuneEnds = RuneEnds.SQUARE): RuneMorph {
            val A = Shape(rune, weight)
            return RuneMorph(A.layout, A.lines.map { Line(it.a, it.b, it.c, 1.0, it.a, it.b, it.c, 1.0) },
                A.ring?.let { Mark(it, it, 1.0, 1.0) }, A.dot?.let { Mark(it, it, 1.0, 1.0) }, ends, rune, weight)
        }
    }
}
