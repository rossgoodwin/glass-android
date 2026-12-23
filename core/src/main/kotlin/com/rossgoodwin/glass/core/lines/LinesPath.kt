package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.PathEl
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

// Lines: reading the page's SVG into the core's drawing types, ported from the iOS app's GlassCore.
//   read(d)        an SVG path's d into a GPath: every command, absolute and relative, with the implicit repeats; arcs
//                  as cubic Beziers, a sixteenth of a turn each (SVG 1.1, F.6.5: endpoint to centre, radii scaled up
//                  when too small); quadratics raised to cubics. Like a browser, it draws what it read up to the
//                  first error.
//   bounds(p)      the tight bounding box of a path's geometry (curves' extremes, not their control points): the box
//                  CSS's transform-box: fill-box turns and scales the pictures' parts about.
//   transform(s)   an SVG transform attribute (translate, rotate with or without a centre, scale) as an Affine.
//   dashed(...)    a stroke's dashes cut out as geometry, with a dash offset: the pictures' running water and rain,
//                  and the four lines drawing themselves in, are offsets moving.
//
// The sines, cosines and tangents here are the platform's own (kotlin.math), as the Swift's are Foundation's, not
// the browser's from LinesJs: nothing here is held to the page to the last bit, only to a browser's boxes within a
// float's step.
object LinesPath {
    /** A box: its least and greatest x and y. (Swift: a tuple (x0, y0, x1, y1).) */
    data class Box(val x0: Double, val y0: Double, val x1: Double, val y1: Double)

    // ---- reading d
    internal class Scan(s: String) {
        val u: ByteArray = s.toByteArray(Charsets.UTF_8)
        var i = 0
        private fun at(k: Int): Int = u[k].toInt() and 0xff

        fun skip() { while (i < u.size && at(i).let { it == 0x20 || it == 0x09 || it == 0x0A || it == 0x0D || it == 0x0C || it == 0x2C }) i++ }
        val done: Boolean get() { skip(); return i >= u.size }

        /** The command letter next, as its code, or null. */
        fun command(): Int? {
            skip()
            if (i >= u.size) return null
            val c = at(i)
            if ((c in 65..90 || c in 97..122) && c != 101 && c != 69) { i++; return c }
            return null
        }

        /** A number by SVG's grammar: a sign, digits, a point and digits, an exponent; "0.5.5" is 0.5 then .5. */
        fun number(): Double? {
            skip()
            val s = i
            if (i < u.size && (at(i) == 43 || at(i) == 45)) i++
            var digits = 0
            while (i < u.size && at(i) in 48..57) { i++; digits++ }
            if (i < u.size && at(i) == 46) {
                i++
                while (i < u.size && at(i) in 48..57) { i++; digits++ }
            }
            if (digits == 0) { i = s; return null }
            if (i < u.size && (at(i) == 101 || at(i) == 69)) {
                var j = i + 1
                if (j < u.size && (at(j) == 43 || at(j) == 45)) j++
                var e = 0
                while (j < u.size && at(j) in 48..57) { j++; e++ }
                if (e > 0) i = j
            }
            return String(u, s, i - s, Charsets.UTF_8).toDoubleOrNull()
        }

        /** An arc's flag: one character, 0 or 1. */
        fun flag(): Boolean? {
            skip()
            if (!(i < u.size && (at(i) == 48 || at(i) == 49))) return null
            i++
            return at(i - 1) == 49
        }

        /** Whether a number comes next (the command repeats). */
        fun numberNext(): Boolean {
            skip()
            if (i >= u.size) return false
            val c = at(i)
            return c in 48..57 || c == 46 || c == 43 || c == 45
        }
    }

