package com.rossgoodwin.glass.core.lines

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

// The field: thin moving patterns for the back of a picture, ported from the iOS app's GlassCore (which follows the
// page's field engine line for line). Each pattern takes a size, a count and a clock and gives back SVG path data,
// the faintest items first, for the screen to draw at whatever strengths it likes.
//
// Every rule is bounded: a tangent or a division that runs off to infinity is clamped or skipped, so nothing here
// can hand a screen a NaN.
object LinesField {
    const val TAU = 6.2832
    const val PER = 13

    /**
     * What a pattern is asked for. A zero means "not given", as the page's `||` reads a missing field: bands falls
     * back to the pattern's own count, rows to n, r to the default radius.
     */
    data class O(
        var W: Double, var H: Double, var n: Double = 0.0, var T: Double = 0.0, var size: Double = 0.0, var bands: Int = 0,
        var path: String = "", var scroll: Double = 0.0, var rows: Double = 0.0, var r: Double = 0.0, var frac: Double = 0.0,
    )
    data class Fam(val i: Double, val j: Double, val k: Double)
    data class Arc(val cx: Double, val cy: Double, val r: Double, val i: Double, val k: Double)

    // Swift's min and max of two doubles, which keep the first when neither is smaller (NaN, or zeros of two signs)
    private fun smin(x: Double, y: Double): Double = if (y < x) y else x
    private fun smax(x: Double, y: Double): Double = if (y >= x) y else x

    fun clamp(v: Double, a: Double, b: Double): Double = if (v < a) a else if (v > b) b else v
    fun f1(v: Double): String = LinesJs.num(v, 1)
    private fun fin(v: Double): Boolean = v.isFinite()
    fun fam(p: Double, T: Double): Fam {
        var i = LinesJs.cos(p)
        if (i > -1e-4 && i < 1e-4) i = 1e-4
        return Fam(i = i, j = LinesJs.tan(T / i), k = LinesJs.sin(T * i))
    }
    private fun strings(o: O, dflt: Int): Array<StringBuilder> {
        val n = if (o.bands != 0) o.bands else if (dflt != 0) dflt else 1
        return Array(n) { StringBuilder() }
    }
    private fun put(d: Array<StringBuilder>, q: Double, s: String) {
        d[clamp(floor(q * d.size.toDouble()), 0.0, (d.size - 1).toDouble()).toInt()].append(s)
    }
    private fun done(d: Array<StringBuilder>): List<String> = d.map { it.toString() }
    private fun rect(x: Double, y: Double, w: Double, h: Double): String =
        "M" + f1(x) + " " + f1(y) + "h" + f1(w) + "v" + f1(h) + "h" + f1(-w) + "z"
    private fun count(o: O): Int = if (o.n.isNaN()) 0 else smax(0.0, floor(o.n)).toInt()

