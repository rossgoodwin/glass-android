package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Look
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.Vector
import io.github.cosinekitty.astronomy.rotationGalEqj
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The sky behind the bodies, in the flight's frame. From TransitStars.swift.
 *
 * The Milky Way is the glass's own: the band's dots and the nearest galaxies' (a published outline of the Milky Way,
 * here as the resources galaxy_band.txt and galaxy_near.txt), each turned from the galaxy's frame to the J2000
 * equator's (the library's rotation) and on to the ecliptic's by the same tilt the Ephemeris uses.
 *
 * The stars are real too: the Yale Bright Star Catalogue's, down to the faintest a good eye sees on a dark night
 * (the resource stars.txt). Each is turned from the J2000 equator's frame to the ecliptic's by the same tilt, so the
 * constellations stand where they do among the planets. A star's size and strength come from its magnitude and its
 * color from its B-V. The stars are too far for the craft's place to move them: only its speed does (aberration),
 * which also tints them.
 */
internal object Stars {
    /** A point of the band: its direction, and which of the two looks it takes (`tiers`). */
    class Star(val dir: V, val tier: Int)

    class Tier(val r: Double, val a: Double)

    /** The band's dots, strong and faint: each one's radius (points) and strength. */
    val tiers: List<Tier> = listOf(Tier(0.7, 0.3), Tier(0.55, 0.19))

    /** How many of the dots are the band's own; the rest are the nearest galaxies'. */
    const val bandCount = 355

    private fun galVec(l: Double, b: Double): DoubleArray {
        val rad = Math.PI / 180
        val c = cos(b * rad)
        return doubleArrayOf(c * cos(l * rad), c * sin(l * rad), sin(b * rad))
    }

    // each dot's step of brightness among the nearest galaxies, by its galaxy
    private val nearLevels = intArrayOf(4, 4, 1, 4, 1)

    /**
     * Each dot as a direction in the galaxy's own frame (the band's, then the five nearest galaxies'). The band's
     * table holds longitude and latitude in tenths of a degree and a step of brightness; the nearest galaxies' holds
     * hundredths of a degree and which galaxy.
     */
    val galaxy: List<DoubleArray> by lazy {
        val n = shortTable("galaxy_band.txt"); val m = shortTable("galaxy_near.txt")
        val out = ArrayList<DoubleArray>()
        for (i in 0 until n.size / 3) out.add(galVec(n[i * 3].toDouble() / 10, n[i * 3 + 1].toDouble() / 10))
        for (i in 0 until m.size / 3) out.add(galVec(m[i * 3].toDouble() / 100, m[i * 3 + 1].toDouble() / 100))
        out
    }
    val galaxyLevels: IntArray by lazy {
        val n = shortTable("galaxy_band.txt"); val m = shortTable("galaxy_near.txt")
        IntArray(n.size / 3 + m.size / 3) { i -> if (i < n.size / 3) n[i * 3 + 2].toInt() else nearLevels[m[(i - n.size / 3) * 3 + 2].toInt()] }
    }
    /** The galaxy's three axes as J2000 directions (the library's rotation from the galaxy's frame). */
    val galaxyAxes: List<DoubleArray> by lazy {
        val t = Time.fromMillisecondsSince1970(0L); val g = rotationGalEqj()
        (0 until 3).map { i ->
            val q = g.rotate(Vector(if (i == 0) 1.0 else 0.0, if (i == 1) 1.0 else 0.0, if (i == 2) 1.0 else 0.0, t))
            doubleArrayOf(q.x, q.y, q.z)
        }
    }

    val band: List<Star> by lazy {
        val ct = cos(Transit.tilt); val st = sin(Transit.tilt); val ax = galaxyAxes; val lev = galaxyLevels
        galaxy.mapIndexed { i, g ->
            val e = DoubleArray(3) { k -> ax[0][k] * g[0] + ax[1][k] * g[1] + ax[2][k] * g[2] }
            Star(V(e[0], e[1] * ct + e[2] * st, -e[1] * st + e[2] * ct).unit(), if (lev[i] >= 3) 0 else 1)
        }
    }

    // ---- the catalog

    /** The catalog's stars as the window wants them, brightest first: worked out once, the first time the sky is drawn. */
    class Catalog(n: Int) {
        /** The Harvard Revised number, V, and B-V (null where the catalog gives none). */
        val hr = IntArray(n); val mag = DoubleArray(n); val bv = arrayOfNulls<Double>(n)
        /** The direction in the flight's frame, one long, as three runs so the frame's loop reads plain numbers. */
        val x = DoubleArray(n); val y = DoubleArray(n); val z = DoubleArray(n)
        /** The radius drawn, points, and the look: strength and color. */
        val r = DoubleArray(n); val look = IntArray(n)
        val count: Int get() = hr.size