    /** An SVG path's d as a GPath. */
    fun read(d: String): GPath {
        val p = GPath()
        val s = Scan(d)
        var x = 0.0
        var y = 0.0
        var sx = 0.0
        var sy = 0.0
        var lastC: Pair<Double, Double>? = null   // the last cubic's and quadratic's second control
        var lastQ: Pair<Double, Double>? = null
        var cmd: Int? = null
        outer@ while (!s.done) {
            val got = s.command()
            if (got != null) cmd = got else if (cmd == null || !s.numberNext()) break
            val c = cmd
            val rel = c >= 97
            val C = if (rel) c - 32 else c
            val ox = if (rel) x else 0.0
            val oy = if (rel) y else 0.0
            var nextC: Pair<Double, Double>? = null
            var nextQ: Pair<Double, Double>? = null
            when (C) {
                90 -> {  // Z
                    p.close(); x = sx; y = sy
                    lastC = null; lastQ = null
                    cmd = null
                    continue@outer
                }
                77 -> {  // M, then implicit L
                    val a = s.number() ?: break@outer
                    val b = s.number() ?: break@outer
                    x = ox + a; y = oy + b; sx = x; sy = y
                    p.move(x, y)
                    cmd = if (rel) 108 else 76
                }
                76 -> {
                    val a = s.number() ?: break@outer
                    val b = s.number() ?: break@outer
                    x = ox + a; y = oy + b; p.line(x, y)
                }
                72 -> {
                    val a = s.number() ?: break@outer
                    x = ox + a; p.line(x, y)
                }
                86 -> {
                    val b = s.number() ?: break@outer
                    y = oy + b; p.line(x, y)
                }
                67, 83 -> {  // C, S
                    val c1: Pair<Double, Double>
                    if (C == 67) {
                        val a = s.number() ?: break@outer
                        val b = s.number() ?: break@outer
                        c1 = Pair(ox + a, oy + b)
                    } else c1 = lastC?.let { Pair(2 * x - it.first, 2 * y - it.second) } ?: Pair(x, y)
                    val cc = s.number() ?: break@outer
                    val d2 = s.number() ?: break@outer
                    val e = s.number() ?: break@outer
                    val f = s.number() ?: break@outer
                    val c2 = Pair(ox + cc, oy + d2)
                    x = ox + e; y = oy + f
                    p.els.add(PathEl.Curve(c1.first, c1.second, c2.first, c2.second, x, y))
                    nextC = c2
                }
                81, 84 -> {  // Q, T
                    val q: Pair<Double, Double>
                    if (C == 81) {
                        val a = s.number() ?: break@outer
                        val b = s.number() ?: break@outer
                        q = Pair(ox + a, oy + b)
                    } else q = lastQ?.let { Pair(2 * x - it.first, 2 * y - it.second) } ?: Pair(x, y)
                    val e = s.number() ?: break@outer
                    val f = s.number() ?: break@outer
                    val x0 = x
                    val y0 = y
                    x = ox + e; y = oy + f
                    p.els.add(PathEl.Curve(x0 + 2.0 / 3 * (q.first - x0), y0 + 2.0 / 3 * (q.second - y0), x + 2.0 / 3 * (q.first - x), y + 2.0 / 3 * (q.second - y), x, y))
                    nextQ = q
                }
                65 -> {  // A
                    val rx = s.number() ?: break@outer
                    val ry = s.number() ?: break@outer
                    val rot = s.number() ?: break@outer
                    val large = s.flag() ?: break@outer
                    val sweep = s.flag() ?: break@outer
                    val e = s.number() ?: break@outer
                    val f = s.number() ?: break@outer
                    val x0 = x
                    val y0 = y
                    x = ox + e; y = oy + f
                    arc(p, x0, y0, rx, ry, rot, large, sweep, x, y)
                }
                else -> break@outer
            }
            lastC = nextC; lastQ = nextQ
        }
        return p
    }

