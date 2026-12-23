package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.GPath
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The fine detail on a body: what arrives as the craft comes in, without end. Nothing here is stored. The surface is
 * cut into cells, six faces of a cube each quartered again and again, and each cell's few features come from a hash
 * of the body and the cell, so the same feature is at the same place every frame. A frame walks only the cells in
 * view, coarse to fine, stopping where a cell's features would fall under a point across. From TransitSurface.swift.
 *
 * Each kind of world has its own features: craters (bowls lit by the Sun, a few fresh ones with rays, wrinkle ridges
 * on the plains), dust (Mars's drifts, wind tails and channels), storms (the giants' ovals and streaks along the
 * latitude), streaks (the ice giants' few), haze (Venus), earth (cloud in clumps and the lie of the land), granules
 * (the Sun's boiling cells).
 *
 * A feature is drawn in its own small frame on the ground: flat through the window while it is small, on the sphere
 * itself once it is large or near the window's edge, where the limb cuts it like any other loop.
 */

// ---- a feature's own frame

/**
 * Sets the frame for a feature at `nf`, `angle` radians to its unit, its first axis `ta` and second `tb` (both along
 * the ground, `ta` cross `tb` pointing up). `p` is where `nf` lands and `r` the unit's size there, points.
 */
private fun Globe.frame(nf: V, ta: V, tb: V, angle: Double, p: Globe.P, r: Double, grid: Boolean = false) {
    lo = nf; lta = ta; ltb = tb; lscale = angle; lgrid = false
    lflat = false
    if (r < 48 && p.z > 0.25) {
        val a = point((nf + ta * angle).unit()); val b = point((nf + tb * angle).unit())
        if (a.z > 0.2 && b.z > 0.2) {
            lflat = true
            fx = p.sx; fy = p.sy
            fax = a.sx - p.sx; fay = a.sy - p.sy; fbx = b.sx - p.sx; fby = b.sy - p.sy
        }
    }
    if (!lflat && grid) {
        // along the latitude itself, so a long streak bends with it
        lgrid = true
        llat = asin(max(-1.0, min(1.0, nf.dot(pole)))); llon = atan2(nf.dot(east), nf.dot(prime))
    }
}

/** The shape waiting in `loc` (pairs in the frame's units, going round anticlockwise as seen from above), added to a tone. */
private fun Globe.emit(slot: Int) {
    val n = loc.n / 2
    if (n < 3) { loc.clear(); return }
    if (lflat) {
        // backward, so it goes round on the screen the way a circle does
        val t = tones[slot]
        t.move(fx + fax * loc[2 * n - 2] + fbx * loc[2 * n - 1], fy + fay * loc[2 * n - 2] + fby * loc[2 * n - 1])
        for (i in n - 2 downTo 0) t.line(fx + fax * loc[2 * i] + fbx * loc[2 * i + 1], fy + fay * loc[2 * i] + fby * loc[2 * i + 1])
        t.close()
    } else {
        begin()
        if (lgrid) {
            val k = 1 / max(0.05, cos(llat))
            for (i in 0 until n) {
                val b = max(-1.55, min(1.55, llat + loc[2 * i + 1] * lscale)); val l = llon + loc[2 * i] * lscale * k; val cb = cos(b)
                add(pole * sin(b) + prime * (cb * cos(l)) + east * (cb * sin(l)))
            }
        } else {
            for (i in 0 until n) add((lo + lta * (loc[2 * i] * lscale) + ltb * (loc[2 * i + 1] * lscale)).unit())
        }
        end(tones[slot])
    }
    loc.clear()
}

/** An ellipse about (cx, cy), turned by `turn` radians, its outline pushed in and out a little by `z` when `lump` is set. */
private fun Globe.oval(cx: Double, cy: Double, rx: Double, ry: Double, n: Int, turn: Double = 0.0, lump: Double = 0.0, z: ULong = 0uL) {
    val ct = cos(turn); val st = sin(turn)
    for (i in 0 until n) {
        val t = 2 * Math.PI * i.toDouble() / n.toDouble()
        var k = 1.0
        if (lump > 0) k += lump * (((z shr ((i * 7) % 56)) and 15uL).toLong().toDouble() / 7.5 - 1)
        val x = rx * k * cos(t); val y = ry * k * sin(t)
        loc.add(cx + x * ct - y * st); loc.add(cy + x * st + y * ct)
    }
}

/**
 * The sliver of a circle of radius `r` left uncovered when the same circle is slid `d` back along the first axis
 * (`side` 1: the sliver is on the first axis's side), or its mirror image (`side` -1).
 */
private fun Globe.lune(r: Double, d: Double, n: Int, side: Double) {
    val e = max(0.02, min(1.9 * r, d))
    val a = acos(-e / (2 * r)); val b = acos(e / (2 * r))
    if (side > 0) {
        for (i in 0..n) { val t = -a + 2 * a * i.toDouble() / n.toDouble(); loc.add(r * cos(t)); loc.add(r * sin(t)) }
        for (i in 0..n) { val t = b - 2 * b * i.toDouble() / n.toDouble(); loc.add(-e + r * cos(t)); loc.add(r * sin(t)) }
    } else {
        for (i in 0..n) { val t = -b + 2 * b * i.toDouble() / n.toDouble(); loc.add(e - r * cos(t)); loc.add(r * sin(t)) }
        for (i in 0..n) { val t = a - 2 * a * i.toDouble() / n.toDouble(); loc.add(-r * cos(t)); loc.add(r * sin(t)) }
    }
}

/** A thin band along a wavy line through the middle, `half` long each way, turned by `turn`. */
private fun Globe.ribbon(half: Double, width: Double, wave: Double, turn: Double, shift: Double = 0.0) {
    val ct = cos(turn); val st = sin(turn)
    for (pass in 0 until 2) {
        for (i in 0..4) {
            val f = (if (pass == 0) i else 4 - i).toDouble() / 4
            val x = half * (2 * f - 1); val taper = 1 - abs(2 * f - 1) * 0.8
            val y = wave * sin(f * 5.5) + shift + (if (pass == 0) -width else width) * taper
            loc.add(x * ct - y * st); loc.add(x * st + y * ct)
        }
    }
}

private val lensX = doubleArrayOf(1.0, 0.5, 0.0, -0.5, -1.0, -0.5, 0.0, 0.5)
private val lensY = doubleArrayOf(0.0, 0.8, 1.0, 0.8, 0.0, -0.8, -1.0, -0.8)

/** A pointed lens `a` long each way and `b` thick, leaning by `shear`. */
private fun Globe.lens(a: Double, b: Double, shear: Double) {
    for (i in 0 until 8) { loc.add(a * lensX[i]); loc.add(b * lensY[i] + a * lensX[i] * shear) }
}

// ---- the walk

/**
 * The fine detail in view, coarse to fine, gathered into the tones a face names (its inks) and handed to `paint`
 * every other level. Draws no more than `budget` features and goes no finer than `deepest`. The paths handed to
 * `paint` are its to keep: new ones are started after.
 */
internal fun Globe.detail(face: BodyFace, seed: ULong, budget: Int, sun: V, deepest: Int = 24, paint: (Array<GPath>) -> Unit) {
    val kind = face.detail; val first = face.first
    cells.clear()
    val side = 1 shl first
    for (f in 0 until 6) { for (i in 0 until side) { for (j in 0 until side) cells.add(Globe.pack(f, first, i, j)) } }
    val beta = acos(h)
    val edge = acos(max(-1.0, min(1.0, reach)))
    var drawn = 0; var level = first
    // about how many features a cell in view ends up drawing, for sharing the budget out
    val each = when (kind) {
        Globe.Detail.CRATERS -> 1.6
        Globe.Detail.DUST -> 1.3
        Globe.Detail.STORMS -> 1.0
        Globe.Detail.STREAKS -> 0.6
        Globe.Detail.HAZE, Globe.Detail.GRANULES -> 0.9
        Globe.Detail.EARTH -> 1.0
    }
    for (i in tones.indices) tones[i] = GPath()
    while (cells.n > 0 && level <= deepest && drawn < budget) {
        next.clear()
        val hw = 1 / (1L shl level).toDouble(); val width = 1.5 * hw
        // first which cells are in view, and which of them are cut finer
        live.clear()
        for (ci in 0 until cells.n) {
            val cell = cells.a[ci]
            val cf = Globe.faceOf(cell); val cl = Globe.levelOf(cell); val cellI = Globe.iOf(cell); val cellJ = Globe.jOf(cell)
            val x = (cellI.toDouble() * 2 + 1) * hw - 1; val y = (cellJ.toDouble() * 2 + 1) * hw - 1
            val n = (axA[cf] + axU[cf] * x + axV[cf] * y).unit()
            // on the far side
            if (acos(max(-1.0, min(1.0, n.dot(c)))) > beta + width) continue
            val dist = (n * R - c * d).length
            var across = 1e9
            if (dist > 2 * R * width) {
                // off the screen
                val w = R * width / dist
                val q = view.window(n * R - c * d)
                if (q.z < cos(min(Math.PI, edge + w))) continue
                across = view.focal * w
            }
            if (across < 5 && level > first) continue
            val leaf = !(across > 34 && next.n < 2400)
            if (!leaf) {
                for (di in 0 until 2) { for (dj in 0 until 2) next.add(Globe.pack(cf, cl + 1, cellI * 2 + di, cellJ * 2 + dj)) }
            }
            // the cell's own direction is worked out again below: cheaper than keeping it
            live.add(Globe.pack(cf or (if (leaf) 0x80 else 0), cl, cellI, cellJ))
        }
        // short of the budget, thin this level evenly instead of leaving one side of the screen bare
        val keep = (budget - drawn).toDouble() / max(1.0, live.n.toDouble() * each)
        for (li in 0 until live.n) {
            val marked = live.a[li]
            val leaf = Globe.faceOf(marked) and 0x80 != 0
            val cf = Globe.faceOf(marked) and 0x7F; val cl = Globe.levelOf(marked); val cellI = Globe.iOf(marked); val cellJ = Globe.jOf(marked)
            val x = (cellI.toDouble() * 2 + 1) * hw - 1; val y = (cellJ.toDouble() * 2 + 1) * hw - 1
            val n = (axA[cf] + axU[cf] * x + axV[cf] * y).unit()
            if (drawn >= budget) continue
            val z0 = Globe.hash(seed, cf, cl, cellI, cellJ, 0uL)
            // how many this cell holds, by what the ground is like there
            var count = 1 + (z0 and 3uL).toInt() / 2
            val up = n.dot(pole)
            when (kind) {
                Globe.Detail.CRATERS -> {
                    count += ((z0 shr 2) and 1uL).toInt()
                    // nothing is seen in the dark
                    if (n.dot(sun) < -0.1 - width) continue
                }
                Globe.Detail.DUST -> if (n.dot(sun) < -0.1 - width) continue
                Globe.Detail.STORMS, Globe.Detail.STREAKS -> {
                    val lat = asin(max(-1.0, min(1.0, up))) * 180 / Math.PI
                    var stir = if (kind == Globe.Detail.STORMS) 0.3 else 0.16
                    for (b in face.belts) { if (lat >= b[0] && lat < b[1]) stir = b[2] }
                    val u = Globe.unit(z0, 8)
                    count = if (u < stir) 1 + (z0 and 1uL).toInt() + ((z0 shr 1) and 1uL).toInt() else (if (u < stir + 0.3) 1 else 0)
                }
                Globe.Detail.HAZE -> count = 1
                Globe.Detail.EARTH -> count = 2
                // the finest cells in view are packed with granules; the coarser hold the odd larger patch
                Globe.Detail.GRANULES -> count = if (leaf) 1 else (z0 and 1uL).toInt()
            }
            for (k in 0 until count) {
                if (drawn >= budget) continue
                val z = Globe.hash(seed, cf, cl, cellI, cellJ, k.toULong() + 1uL)
                if (keep < 1 && ((z shr 58) and 63uL).toLong().toDouble() / 64 >= keep) continue
                val fx0 = x + (Globe.unit(z, 0) * 2 - 1) * hw; val fy0 = y + (Globe.unit(z, 16) * 2 - 1) * hw
                val g = Globe.unit(z, 32)
                val angle = hw * (if (kind == Globe.Detail.GRANULES) 0.05 + 0.1 * g else 0.06 + 0.22 * g * g * g)
                val nf = (axA[cf] + axU[cf] * fx0 + axV[cf] * fy0).unit()
                val facing = nf.dot(c)
                if (facing <= h) continue
                val far = (nf * R - c * d).length
                var r = view.focal * R * angle / max(far, 1e-9)
                if (r < 0.9) continue
                val p = point(nf)
                if (p.z > 0.2) {
                    r /= p.z
                    val m = r * 9
                    if (r < 60 && (p.sx < -m || p.sx > view.w + m || p.sy < -m || p.sy > view.h + m)) continue
                }
                // seen at a slant, a small round patch is narrower: a circle of the mean
                val slant = sqrt(max(0.15, (d * facing - R) / max(far, 1e-9)))
                val small = r < 2.6 && p.z > 0.2
                val did = when (kind) {
                    Globe.Detail.CRATERS -> crater(nf, angle, z, p, r, slant, small, sun, face, false)
                    Globe.Detail.DUST -> dust(nf, angle, z, p, r, slant, small, sun, face)
                    Globe.Detail.STORMS -> storm(nf, angle, z, p, r, slant, small, count > 1, false)
                    Globe.Detail.STREAKS -> storm(nf, angle, z, p, r, slant, small, false, true)
                    Globe.Detail.HAZE -> veil(nf, angle, z, p, r, slant, small)
                    Globe.Detail.EARTH -> weather(nf, angle, z, p, r, slant, small, k, sun)
                    Globe.Detail.GRANULES -> granule(nf, if (leaf) hw * (0.62 + 0.16 * g) else angle, z, p,
                        if (leaf) r * hw * (0.62 + 0.16 * g) / angle else r, slant, small, level - first, leaf)
                }
                if (did) drawn += 1
            }
        }
        if ((level - first) % 2 == 1) {
            paint(tones)
            for (i in tones.indices) tones[i] = GPath()
        }
        val t = cells; cells = next; next = t
        level += 1
    }
    paint(tones)
    for (i in tones.indices) tones[i] = GPath()
}

// ---- craters

/** Whether a place lies on one of the face's smooth plains. */
private fun Globe.plain(nf: V, face: BodyFace): Boolean {
    if (face.smooth.isEmpty()) return false
    val b = V(nf.dot(prime), nf.dot(east), nf.dot(pole))
    for (s in face.smooth) { if (b.dot(s.centre) > s.cosine) return true }
    return false
}

/** One crater. Tones: 0 bright ejecta and rays, 1 a dark floor, 2 shadow, 3 the sunlit wall. */
private fun Globe.crater(nf: V, angle: Double, z: ULong, p: Globe.P, r: Double, slant: Double, small: Boolean,
                         sun: V, face: BodyFace, tails: Boolean): Boolean {
    val up = nf.dot(sun)
    if (up < -0.06) return false
    val g = Globe.unit(z, 32)
    val smooth = plain(nf, face)
    // the plains are young: few craters and no large old ones
    if (smooth && (((z shr 50) and 3uL) != 0uL || g > 0.75)) {
        if (!(((z shr 52) and 7uL) == 0uL && !small)) return false
        return ridge(nf, angle, z, p, r, sun)
    }
    var ta = sun - nf * up
    val tl = ta.length
    ta = if (tl < 1e-6) pole.cross(nf).unit(prime) else ta * (1 / tl)
    // relief shows under a low Sun and flattens as it climbs
    val k = max(0.12, min(1.0, 1.1 - up * 1.15)) * min(1.0, max(0.0, (up + 0.06) * 8))
    val fresh = Globe.unit(z, 48) < face.rayed && g > 0.25
    if (small) {
        val q = point((nf + ta * angle).unit())
        if (!(q.z > Globe.eps)) return false
        val dx = q.sx - p.sx; val dy = q.sy - p.sy; val rr = r * slant
        if (fresh) tones[0].circle(p.sx, p.sy, rr * 2.2)
        tones[2].circle(p.sx + dx * 0.34 * k, p.sy + dy * 0.34 * k, rr * 0.66)
        tones[3].circle(p.sx - dx * 0.36 * k, p.sy - dy * 0.36 * k, rr * 0.6)
        return true
    }
    frame(nf, ta, nf.cross(ta), angle, p, r)
    val n = if (r < 6) 4 else (if (r < 16) 6 else (if (r < 60) 9 else 14))
    if (fresh) {
        oval(0.0, 0.0, 1.9, 1.9, n * 2 + 2, lump = 0.2, z = z); emit(0)
        if (r > 3.5) {
            val rays = 6 + ((z shr 20) and 3uL).toInt()
            for (j in 0 until rays) {
                val zz = z * (j.toULong() * 2uL + 3uL)
                val t = 2 * Math.PI * (j.toDouble() + Globe.unit(zz, 8) * 0.7) / rays.toDouble()
                val len = 3 + 6 * Globe.unit(zz, 24); val w = 0.07
                loc.add(1.3 * cos(t - w)); loc.add(1.3 * sin(t - w))
                loc.add(len * cos(t)); loc.add(len * sin(t))
                loc.add(1.3 * cos(t + w)); loc.add(1.3 * sin(t + w))
                emit(0)
            }
        }
    } else if (((z shr 54) and 7uL) == 0uL && g > 0.4) {
        // flooded with dark lava
        oval(0.0, 0.0, 0.86, 0.86, n * 2, lump = 0.08, z = z); emit(1)
    }
    if (tails && ((z shr 57) and 1uL) == 0uL) {
        // the wind's tail of dark sand, the same way for neighbors
        val b = V(nf.dot(prime), nf.dot(east), nf.dot(pole)); val turn = 2.2 * b.z + 1.4 * b.x
        val across = pole.cross(nf).unit(prime); val along = nf.cross(across)
        val w = across * cos(turn) + along * sin(turn)
        val wind = atan2(w.dot(nf.cross(ta)), w.dot(ta))
        for (i in 0..4) {
            val f = i.toDouble() / 4; val t = Math.PI * (f - 0.5)
            loc.add(0.9 * cos(t)); loc.add(0.9 * sin(t))
        }
        loc.add(-5.0); loc.add(0.3)
        // turn the tail to the wind
        val ct = cos(wind); val st = sin(wind)
        for (i in 0 until loc.n / 2) { val x = loc[2 * i]; val y = loc[2 * i + 1]; loc[2 * i] = x * ct - y * st; loc[2 * i + 1] = x * st + y * ct }
        emit(1)
    }
    lune(1.0, 0.05 + 0.75 * k, n, 1.0); emit(2)
    lune(1.08, 0.04 + 0.55 * k, n, -1.0); emit(3)
    if (r > 22 && g > 0.5) {
        // a large one has a central peak, lit on one side
        oval(-0.06 * k, 0.0, 0.13, 0.13, 6); emit(3)
        oval(0.1 * k, 0.0, 0.12, 0.1, 6); emit(2)
    }
    return true
}

/** A wrinkle ridge on a plain: a thin lit line with its shadow beside it. */
private fun Globe.ridge(nf: V, angle: Double, z: ULong, p: Globe.P, r: Double, sun: V): Boolean {
    val up = nf.dot(sun)
    if (!(up > 0 && up < 0.75 && r > 3)) return false
    var ta = sun - nf * up
    ta = ta.unit(prime)
    frame(nf, ta, nf.cross(ta), angle * 2.2, p, r * 2.2)
    val turn = Math.PI * (0.25 + 0.5 * Globe.unit(z, 8))
    ribbon(1.0, 0.035, 0.12, turn, -0.03); emit(3)
    ribbon(1.0, 0.035, 0.12, turn, 0.03); emit(2)
    return true
}

// ---- Mars

/** Tones: 0 pale dust, 1 dark sand, 2 shadow, 3 a sunlit wall. */
private fun Globe.dust(nf: V, angle: Double, z: ULong, p: Globe.P, r: Double, slant: Double, small: Boolean, sun: V, face: BodyFace): Boolean {
    val pick = ((z shr 40) and 15uL).toInt()
    if (pick < 5) return crater(nf, angle, z, p, r, slant, small, sun, face, true)
    if (nf.dot(sun) < -0.06) return false
    val tone = if (((z shr 44) and 1uL) == 0uL) 0 else 1
    if (small) { tones[tone].circle(p.sx, p.sy, r * slant * 1.6); return true }
    val ta = pole.cross(nf).unit(prime); val tb = nf.cross(ta)
    if (pick < 12) {
        // a drift, wider than it is tall
        frame(nf, ta, tb, angle * 2.4, p, r * 2.4)
        oval(0.0, 0.0, 1.0, 0.45 + 0.4 * Globe.unit(z, 8), if (r < 8) 9 else 16, turn = (Globe.unit(z, 24) - 0.5) * 1.2, lump = 0.2, z = z)
        emit(tone)
    } else {
        // a channel or a line of dunes
        frame(nf, ta, tb, angle * 3, p, r * 3)
        ribbon(1.0, 0.07, 0.2, Math.PI * Globe.unit(z, 8)); emit(1)
    }
    return true
}

// ---- the giants

/** Tones: 0 dark, 1 pale, 2 the body's own accent (a barge, a bright cloud). */
private fun Globe.storm(nf: V, angle: Double, z: ULong, p: Globe.P, r: Double, slant: Double, small: Boolean, busy: Boolean, calm: Boolean): Boolean {
    val pick = ((z shr 40) and 15uL).toInt()
    var tone = if (((z shr 44) and 1uL) == 0uL) 0 else 1
    if (calm) tone = if (pick < 3) 2 else (if (tone == 0 && pick < 9) 0 else 1) else if (busy && pick == 15) tone = 2
    val streak = if (calm) pick >= 2 else pick < 8
    val ta = pole.cross(nf).unit(prime); val tb = nf.cross(ta)
    val u = Globe.unit(z, 8); val v = Globe.unit(z, 24)
    if (small) {
        // stretched along the latitude: three in a row
        val q = point((nf + ta * (angle * 1.1)).unit())
        val rr = r * slant * (if (streak) 0.6 else 1.0)
        val ox = if (q.z > Globe.eps) q.sx - p.sx else rr; val oy = if (q.z > Globe.eps) q.sy - p.sy else 0.0
        tones[tone].circle(p.sx, p.sy, rr); tones[tone].circle(p.sx + ox, p.sy + oy, rr * 0.72); tones[tone].circle(p.sx - ox, p.sy - oy, rr * 0.72)
        return true
    }
    frame(nf, ta, tb, angle, p, r, grid = true)
    if (streak) {
        lens(3 + 6 * u, 0.14 + 0.22 * v, (v - 0.5) * 0.1); emit(tone)
    } else {
        val a = 1.3 + 0.9 * u; val b = 0.55 + 0.35 * v
        oval(0.0, 0.0, a, b, if (r < 8) 8 else 14); emit(tone)
        if (r > 7 && pick and 1 == 0) {
            // an eye of the other tone
            oval(0.0, 0.0, a * 0.5, b * 0.5, 8); emit(if (tone == 0) 1 else 0)
        }
    }
    return true
}

// ---- Venus

/** Tones: 0 a darker streak, 1 a paler one. */
private fun Globe.veil(nf: V, angle: Double, z: ULong, p: Globe.P, r: Double, slant: Double, small: Boolean): Boolean {
    val tone = if (((z shr 44) and 1uL) == 0uL) 0 else 1
    if (small) { tones[tone].circle(p.sx, p.sy, r * slant); return true }
    val ta = pole.cross(nf).unit(prime); val tb = nf.cross(ta)
    frame(nf, ta, tb, angle, p, r, grid = true)
    // swept back toward the west on both sides of the equator
    val lean = max(-0.6, min(0.6, -nf.dot(pole) * 1.6))
    lens(3 + 4 * Globe.unit(z, 8), 0.3 + 0.3 * Globe.unit(z, 24), lean); emit(tone)
    return true
}

// ---- the Earth

/**
 * How much of the sky is cloud at a latitude, 0 to 1: the storm tracks near fifty degrees and the wet belt just
 * north of the equator, with the dry belts between.
 */
internal fun Globe.Companion.cloud(lat: Double): Double {
    val a = abs(lat)
    val tracks = exp(-(a - 52) * (a - 52) / 400); val wet = exp(-(lat - 6) * (lat - 6) / 40); val dry = exp(-(a - 24) * (a - 24) / 90)
    return max(0.05, min(0.9, 0.3 + 0.5 * tracks + 0.35 * wet - 0.22 * dry))
}

/** Tones: 0 darker ground, 1 paler ground, 2 cloud. */
private fun Globe.weather(nf: V, angle: Double, z: ULong, p: Globe.P, r: Double, slant: Double, small: Boolean, which: Int, sun: V): Boolean {
    val lat = asin(max(-1.0, min(1.0, nf.dot(pole)))) * 180 / Math.PI
    val u = Globe.unit(z, 8); val v = Globe.unit(z, 24)
    val ta = pole.cross(nf).unit(prime); val tb = nf.cross(ta)
    if (which == 0) {
        if (!(u < Globe.cloud(lat))) return false
        if (small) {
            val rr = r * slant * 1.5
            tones[2].circle(p.sx, p.sy, rr); tones[2].circle(p.sx + rr * 1.1, p.sy + rr * (v - 0.5), rr * 0.7); tones[2].circle(p.sx - rr, p.sy + rr * (0.5 - v), rr * 0.75)
            return true
        }
        frame(nf, ta, tb, angle * 1.6, p, r * 1.6)
        // a clump: a few lumps round a middle
        val lumps = 3 + ((z shr 40) and 3uL).toInt(); val n = if (r < 6) 7 else 10
        for (j in 0 until lumps) {
            val zz = z * (j.toULong() * 2uL + 5uL)
            val t = 2 * Math.PI * Globe.unit(zz, 4); val far = if (j == 0) 0.0 else 0.5 + 0.8 * Globe.unit(zz, 20)
            oval(far * cos(t) * 1.5, far * sin(t) * 0.8, 0.6 + 0.6 * Globe.unit(zz, 36), 0.4 + 0.4 * Globe.unit(zz, 44), n, turn = (v - 0.5), lump = 0.3, z = zz)
            emit(2)
        }
        return true
    }
    // the ground: only on land, and only by day
    if (!(nf.dot(sun) > -0.05)) return false
    val lon = atan2(nf.dot(east), nf.dot(prime)) * 180 / Math.PI
    if (!Transit.isLand(lat, lon)) return false
    val tone = if (((z shr 44) and 1uL) == 0uL) 0 else 1
    if (small) { tones[tone].circle(p.sx, p.sy, r * slant * 1.4); return true }
    if (((z shr 45) and 3uL) == 0uL) {
        // a range of hills: a dark line and a pale one beside it
        frame(nf, ta, tb, angle * 2.5, p, r * 2.5)
        val turn = Math.PI * u
        ribbon(1.0, 0.06, 0.18, turn, -0.05); emit(1)
        ribbon(1.0, 0.06, 0.18, turn, 0.05); emit(0)
    } else {
        frame(nf, ta, tb, angle * 2.2, p, r * 2.2)
        oval(0.0, 0.0, 1.0, 0.5 + 0.4 * v, if (r < 8) 9 else 16, turn = (u - 0.5) * 3, lump = 0.22, z = z); emit(tone)
    }
    return true
}

// ---- the Sun

/** Tones: 0 the dark lanes, 1 bright cells, 2 a pore. */
private fun Globe.granule(nf: V, angle: Double, z: ULong, p: Globe.P, r: Double, slant: Double, small: Boolean, deep: Int, packed: Boolean): Boolean {
    val pick = ((z shr 40) and 31uL).toInt()
    val ta = pole.cross(nf).unit(prime); val tb = nf.cross(ta)
    if (packed) {
        // a cell of hot gas come up, with the cooler lane it sinks back down round its edge
        if (r < 2.6) { tones[0].circle(p.sx, p.sy, r * slant); tones[1].circle(p.sx, p.sy, r * slant * 0.7); return true }
        frame(nf, ta, tb, angle, p, r)
        val turn = Globe.unit(z, 24) * 3; val flat = 0.75 + 0.25 * Globe.unit(z, 8); val n = if (r < 9) 7 else 10
        oval(0.0, 0.0, 1.0, flat, n, turn = turn, lump = 0.25, z = z); emit(0)
        oval(0.0, 0.0, 0.74, flat * 0.74, n, turn = turn, lump = 0.25, z = z); emit(1)
        if (pick == 0) { oval(0.9, 0.3, 0.22, 0.2, 6); emit(2) }
        return true
    }
    // bright patches gather toward the limb, where the face is dimmer
    val limb = nf.dot(c) < h + 0.45 * (1 - h)
    val tone = if (pick and 1 == 0 || (limb && pick and 2 == 0)) 1 else 0
    if (small) { tones[tone].circle(p.sx, p.sy, r * slant * 1.5); return true }
    frame(nf, ta, tb, angle * 1.7, p, r * 1.7)
    oval(0.0, 0.0, 1.0, 0.75 + 0.25 * Globe.unit(z, 8), if (r < 8) 7 else 11, turn = Globe.unit(z, 24) * 3, lump = 0.3, z = z)
    emit(tone)
    return true
}