        fun dir(i: Int): V = V(x[i], y[i], z[i])
        /** Where a star is in the run, by its HR number. */
        fun index(hr: Int): Int? { val i = this.hr.indexOf(hr); return if (i < 0) null else i }
        /** How many stars are as bright as `limit` or brighter: a run from the start. */
        fun count(limit: Double): Int {
            var lo = 0; var hi = count
            while (lo < hi) { val mid = (lo + hi) / 2; if (mag[mid] <= limit) lo = mid + 1 else hi = mid }
            return lo
        }
    }

    /**
     * The table: for each star its HR number, right ascension (-32768 to 32767 for the whole circle), declination in
     * 360ths of a degree, V in hundredths and B-V in hundredths, brightest first.
     */
    val table: ShortArray by lazy { shortTable("stars.txt") }
    const val tableCount = 5080

    val catalog: Catalog by lazy {
        val ct = cos(Transit.tilt); val st = sin(Transit.tilt); val t = table; val n = t.size / 5
        val c = Catalog(n)
        for (i in 0 until n) {
            val ra = (t[5 * i + 1].toDouble() + 32768) / 65536 * 2 * Math.PI
            val dec = t[5 * i + 2].toDouble() / 360 * Math.PI / 180
            val m = t[5 * i + 3].toDouble() / 100
            val b: Double? = if (t[5 * i + 4] == noColor) null else t[5 * i + 4].toDouble() / 100
            // the equator's frame, then about x by the tilt to the ecliptic's, as the Ephemeris turns a planet
            val e0 = cos(dec) * cos(ra); val e1 = cos(dec) * sin(ra); val e2 = sin(dec)
            c.hr[i] = t[5 * i].toInt(); c.mag[i] = m; c.bv[i] = b
            c.x[i] = e0; c.y[i] = e1 * ct + e2 * st; c.z[i] = -e1 * st + e2 * ct
            c.r[i] = radius(m); c.look[i] = look(m, b)
        }
        c
    }

    /** What the table holds where the catalog gives no B-V. */
    const val noColor: Short = 9999

    // ---- size, strength, color

    /** The faintest star the table holds, and the smallest and largest a star is drawn, points across its radius. */
    const val faintest = 6.0
    const val least = 0.5
    const val largest = 2.1

    /**
     * A star's radius, points, from its magnitude. The light itself grows a hundredfold in five magnitudes, which no
     * screen can show as area, so the radius grows gently: about a quarter for each magnitude.
     */
    fun radius(mag: Double): Double = min(largest, least * 10.0.pow(0.095 * (faintest - mag)))

    /**
     * The strengths a star can take, brightest first: full for first magnitude, falling a step a magnitude to the
     * faint stars that only fill the sky in. Steps, so a frame is a few shapes.
     */
    val strengths: DoubleArray = doubleArrayOf(1.0, 0.86, 0.7, 0.54, 0.38, 0.26)
    fun strength(mag: Double): Int = max(0, min(strengths.size - 1, floor(mag - 0.5).toInt()))

    /**
     * The colors a star can take, by B-V from -0.3 in steps of 0.3 to 1.8: blue-white, white near 0.3, yellow by the
     * Sun's 0.65, orange near 1.2, red at 1.8, with the blue held back a little, as stars show less color than their
     * spectra promise.
     */
    val hues: List<RGBA> = listOf(RGBA.rgb(168, 196, 255), RGBA.rgb(204, 220, 255), RGBA.rgb(255, 251, 246), RGBA.rgb(255, 239, 196),
        RGBA.rgb(255, 221, 166), RGBA.rgb(255, 200, 138), RGBA.rgb(255, 178, 118), RGBA.rgb(255, 158, 104))
    /** The step for a star with no B-V in the catalog: white. */
    const val plain = 2
    fun hue(bv: Double?): Int {
        if (bv == null) return plain
        return max(0, min(hues.size - 1, roundAway((bv + 0.3) / 0.3).toInt()))
    }

    /** A star's look, one number: its strength's step and its color's. */
    fun look(mag: Double, bv: Double?): Int = strength(mag) * hues.size + hue(bv)
    val looks: Int get() = strengths.size * hues.size

    /**
     * A star's color at rest: its own, drawn a little toward the glass's line color so the sky sits with the rest of
     * the display, and all the way to it on Brightly's paper, where the stars are ink.
     */
    fun color(hue: Int, look: Look): RGBA = Look.mix(hues[hue], look.cur, 0.25 + 0.75 * look.day)

    // ---- the frame

    /** How many steps of color either side of none. */
    const val steps = 3
    /** The Doppler factor at the last step: the limit's own, dead ahead. */
    const val most = 1.2247