    /**
     * An elliptical arc from (x1, y1) to (x2, y2) as cubic Beziers, each at most a sixteenth of a turn: a quarter
     * turn's cubic strays 2.7e-4 of the radius from the circle, a sixteenth's 7e-8, inside the single precision a
     * browser keeps a box in.
     */
    internal fun arc(p: GPath, x1: Double, y1: Double, rx0: Double, ry0: Double, rotDeg: Double, large: Boolean, sweep: Boolean, x2: Double, y2: Double) {
        if (x1 == x2 && y1 == y2) return
        var rx = abs(rx0)
        var ry = abs(ry0)
        if (rx == 0.0 || ry == 0.0) { p.line(x2, y2); return }
        val phi = rotDeg % 360 * Math.PI / 180
        val cp = cos(phi)
        val sp = sin(phi)
        val dx = (x1 - x2) / 2
        val dy = (y1 - y2) / 2
        val x1p = cp * dx + sp * dy
        val y1p = -sp * dx + cp * dy
        val lam = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry)
        if (lam > 1) { rx *= sqrt(lam); ry *= sqrt(lam) }
        val num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
        val den = rx * rx * y1p * y1p + ry * ry * x1p * x1p
        val coef = (if (large != sweep) 1.0 else -1.0) * sqrt(swiftMax(0.0, num / den))
        val cxp = coef * rx * y1p / ry
        val cyp = -coef * ry * x1p / rx
        val cx = cp * cxp - sp * cyp + (x1 + x2) / 2
        val cy = sp * cxp + cp * cyp + (y1 + y2) / 2
        fun angle(ux: Double, uy: Double, vx: Double, vy: Double): Double = atan2(ux * vy - uy * vx, ux * vx + uy * vy)
        val t1 = angle(1.0, 0.0, (x1p - cxp) / rx, (y1p - cyp) / ry)
        var dt = angle((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
        if (!sweep && dt > 0) dt -= 2 * Math.PI else if (sweep && dt < 0) dt += 2 * Math.PI
        val n = max(1, ceil(abs(dt) / (Math.PI / 8) - 1e-9).toInt())
        val step = dt / n.toDouble()
        val k = 4.0 / 3 * tan(step / 4)
        fun at(t: Double) = Pair(cx + rx * cp * cos(t) - ry * sp * sin(t), cy + rx * sp * cos(t) + ry * cp * sin(t))
        fun dv(t: Double) = Pair(-rx * cp * sin(t) - ry * sp * cos(t), -rx * sp * sin(t) + ry * cp * cos(t))
        for (i in 0 until n) {
            val a = t1 + step * i.toDouble()
            val b = a + step
            val pa = at(a)
            val pb = if (i == n - 1) Pair(x2, y2) else at(b)
            val da = dv(a)
            val db = dv(b)
            p.els.add(PathEl.Curve(pa.first + k * da.first, pa.second + k * da.second, pb.first - k * db.first, pb.second - k * db.second, pb.first, pb.second))
        }
    }

    /** Swift's max(a, b): b when b >= a, else a, so a second argument that is no number gives the first (kotlin.math.max would give NaN). */
    private fun swiftMax(a: Double, b: Double): Double = if (b >= a) b else a

    // ---- the box CSS turns and scales about

    /** The tight box (x0, y0, x1, y1) of a path's geometry, or null for an empty one. */
    fun bounds(p: GPath): Box? {
        var x0 = Double.POSITIVE_INFINITY
        var y0 = Double.POSITIVE_INFINITY
        var x1 = Double.NEGATIVE_INFINITY
        var y1 = Double.NEGATIVE_INFINITY
        fun add(x: Double, y: Double) { x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y) }
        var cx = 0.0
        var cy = 0.0
        var sx = 0.0
        var sy = 0.0
        for (e in p.els) {
            when (e) {
                is PathEl.Move -> { cx = e.x; cy = e.y; sx = e.x; sy = e.y; add(e.x, e.y) }
                is PathEl.Line -> { cx = e.x; cy = e.y; add(e.x, e.y) }
                is PathEl.Close -> { cx = sx; cy = sy }
                is PathEl.Circle -> { add(e.x - e.r, e.y - e.r); add(e.x + e.r, e.y + e.r) }
                is PathEl.Curve -> {
                    add(e.x, e.y)
                    for (t in extremes(cx, e.c1x, e.c2x, e.x) + extremes(cy, e.c1y, e.c2y, e.y)) {
                        val q = cubic(cx, cy, e.c1x, e.c1y, e.c2x, e.c2y, e.x, e.y, t); add(q.first, q.second)
                    }
                    cx = e.x; cy = e.y
                }
            }
        }
        return if (x0.isFinite()) Box(x0, y0, x1, y1) else null
    }