    /** Where arc number p sits and how big it is: a screen can ride something on the centre of an arc it isn't drawing. */
    fun arcAt(p: Int, o: O): Arc {
        val f = fam(p.toDouble(), o.T); val m = smin(o.W, o.H); val size = o.size
        val r = smin(abs(f.j) * m * (0.03 + 0.2 * size), m * (0.3 + 1.1 * size))
        return Arc(cx = o.W / 2 + o.W / 2 * f.k * 0.92, cy = o.H / 2 + o.H / 2 * f.i * 0.84, r = if (fin(r)) r else 0.0, i = f.i, k = f.k)
    }
    fun arcs(o: O): List<String> {
        val d = strings(o, 4)
        val N = count(o)
        for (p in 1..N) {
            val a = arcAt(p, o)
            if (!(a.r > 1.2)) continue
            val a0 = 3 * a.i
            var sweep = (3 * a.k - a0) % TAU
            if (sweep < 0) sweep += TAU
            if (sweep < 0.02) continue
            put(d, abs(a.i), "M" + f1(a.cx + a.r * LinesJs.cos(a0)) + " " + f1(a.cy + a.r * LinesJs.sin(a0)) + "A" + f1(a.r) + " "
                + f1(a.r) + " 0 " + (if (sweep > TAU / 2) "1" else "0") + " 1 "
                + f1(a.cx + a.r * LinesJs.cos(a0 + sweep)) + " " + f1(a.cy + a.r * LinesJs.sin(a0 + sweep)))
        }
        return done(d)
    }
    fun motes(o: O): List<String> {
        val d = strings(o, 3)
        val N = count(o); val m = smin(o.W, o.H); val u = m * 0.012; val mx = m * (0.05 + 0.12 * o.size)
        for (q in 0 until N) {
            val f = fam((201 + q).toDouble(), o.T)
            var w = f.j / f.k * u; var h = f.j / f.i * u
            if (!fin(w) || !fin(h)) continue
            w = clamp(w, -mx, mx); h = clamp(h, -mx, mx)
            if (abs(w) < 0.6 && abs(h) < 0.6) continue
            put(d, abs(f.i), rect(o.W / 2 + o.W / 2 * f.k * 0.92, o.H / 2 + o.H / 2 * f.i * 0.84, w, h))
        }
        return done(d)
    }
    fun flares(o: O): List<String> {
        val d = strings(o, 3)
        val N = count(o); val m = smin(o.W, o.H); val u = m * (0.02 + 0.03 * o.size)
        for (q in 0 until N) {
            val f = fam((601 + q).toDouble(), o.T)
            if (!fin(f.j) || abs(f.j) < 1e-4 || abs(f.k) < 1e-4) continue
            val x = o.W / 2 + o.W * 0.3 * f.j
            if (x < -20 || x > o.W + 20) continue
            val w = LinesJs.tan(f.k / f.j); val h = LinesJs.tan(f.j / f.k)
            if (!fin(w) || !fin(h)) continue
            put(d, abs(f.k), rect(x, o.H / 2 + o.H / 2 * 0.9 * f.k, u * clamp(w, -5.0, 5.0), u * clamp(h, -5.0, 5.0)))
        }
        return done(d)
    }
    fun bars(o: O): List<String> {
        val d = strings(o, 3)
        val N = count(o); val m = smin(o.W, o.H); val unit = m * (0.02 + 0.05 * o.size); val mx = o.H * 0.42
        for (q in 0 until N) {
            var i = LinesJs.cos((401 + q).toDouble())
            if (i > -1e-4 && i < 1e-4) i = 1e-4
            put(d, abs(i), "M" + f1(o.W / 2 + o.W / 2 * 0.94 * LinesJs.sin(o.T * i)) + " " + f1(o.H / 2 + o.H / 2 * 0.88 * i)
                + "v" + f1(clamp(unit / i, -mx, mx)))
        }
        return done(d)
    }