    /**
     * The headlight effect: light from ahead arrives not only bluer but stronger, and from astern weaker. A star's
     * whole brightness goes as the fourth power of its Doppler factor. Drawn as the dot's area, so its radius goes
     * as the square, a step at a time with the color.
     */
    val swell: DoubleArray = DoubleArray(2 * steps + 1) { i ->
        val d = 1 + (i - steps).toDouble() * (most - 1) / steps.toDouble()
        d * d
    }

    /**
     * The sky through the window: every point where the craft's speed puts it, in a color by the Doppler factor
     * there, bluer ahead and redder astern, a step at a time so a frame is a few shapes, not thousands. `limit` is
     * the faintest magnitude drawn and `cap` the most stars in one frame, brightest first.
     */
    fun draw(g: Pict, view: View, look: Look, limit: Double = faintest, cap: Int = 2400) {
        val tints = 2 * steps + 1
        val per = (most - 1) / steps.toDouble()
        val paths = Array(tiers.size * tints) { GPath() }
        for (s in band) {
            val q = view.window(s.dir)
            if (!(q.z > View.near)) continue
            val x = view.cx + view.focal * q.x / q.z; val y = view.cy - view.focal * q.y / q.z
            if (!view.shows(x, y, 2.0)) continue
            val dop = view.gamma * (1 + view.beta * s.dir.dot(view.nose))
            val k = max(-steps, min(steps, roundAway((dop - 1) / per).toInt()))
            paths[s.tier * tints + k + steps].circle(x, y, tiers[s.tier].r * swell[k + steps])
        }
        for (t in tiers.indices) {
            for (k in -steps..steps) {
                val p = paths[t * tints + k + steps]
                if (!p.isEmpty) g.fill(p, tint(look.cur, k).at(tiers[t].a))
            }
        }
        stars(g, view, look, limit, cap)
    }

    /**
     * The catalog's stars. A star is dropped by one dot product if it is behind the window or outside the cone that
     * holds the screen's corners, before anything is worked out for it; the cone is turned back through the
     * aberration, so the test is on the star's true direction.
     */
    fun stars(g: Pict, view: View, look: Look, limit: Double, cap: Int) {
        val c = catalog; val n = c.count(limit)
        if (!(n > 0 && cap > 0)) return
        val tints = 2 * steps + 1; val per = (most - 1) / steps.toDouble(); val margin = largest
        val nose = view.nose; val right = view.right; val up = view.up
        val beta = view.beta; val gamma = view.gamma; val focal = view.focal; val cx = view.cx; val cy = view.cy
        val corner = sqrt((cx + margin) * (cx + margin) + (cy + margin) * (cy + margin))
        val edge = max(View.near, focal / sqrt(focal * focal + corner * corner))
        val least = (edge - beta) / (1 - beta * edge)
        val paths = Array(looks * tints) { GPath() }
        var drawn = 0
        val xs = c.x; val ys = c.y; val zs = c.z
        for (i in 0 until n) {
            val dx = xs[i]; val dy = ys[i]; val dz = zs[i]
            val mu = dx * nose.x + dy * nose.y + dz * nose.z
            if (mu < least) continue
            val k = 1 + beta * mu; val z = (mu + beta) / k; val s = focal / (gamma * k * z)
            val x = cx + (dx * right.x + dy * right.y + dz * right.z) * s
            val y = cy - (dx * up.x + dy * up.y + dz * up.z) * s
            if (x < -margin || x > view.w + margin || y < -margin || y > view.h + margin) continue
            val step = max(-steps, min(steps, roundAway((gamma * k - 1) / per).toInt()))
            paths[c.look[i] * tints + step + steps].circle(x, y, c.r[i] * swell[step + steps])
            drawn += 1
            if (drawn >= cap) break
        }
        // the faint first, so a bright star that shares a pixel with a faint one is on top
        for (a in strengths.indices.reversed()) {
            for (h in hues.indices) {
                val base = color(h, look)
                for (k in -steps..steps) {
                    val p = paths[(a * hues.size + h) * tints + k + steps]
                    if (!p.isEmpty) g.fill(p, tint(base, k).at(strengths[a]))
                }
            }
        }
    }

    /** A color moved `k` steps toward blue (above 0) or red (below): never far, the tint is quiet. */
    fun tint(c: RGBA, k: Int): RGBA {
        if (k == 0) return c
        val to = if (k > 0) RGBA.rgb(150, 190, 255) else RGBA.rgb(255, 150, 110)
        val f = 0.6 * abs(k).toDouble() / steps.toDouble()
        return RGBA(c.r + (to.r - c.r) * f, c.g + (to.g - c.g) * f, c.b + (to.b - c.b) * f, c.a)
    }
}
