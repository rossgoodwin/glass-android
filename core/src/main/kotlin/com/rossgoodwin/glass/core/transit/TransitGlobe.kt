package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.GPath
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * One body's sphere as the window sees it this frame, and the shapes on it. The simplest shape is a cap: a round
 * patch of its surface about an axis (the night is the cap facing away from the Sun, a spot a small one). A cap's
 * visible part is bounded by two arcs, a piece of its own edge and a piece of the limb. Any other outline (a coast,
 * a sea of lava, a belt's wavy edge) is a loop of points on the sphere, cut the same way: its own edges where they
 * show, the limb between. Both are worked out on the sphere and only then put through the window, so the same code
 * draws a planet as a dot's worth of polygon from afar, as a curved horizon from a few radii, and as ground filling
 * the screen in the last second. From TransitGlobe.swift.
 *
 * Shapes are fixed to the body's own frame (its pole, a prime direction, and east), so a point on the surface is the
 * same feature from frame to frame as the craft comes in. The fine detail is not stored: the surface is cut into
 * cells, six faces of a cube each quartered again and again, and each cell's few features come from a hash of the
 * body and the cell (TransitSurface.kt).
 *
 * A path handed to a Pict is kept by it, so a path here is never emptied and used again: a new one is started.
 */
internal class Globe(val view: View, centre: V, radius: Double, pole: V, prime: V) {
    /** A direction through the window (right, up, ahead, one long) and where it lands when it is in front. */
    class P(val x: Double, val y: Double, val z: Double, val sx: Double, val sy: Double)

    /**
     * How much of the visible face a shape covers. HOLE is a cap wider than a hemisphere that covers the whole
     * visible face but for the round patch added to the path.
     */
    enum class Cover { NONE, PART, ALL, HOLE }

    /** The fine detail's kinds, one for each sort of world (TransitSurface.kt). */
    enum class Detail { CRATERS, DUST, STORMS, STREAKS, HAZE, EARTH, GRANULES }

    /** Numbers in a row that grows, kept between uses. */
    class Buf {
        var a = DoubleArray(64); var n = 0
        fun add(x: Double) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = x }
        fun clear() { n = 0 }
        operator fun get(i: Int): Double = a[i]
        operator fun set(i: Int, x: Double) { a[i] = x }
    }

    /** Cells in a row that grows: each one a face, a level and its two places, packed into one number. */
    class Cells {
        var a = LongArray(256); var n = 0
        fun add(x: Long) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = x }
        fun clear() { n = 0 }
    }

    private class Run(val from: Int, val to: Int, val enter: Double, val leave: Double) { var used = false }

    /** The body's radius and the camera's distance from its middle, km; from the middle toward the camera. */
    val R: Double
    val d: Double
    val c: V
    /** The limb: the visible face is the cap about `c` whose cosine is `h` (R over d); `rho` is its sine. */
    val h: Double
    val rho: Double
    /** The body's frame. */
    val pole: V
    val prime: V
    val east: V
    /** Two directions across the line of sight. */
    val e1: V
    val e2: V
    /** The limb's radius on the screen, points, were it dead ahead. */
    val size: Double
    /** The cosine of the widest angle off the nose the screen reaches. */
    val reach: Double
    val ring = ArrayList<P>()
    private val cut = ArrayList<P>()
    var cells = Cells(); var next = Cells(); val live = Cells()
    /** The body's whole visible face, once `disc` has been asked: what a shape that covers it all becomes. */
    var whole = GPath()
    private val out = Buf()
    // a loop being cut by the limb: its corners, each one's height over the limb's plane, and its visible runs
    private val loop = ArrayList<V>()
    private val sides = Buf()
    private val runPts = ArrayList<V>()
    private val runs = ArrayList<Run>()
    // the fine detail's working figures (TransitSurface.kt)
    val tones: Array<GPath> = Array(6) { GPath() }
    val loc = Buf()
    var lo = V.zero; var lta = V.zero; var ltb = V.zero
    var lscale = 0.0; var llat = 0.0; var llon = 0.0
    var lflat = false; var lgrid = false
    var fx = 0.0; var fy = 0.0; var fax = 0.0; var fay = 0.0; var fbx = 0.0; var fby = 0.0
    /** Each cube face's own three directions: out of it, and its two sides. */
    val axA: Array<V>
    val axU: Array<V>
    val axV: Array<V>

    // the window's own figures, read once
    private val rx: Double; private val ry: Double; private val rz: Double
    private val ux: Double; private val uy: Double; private val uz: Double
    private val nx: Double; private val ny: Double; private val nz: Double
    private val beta = view.beta; private val gamma = view.gamma
    private val focal = view.focal; private val vcx = view.cx; private val vcy = view.cy

    init {
        val rel = view.at - centre
        R = radius
        // never nearer than a hair over the surface: a crashed craft sits on it, and the horizon needs a height
        d = max(rel.length, radius * (1 + 1e-7))
        c = rel.unit(-view.nose)
        h = R / d; rho = sqrt(1 - h * h)
        this.pole = pole
        var x = prime - pole * prime.dot(pole)
        if (x.length < 1e-6) x = V(0.0, 1.0, 0.0) - pole * pole.y
        this.prime = x.unit(); east = pole.cross(this.prime)
        var a = Transit.north - c * c.z
        if (a.length < 1e-6) a = V(1.0, 0.0, 0.0) - c * c.x
        e1 = a.unit(); e2 = c.cross(e1)
        size = min(1e7, view.focal * h / max(rho, 1e-9))
        reach = cos(min(Math.PI, atan(sqrt(view.w * view.w + view.h * view.h) / 2 / view.focal) + 0.05))
        axA = arrayOf(this.prime, -this.prime, east, -east, pole, -pole)
        axU = arrayOf(east, pole, pole, this.prime, this.prime, east)
        axV = arrayOf(pole, east, this.prime, pole, east, this.prime)
        rx = view.right.x; ry = view.right.y; rz = view.right.z
        ux = view.up.x; uy = view.up.y; uz = view.up.z
        nx = view.nose.x; ny = view.nose.y; nz = view.nose.z
    }

    /** A direction on the body from its latitude and longitude, degrees, in its own frame. */
    fun dir(lat: Double, lon: Double): V {
        val b = lat * Math.PI / 180; val l = lon * Math.PI / 180; val cb = cos(b)
        return pole * sin(b) + prime * (cb * cos(l)) + east * (cb * sin(l))
    }

    /** A point of the body's space, in radii from its middle, through the window. */
    fun point(n: V): P = point(n.x, n.y, n.z)

    /** The same from the point's three figures: View.window's arithmetic, written out so nothing is made on the way. */
    fun point(px: Double, py: Double, pz: Double): P {
        val vx = px * R - c.x * d; val vy = py * R - c.y * d; val vz = pz * R - c.z * d
        val l = sqrt(vx * vx + vy * vy + vz * vz)
        var qx = 0.0; var qy = 0.0; var qz = 1.0
        if (l > 0) {
            qx = (vx * rx + vy * ry + vz * rz) / l; qy = (vx * ux + vy * uy + vz * uz) / l; qz = (vx * nx + vy * ny + vz * nz) / l
            if (beta != 0.0) {
                val k = 1 + beta * qz; val s = 1 / (gamma * k)
                qx *= s; qy *= s; qz = (qz + beta) / k
            }
        }
        if (qz > eps) return P(qx, qy, qz, vcx + focal * qx / qz, vcy - focal * qy / qz)
        return P(qx, qy, qz, 0.0, 0.0)
    }

    // ---- arcs and rings

    private fun on(A: V, B: V, C: V, t: Double): P {
        val ct = cos(t); val st = sin(t)
        return point(A.x + B.x * ct + C.x * st, A.y + B.y * ct + C.y * st, A.z + B.z * ct + C.z * st)
    }

    /**
     * The points A + B cos t + C sin t from t0 to t1 onto the ring: `n` even steps, each cut finer where it crosses
     * the screen, so an edge a thousand screens long is still smooth in the part that shows.
     */
    fun arc(A: V, B: V, C: V, t0: Double, t1: Double, n: Int) {
        var ta = t0; var a = on(A, B, C, t0)
        ring.add(a)
        val steps = max(1, n)
        for (i in 1..steps) {
            val tb = t0 + (t1 - t0) * i.toDouble() / steps.toDouble(); val b = on(A, B, C, tb)
            refine(A, B, C, ta, a, tb, b, 0)
            ring.add(b)
            ta = tb; a = b
        }
    }

    private fun refine(A: V, B: V, C: V, ta: Double, a: P, tb: Double, b: P, depth: Int) {
        if (depth >= 7) return
        val fa = a.z > eps; val fb = b.z > eps
        if (fa && fb) {
            val m = 160.0
            if (max(a.sx, b.sx) < -m || min(a.sx, b.sx) > view.w + m || max(a.sy, b.sy) < -m || min(a.sy, b.sy) > view.h + m) return
            val dx = a.sx - b.sx; val dy = a.sy - b.sy
            if (dx * dx + dy * dy < 18 * 18) return
        } else if (!fa && !fb) return else if (depth >= 4) return
        val tm = (ta + tb) / 2; val mid = on(A, B, C, tm)
        refine(A, B, C, ta, a, tm, mid, depth + 1)
        ring.add(mid)
        refine(A, B, C, tm, mid, tb, b, depth + 1)
    }

    private fun cross(a: P, b: P): P {
        val t = (a.z - eps) / (a.z - b.z)
        val x = a.x + (b.x - a.x) * t; val y = a.y + (b.y - a.y) * t
        return P(x, y, eps, vcx + focal * x / eps, vcy - focal * y / eps)
    }

    /**
     * The ring so far as one closed shape on the path, cut by the window's plane; then the ring is emptied. A shape
     * the plane cuts really runs on without end: with a screen direction (`tx`, `ty`, one long) the cut side is
     * carried far off that way, which is where a body's own disc goes on to.
     */
    fun flush(path: GPath, tx: Double = Double.NaN, ty: Double = Double.NaN): Boolean {
        val ok = flushRing(path, tx, ty)
        ring.clear()
        return ok
    }

    private fun flushRing(path: GPath, tx: Double, ty: Double): Boolean {
        val n = ring.size
        if (n < 3) return false
        out.clear()
        var allFront = true
        for (p in ring) { if (p.z <= eps) { allFront = false; break } }
        if (allFront) {
            for (p in ring) { out.add(p.sx); out.add(p.sy) }
        } else {
            cut.clear()
            var leaves = -1
            var prev = ring[n - 1]
            for (i in 0 until n) {
                val cur = ring[i]
                val pin = prev.z > eps; val cin = cur.z > eps
                if (cin) {
                    if (!pin) cut.add(cross(cur, prev))
                    cut.add(cur)
                } else if (pin) {
                    cut.add(cross(prev, cur)); leaves = cut.size - 1
                }
                prev = cur
            }
            if (cut.size < 3) return false
            for (i in 0 until cut.size) {
                out.add(cut[i].sx); out.add(cut[i].sy)
                if (i == leaves && !tx.isNaN()) {
                    val back = cut[(i + 1) % cut.size]
                    out.add(cut[i].sx + tx * big); out.add(cut[i].sy + ty * big)
                    out.add(back.sx + tx * big); out.add(back.sy + ty * big)
                }
            }
        }
        // every shape goes round the way a circle does, so two that overlap in one path never cancel
        val m = out.n / 2
        var area = 0.0
        for (i in 0 until m) { val j = if (i + 1 == m) 0 else i + 1; area += out[2 * i] * out[2 * j + 1] - out[2 * j] * out[2 * i + 1] }
        if (area >= 0) {
            path.move(out[0], out[1])
            for (i in 1 until m) path.line(out[2 * i], out[2 * i + 1])
        } else {
            path.move(out[2 * m - 2], out[2 * m - 1])
            for (i in m - 2 downTo 0) path.line(out[2 * i], out[2 * i + 1])
        }
        path.close()
        return true
    }

    private fun dropLast() { ring.removeAt(ring.size - 1) }

    // ---- the disc

    /**
     * The body's whole visible face: the limb as a shape, or the whole screen when the window looks at nothing but
     * its surface. Empty when none of it is in front.
     */
    fun disc(): GPath {
        var path = GPath()
        arc(c * h, e1 * rho, e2 * rho, 0.0, 2 * Math.PI, steps(size))
        // remove the doubled closing point
        if (ring.size > 1) dropLast()
        val axis = view.window(-c)
        val l = sqrt(axis.x * axis.x + axis.y * axis.y)
        val flushed = if (l > 1e-9) flush(path, axis.x / l, -axis.y / l) else flush(path)
        if (flushed) { whole = path; return path }
        // no limb in front of the window: either the body is behind it, or the nose is inside the limb's cone and
        // the surface is all there is
        if (-c.dot(view.nose) > rho) path = GPath.rect(0.0, 0.0, view.w, view.h)
        whole = path
        return path
    }

    // ---- caps

    /**
     * A cap's radius on the screen, points, were it seen square on: for choosing how finely to draw it, and whether
     * to draw it at all.
     */
    fun extent(u: V, sine: Double): Double {
        val dist = (u * R - c * d).length
        return view.focal * R * sine / max(dist, 1e-9)
    }

    /**
     * The visible part of the cap about `u` (one long) out to the angle whose cosine and sine are given, added to
     * the path. ALL adds nothing: the cap covers the whole visible face, and the caller has the disc. A cap wider
     * than a hemisphere (a negative cosine) may leave a round hole in the face: then the hole is added.
     */
    fun cap(u: V, k: Double, s: Double, path: GPath): Cover {
        // nothing of a cap, or all of the sphere
        if (s < 1e-9) return if (k < 0) Cover.ALL else Cover.NONE
        val p = c.dot(u)
        val q2 = 1 - p * p
        val around = steps(extent(u, s))
        if (q2 < 1e-16) {
            // the cap's axis runs through the camera
            if (p < 0) {
                // seen from behind: a wide cap shows all round a hole about the camera's own point
                if (k >= 0 || -k <= h) return Cover.NONE
                arc(u * k, e1 * s, e2 * s, 0.0, 2 * Math.PI, around); dropLast()
                return if (flush(path)) Cover.HOLE else Cover.ALL
            }
            if (k <= h) return Cover.ALL
            arc(u * k, e1 * s, e2 * s, 0.0, 2 * Math.PI, around); dropLast()
            return if (flush(path)) Cover.PART else Cover.NONE
        }
        val q = sqrt(q2)
        val a1 = (u - c * p) * (1 / q); val a2 = c.cross(a1)      // across the line of sight, toward the cap's axis
        val t1 = (c - u * p) * (1 / q)                            // across the cap's axis, toward the camera
        val m = (k - h * p) / max(rho * q, 1e-300)
        if (m <= -1) {
            // the whole limb is inside the cap; a wide one may still leave its far end showing as a hole
            if (k >= 0 || -p <= h) return Cover.ALL
            arc(u * k, t1 * s, a2 * s, 0.0, 2 * Math.PI, around); dropLast()
            return if (flush(path)) Cover.HOLE else Cover.ALL
        }
        if (m >= 1) {
            // no limb inside the cap: all of it shows, or none of it
            if (!(p > h && k >= 0)) return Cover.NONE
            arc(u * k, t1 * s, a2 * s, 0.0, 2 * Math.PI, around); dropLast()
            return if (flush(path)) Cover.PART else Cover.NONE
        }
        val a0 = acos(m)
        val b0 = acos(max(-1.0, min(1.0, (h - k * p) / max(s * q, 1e-300))))
        arc(c * h, a1 * rho, a2 * rho, -a0, a0, max(2, (steps(size).toDouble() * a0 / Math.PI).toInt()))
        arc(u * k, t1 * s, a2 * s, b0, -b0, max(2, (around.toDouble() * b0 / Math.PI).toInt()))
        return if (flush(path)) Cover.PART else Cover.NONE
    }

    /** A cap by its radius in degrees. */
    fun cap(u: V, degrees: Double, path: GPath): Cover {
        val a = max(0.0, min(180.0, degrees)) * Math.PI / 180
        return cap(u, cos(a), sin(a), path)
    }

    /**
     * Part of a flat ring about the body's pole, between two radii in km: the part nearer the camera than the limb's
     * plane, which nothing of the body can hide, or the rest of it, which the body is drawn over.
     */
    fun halfRing(inner: Double, outer: Double, front: Boolean, path: GPath) {
        val a = atan2(east.dot(c), prime.dot(c))
        val level = sqrt(1 - c.dot(pole) * c.dot(pole))
        // how far round from the camera's side each edge stays nearer than the limb's plane
        fun near(km: Double): Double {
            val m = h * R / max(km * level, 1e-9)
            return if (m >= 1) 0.0 else acos(max(-1.0, m))
        }
        val wo = near(outer); val wi = near(inner)
        val n = max(6, steps(size * outer / R) / 2)
        if (front) {
            if (!(wo > 1e-6)) return
            arc(V.zero, prime * (outer / R), east * (outer / R), a - wo, a + wo, max(2, (n.toDouble() * wo * 2 / Math.PI).toInt()))
            if (wi > 1e-6) arc(V.zero, prime * (inner / R), east * (inner / R), a + wi, a - wi, max(2, (n.toDouble() * wi * 2 / Math.PI).toInt()))
        } else {
            arc(V.zero, prime * (outer / R), east * (outer / R), a + wo, a + 2 * Math.PI - wo, max(2, (n.toDouble() * (2 - wo * 2 / Math.PI)).toInt()))
            arc(V.zero, prime * (inner / R), east * (inner / R), a + 2 * Math.PI - wi, a + wi, max(2, (n.toDouble() * (2 - wi * 2 / Math.PI)).toInt()))
        }
        flush(path)
    }

    // ---- loops

    /** A direction given in the body's own frame (x to its prime direction, y east, z to its pole). */
    fun world(b: V): V = prime * b.x + east * b.y + pole * b.z

    /**
     * Starts a closed loop of directions on the body, each one long, going round with the loop's inside on the left
     * as seen from outside. No edge may span more than forty degrees.
     */
    fun begin() { loop.clear() }
    fun add(n: V) { loop.add(n) }

    // where the last chord asked about meets the limb's cone
    private var x0 = 0.0
    private var x1 = 0.0

    /** Where the chord from `a` to `b` meets the limb's cone, as shares of the way along, in order (x0, x1): how many. */
    private fun crossings(a: V, b: V): Int {
        val dx = b - a
        val a0 = a.dot(c); val a1 = dx.dot(c); val ad = a.dot(dx); val dd = dx.dot(dx); val aa = a.dot(a)
        val qa = a1 * a1 - h * h * dd; val qb = a0 * a1 - h * h * ad; val qc = a0 * a0 - h * h * aa
        var t0 = -1.0; var t1 = -1.0
        x0 = 0.0; x1 = 0.0
        if (abs(qa) < 1e-14) {
            if (abs(qb) > 1e-14) t0 = -qc / (2 * qb)
        } else {
            val disc = qb * qb - qa * qc
            if (!(disc >= 0)) return 0
            val r = sqrt(disc)
            t0 = (-qb - r) / qa; t1 = (-qb + r) / qa
            if (t0 > t1) { val s = t0; t0 = t1; t1 = s }
        }
        var n = 0
        if (t0 >= 0 && t0 <= 1 && a0 + a1 * t0 > 0) { x0 = t0; n += 1 }
        if (t1 >= 0 && t1 <= 1 && a0 + a1 * t1 > 0) { if (n == 0) x0 = t1 else x1 = t1; n += 1 }
        return n
    }

    private fun push(n: V) {
        val p = point(n)
        if (ring.isNotEmpty()) {
            val l = ring[ring.size - 1]
            if (l.z > eps && p.z > eps && abs(l.sx - p.sx) + abs(l.sy - p.sy) < 0.6) return
        }
        ring.add(p)
    }

    /**
     * The loop's visible part, added to the path: its own edges where they show, and the limb between where it
     * leaves the face and where it comes back. ALL adds the whole face.
     */
    fun end(path: GPath): Cover {
        val n = loop.size
        if (n < 3) return Cover.NONE
        sides.clear()
        var hidden = -1
        for (i in 0 until n) {
            val s = loop[i].dot(c) - h
            sides.add(s)
            if (s <= 0 && hidden < 0) hidden = i
        }
        if (hidden < 0) {
            for (v in loop) push(v)
            return if (flush(path)) Cover.PART else Cover.NONE
        }
        runPts.clear(); runs.clear()
        var from = 0; var enter = 0.0
        val near = 0.9 * h - h
        for (k in 0 until n) {
            val i = if (hidden + k < n) hidden + k else hidden + k - n; val j = if (i + 1 == n) 0 else i + 1
            val a = loop[i]; val b = loop[j]; val sa = sides[i] > 0; val sb = sides[j] > 0
            if (sa && sb) { runPts.add(b); continue }
            if (!sa && !sb) {
                // an edge with both ends hidden still shows where it passes close under the camera
                if (!(sides[i] > near || sides[j] > near)) continue
                if (crossings(a, b) != 2) continue
                val p = a + (b - a) * x0; val q = a + (b - a) * x1
                runPts.add(p); runPts.add(q)
                runs.add(Run(runPts.size - 2, runPts.size, atan2(p.dot(e2), p.dot(e1)), atan2(q.dot(e2), q.dot(e1))))
                continue
            }
            val count = crossings(a, b)
            val t = if (count == 0) 0.5 else (if (count == 2 && !sa) x1 else x0)
            val p = a + (b - a) * t
            if (sa) {
                runPts.add(p)
                runs.add(Run(from, runPts.size, enter, atan2(p.dot(e2), p.dot(e1))))
            } else {
                from = runPts.size; enter = atan2(p.dot(e2), p.dot(e1))
                runPts.add(p); runPts.add(b)
            }
        }
        if (runs.isEmpty()) {
            // nothing of its edge shows: the face is inside it, or outside. Count its edges across the half circle
            // from the camera's own point through e1.
            var wind = 0
            var a = loop[n - 1]; var a2 = a.dot(e2)
            for (b in loop) {
                val b2 = b.dot(e2)
                if ((a2 < 0) != (b2 < 0)) {
                    val x = (a * b2 - b * a2) * (1 / (b2 - a2))
                    if (x.dot(e1) > 0) wind += if (b2 > a2) 1 else -1
                }
                a = b; a2 = b2
            }
            if (!(wind > 0)) return Cover.NONE
            path.els.addAll(whole.els)
            return Cover.ALL
        }
        val lift = rho * 1.006; val around = steps(size).toDouble()
        var any = false
        for (first in 0 until runs.size) {
            if (runs[first].used) continue
            var r = first
            for (turn in 0..runs.size) {
                runs[r].used = true
                for (i in runs[r].from until runs[r].to) push(runPts[i])
                // along the limb, the way that keeps the face on the left, to the next place the loop comes in
                var best = first; var least = Double.POSITIVE_INFINITY
                for (j in 0 until runs.size) {
                    var gap = runs[j].enter - runs[r].leave
                    if (gap < 0) gap += 2 * Math.PI
                    if (gap < least) { least = gap; best = j }
                }
                if (least > 1e-9) arc(c * h, e1 * lift, e2 * lift, runs[r].leave, runs[r].leave + least, max(1, (around * least / (2 * Math.PI)).toInt()))
                if (best == first || runs[best].used) break
                r = best
            }
            if (flush(path)) any = true
        }
        return if (any) Cover.PART else Cover.NONE
    }

    /**
     * A loop kept in the body's own frame, every `step`th corner of it. With `rough`, an edge long on the screen is
     * broken at its middle, the middle pushed sideways by that share of the edge's length, and so on down: a coast
     * that keeps its shape from afar and grows bays and headlands as the craft comes in. The breaks are the edge's
     * own (`id` and its place in the loop), the same every frame.
     */
    fun shape(pts: List<V>, step: Int = 1, rough: Double = 0.0, id: ULong = 0uL, path: GPath): Cover {
        begin()
        val n = pts.size
        if (rough <= 0 || step > 1) {
            var i = 0
            while (i < n) { add(world(pts[i])); i += step }
        } else {
            var a = world(pts[0]); var pa = point(a)
            for (i in 0 until n) {
                val b = world(pts[if (i + 1 == n) 0 else i + 1]); val pb = point(b)
                add(a)
                rougher(a, pa, b, pb, id + i.toULong() * 0x9E37_79B9_7F4A_7C15uL, rough, 0)
                a = b; pa = pb
            }
        }
        return end(path)
    }

    private fun rougher(a: V, pa: P, b: V, pb: P, key: ULong, rough: Double, depth: Int) {
        if (depth >= 9) return
        // out of sight behind the limb
        if (a.dot(c) < h * 0.97 - 0.02 && b.dot(c) < h * 0.97 - 0.02) return
        val fa = pa.z > eps; val fb = pb.z > eps
        if (fa && fb) {
            val m = 60.0
            if (max(pa.sx, pb.sx) < -m || min(pa.sx, pb.sx) > view.w + m || max(pa.sy, pb.sy) < -m || min(pa.sy, pb.sy) > view.h + m) return
            val dx = pa.sx - pb.sx; val dy = pa.sy - pb.sy
            if (dx * dx + dy * dy < 13 * 13) return
        } else if (!fa && !fb) return else if (depth >= 5) return
        var z = key + 0xD1B5_4A32_D192_ED03uL
        z = (z xor (z shr 30)) * 0xBF58_476D_1CE4_E5B9uL
        z = (z xor (z shr 27)) * 0x94D0_49BB_1331_11EBuL
        z = z xor (z shr 31)
        val edge = b - a; val mid = (a + b) * 0.5
        val side = edge.cross(mid)      // along the ground, square to the edge, as long as the edge
        val m = (mid + side * (rough * ((z and 0xFFFFuL).toLong().toDouble() / 32_768 - 1))).unit()
        val pm = point(m)
        rougher(a, pa, m, pm, z, rough, depth + 1)
        add(m)
        rougher(m, pm, b, pb, z * 0x2545_F491_4F6C_DD1DuL + 1uL, rough, depth + 1)
    }

    // ---- the limb

    /**
     * The limb as an ellipse on the screen, as the map from a circle one across its radius; null unless all of the
     * limb is in front of the window. A soft shade toward the limb is a round gradient through this.
     */
    fun limb(): Affine? {
        val far = view.window(-c)
        if (!(far.z > 0.2)) return null
        var ux = far.x; var uy = -far.y
        val l = sqrt(ux * ux + uy * uy)
        if (l > 1e-6) { ux /= l; uy /= l } else { ux = 1.0; uy = 0.0 }
        var lo1 = Double.POSITIVE_INFINITY; var hi1 = Double.NEGATIVE_INFINITY; var lo2 = Double.POSITIVE_INFINITY; var hi2 = Double.NEGATIVE_INFINITY
        for (i in 0 until 24) {
            val t = i.toDouble() * Math.PI / 12
            val p = point(c * h + e1 * (rho * cos(t)) + e2 * (rho * sin(t)))
            if (!(p.z > 0.1)) return null
            val a = p.sx * ux + p.sy * uy; val b = -p.sx * uy + p.sy * ux
            lo1 = min(lo1, a); hi1 = max(hi1, a); lo2 = min(lo2, b); hi2 = max(hi2, b)
        }
        val ra = (hi1 - lo1) / 2 * 1.006; val rb = (hi2 - lo2) / 2 * 1.006; val ma = (hi1 + lo1) / 2; val mb = (hi2 + lo2) / 2
        if (!(ra > 0.5 && rb > 0.5 && ra < 30_000 && rb < 30_000)) return null
        return Affine(ra * ux, ra * uy, -rb * uy, rb * ux, ma * ux - mb * uy, ma * uy + mb * ux)
    }

    /**
     * Air seen edge on: a sliver beyond the sunlit part of the limb, out to the limb of a sphere `depth` radii
     * larger at its thickest, tapering to nothing where the limb goes dark.
     */
    fun rim(sun: V, depth: Double, path: GPath) {
        val s1 = sun.dot(e1); val s2 = sun.dot(e2); val sp = sqrt(s1 * s1 + s2 * s2)
        val top = 1 + depth; val h2 = top * h
        if (!(sp > 1e-6 && h2 < 0.99999)) return
        val rho2 = sqrt(1 - h2 * h2)
        val m = -h * sun.dot(c) / max(rho * sp, 1e-12)
        if (!(m < 1)) return
        val mid = atan2(s2, s1); val half = if (m <= -1) Math.PI else acos(m)
        val n = max(12, min(96, (6 * sqrt(max(0.0, size))).toInt()))
        for (pass in 0 until 2) {
            for (i in 0..n) {
                val f = (if (pass == 0) i else n - i).toDouble() / n.toDouble()
                val t = mid - half + 2 * half * f
                val round = e1 * cos(t) + e2 * sin(t)
                val inner = c * h + round * (rho * 0.985)
                if (pass == 1) { ring.add(point(inner)); continue }
                // thickest facing the Sun, gone where the limb goes dark
                val lit = if (half >= Math.PI) 1.0 else sqrt(max(0.0, (cos(t - mid) - m) / (1 - m)))
                val outer = (c * h2 + round * rho2) * top
                ring.add(point(inner + (outer - inner) * lit))
            }
        }
        flush(path)
    }

    /** Turns the loop being built round if it runs the wrong way (its inside on the right). */
    fun upright() {
        var mid = V.zero; var sum = V.zero
        for (i in 0 until loop.size) { mid = mid + loop[i]; sum = sum + loop[i].cross(loop[if (i + 1 == loop.size) 0 else i + 1]) }
        if (sum.dot(mid) < 0) loop.reverse()
    }

    // ---- cells

    data class Cell(val face: Int, val level: Int, val i: Int, val j: Int)

    companion object {
        const val eps = View.near
        /** How far off the screen a shape cut by the window's plane is carried, points. */
        const val big = 40_000.0

        /** The steps a whole circle of a radius on the screen (points) is first cut into. */
        fun steps(r: Double): Int = max(10, min(56, (4 * sqrt(max(0.0, r))).toInt()))

        /** A cell's or a feature's own figures: the same for the same body and cell, always. */
        fun hash(seed: ULong, c: Cell, k: ULong): ULong = hash(seed, c.face, c.level, c.i, c.j, k)

        fun hash(seed: ULong, face: Int, level: Int, i: Int, j: Int, k: ULong): ULong {
            var z = seed + (face.toULong() * 0x9E37_79B9_7F4A_7C15uL) + (level.toULong() shl 56) + (i.toULong() shl 28) + j.toULong() + (k * 0xD1B5_4A32_D192_ED03uL)
            z = (z xor (z shr 30)) * 0xBF58_476D_1CE4_E5B9uL
            z = (z xor (z shr 27)) * 0x94D0_49BB_1331_11EBuL
            return z xor (z shr 31)
        }
        fun unit(z: ULong, shift: Int): Double = ((z shr shift) and 0xFFFFuL).toLong().toDouble() / 65_536

        // a cell as one number: its face (with the mark for a leaf), its level, and its two places
        fun pack(face: Int, level: Int, i: Int, j: Int): Long = (face.toLong() shl 56) or (level.toLong() shl 48) or (i.toLong() shl 24) or j.toLong()
        fun faceOf(c: Long): Int = (c ushr 56).toInt() and 0xFF
        fun levelOf(c: Long): Int = (c ushr 48).toInt() and 0xFF
        fun iOf(c: Long): Int = (c ushr 24).toInt() and 0xFFFFFF
        fun jOf(c: Long): Int = c.toInt() and 0xFFFFFF
    }
}