    /** The point of a cubic at t. (Swift: a tuple (x, y); here a Pair.) */
    internal fun cubic(x0: Double, y0: Double, ax: Double, ay: Double, bx: Double, by: Double, x: Double, y: Double, t: Double): Pair<Double, Double> {
        val u = 1 - t
        return Pair(
            u * u * u * x0 + 3 * u * u * t * ax + 3 * u * t * t * bx + t * t * t * x,
            u * u * u * y0 + 3 * u * u * t * ay + 3 * u * t * t * by + t * t * t * y,
        )
    }

    /** Where one coordinate of a cubic turns, between 0 and 1. */
    internal fun extremes(p0: Double, p1: Double, p2: Double, p3: Double): List<Double> {
        val a = -p0 + 3 * p1 - 3 * p2 + p3
        val b = 2 * (p0 - 2 * p1 + p2)
        val c = p1 - p0
        val ts = ArrayList<Double>()
        if (abs(a) < 1e-12) { if (abs(b) > 1e-12) ts.add(-c / b) }
        else {
            val disc = b * b - 4 * a * c
            if (disc >= 0) { val r = sqrt(disc); ts.add((-b + r) / (2 * a)); ts.add((-b - r) / (2 * a)) }
        }
        return ts.filter { it > 0 && it < 1 }
    }

    // ---- transforms

    /** An SVG transform attribute as an Affine: translate(x [y]), rotate(a [cx cy]), scale(s [sy]), in order. */
    fun transform(s: String): Affine {
        var m = Affine.identity
        val sc = Scan(s)
        while (true) {
            sc.skip()
            val name = StringBuilder()
            while (sc.i < sc.u.size && sc.u[sc.i].toInt() in 97..122) { name.append(sc.u[sc.i].toInt().toChar()); sc.i++ }
            sc.skip()
            if (!(name.isNotEmpty() && sc.i < sc.u.size && sc.u[sc.i].toInt() == 40)) break
            sc.i++
            val args = ArrayList<Double>()
            while (true) args.add(sc.number() ?: break)
            sc.skip()
            if (sc.i < sc.u.size && sc.u[sc.i].toInt() == 41) sc.i++
            val f: Affine = when (name.toString()) {
                "translate" -> Affine.translate(args[0], if (args.size > 1) args[1] else 0.0)
                "scale" -> Affine(a = args[0], b = 0.0, c = 0.0, d = if (args.size > 1) args[1] else args[0], tx = 0.0, ty = 0.0)
                "rotate" -> {
                    val r = Affine.rotate(args[0])
                    if (args.size > 2) Affine.translate(args[1], args[2]).after(r).after(Affine.translate(-args[1], -args[2])) else r
                }
                else -> Affine.identity
            }
            m = m.after(f)
        }
        return m
    }

    // ---- dashes as geometry

