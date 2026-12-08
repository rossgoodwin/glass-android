package com.rossgoodwin.glass.core.runes

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * A rune laid out as shapes inside a 100 by 100 box whose top left is (ox, oy), for the app to draw however it draws.
 * svg writes the same shapes as SVG text, character for character as the page writes them; that is how the twin test
 * checks the geometry (runes.json, "draw"). Ported from GlassCore's RuneDrawing.swift.
 *
 * ends: square (cut straight across), angled (cut on a slant, like a chisel), round, or mix. Square and angled strokes
 * come out as filled outlines: where a stroke meets another at a shared point, its end stops square and the corner
 * gets a filled joint, so corners close without a notch. Round strokes come out as a path to stroke with round caps
 * and joins.
 *
 * Mix: straight strokes angled, curves, the ring and the dot round, and the joints joined. Every stroke comes out as a
 * filled outline, as angled ones do; a curve's free end gets a round cap, and a point where a curve meets any other
 * stroke gets a round joint (a disc the stroke's width). Points where only straight strokes meet keep the angled
 * joint. The caps and round joints go in joints.
 */

data class RunePoint(val x: Double, val y: Double)

enum class RuneEnds(val raw: String) {
    SQUARE("square"), ANGLED("angled"), ROUND("round"), MIX("mix");

    companion object {
        fun of(s: String?): RuneEnds? = entries.firstOrNull { it.raw == s }
    }
}

/** One piece of a round-ended stroke: a line to end, or a quadratic curve through control. */
data class RuneSegment(val start: RunePoint, val control: RunePoint?, val end: RunePoint)

data class RuneRing(val centre: RunePoint, val radius: Double)

sealed class RuneMark {
    /** The dot, with round ends. */
    data class Disc(val centre: RunePoint, val radius: Double) : RuneMark()
    /** The dot, otherwise. */
    data class Square(val origin: RunePoint, val side: Double) : RuneMark()
}

data class RuneDrawing(
    /** The stroke weight after scaling to the grid's spacing. */
    val width: Double,
    val ends: RuneEnds,
    /** Square, angled and mixed ends: one closed outline per stroke, filled. */
    val outlines: List<List<RunePoint>> = emptyList(),
    /** Square, angled and mixed ends: one closed outline per shared point (and, mixed, per curve's free end), filled.
     *  Fill these separately from outlines: the two can wind in opposite directions and would cancel in one path. */
    val joints: List<List<RunePoint>> = emptyList(),
    /** Round ends: the strokes as one path, stroked at width with round caps and joins. */
    val segments: List<RuneSegment> = emptyList(),
    /** The ring: a circle stroked at width. */
    val ring: RuneRing? = null,
    val mark: RuneMark? = null,
) {
    /** As the page writes it. */
    val svg: String
        get() {
            val out = StringBuilder()
            if (ends == RuneEnds.ROUND) {
                val d = StringBuilder()
                for (s in segments) {
                    d.append("M").append(pt(s.start))
                    if (s.control != null) d.append("Q").append(pt(s.control)).append(" ").append(pt(s.end)) else d.append("L").append(pt(s.end))
                }
                out.append("<path d=\"$d\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"${f(width)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>")
            } else {
                out.append("<path d=\"${closed(outlines)}\" fill=\"currentColor\"/>")
                if (joints.isNotEmpty()) out.append("<path d=\"${closed(joints)}\" fill=\"currentColor\"/>")
            }
            ring?.let { out.append("<circle cx=\"${f(it.centre.x)}\" cy=\"${f(it.centre.y)}\" r=\"${f(it.radius)}\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"${f(width)}\"/>") }
            out.append(markSvg(mark))
            return out.toString()
        }

    companion object {
        /** A number as the page prints it: rounded to hundredths (halves up), shortest form, no ".0", no "-0". */
        fun f(v: Double): String {
            val x = v * 100
            var r = floor(x)
            if (x - r >= 0.5) r += 1
            val y = r / 100
            if (y == 0.0) return "0"
            if (y == Math.rint(y) && abs(y) < 1e15) return y.toLong().toString()
            return y.toString()
        }

        private fun pt(p: RunePoint) = f(p.x) + " " + f(p.y)
        private fun closed(list: List<List<RunePoint>>) = list.joinToString("") { "M" + it.joinToString("L") { p -> pt(p) } + "Z" }

        internal fun markSvg(mark: RuneMark?): String = when (mark) {
            is RuneMark.Disc -> "<circle cx=\"${f(mark.centre.x)}\" cy=\"${f(mark.centre.y)}\" r=\"${f(mark.radius)}\" fill=\"currentColor\"/>"
            is RuneMark.Square -> "<rect x=\"${f(mark.origin.x)}\" y=\"${f(mark.origin.y)}\" width=\"${f(mark.side)}\" height=\"${f(mark.side)}\" fill=\"currentColor\"/>"
            null -> ""
        }

        private val SLANT = tan(38 * Math.PI / 180)

        /** Monotone chain convex hull. */
        private fun hull(pts: List<RunePoint>): List<RunePoint> {
            val p = pts.sortedWith(compareBy({ it.x }, { it.y }))   // stable
            fun cr(o: RunePoint, a: RunePoint, b: RunePoint) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
            val lo = ArrayList<RunePoint>(); val hi = ArrayList<RunePoint>()
            for (q in p) {
                while (lo.size > 1 && cr(lo[lo.size - 2], lo[lo.size - 1], q) <= 0) lo.removeAt(lo.size - 1)
                lo.add(q)
            }
            for (q in p.asReversed()) {
                while (hi.size > 1 && cr(hi[hi.size - 2], hi[hi.size - 1], q) <= 0) hi.removeAt(hi.size - 1)
                hi.add(q)
            }
            return lo.dropLast(1) + hi.dropLast(1)
        }

        private class Joint(val a: RunePoint, val b: RunePoint, val dir: RunePoint)

        /** The rune as shapes. weight 0 means the default, 6. */
        fun of(rune: Rune, weight: Double = 6.0, ox: Double = 0.0, oy: Double = 0.0, ends: RuneEnds = RuneEnds.SQUARE): RuneDrawing {
            val grid = rune.grid; val cols = grid.cols; val rows = grid.rows
            val step = 60.0 / maxOf(cols - 1, rows - 1)
            val x0 = ox + 50 - step * (cols - 1) / 2; val y0 = oy + 50 - step * (rows - 1) / 2
            val w = (if (weight == 0.0) 6.0 else weight) * sqrt(step / 30); val h = w / 2
            fun at(p: Int) = RunePoint(x0 + grid.x(p) * step, y0 + grid.y(p) * step)
            fun control(s: RuneStroke, a: RunePoint, b: RunePoint): RunePoint {
                val side = if (s.bend == 1) 1.0 else -1.0; val mx = (a.x + b.x) / 2; val my = (a.y + b.y) / 2
                return RunePoint(mx - (b.y - a.y) * 0.42 * side, my + (b.x - a.x) * 0.42 * side)
            }
            val outlines = ArrayList<List<RunePoint>>(); val outJoints = ArrayList<List<RunePoint>>(); val segments = ArrayList<RuneSegment>()

            if (ends == RuneEnds.ROUND) {
                for (s in rune.strokes) {
                    val a = at(s.from); val b = at(s.to)
                    segments.add(RuneSegment(a, if (s.bend == 0) null else control(s, a, b), b))
                }
            } else {
                val degree = HashMap<Int, Int>(); val curvy = HashSet<Int>()
                for (s in rune.strokes) {
                    degree[s.from] = (degree[s.from] ?: 0) + 1
                    degree[s.to] = (degree[s.to] ?: 0) + 1
                    if (ends == RuneEnds.MIX && s.bend != 0) { curvy.add(s.from); curvy.add(s.to) }
                }
                val slant = if (ends == RuneEnds.ANGLED || ends == RuneEnds.MIX) SLANT else 0.0
                /** A disc the stroke's width round p, wound as the hull winds the joints. */
                fun disc(p: RunePoint) = hull((0 until 24).map { k -> val a = k / 24.0 * 2 * Math.PI; RunePoint(p.x + h * cos(a), p.y + h * sin(a)) })
                val caps = ArrayList<List<RunePoint>>()
                val joints = java.util.TreeMap<Int, MutableList<Joint>>()
                fun unit(p: RunePoint, q: RunePoint): RunePoint {
                    val dx = q.x - p.x; val dy = q.y - p.y; val l = sqrt(dx * dx + dy * dy)
                    val ll = if (l == 0.0) 1.0 else l
                    return RunePoint(dx / ll, dy / ll)
                }
                for (s in rune.strokes) {
                    val a = at(s.from); val b = at(s.to)
                    var pts = listOf(a, b)
                    if (s.bend != 0) {      // sample the curve
                        val c = control(s, a, b)
                        pts = (0..16).map { i ->
                            val t = i / 16.0; val u = 1 - t
                            RunePoint(u * u * a.x + 2 * u * t * c.x + t * t * b.x, u * u * a.y + 2 * u * t * c.y + t * t * b.y)
                        }
                    }
                    val n = pts.size
                    val left = ArrayList<RunePoint>(); val right = ArrayList<RunePoint>()
                    for (i in 0 until n) {
                        val u1 = unit(pts[maxOf(0, i - 1)], pts[minOf(n - 1, maxOf(1, i))])
                        val u2 = unit(pts[minOf(n - 2, i)], pts[minOf(n - 1, i + 1)])
                        val ux = u1.x + u2.x; val uy = u1.y + u2.y; val l0 = sqrt(ux * ux + uy * uy)
                        val l = if (l0 == 0.0) 1.0 else l0
                        val nx = -uy / l; val ny = ux / l
                        left.add(RunePoint(pts[i].x + nx * h, pts[i].y + ny * h))
                        right.add(RunePoint(pts[i].x - nx * h, pts[i].y - ny * h))
                    }
                    // the two ends: a free end is cut (straight or on a slant); a joined end stops square and gets a joint
                    val endJ = intArrayOf(0, n - 1); val endOut = arrayOf(unit(pts[1], pts[0]), unit(pts[n - 2], pts[n - 1])); val endP = intArrayOf(s.from, s.to)
                    for (k in 0..1) {
                        val j = endJ[k]; val o = endOut[k]
                        if ((degree[endP[k]] ?: 0) > 1) {
                            joints.getOrPut(endP[k]) { ArrayList() }.add(Joint(left[j], right[j], RunePoint(-o.x, -o.y)))
                        } else if (ends == RuneEnds.MIX && s.bend != 0) {
                            caps.add(disc(pts[j]))      // a curve's free end, round
                        } else if (slant != 0.0) {
                            val sign = if (k == 0) 1.0 else -1.0   // the same slant at both ends: one chisel stroke
                            left[j] = RunePoint(left[j].x + o.x * h * slant * sign, left[j].y + o.y * h * slant * sign)
                            right[j] = RunePoint(right[j].x - o.x * h * slant * sign, right[j].y - o.y * h * slant * sign)
                        }
                    }
                    outlines.add(left + right.asReversed())
                }
                // joints: two strokes meeting wider than 60 degrees get a mitred corner; sharper angles and three-way
                // meetings get the corners joined flat, so nothing pokes out past the point
                for ((key, list) in joints) {
                    val v = at(key)
                    if (key in curvy) { outJoints.add(disc(v)); continue }   // mixed: a curve meets here, joined round
                    val pts = arrayListOf(v)
                    for (e in list) { pts.add(e.a); pts.add(e.b) }
                    if (list.size == 2) {
                        val A = list[0]; val B = list[1]; val cos = A.dir.x * B.dir.x + A.dir.y * B.dir.y
                        if (cos < 0.5) {
                            val oa = if ((A.a.x - v.x) * B.dir.x + (A.a.y - v.y) * B.dir.y < 0) A.a else A.b
                            val ob = if ((B.a.x - v.x) * A.dir.x + (B.a.y - v.y) * A.dir.y < 0) B.a else B.b
                            val den = A.dir.x * B.dir.y - A.dir.y * B.dir.x
                            if (abs(den) > 1e-6) {
                                val t = ((ob.x - oa.x) * B.dir.y - (ob.y - oa.y) * B.dir.x) / den
                                pts.add(RunePoint(oa.x + A.dir.x * t, oa.y + A.dir.y * t))
                            }
                        }
                    }
                    outJoints.add(hull(pts))
                }
                outJoints.addAll(caps)
            }
            val ring = if (rune.ring >= 0) RuneRing(if (rune.ring == Rune.CENTRE) RunePoint(ox + 50, oy + 50) else at(rune.ring), step * 0.5) else null
            val mark = if (rune.dot >= 0) {
                val p = at(rune.dot)
                if (ends == RuneEnds.ROUND || ends == RuneEnds.MIX) RuneMark.Disc(p, w * 1.05) else RuneMark.Square(RunePoint(p.x - w, p.y - w), w * 2)
            } else null
            return RuneDrawing(w, ends, outlines, outJoints, segments, ring, mark)
        }
    }
}

fun Rune.drawing(weight: Double = 6.0, ox: Double = 0.0, oy: Double = 0.0, ends: RuneEnds = RuneEnds.SQUARE): RuneDrawing =
    RuneDrawing.of(this, weight, ox, oy, ends)