    /** The lattice's cells (a Triple: across, down, how far out), from the middle outward, so a small count makes a small grid. */
    internal val CELL: List<Triple<Double, Double, Double>> = run {
        val c = ArrayList<Triple<Double, Double, Double>>()
        for (ca in -4..4) for (cb in -3..3) c.add(Triple(ca.toDouble(), cb.toDouble(), (ca * ca).toDouble() * 0.55 + (cb * cb).toDouble()))
        c.sortedWith(compareBy({ it.third }, { it.first }, { it.second }))
    }
    val CELLS: Int get() = CELL.size
    fun lattice(o: O): List<String> {
        val d = strings(o, 3)
        val N = minOf(count(o), CELL.size); val s = smin(o.W / 9.5, o.H / 7.5); val breath = 0.1 + 0.5 * o.size; val far = CELL[CELL.size - 1].third
        for (q in 0 until N) {
            val a = CELL[q].first; val b = CELL[q].second
            val x = o.W / 2 + s * a * (1 - breath * (1 - LinesJs.cos((abs(b) + 1) * o.T)))
            val y = o.H / 2 + s * b * (1 - breath * (1 - LinesJs.cos((abs(a) + 1) * o.T * 0.8 + 1)))
            val w = s * 0.14 * LinesJs.sin(a * o.T * 2 + b + 1); val h = s * 0.14 * LinesJs.cos(o.T * 2 + a)
            put(d, 1 - CELL[q].third / (far + 1), rect(x - w / 2, y - h / 2, w, h))
        }
        return done(d)
    }
    fun burst(o: O): List<String> {
        val d = strings(o, 3)
        val N = count(o); val g = ceil(sqrt(N.toDouble())).toInt(); val m = smin(o.W, o.H); val u = m * (0.04 + 0.05 * o.size)
        var made = 0
        for (a in 1..g) {
            var b = 1
            while (b <= g && made < N) {
                made += 1
                val p = LinesJs.cos(a.toDouble()); val q = LinesJs.sin(p * b.toDouble()); val y = LinesJs.tan(o.T * q * p)
                if (fin(y) && abs(y) <= 1.25) {
                    val w = u * y * p; val h = -u * y * q
                    if (!(abs(w) < 0.5 && abs(h) < 0.5)) {
                        put(d, 1 - abs(y) / 1.25, rect(o.W / 2 + o.W / 2 * y * LinesJs.cos(a.toDouble()) * LinesJs.cos(a.toDouble()),
                                                       o.H / 2 + o.H / 2 * q * y * LinesJs.sin(b.toDouble()), w, h))
                    }
                }
                b += 1
            }
        }
        return done(d)
    }

    /** o.path is a string of a's and b's, o.scroll how far the rows have fallen, o.rows how many places there are for a row. */
    fun fall(o: O): List<String> {
        val d = strings(o, 1)
        val N = count(o); val path = o.path.toByteArray(Charsets.UTF_8); val rows = smax(if (o.rows != 0.0) o.rows else N.toDouble(), 1.0)
        val m = smin(o.W, o.H); val s = m * 0.014; val span = o.H + 6 * s; val gap = span / rows
        if (path.isEmpty()) return done(d)
        for (r in 0 until N) {
            val y = ((gap * r.toDouble() + o.scroll) % span + span) % span - 3 * s
            val start = r * PER % path.size
            var c = 0
            while (c < PER && start + c < path.size) {
                val x = o.W * (0.1 + 0.8 * (c.toDouble() + 0.5) / PER.toDouble()); val left = path[start + c] == 'a'.code.toByte()
                d[0].append("M" + f1(if (left) x - s else x + s) + " " + f1(y - s) + "l" + f1(if (left) 2 * s else -2 * s) + " " + f1(2 * s))
                c += 1
            }
        }
        return done(d)
    }
    fun pulse(t: Double): Double {
        val v = abs(LinesJs.sin(LinesJs.tan(t)))
        return if (fin(v)) v else 0.0
    }
    fun pie(o: O): String {
        val cx = o.W / 2; val cy = o.H / 2; val R = if (o.r != 0.0 && !o.r.isNaN()) o.r else smin(o.W, o.H) * 0.46; val frac = o.frac
        val top = f1(cx) + " " + f1(cy - R); val A = "A" + f1(R) + " " + f1(R) + " 0 "
        if (!(frac > 0)) return ""
        if (frac >= 1) return "M" + top + A + "1 1 " + f1(cx) + " " + f1(cy + R) + A + "1 1 " + top + "L" + f1(cx) + " " + f1(cy)
        val a = frac * TAU
        return "M" + f1(cx) + " " + f1(cy) + "L" + top + A + (if (frac > 0.5) "1" else "0") + " 1 " + f1(cx + R * LinesJs.sin(a)) + " " +
            f1(cy - R * LinesJs.cos(a)) + "Z"
    }
    val PATTERNS: List<String> = listOf("arcs", "motes", "flares", "bars", "lattice", "burst", "fall")
}