    /** The path as polylines, curves cut into `per` straight pieces each. (Swift: lists of (x, y) tuples; here Pairs.) */
    fun flatten(p: GPath, per: Int = 16): List<List<Pair<Double, Double>>> {
        val out = ArrayList<List<Pair<Double, Double>>>()
        var cur = ArrayList<Pair<Double, Double>>()
        var x = 0.0
        var y = 0.0
        var sx = 0.0
        var sy = 0.0
        fun flush() { if (cur.size > 1) out.add(cur); cur = ArrayList() }
        for (e in p.els) {
            when (e) {
                is PathEl.Move -> { flush(); x = e.x; y = e.y; sx = e.x; sy = e.y; cur = arrayListOf(Pair(e.x, e.y)) }
                is PathEl.Line -> { if (cur.isEmpty()) cur = arrayListOf(Pair(x, y)); cur.add(Pair(e.x, e.y)); x = e.x; y = e.y }
                is PathEl.Close -> { if (cur.isEmpty()) cur = arrayListOf(Pair(x, y)); cur.add(Pair(sx, sy)); x = sx; y = sy; flush(); cur = arrayListOf(Pair(x, y)) }
                is PathEl.Curve -> {
                    if (cur.isEmpty()) cur = arrayListOf(Pair(x, y))
                    require(per >= 1) { "a curve needs at least one piece" }
                    for (i in 1..per) cur.add(cubic(x, y, e.c1x, e.c1y, e.c2x, e.c2y, e.x, e.y, i.toDouble() / per.toDouble()))
                    x = e.x; y = e.y
                }
                is PathEl.Circle -> {
                    flush()
                    val ring = ArrayList<Pair<Double, Double>>()
                    for (i in 0..64) {
                        val a = i.toDouble() / 64 * 2 * Math.PI
                        ring.add(Pair(e.x + e.r * cos(a), e.y + e.r * sin(a)))
                    }
                    out.add(ring)
                    cur = ArrayList()
                }
            }
        }
        flush()
        return out
    }

    /** The whole length of a path's pieces. */
    fun length(p: GPath): Double {
        var total = 0.0
        for (line in flatten(p)) {
            for (i in 1 until max(1, line.size)) total += hypot(line[i].first - line[i - 1].first, line[i].second - line[i - 1].second)
        }
        return total
    }

    /**
     * The dashes of `pattern` (on, off, on, off, ...; an odd count repeats twice, as SVG's does) laid along the path
     * from `offset` on, as SVG's stroke-dasharray and stroke-dashoffset draw them, each dash a piece of its own, to
     * be stroked with the path's pen. `scale` stretches the pattern (pathLength: the page's lines give pathLength 1,
     * so their pattern is in shares of the whole length). With `acrossSubpaths` the dashes run on across a subpath's
     * end into the next, as they do in a browser for pathLength; each subpath starts the pattern afresh otherwise.
     * A pattern with nothing in it gives the path back as it is (the same object: Swift's is a value, a copy).
     */
    fun dashed(p: GPath, pattern: List<Double>, offset: Double, scale: Double = 1.0, acrossSubpaths: Boolean = false): GPath {
        val pat = (if (pattern.size % 2 == 1) pattern + pattern else pattern).map { it * scale }
        var period = 0.0
        for (v in pat) period += v
        if (!(period > 0)) return p
        val out = GPath()
        var at = 0.0     // distance along the pattern
        fun reset() {
            at = (offset * scale) % period
            if (at < 0) at += period
        }
        reset()
        for (line in flatten(p)) {
            if (!acrossSubpaths) reset()
            var drawing = false
            for (n in 0 until line.size - 1) {
                val a = line[n]
                val b = line[n + 1]
                var segLen = hypot(b.first - a.first, b.second - a.second)
                var from = 0.0
                val L = segLen
                while (segLen > 1e-12) {
                    // where in the pattern: which entry, and how much of it is left
                    var i = 0
                    var acc = 0.0
                    while (i < pat.size - 1 && acc + pat[i] <= at) { acc += pat[i]; i++ }
                    val left = acc + pat[i] - at
                    val take = min(left, segLen)
                    val on = i % 2 == 0
                    val t0 = from / L
                    val t1 = (from + take) / L
                    if (on) {
                        val p0 = Pair(a.first + (b.first - a.first) * t0, a.second + (b.second - a.second) * t0)
                        val p1 = Pair(a.first + (b.first - a.first) * t1, a.second + (b.second - a.second) * t1)
                        if (!drawing) { out.move(p0.first, p0.second); drawing = true }
                        out.line(p1.first, p1.second)
                    } else drawing = false
                    from += take; segLen -= take
                    at += take
                    if (at >= period - 1e-12) { at -= period; if (at < 0) at = 0.0 }
                    if (take == left && on) drawing = false   // the dash ends here; the next one starts afresh
                }
            }
        }
        return out
    }
}
