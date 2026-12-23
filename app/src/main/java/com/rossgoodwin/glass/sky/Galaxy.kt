package com.rossgoodwin.glass.sky

import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import io.github.cosinekitty.astronomy.Body
import io.github.cosinekitty.astronomy.Observer
import io.github.cosinekitty.astronomy.RotationMatrix
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.Vector
import io.github.cosinekitty.astronomy.illumination
import io.github.cosinekitty.astronomy.rotationEqjHor
import io.github.cosinekitty.astronomy.rotationGalEqj
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * The galaxy on the central sphere, ported from the page's ui.js ("the galaxy": galAt, galLerp, galSeat, galDraw,
 * galDim, galFacts; the note above GAL there has the author's brief of 2026-11-29). In every view, with or without a
 * birth date:
 *   - the Milky Way's band as dots in the line colour, each with one seat in the sky by galactic longitude and latitude
 *     (GalaxyDots, the page's own table, written by galaxy_build.py from a published catalogue of the
 *     Milky Way's outline; no dot or gap is made up). Hollow on the far side, fainter under the ground;
 *   - the band's strength by the Sun's height and the Moon's height and lit share (dim), never under GAL_MIN;
 *   - a black hole's mark where Sagittarius A* lies (a disc in the ground's colour, a thin ring, heavier along one
 *     side, four ticks pointing outward: it is far larger than drawn, and stands outside Sky.bodSize), and a dotted
 *     ring at the anticentre;
 *   - two names with the other labels, "Galactic centre" and "Milky Way", placed by Labels.fit while hidden;
 *   - the galaxy's plane (galPlane, galPlaneDraw; the author, 2026-11-29): a disc through the sphere's middle, the plane
 *     b = 0, cut in two where it crosses the plane of the screen. The far half draws here, under the dots; the near half
 *     draws after the bodies (planeNear, called from Picture.sphere). The fill is the line colour at low strength,
 *     strongest toward the centre (PL_F); the rim a thin line shaded the same way (PL_R), dashed and thinner behind by
 *     the sphere's own rule. Neither dims with the sky. The fill opens over the rune's clearing. Eight spokes cross it,
 *     45 degrees apart from the clearing's edge (or past the clock's place) to the rim, the one toward the galactic centre a little stronger
 *     (PL_SW, PL_SO), each on its own half by the same rule. Its name, "Galactic plane", stands on the disc, PL_SEAT
 *     of the way out along whichever of PL_SEATS (half way between spokes) reaches furthest across the glass;
 *   - with no birth date, the Sun's path as a plain dotted line (the hoop's own reckoning, Houses.eclHor);
 *   - the swarm ("the swarm" in ui.js; the author's decisions, 2026-11-29): the Milky Way's satellite dwarf galaxies
 *     (GalaxyDots.DWARF, from Andrew Pace's Local Volume Database by galaxy_build.py's rule), each a tiny unnamed mark
 *     at its true place, under the band's dots and quieter than its fainter ones (SW_R), with no step of brightness, no
 *     black hole and no breath. Hollow on the far side, fainter under the ground, dimmed with the band. One label,
 *     "Dwarf galaxies" (Labels.DW), by the mark above the ground with the most of the swarm within SW_NEAR, chosen
 *     only while the labels are hidden (pickSwarm);
 *   - the five nearest named galaxies (NGX, ngxGal, bhMark, bhApp, bhDrawn in ui.js; the author, 2026-11-29; the note
 *     above NGX there has his brief and every source): each in its true direction, as dots inside its catalogued
 *     ellipse (GalaxyDots.NEAR, drawn with the band's dots), a name with the other labels, a hairline ellipse for
 *     the Sagittarius dwarf and Triangulum, and a black hole's mark for M31*, M32's and the Large Magellanic Cloud's
 *     candidate (dotted), sized among the black holes by apparent width against Sagittarius A*, squeezed by
 *     Sky.BR_POW. Every black hole's ring, Sagittarius A*'s too, takes the breath's strength (Scene.breath: opacity
 *     only; the mark never moves or changes size, and stands at full strength under "Remove animations").
 * The astronomy is the library's (rotationGalEqj, then rotationEqjHor), as on the page. All of this stands on the
 * glass's side of the firewall (voice ruling FC 52): it reads the sky and nothing heard.
 */
class GalAt(@JvmField val t: Long, @JvmField val M: Array<DoubleArray>, @JvmField val c: DoubleArray, @JvmField val dim: Double, @JvmField val ecl: Array<Array<DoubleArray>>?)

/** One of the nearest galaxies (NGX in ui.js). sun: its black hole's mass in Suns, or 0 for none known. cand: nobody has confirmed that black hole. ring: its catalogued ellipse draws as a hairline. */
class Near(@JvmField val id: String, @JvmField val name: String, @JvmField val ra: Double, @JvmField val dec: Double, @JvmField val kpc: Double, @JvmField val sun: Double, @JvmField val cand: Boolean, @JvmField val ring: Boolean)

/** One of the fifteen (IG.list's entries): kind (0 cluster, 1 supercluster, 2 void, 3 wall, 4 attractor), shape (0 disc, 1 ring, 2 line, 3 cap, 4 point), tier (1 established, 0 contested, drawn dotted), its middle in the galaxy's frame, its width in degrees, its seats, and its outline or line (an odd count of points: strokes of three). */
class Ig(@JvmField val i: Int, @JvmField val key: String, @JvmField val name: String, @JvmField val kind: Int, @JvmField val shape: Int, @JvmField val tier: Int,
         @JvmField val g: DoubleArray, @JvmField val w: Double) {
    @JvmField val big = w > Galaxy.IG_BIG
    @JvmField val q = if (big) Galaxy.IG_QUIET else 1.0
    @JvmField val seats = ArrayList<DoubleArray>()
    @JvmField var pts: Array<DoubleArray>? = null
    val ns get() = pts?.let { (it.size - 1) / 2 } ?: 0
}

class Galaxy {
    companion object {
        const val BH_SUN = 4.3e6            // Sagittarius A*: its mass in Suns, and its distance in kpc (BH_SUN, BH_KPC in ui.js, with the sources)
        const val BH_KPC = 8.28
        const val M32_GAP = 1.2             // the room between M31*'s ring and M32's, on the 1000-unit glass
        const val RING_N = 24               // NGX_RING: the hairline's points, its weight, its strength
        const val RING_W = 0.6
        const val RING_O = 0.55
        /** NGX in ui.js: the same places, distances and masses, from the same sources. */
        @JvmField val NGX = arrayOf(
            Near("lmc", "Large Magellanic Cloud", 80.8938, -69.7561, 49.59, 6e5, true, false),
            Near("smc", "Small Magellanic Cloud", 13.1867, -72.8286, 62.44, 0.0, false, false),
            Near("sgr", "Sagittarius Dwarf", 283.8313, -30.5453, 26.5, 0.0, false, true),
            Near("m31", "Andromeda", 10.6847, 41.2688, 761.0, 1.4e8, false, false),
            Near("m33", "Triangulum", 23.4621, 30.6602, 840.0, 0.0, false, true))
        /** M32, whose black hole's mark stands beside M31*'s (NGX's "by"). */
        @JvmField val M32 = Near("m32", "M32", 10.6743, 40.8652, 761.0, 2.5e6, false, false)
        const val M31 = 3                   // Andromeda's place in NGX
        /** bhApp: how wide the event horizon looks from here, as a share of Sagittarius A*'s. */
        fun bhApp(sun: Double, kpc: Double) = (sun / BH_SUN) / (kpc / BH_KPC)
        /** bhDrawn: the mark's size as a share of Sagittarius A*'s mark, by the bodies' own squeeze. */
        fun bhDrawn(app: Double) = app.pow(Sky.BR_POW)
        /** A black hole's mark as a share of Sagittarius A*'s, or 0 for a galaxy with none. */
        fun bhScale(o: Near) = if (o.sun > 0) bhDrawn(bhApp(o.sun, o.kpc)) else 0.0
        fun eqVec(ra: Double, dec: Double): DoubleArray { val c = cos(dec * RAD); return doubleArrayOf(c * cos(ra * RAD), c * sin(ra * RAD), sin(dec * RAD)) }
        /** The galaxy's three axes as J2000 directions (the library's rotationGalEqj), so a dot with each gives a J2000 direction's galactic x, y and z. */
        private val AXES: Array<DoubleArray> by lazy {
            val t = time(0L); val g: RotationMatrix = rotationGalEqj()
            Array(3) { val q = g.rotate(Vector(if (it == 0) 1.0 else 0.0, if (it == 1) 1.0 else 0.0, if (it == 2) 1.0 else 0.0, t)); doubleArrayOf(q.x, q.y, q.z) }
        }
        /** ngxGal's turn: a J2000 direction in the galaxy's own frame, so the galaxy's turn (M) carries it like a dot. */
        fun toGal(e: DoubleArray) = doubleArrayOf(Sky.dot(AXES[0], e), Sky.dot(AXES[1], e), Sky.dot(AXES[2], e))
        /** Each of NGX in the galaxy's frame, then M32. */
        val NG_G: Array<DoubleArray> by lazy { Array(NGX.size + 1) { val o = if (it < NGX.size) NGX[it] else M32; toGal(eqVec(o.ra, o.dec)) } }
        /** Each one's catalogued width, height and angle (GalaxyDots.NEAR_DIM). */
        val NG_DIM: DoubleArray by lazy { GalaxyDots.NEAR_DIM.trim().split(" ").filter { it.isNotEmpty() }.map { it.toDouble() }.toDoubleArray() }
        /** The catalogued ellipse of galaxy i, in the galaxy's frame: along the major axis at its position angle from north through east, on the plane touching the sky at its middle (ngxGal). */
        fun ellipse(i: Int): Array<DoubleArray> {
            val o = NGX[i]; val a = NG_DIM[i * 3] / 120 * RAD; val b = NG_DIM[i * 3 + 1] / 120 * RAD; val pa = NG_DIM[i * 3 + 2] * RAD
            val c = eqVec(o.ra, o.dec); val e = doubleArrayOf(-sin(o.ra * RAD), cos(o.ra * RAD), 0.0); val n = Sky.cross(c, e)
            return Array(RING_N + 1) { k ->
                val t = k.toDouble() / RING_N * 2 * Math.PI; val x = a * cos(t); val y = b * sin(t)
                val no = tan(x * cos(pa) - y * sin(pa)); val ea = tan(x * sin(pa) + y * cos(pa))
                val w = doubleArrayOf(c[0] + ea * e[0] + no * n[0], c[1] + ea * e[1] + no * n[1], c[2] + ea * e[2] + no * n[2]); val l = sqrt(Sky.dot(w, w))
                toGal(doubleArrayOf(w[0] / l, w[1] / l, w[2] / l))
            }
        }
        val NG_EL: Array<Array<DoubleArray>?> by lazy { Array(NGX.size) { if (NGX[it].ring) ellipse(it) else null } }
        /** Where a J2000 place stands over the observer: its height and its bearing, in degrees to a tenth (galFacts' galaxies and black_holes). */
        fun place(ms: Long, lat: Double, lon: Double, ra: Double, dec: Double): DoubleArray {
            val v = mul(eqj(ms, lat, lon), eqVec(ra, dec)); fun r1(x: Double) = Math.round(x * 10) / 10.0
            return doubleArrayOf(r1(asin(max(-1.0, min(1.0, v[2]))) / RAD), r1((atan2(v[0], v[1]) / RAD + 360) % 360))
        }

        const val SGR_RA = 266.41683708     // Sagittarius A*, J2000 (Reid and Brunthaler, 2004)
        const val SGR_DEC = -29.00781056
        const val BH_KM = 2.54e7            // its event horizon's width (BH_KM in ui.js)
        const val BH_R = 5.5                // its mark's radius on the 1000-unit glass
        const val GAL_MIN = 0.3
        @JvmField val GAL_R = doubleArrayOf(0.85, 1.25)
        @JvmField val SEATS = doubleArrayOf(60.0, 90.0, 120.0, 240.0, 270.0, 300.0)
        private const val Z_LOW = 0.42
        const val STEP = 60000L
        const val PL_SEAT = 0.55            // how far out along the disc its name stands
        @JvmField val PL_F = doubleArrayOf(0.035, 0.2)   // the fill's strength at the anticentre and at the centre, as shares of the line colour (.mwp0, .mwp1)
        @JvmField val PL_R = doubleArrayOf(0.4, 1.0)     // the rim's
        const val PL_W = 0.9
        const val PL_N = 36
        /** The spokes (PL_SP and the rest in ui.js): how many, 45 degrees apart from longitude 0, the first toward the galactic centre; strokes to a spoke; weight and strength, the seven's and the centre's; past PL_S0 of the way out the clearing has covered a spoke. */
        const val PL_SP = 8
        const val PL_SK = 5
        @JvmField val PL_SW = doubleArrayOf(0.7, 1.3)
        @JvmField val PL_SO = doubleArrayOf(0.5, 1.0)
        const val PL_S0 = 0.97
        /** PL_SEATS: where the disc's name may stand, half way between two spokes. */
        @JvmField val PL_SEATS = doubleArrayOf(67.5, 112.5, 157.5, 202.5, 247.5, 292.5)
        /** galSpoke: the share of the way out at which a spoke begins: where it leaves the rune's clearing, or, if it crosses the clock's place (box: Clock.reserve), where it comes out the far side of that. 1 or more: nothing of it shows. */
        fun spoke(hole: Double, dx: Double, dy: Double, box: DoubleArray? = null): Double {
            val d = sqrt(dx * dx + dy * dy); var t = if (d > 1e-6) hole / d else 9.0
            if (box != null && t < 1) {
                var lo = 0.0; var hi = 1.0
                for (i in 0 until 2) {
                    val q = if (i == 0) dx else dy; val a = box[i] - 500; val b = box[i + 2] - 500
                    if (abs(q) < 1e-9) { if (a > 0 || b < 0) return t; continue }
                    val u = a / q; val w = b / q; lo = max(lo, min(u, w)); hi = min(hi, max(u, w))
                }
                if (hi > lo) t = max(t, hi)
            }
            return t
        }
        /** galSpokeEnd: the share of the way out at which a spoke ends: the rim, but for the two with a mark standing at their end, which stop at the mark's edge (the black hole's ring, the anticentre's dotted ring). k: bodK. */
        fun spokeEnd(j: Int, k: Double, dx: Double, dy: Double): Double {
            val r = if (j == 0) BH_R * k else if (j == PL_SP / 2) 4 * k else 0.0; val d = sqrt(dx * dx + dy * dy)
            return if (r > 0 && d > 1e-6) max(0.0, 1 - r / d) else 1.0
        }
        /** A spoke's direction in the galaxy's own frame: longitude j * 45 degrees, in the plane b = 0. */
        fun spokeDir(j: Int) = doubleArrayOf(cos(j * Math.PI / 4), sin(j * Math.PI / 4), 0.0)
        /** PL_PTS: the rim in the galaxy's own frame, 5 degrees a step. */
        @JvmField val PL_PTS: Array<DoubleArray> = Array(2 * PL_N + 1) { doubleArrayOf(cos(it * Math.PI / PL_N), sin(it * Math.PI / PL_N), 0.0) }
        /** Where the disc crosses the plane of the screen: the longitude l0 from which the near half runs, through l0 + 90. ez0, ez1: how far the plane's own x and y stand toward the eye. */
        fun cut(ez0: Double, ez1: Double) = atan2(-ez0, ez1)
        /** How far toward the eye the rim stands at longitude l (radians), by the same two figures. */
        fun depth(ez0: Double, ez1: Double, l: Double) = ez0 * cos(l) + ez1 * sin(l)
        /** The shading along the disc: lo at the anticentre, hi at the centre, by the cosine of the longitude. */
        fun core(lo: Double, hi: Double, cosL: Double) = lo + (hi - lo) * (1 + cosL) / 2

        /** GAL in ui.js: each dot as a direction in the galaxy's own frame, and its step of brightness. */
        @JvmField val V: Array<DoubleArray>
        @JvmField val LEV: IntArray
        init {
            val n = GalaxyDots.TABLE.trim().split(" ").filter { it.isNotEmpty() }.map { it.toInt() }
            val count = n.size / 3
            // the five nearest galaxies' dots, in hundredths of a degree, after the band's: they draw, dim and go hollow as the band's do
            val m = GalaxyDots.NEAR.trim().split(" ").filter { it.isNotEmpty() }.map { it.toInt() }
            val nl = GalaxyDots.NEAR_LEV.trim().split(" ").filter { it.isNotEmpty() }.map { it.toInt() }
            val more = m.size / 3
            V = Array(count + more) { if (it < count) vec(n[it * 3] / 10.0, n[it * 3 + 1] / 10.0) else vec(m[(it - count) * 3] / 100.0, m[(it - count) * 3 + 1] / 100.0) }
            LEV = IntArray(count + more) { if (it < count) n[it * 3 + 2] else nl[m[(it - count) * 3 + 2]] }
        }

        /** The swarm (GAL.z in ui.js): each dwarf galaxy as a direction in the galaxy's own frame. */
        @JvmField val Z: Array<DoubleArray> = GalaxyDots.DWARF.trim().split(" ").filter { it.isNotEmpty() }.map { it.toInt() }.let { w -> Array(w.size / 2) { vec(w[it * 2] / 100.0, w[it * 2 + 1] / 100.0) } }
        const val SW_NEAR = 25.0            // degrees: the neighbourhood the label's seat counts the swarm in (SW_NEAR in ui.js)
        const val SW_R = 0.55               // a mark's radius on the 1000-unit glass (SW_R), under the band's fainter dots
        /** GAL.zn: how many of the swarm stand within SW_NEAR of each, itself included. It never changes. */
        @JvmField val ZN: IntArray = IntArray(Z.size) { i -> Z.count { Sky.dot(Z[i], it) > cos(SW_NEAR * RAD) } }

        // ------------------------------------------------------------ the intergalactic structures (IG in ui.js)
        const val IG_QUIET = 0.5            // the strength of those wider than IG_BIG degrees, as a share of the rest's (his answer 1)
        const val IG_BIG = 40.0
        const val IG_W = 0.6                // an outline's weight on the 1000-unit glass; IG_O: its strength for a disc or patch, a ring, a line
        @JvmField val IG_O = doubleArrayOf(0.55, 0.6, 0.55)
        const val IG_DOT_R = 0.55           // IG_DOT: the seats' radius, strength, a hollow one's weight, the share under the ground
        const val IG_DOT_O = 0.5
        const val IG_DOT_FAR = 0.35
        const val IG_DOT_UNDER = 0.57
        const val IG_Q_GAP = 2.6            // IG_Q: a contested line's dots' spacing, their weight in front and behind, and the far side's share of strength
        const val IG_Q_NEAR = 1.15
        const val IG_Q_FAR = 0.75
        const val IG_Q_FO = 0.6
        const val IG_SG_GAP = 2.0           // degrees between the supergalactic circle's two lines (his answer 3); IG_SG: their weight, strength and strokes each
        const val IG_SG_W = 0.55
        const val IG_SG_O = 0.8
        const val IG_SG_N = 36
        @JvmField val IG_SG_SEATS = doubleArrayOf(30.0, 90.0, 150.0, 210.0, 270.0, 330.0)   // supergalactic longitudes where the circle's name may stand
        const val IGN = 300                 // Scene.named: one of the fifteen, past this (after the signs)

        private fun nums(s: String) = s.trim().split(" ").filter { it.isNotEmpty() }.map { it.toDouble() }
        /** ring in IG: a small circle rad degrees about c (the galaxy's frame), 2n + 1 points. */
        fun igRing(c: DoubleArray, rad: Double, n: Int): Array<DoubleArray> {
            val u = Sky.unit(Sky.cross(c, if (abs(c[2]) < 0.9) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(1.0, 0.0, 0.0))) ?: doubleArrayOf(1.0, 0.0, 0.0)
            val w = Sky.cross(c, u); val cr = cos(rad * RAD); val sr = sin(rad * RAD)
            return Array(2 * n + 1) { i -> val t = i * Math.PI / n; DoubleArray(3) { j -> cr * c[j] + sr * (cos(t) * u[j] + sin(t) * w[j]) } }
        }
        @JvmField val IG: Array<Ig> = run {
            val I = nums(GalaxyDots.IGS); val S = nums(GalaxyDots.IGS_SEATS); val L = nums(GalaxyDots.IGS_LINES)
            val list = ArrayList<Ig>()
            var n = 0
            while (n * 7 + 6 < I.size) {
                val w = I[n * 7 + 5] / 100
                val o = Ig(n, GalaxyDots.IGS_KEYS.getOrElse(n) { n.toString() }, GalaxyDots.IGS_NAMES.getOrElse(n) { "" }.replace("Bootes", "Boötes"),
                    I[n * 7].toInt(), I[n * 7 + 1].toInt(), I[n * 7 + 2].toInt(), vec(I[n * 7 + 3] / 100, I[n * 7 + 4] / 100), w)
                if (o.shape == 0 || o.shape == 3 || o.shape == 1) o.pts = igRing(o.g, w / 2, if (o.shape == 1 || w > 8) 18 else 6)
                list.add(o); n++
            }
            var i = 0
            while (i + 2 < S.size) { list.getOrNull(S[i + 2].toInt())?.seats?.add(vec(S[i] / 100, S[i + 1] / 100)); i += 3 }
            i = 0
            while (i + 1 < L.size) {
                val o = list.getOrNull(L[i].toInt()); val c = L[i + 1].toInt()
                val p = ArrayList<DoubleArray>(); for (j in 0 until c) p.add(vec(L[i + 2 + 2 * j] / 100, L[i + 3 + 2 * j] / 100))
                if (o != null) { if (p.size % 2 == 0) p.add(p[p.size - 1]); o.pts = p.toTypedArray() }
                i += 2 + 2 * c
            }
            list.toTypedArray()
        }
        /** The supergalactic frame in the galaxy's: a point at supergalactic longitude t and latitude b, degrees. Null with no table. */
        private val SG_AX: Array<DoubleArray>? = nums(GalaxyDots.SGP).let { sp -> if (sp.size < 4) null else { val pole = vec(sp[0] / 100, sp[1] / 100); val zero = vec(sp[2] / 100, sp[3] / 100); arrayOf(pole, zero, Sky.cross(pole, zero)) } }
        fun sgAt(t: Double, b: Double): DoubleArray { val a = SG_AX!!; val cb = cos(b * RAD); val sb = sin(b * RAD); return DoubleArray(3) { k -> cb * (cos(t * RAD) * a[1][k] + sin(t * RAD) * a[2][k]) + sb * a[0][k] } }
        /** The circle's two lines, IG_SG_GAP apart, and the seats for its name. */
        @JvmField val SG_LINES: Array<Array<DoubleArray>>? = if (SG_AX == null) null else Array(2) { s -> val b = (if (s == 0) 1 else -1) * IG_SG_GAP / 2; Array(2 * IG_SG_N + 1) { k -> sgAt(k * 180.0 / IG_SG_N, b) } }
        @JvmField val SG_SEATS: Array<DoubleArray>? = if (SG_AX == null) null else Array(IG_SG_SEATS.size) { sgAt(IG_SG_SEATS[it], 0.0) }
        /** The Sun's heading against the background (HEAD's first three: l, b in thousandths, km/s in hundredths), in the galaxy's frame. */
        @JvmField val HEAD: DoubleArray? = nums(GalaxyDots.HEAD).let { h -> if (h.size >= 3) vec(h[0] / 1000, h[1] / 1000) else null }
        @JvmField val HEAD_KMS: Double = nums(GalaxyDots.HEAD).let { h -> if (h.size >= 3) h[2] / 100 else 0.0 }
        /** The Local Group's heading (HEAD's second three), in the galaxy's frame; null with no table. galFacts's "Local Group's heading". */
        /** The solar apex, the Sun against the stars around it (APEX: l, b in thousandths, km/s in hundredths), in the galaxy's frame; null with no table. The page's IG.apex. */
        @JvmField val APEX: DoubleArray? = nums(GalaxyDots.APEX).let { h -> if (h.size >= 3) vec(h[0] / 1000, h[1] / 1000) else null }
        @JvmField val APEX_KMS: Double = nums(GalaxyDots.APEX).let { h -> if (h.size >= 3) h[2] / 100 else 0.0 }
        /** The apex's marker: its size and strength as shares of the CMB dipole's (AP_K, AP_O in ui.js). */
        const val AP_K = 0.7
        const val AP_O = 0.55
        @JvmField val HEAD_LG: DoubleArray? = nums(GalaxyDots.HEAD).let { h -> if (h.size >= 6) vec(h[3] / 1000, h[4] / 1000) else null }
        /** igHit's distance from p to the segment a b, on the glass. */
        fun seg(px: Double, py: Double, a: DoubleArray, b: DoubleArray): Double {
            val dx = b[0] - a[0]; val dy = b[1] - a[1]; val l = dx * dx + dy * dy
            val t = if (l > 0) max(0.0, min(1.0, ((px - a[0]) * dx + (py - a[1]) * dy) / l)) else 0.0
            return sqrt((px - a[0] - t * dx) * (px - a[0] - t * dx) + (py - a[1] - t * dy) * (py - a[1] - t * dy))
        }

        fun vec(l: Double, b: Double): DoubleArray { val c = cos(b * RAD); return doubleArrayOf(c * cos(l * RAD), c * sin(l * RAD), sin(b * RAD)) }
        fun mul(M: Array<DoubleArray>, g: DoubleArray) = doubleArrayOf(M[0][0] * g[0] + M[0][1] * g[1] + M[0][2] * g[2], M[1][0] * g[0] + M[1][1] * g[1] + M[1][2] * g[2], M[2][0] * g[0] + M[2][1] * g[1] + M[2][2] * g[2])
        private fun time(ms: Long) = Time.fromMillisecondsSince1970(ms)
        private fun rows(t: Time, turn: (Vector) -> Vector): Array<DoubleArray> {   // a turn's three columns, as east, north, up (the library's horizon runs north, west, up)
            val col = Array(3) { val q = turn(Vector(if (it == 0) 1.0 else 0.0, if (it == 1) 1.0 else 0.0, if (it == 2) 1.0 else 0.0, t)); doubleArrayOf(-q.y, q.x, q.z) }
            return Array(3) { r -> doubleArrayOf(col[0][r], col[1][r], col[2][r]) }
        }
        /** galRot: galactic x, y, z to east, north, up over the place, as three rows. */
        fun rot(ms: Long, lat: Double, lon: Double): Array<DoubleArray> {
            val t = time(ms); val g: RotationMatrix = rotationGalEqj(); val h = rotationEqjHor(t, Observer(lat, lon, 0.0))
            return rows(t) { h.rotate(g.rotate(it)) }
        }
        /** galEqj: J2000 equatorial to east, north, up. */
        fun eqj(ms: Long, lat: Double, lon: Double): Array<DoubleArray> { val t = time(ms); val h = rotationEqjHor(t, Observer(lat, lon, 0.0)); return rows(t) { h.rotate(it) } }
        /** galCentre: where Sagittarius A* stands. */
        fun centre(ms: Long, lat: Double, lon: Double): DoubleArray { val c = cos(SGR_DEC * RAD); return mul(eqj(ms, lat, lon), doubleArrayOf(c * cos(SGR_RA * RAD), c * sin(SGR_RA * RAD), sin(SGR_DEC * RAD))) }
        /** galDim: 1 under a dark sky; less by the Sun's height, and by the Moon's height and lit share; never under GAL_MIN. */
        fun dim(sunAlt: Double, moonAlt: Double, lit: Double): Double {
            val dark = (1 - Picture.ease((sunAlt + 18) / 18)) * (1 - 0.75 * lit * Picture.ease((moonAlt + 6) / 26))
            return GAL_MIN + (1 - GAL_MIN) * dark
        }
        /** galFacts: the centre's height and bearing and the band's angle to the horizon, in degrees to a tenth. */
        fun facts(ms: Long, lat: Double, lon: Double): DoubleArray {
            val c = centre(ms, lat, lon); val M = rot(ms, lat, lon); val az = atan2(c[0], c[1]) / RAD
            fun r1(x: Double) = Math.round(x * 10) / 10.0
            return doubleArrayOf(r1(asin(max(-1.0, min(1.0, c[2]))) / RAD), r1((az + 360) % 360), r1(acos(min(1.0, abs(M[2][2]))) / RAD))
        }
        /** One export figure: a galactic direction's height and bearing from the horizon, to a tenth of a degree (galFacts's hz). */
        fun hzOf(M: Array<DoubleArray>, g: DoubleArray): DoubleArray {
            fun r1(x: Double) = Math.round(x * 10) / 10.0
            val v = mul(M, g)
            return doubleArrayOf(r1(asin(max(-1.0, min(1.0, v[2]))) / RAD), r1((atan2(v[0], v[1]) / RAD + 360) % 360))
        }
        /** The intergalactic part of galFacts (ui.js): each of the fifteen structures' galactic middle, the Sun's and the Local Group's headings, and the supergalactic north pole (null with no table), each as [height, bearing]. Same order as the page's export. */
        class Exported(@JvmField val structures: List<DoubleArray>, @JvmField val headings: List<DoubleArray>, @JvmField val pole: DoubleArray?)
        fun exported(ms: Long, lat: Double, lon: Double): Exported {
            val M = rot(ms, lat, lon)
            return Exported(IG.map { hzOf(M, it.g) }, listOfNotNull(HEAD, HEAD_LG, APEX).map { hzOf(M, it) }, SG_AX?.let { hzOf(M, it[0]) })
        }

        /** galAt: the minute's figures. zod: a chart, so the zodiac draws the Sun's path itself. */
        fun at(ms: Long, lat: Double, lon: Double, zod: Boolean): GalAt {
            val t = time(ms); val obs = Observer(lat, lon, 0.0)
            val d = dim(Sky.altAz("Sun", obs, t)[1], Sky.altAz("Moon", obs, t)[1], illumination(Body.Moon, t).phaseFraction)
            var ecl: Array<Array<DoubleArray>>? = null
            if (!zod) {
                val asc = Houses.ascendant(ms, lat, lon)
                fun e(L: Double): DoubleArray { val q = Houses.eclHor(L, 0.0, ms, lat, lon); return Sky.skyVec(q[0], q[1]) }
                ecl = arrayOf(Array(37) { e(asc + it * 5) }, Array(37) { e(asc + 180 + it * 5) })
            }
            return GalAt(ms, rot(ms, lat, lon), centre(ms, lat, lon), d, ecl)
        }
    }

    private var A: GalAt? = null
    private var B: GalAt? = null
    private var key = ""
    private val far = BooleanArray(V.size)
    private val farM = BooleanArray(5)
    private val farZ = BooleanArray(Z.size)
    /** GAL.zseat: which of the swarm the label stands by. */
    @JvmField var zseat = 0
    private val farG = BooleanArray(NGX.size + 1)   // the five galaxies' marks, then M32's
    /** GAL.pseat: which of PL_SEATS the plane's name stands along. */
    @JvmField var pseat = 0
    /** WS.ckBox: the clock's place (Clock.reserve), which the spokes stop short of; draw sets it each frame. */
    private var box: DoubleArray? = null
    /** bodK for this frame (1.5 on a narrow upright phone); draw sets it. */
    private var bk = 1.0
    /** IG.sg.seat: which of SG_SEATS the supergalactic circle's name stands at; IG.side: which side of each line its name stands (igSeat, only while hidden). */
    @JvmField var sgSeat = 0
    @JvmField val igSide = IntArray(IG.size) { -1 }
    private val farIg = BooleanArray(IG.size)      // skFar on each one's name and mark
    private val farIgN = BooleanArray(IG.size)
    private var farHd = false
    private var farAp = false
    private var apUp = true
    private var farSg = false
    private var sgUp = true
    private var hdUp = true
    /** I.hit: what igDraw last drew of each, on the glass, for igHit: its middle, its outline or line (projected), and its reach. */
    class IgHit(@JvmField val o: Ig, @JvmField val x: Double, @JvmField val y: Double, @JvmField var r: Double, @JvmField var pts: Array<DoubleArray>?)
    @JvmField var hits: List<IgHit> = emptyList()
    /** For the picture test only (record true): every stroke igDraw drew, as [which (-1 the circle), x0, y0, x1, y1, x2, y2, strength, weight, dotted 0 or 1], and each seat's middle by its eight groups. */
    @JvmField var record = false
    @JvmField val strokesSeen = ArrayList<DoubleArray>()
    @JvmField val seatsSeen = Array(8) { ArrayList<DoubleArray>() }
    /** Each one's name's place and depth on the glass, as igDraw sets them (nm.x, nm.y), and whether it stands under the ground. */
    @JvmField val igNX = DoubleArray(IG.size); @JvmField val igNY = DoubleArray(IG.size); @JvmField val igNUp = BooleanArray(IG.size)
    /** GAL.seat: which of SEATS the band's name stands at. */
    @JvmField var seat = 0
    /** The turn for this frame, or null with no place. */
    @JvmField var M: Array<DoubleArray>? = null

    fun reset() { A = null; B = null; key = ""; M = null }

    /** galSeat: the highest of the seats, with some slack so two near the same height don't trade places. True if it changed. */
    fun pick(): Boolean {
        val m = M ?: return false
        val up = DoubleArray(SEATS.size) { mul(m, vec(SEATS[it], 0.0))[2] }
        var best = seat
        for (i in up.indices) if (up[i] > up[best] + 0.12) best = i
        if (best == seat) return false
        seat = best; return true
    }
    /** igSeat: looked at only while the labels are hidden. The circle's name at the highest of its seats, with the band's slack; each line's name on the side that points up the glass as the line lies now. True if the circle's seat changed. */
    fun pickIg(P: Proj): Boolean {
        val m = M ?: return false
        try {
            for (o in IG) {
                val pts = o.pts; if (o.shape != 2 || pts == null) continue
                val mm = pts.size / 2; val a = P.at(mul(m, pts[max(0, mm - 1)]), 1.0); val b = P.at(mul(m, pts[min(pts.size - 1, mm + 1)]), 1.0)
                igSide[o.i] = if (b[0] - a[0] >= 0) 1 else -1
            }
        } catch (e: Exception) {}
        val ss = SG_SEATS ?: return false
        val up = DoubleArray(ss.size) { mul(m, ss[it])[2] }
        var best = sgSeat
        for (i in up.indices) if (up[i] > up[best] + 0.12) best = i
        if (best == sgSeat) return false
        sgSeat = best; return true
    }
    /** galSeat's swarm: the mark above the ground with the most of the swarm near it, ties to the higher; it stays while its own still ranks as high. True if it changed. */
    fun pickSwarm(): Boolean {
        val m = M ?: return false
        if (Z.isEmpty()) return false
        val zv = Array(Z.size) { mul(m, Z[it]) }; val any = zv.any { it[2] > 0 }
        fun rank(i: Int) = ZN[i] + zv[i][2] * 0.5
        var zb = -1
        for (i in zv.indices) if ((zv[i][2] > 0 || !any) && (zb < 0 || rank(i) > rank(zb))) zb = i
        if (zb < 0 || zb == zseat || (zv[zseat][2] > 0 && ZN[zseat] >= ZN[zb])) return false
        zseat = zb; return true
    }
    /** galSeat's second half: the seat where the disc reaches furthest across the glass as it lies now. True if it changed. */
    fun pickPlane(P: Proj): Boolean {
        val m = M ?: return false
        val far = DoubleArray(PL_SEATS.size) { val q = P.at(mul(m, vec(PL_SEATS[it], 0.0)), 1.0); sqrt((q[0] - 500) * (q[0] - 500) + (q[1] - 500) * (q[1] - 500)) }
        var best = pseat
        for (i in far.indices) if (far[i] > far[best] + 0.12) best = i
        if (best == pseat) return false
        pseat = best; return true
    }

    /**
     * galPlaneDraw, one half: near false for the half behind the plane of the screen, true for the half in front.
     * hole: the radius of the rune's clearing (.yc), which the fill opens over.
     */
    private fun plane(c: Canvas, P: Proj, R: Double, near: Boolean, hole: Double) {
        val m = M ?: return
        val ex = P.at(doubleArrayOf(m[0][0], m[1][0], m[2][0]), R); val ey = P.at(doubleArrayOf(m[0][1], m[1][1], m[2][1]), R)
        val cutting = sqrt(ex[2] * ex[2] + ey[2] * ey[2]) > 1e-4   // false square-on to the eye, where the disc lies in the screen's plane: all of it then counts as far
        val l0 = cut(ex[2], ey[2])
        if (cutting || !near) {
            val mat = Matrix().apply { setValues(floatArrayOf((ex[0] - 500).toFloat(), (ey[0] - 500).toFloat(), 500f, (ex[1] - 500).toFloat(), (ey[1] - 500).toFloat(), 500f, 0f, 0f, 1f)) }
            val path = Path()
            if (!cutting) path.addCircle(0f, 0f, 1f, Path.Direction.CW)
            else {
                val from = l0 + (if (near) 0.0 else Math.PI)
                path.moveTo(cos(from).toFloat(), sin(from).toFloat())
                for (i in 1..36) { val a = from + i * Math.PI / 36; path.lineTo(cos(a).toFloat(), sin(a).toFloat()) }
                path.close()
            }
            path.transform(mat)
            val lin = LinearGradient(-1f, 0f, 1f, 0f, Picture.col(Picture.CUR, (Picture.LINE_A * PL_F[0]).toFloat()), Picture.col(Picture.CUR, (Picture.LINE_A * PL_F[1]).toFloat()), Shader.TileMode.CLAMP)
            lin.setLocalMatrix(mat)
            fl.reset(); fl.isAntiAlias = true; fl.style = Paint.Style.FILL
            fl.shader = if (hole > 0.5) ComposeShader(lin, RadialGradient(500f, 500f, hole.toFloat(), intArrayOf(0x00000000, 0x00000000, 0xFF000000.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP), PorterDuff.Mode.DST_IN) else lin
            c.drawPath(path, fl); fl.shader = null
        }
        // the rim: each stroke by the sphere's own rule (Picture.sphLines), on whichever half it stands
        val q = Array(PL_PTS.size) { P.at(mul(m, PL_PTS[it]), R) }
        var k = 0
        while (k + 2 < q.size) {
            val d = q[k + 1][2]
            if ((cutting && d > 0) == near) {
                val up = mul(m, PL_PTS[k + 1])[2]
                val t = d - up * P.cos; val back = max(0.0, -d); val s = Picture.ease(back / 0.1)
                val gap = 5 * (0.4 * s + 0.22 * min(1.0, back / 0.77))
                val wd = max(Picture.SK_MIN, PL_W * (1 + 0.5 * t) * (1 - 0.15 * s))
                val op = min(1.0, 1 + 0.6 * t) * (1 - 0.2 * s) * core(PL_R[0], PL_R[1], PL_PTS[k + 1][0])
                val path = Path().apply { moveTo(q[k][0].toFloat(), q[k][1].toFloat()); lineTo(q[k + 1][0].toFloat(), q[k + 1][1].toFloat()); lineTo(q[k + 2][0].toFloat(), q[k + 2][1].toFloat()) }
                fun hyp(a: DoubleArray, b: DoubleArray) = sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]))
                val len = hyp(q[k], q[k + 1]) + hyp(q[k + 1], q[k + 2]); val u = len / 10
                st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE
                st.color = Picture.col(Picture.CUR, (Picture.LINE_A * op).toFloat()); st.strokeWidth = wd.toFloat()
                if (gap >= 0.02 && len > 0) st.pathEffect = DashPathEffect(floatArrayOf(((5 - gap) * u).toFloat(), (gap * u).toFloat()), 0f)
                if (op > 0.001) c.drawPath(path, st)
            }
            k += 2
        }
        // the spokes: each wholly on one half, from the clearing's edge to the rim, by the same rule a stroke at a time
        for (j in 0 until PL_SP) {
            val v = mul(m, spokeDir(j)); val e = P.at(v, R)
            if ((cutting && e[2] > 0) != near) continue
            val t0 = spoke(hole, e[0] - 500, e[1] - 500, box)
            val t1 = spokeEnd(j, bk, e[0] - 500, e[1] - 500)
            if (!(t0 < PL_S0 * t1)) continue
            val w = PL_SW[if (j == 0) 1 else 0]; val o = PL_SO[if (j == 0) 1 else 0]
            fun pt(i: Int): DoubleArray { val tt = t0 + (t1 - t0) * i / (2.0 * PL_SK); return doubleArrayOf(v[0] * tt, v[1] * tt, v[2] * tt) }
            for (n in 0 until PL_SK) {
                val v1 = pt(2 * n + 1); val a = P.at(pt(2 * n), R); val b = P.at(v1, R); val z = P.at(pt(2 * n + 2), R)
                val d = b[2]; val t = d - v1[2] * P.cos; val back = max(0.0, -d); val s = Picture.ease(back / 0.1)
                val gap = 5 * (0.4 * s + 0.22 * min(1.0, back / 0.77))
                val wd = max(Picture.SK_MIN, w * (1 + 0.5 * t) * (1 - 0.15 * s))
                val op = min(1.0, 1 + 0.6 * t) * (1 - 0.2 * s) * o
                val len = sqrt((a[0] - z[0]) * (a[0] - z[0]) + (a[1] - z[1]) * (a[1] - z[1])); val u = len / 10
                st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE
                st.color = Picture.col(Picture.CUR, (Picture.LINE_A * op).toFloat()); st.strokeWidth = wd.toFloat()
                if (gap >= 0.02 && len > 0) st.pathEffect = DashPathEffect(floatArrayOf(((5 - gap) * u).toFloat(), (gap * u).toFloat()), 0f)
                if (op > 0.001) c.drawLine(a[0].toFloat(), a[1].toFloat(), z[0].toFloat(), z[1].toFloat(), st)
            }
        }
    }

    /** The near half, over the bodies, and the plane's name with the other labels (Picture.sphere calls this after them). */
    fun planeNear(c: Canvas, P: Proj, R: Double, hole: Double, lab: Float, phone: Boolean, word: Paint) {
        if (M == null) return
        plane(c, P, R, true, hole)
    }

    private val st = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fl = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun pen(a: Float, w: Float, dash: FloatArray? = null): Paint {
        st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE; st.strokeCap = Paint.Cap.ROUND
        st.color = Picture.col(Picture.CUR, Picture.LINE_A * a); st.strokeWidth = w
        if (dash != null) st.pathEffect = DashPathEffect(dash, 0f)
        return st
    }

    /**
     * galLerp and galDraw: set for this moment and drawn through the window P. k: bodK (1.5 on a narrow upright phone).
     * lab: the labels' own fade. showing: the labels are up, so the band's name keeps its seat. marks: Labels.marks,
     * whose two word marks (gc, nm) this sets on the glass for Labels.fit. word: the names' paint.
     */
    fun draw(c: Canvas, sc: Scene, P: Proj, R: Double, ms: Long, phone: Boolean, lab: Float, showing: Boolean, word: Paint) {
        val gc = sc.labels.marks[Labels.GC]; val nm = sc.labels.marks[Labels.NM]
        val lat = sc.lat; val lon = sc.lon
        val dw = sc.labels.marks[Labels.DW]
        if (lat == null || lon == null) { gc.on = false; nm.on = false; dw.on = false; sc.labels.marks[Labels.SG].on = false; sc.labels.marks[Labels.HD].on = false; sc.labels.marks[Labels.AP].on = false; hits = emptyList(); sc.labels.marks[Labels.PN].on = false; for (i in 0 until Labels.NG_N) sc.labels.marks[Labels.NG + i].on = false; M = null; return }
        val zod = sc.zodiac.zod; val kk = "$lat:$lon:$zod"
        val ab: Pair<GalAt, GalAt> = try {
            var a0 = A; var b0 = B
            if (a0 == null || b0 == null || kk != key) { key = kk; a0 = at(ms, lat, lon, zod); b0 = at(ms + STEP, lat, lon, zod) }
            else if (ms > b0.t) { a0 = if (ms - b0.t < 5 * STEP) b0 else at(ms, lat, lon, zod); b0 = at(max(ms, a0.t) + STEP, lat, lon, zod) }
            A = a0; B = b0; Pair(a0, b0)
        } catch (e: Exception) { android.util.Log.w("Glass", "native glass: no galaxy", e); A = null; B = null; gc.on = false; nm.on = false; dw.on = false; sc.labels.marks[Labels.SG].on = false; sc.labels.marks[Labels.HD].on = false; sc.labels.marks[Labels.AP].on = false; hits = emptyList(); sc.labels.marks[Labels.PN].on = false; for (i in 0 until Labels.NG_N) sc.labels.marks[Labels.NG + i].on = false; M = null; return }
        val a = ab.first; val b = ab.second
        val t = max(0.0, min(1.0, (ms - a.t).toDouble() / ((b.t - a.t).takeIf { it != 0L } ?: 1L)))
        val r0 = Sky.lerpV(a.M[0], b.M[0], t); val r2 = Sky.unit(Sky.cross(r0, Sky.lerpV(a.M[1], b.M[1], t))) ?: a.M[2]
        val m = arrayOf(r0, Sky.cross(r2, r0), r2); M = m
        val dimA = (a.dim + (b.dim - a.dim) * t).toFloat()
        val k = if (phone) 1.5 else 1.0

        // the plane's far half, under everything else of the galaxy's and under the bodies (#mw-p0)
        box = sc.clock.spokeBox(); bk = k
        val T = sc.tier   // the sky test's tier (Scene.tier): a layer past it isn't drawn, and its name stands nowhere
        if (T >= 3) plane(c, P, R, false, sc.you.r)

        // the Sun's path, where no zodiac draws it (#mw-e0, #mw-e1: .dot)
        val ea = a.ecl; val eb = b.ecl
        if (T >= 2 && ea != null && eb != null) {
            val low = if (Sky.lerpV(ea[0][18], eb[0][18], t)[2] < 0) 0 else 1
            for (i in 0 until 2) {
                val path = Path()
                for (n in 0 until 37) { val q = P.at(Sky.lerpV(ea[i][n], eb[i][n], t), R); if (n == 0) path.moveTo(q[0].toFloat(), q[1].toFloat()) else path.lineTo(q[0].toFloat(), q[1].toFloat()) }
                c.drawPath(path, pen(if (i == low) Z_LOW.toFloat() else 1f, 1.2f, floatArrayOf(1f, 6f)))
            }
        }

        // the swarm (.mwz), under the band's dots: near, a filled dot; far, a hollow one; under the ground, fainter; all smaller and fainter than the band's fainter step
        if (T >= 4) for (i in Z.indices) {
            val v = mul(m, Z[i]); val q = P.at(v, R)
            val fr = if (farZ[i]) q[2] < 0.03 else q[2] < -0.03; farZ[i] = fr
            val r = (SW_R * k).toFloat(); val op = (if (v[2] < 0) 0.24f else 0.42f) * dimA
            if (fr) c.drawCircle(q[0].toFloat(), q[1].toFloat(), r, pen(op, 0.35f * (if (phone) 1.55f else 1f)))
            else { fl.reset(); fl.isAntiAlias = true; fl.style = Paint.Style.FILL; fl.color = Picture.col(Picture.CUR, Picture.LINE_A * op); c.drawCircle(q[0].toFloat(), q[1].toFloat(), r, fl) }
        }

        // the dots (.mwd): near, a filled dot; far, a hollow one; under the ground, fainter; the brighter steps larger and stronger
        if (T >= 3) for (i in V.indices) {
            val v = mul(m, V[i]); val q = P.at(v, R)
            val fr = if (far[i]) q[2] < 0.03 else q[2] < -0.03; far[i] = fr
            val br = LEV[i] >= 3; val r = (GAL_R[if (br) 1 else 0] * k).toFloat(); val under = v[2] < 0
            val op = (if (br) (if (under) 0.62f else 1f) else (if (under) 0.38f else 0.6f)) * dimA
            if (fr) c.drawCircle(q[0].toFloat(), q[1].toFloat(), r, pen(op, (if (br) 0.55f else 0.45f) * (if (phone) 1.55f else 1f)))
            else { fl.reset(); fl.isAntiAlias = true; fl.style = Paint.Style.FILL; fl.color = Picture.col(Picture.CUR, Picture.LINE_A * op); c.drawCircle(q[0].toFloat(), q[1].toFloat(), r, fl) }
        }

        // the anticentre's dotted ring, the black hole's mark, and where the band's name stands
        if (!showing && pick()) sc.labels.due = true
        if (!showing && pickPlane(P)) sc.labels.due = true
        if (!showing && pickSwarm()) sc.labels.due = true
        if (!showing && pickIg(P)) sc.labels.due = true
        val at3 = arrayOf(Sky.lerpV(a.c, b.c, t), mul(m, doubleArrayOf(-1.0, 0.0, 0.0)), mul(m, vec(SEATS[seat], 0.0)), mul(m, vec(PL_SEATS[pseat], 0.0)), if (Z.isEmpty()) doubleArrayOf(0.0, 0.0, -1.0) else mul(m, Z[zseat]))
        val q3 = Array(5) { val q = P.at(at3[it], R); if (it == 3) doubleArrayOf(500 + (q[0] - 500) * PL_SEAT, 500 + (q[1] - 500) * PL_SEAT, q[2] * PL_SEAT) else q }   // the plane's name: on the disc, part of the way out to the rim
        for (j in 0 until 5) farM[j] = if (farM[j]) q3[j][2] < 0.03 else q3[j][2] < -0.03
        fun op(j: Int) = if (at3[j][2] >= 0) 1f else (Z_LOW + 0.2).toFloat()
        val dash = floatArrayOf(1.3f, 1.9f)

        if (T >= 3) c.drawCircle(q3[1][0].toFloat(), q3[1][1].toFloat(), (4 * k).toFloat(), pen(op(1) * (if (farM[1]) 0.6f else 1f), 1.1f, floatArrayOf(0.1f, 2.4f)))

        // the nearest galaxies: the two hairlines, then each one's mark where it has a black hole, M32's just clear of M31*'s ring along the true direction from one to the other
        val br = (0.5 + 0.5 * sc.breath()).toFloat()   // ws-breath-o: the ring's strength, from a half to full
        val qg = Array(NGX.size + 1) { P.at(mul(m, NG_G[it]), R) }
        val upG = BooleanArray(NGX.size + 1) { mul(m, NG_G[it])[2] >= 0 }
        for (i in qg.indices) farG[i] = if (farG[i]) qg[i][2] < 0.03 else qg[i][2] < -0.03
        fun opG(i: Int) = if (upG[i]) 1f else (Z_LOW + 0.2).toFloat()
        if (T >= 4) for (i in NGX.indices) {
            val el = NG_EL[i] ?: continue
            val path = Path()
            for (n in el.indices) { val w = P.at(mul(m, el[n]), R); if (n == 0) path.moveTo(w[0].toFloat(), w[1].toFloat()) else path.lineTo(w[0].toFloat(), w[1].toFloat()) }
            path.close()
            val pp = pen((RING_O * opG(i)).toFloat() * dimA, RING_W.toFloat(), if (farG[i]) dash else null); pp.strokeCap = Paint.Cap.BUTT
            c.drawPath(path, pp)
        }
        // the intergalactic structures, the supergalactic circle and the Sun's heading (igDraw): after the hairlines, under the galaxies' marks and the bodies
        igDraw(c, sc, P, R, m, k, dimA.toDouble(), phone, ms)

        for (i in NGX.indices) {
            if (T < 4) { sc.labels.marks[Labels.NG + i].on = false; continue }
            val s = bhScale(NGX[i])
            if (s > 0) bhMark(c, qg[i][0], qg[i][1], s, k, opG(i), farG[i], NGX[i].cand, br)
            val lm = sc.labels.marks[Labels.NG + i]
            lm.X = qg[i][0]; lm.Y = qg[i][1]; lm.r = max(3.0, (BH_R + 5.6) * k * s); lm.far = farG[i]; lm.depth = qg[i][2]; lm.on = true
        }
        if (T >= 4) run {
            val j = NGX.size; val s31 = bhScale(NGX[M31]); val s32 = bhScale(M32)
            var x = qg[j][0]; var y = qg[j][1]
            var dx = x - qg[M31][0]; var dy = y - qg[M31][1]; var dl = sqrt(dx * dx + dy * dy); val need = BH_R * k * s31 + BH_R * k * s32 + M32_GAP * k
            if (dl < need) { if (dl < 1e-6) { dx = 0.0; dy = 1.0; dl = 1.0 }; x = qg[M31][0] + dx / dl * need; y = qg[M31][1] + dy / dl * need }
            bhMark(c, x, y, s32, k, opG(j), farG[j], false, br)
        }

        if (T >= 3) bhMark(c, q3[0][0], q3[0][1], 1.0, k, op(0), farM[0], false, br)

        gc.X = q3[0][0]; gc.Y = q3[0][1]; gc.r = (BH_R + 5.6) * k; gc.far = farM[0]; gc.depth = q3[0][2]; gc.on = true
        nm.X = q3[2][0]; nm.Y = q3[2][1]; nm.r = 3.0; nm.far = farM[2]; nm.depth = q3[2][2]; nm.on = true
        val pn = sc.labels.marks[Labels.PN]
        pn.X = q3[3][0]; pn.Y = q3[3][1]; pn.r = 0.0; pn.far = farM[3]; pn.depth = q3[3][2]; pn.on = true
        dw.X = q3[4][0]; dw.Y = q3[4][1]; dw.r = 3.0; dw.far = farM[4]; dw.depth = q3[4][2]; dw.on = Z.isNotEmpty()
        if (T < 3) { gc.on = false; nm.on = false; pn.on = false }; if (T < 4) dw.on = false
        if (lab > 0.003f) for ((mk, j) in listOf(gc to 0, nm to 2, pn to 3, dw to 4)) {
            if (!mk.on) continue
            word.textSize = if (phone) 21f else 11f; word.letterSpacing = if (phone) 0.06f else 0.12f; word.textAlign = Paint.Align.CENTER
            val x = (mk.X + mk.ox).toFloat(); val y = (mk.Y + mk.oy).toFloat(); val tx = (mk.word ?: "").uppercase(); val al = Picture.TEXT_A * lab * op(j)
            if (mk.far) { word.style = Paint.Style.STROKE; word.strokeWidth = if (phone) 1.1f else 0.7f } else word.style = Paint.Style.FILL
            word.color = Picture.col(Picture.CUR, al); c.drawText(tx, x, y, word)
            word.style = Paint.Style.FILL; word.textAlign = Paint.Align.LEFT
        }
        if (lab > 0.003f) {   // the circle's name and the heading's, with the other labels; and one of the fifteen's, only on a touch on itself (igName)
            for ((mk, up) in arrayOf(sc.labels.marks[Labels.SG] to sgUp, sc.labels.marks[Labels.HD] to hdUp, sc.labels.marks[Labels.AP] to apUp)) {
                if (!mk.on) continue
                val al = Picture.TEXT_A * lab * (if (up) 1f else (Z_LOW + 0.2).toFloat())
                wordAt(c, word, mk.word ?: "", (mk.X + mk.ox).toFloat(), (mk.Y + mk.oy).toFloat(), mk.far, phone, al)
            }
            val ni = sc.igNamed(ms)
            if (ni >= 0 && ni < IG.size) wordAt(c, word, IG[ni].name, igNX[ni].toFloat(), igNY[ni].toFloat(), farIgN[ni], phone, Picture.TEXT_A * lab * (if (igNUp[ni]) 1f else (Z_LOW + 0.2).toFloat()))
        }
        if (lab > 0.003f) for (i in NGX.indices) {   // the five galaxies' names, as the three above
            val mk = sc.labels.marks[Labels.NG + i]; if (!mk.on) continue
            word.textSize = if (phone) 21f else 11f; word.letterSpacing = if (phone) 0.06f else 0.12f; word.textAlign = Paint.Align.CENTER
            val x = (mk.X + mk.ox).toFloat(); val y = (mk.Y + mk.oy).toFloat(); val tx = (mk.word ?: "").uppercase(); val al = Picture.TEXT_A * lab * opG(i)
            if (mk.far) { word.style = Paint.Style.STROKE; word.strokeWidth = if (phone) 1.1f else 0.7f } else word.style = Paint.Style.FILL
            word.color = Picture.col(Picture.CUR, al); c.drawText(tx, x, y, word)
            word.style = Paint.Style.FILL; word.textAlign = Paint.Align.LEFT
        }
    }

    private fun wordAt(c: Canvas, word: Paint, tx: String, x: Float, y: Float, far: Boolean, phone: Boolean, al: Float) {
        word.textSize = if (phone) 21f else 11f; word.letterSpacing = if (phone) 0.06f else 0.12f; word.textAlign = Paint.Align.CENTER
        if (far) { word.style = Paint.Style.STROKE; word.strokeWidth = if (phone) 1.1f else 0.7f } else word.style = Paint.Style.FILL
        word.color = Picture.col(Picture.CUR, al); c.drawText(tx.uppercase(), x, y, word)
        word.style = Paint.Style.FILL; word.textAlign = Paint.Align.LEFT
    }

    /**
     * igDraw's strokes, by the sphere's own rule (sphLines, hz): one stroke to each three points, its weight and
     * strength from how far the lean brings it toward the eye, dashed and thinner behind (pathLength 10 a stroke).
     * dotted: contested, so dots on both sides, thinner and fainter behind, a stroke-dasharray of 0.1 and IG_Q_GAP in
     * the glass's own units with round caps (no pathLength). Each stroke's strength also falls under the ground (low).
     * Gives back the points as drawn on the glass.
     */
    private fun igStrokes(c: Canvas, P: Proj, R: Double, m: Array<DoubleArray>, pts: Array<DoubleArray>, w: Double, op: Double, dotted: Boolean, k: Double, which: Int): Array<DoubleArray> {
        val V = Array(pts.size) { mul(m, pts[it]) }; val q = Array(V.size) { P.at(V[it], R) }
        val low = Z_LOW + 0.2
        var n = 0
        while (2 * n + 2 < q.size) {
            val a = q[2 * n]; val b = q[2 * n + 1]; val z = q[2 * n + 2]; val mid = V[2 * n + 1]
            val d = b[2]; val t = d - mid[2] * P.cos; val back = max(0.0, -d); val s = Picture.ease(back / 0.1)
            val gap = 5 * (0.4 * s + 0.22 * min(1.0, back / 0.77))
            val wd = max(Picture.SK_MIN, w * k * (1 + 0.5 * t) * (1 - 0.15 * s))
            val o = min(1.0, 1 + 0.6 * t) * (1 - 0.2 * s) * op * (if (mid[2] < 0) low else 1.0)
            val far = d < 0
            val path = Path().apply { moveTo(a[0].toFloat(), a[1].toFloat()); lineTo(b[0].toFloat(), b[1].toFloat()); lineTo(z[0].toFloat(), z[1].toFloat()) }
            st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE
            if (dotted) {
                st.strokeCap = Paint.Cap.ROUND; st.strokeWidth = ((if (far) IG_Q_FAR else IG_Q_NEAR) * k).toFloat()
                st.color = Picture.col(Picture.CUR, (Picture.LINE_A * o * (if (far) IG_Q_FO else 1.0)).toFloat())
                st.pathEffect = DashPathEffect(floatArrayOf(0.1f, (IG_Q_GAP * k).toFloat()), 0f)
            } else {
                st.strokeCap = Paint.Cap.BUTT; st.strokeWidth = wd.toFloat(); st.color = Picture.col(Picture.CUR, (Picture.LINE_A * o).toFloat())
                fun hyp(u: DoubleArray, v: DoubleArray) = sqrt((u[0] - v[0]) * (u[0] - v[0]) + (u[1] - v[1]) * (u[1] - v[1]))
                val len = hyp(a, b) + hyp(b, z); val u = len / 10
                if (gap >= 0.02 && len > 0) st.pathEffect = DashPathEffect(floatArrayOf(((5 - gap) * u).toFloat(), (gap * u).toFloat()), 0f)
            }
            if (o > 0.001) c.drawPath(path, st)
            if (record) strokesSeen.add(doubleArrayOf(which.toDouble(), a[0], a[1], b[0], b[1], z[0], z[1], if (dotted) o * (if (far) IG_Q_FO else 1.0) else o, st.strokeWidth.toDouble(), if (dotted) 1.0 else 0.0))
            n++
        }
        return q
    }

    /**
     * igDraw: the fifteen, the supergalactic circle and the Sun's heading, with the sphere, every time it moves. dim:
     * galDim, which the fifteen take and the circle and the heading don't (steady by day). Fixed to the sky by the
     * galaxy's own turn (m), so nothing here answers a pointer (ruling 44); the names come up from Scene.bodyName.
     */
    private fun igDraw(c: Canvas, sc: Scene, P: Proj, R: Double, m: Array<DoubleArray>, k: Double, dim: Double, phone: Boolean, ms: Long) {
        val low = Z_LOW + 0.2
        // the circle: steady by day
        if (record) { strokesSeen.clear(); for (l in seatsSeen) l.clear() }
        if (sc.tier >= 5) SG_LINES?.let { for (L in it) igStrokes(c, P, R, m, L, IG_SG_W, IG_SG_O, false, k, -1) }
        val hs = ArrayList<IgHit>(IG.size)
        val nearW = arrayOfNulls<Path>(8)
        if (sc.tier >= 5) for (o in IG) {
            val V = mul(m, o.g); val q = P.at(V, R); val op = dim * o.q; val h = IgHit(o, q[0], q[1], 0.0, null)
            val pts = o.pts
            if (pts != null) {
                val W = igStrokes(c, P, R, m, pts, IG_W, IG_O[if (o.shape == 1) 1 else if (o.shape == 2) 2 else 0] * op, o.tier == 0, k, o.i)
                h.pts = W
                if (o.shape != 2) { var sum = 0.0; for (p in W) sum += sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1])); h.r = sum / W.size }
            }
            // the seats: by far side (1), under the ground (2), wide (4), each combination one path, as the page's eight
            for (g in o.seats) {
                val v = mul(m, g); val p = P.at(v, R); val fr = p[2] < 0; val rr = IG_DOT_R * k
                val j = (if (fr) 1 else 0) + (if (v[2] < 0) 2 else 0) + (if (o.big) 4 else 0)
                val path = nearW[j] ?: Path().also { nearW[j] = it }
                if (fr) path.addCircle(p[0].toFloat(), p[1].toFloat(), rr.toFloat(), Path.Direction.CW)
                else { path.moveTo(p[0].toFloat(), p[1].toFloat()); path.lineTo(p[0].toFloat() + 0.001f, p[1].toFloat()) }
                if (record) seatsSeen[j].add(doubleArrayOf(p[0], p[1]))
            }
            // a point's mark: a dotted ring, the attractor's four ticks closing in, the repeller's standing off; dimmed with the sky, fainter under the ground and on the far side, its ticks dashed there
            if (o.shape == 4) {
                farIg[o.i] = if (farIg[o.i]) q[2] < 0.03 else q[2] < -0.03
                val po = (op * (if (V[2] < 0) low else 1.0) * (if (q[2] < 0) IG_Q_FO else 1.0)).toFloat()
                val r = 3.2 * k; val inn = o.kind == 4; val a = if (inn) r - 2.2 * k else r + 1.8 * k; val b = if (inn) r + 1.6 * k else r + 4.6 * k
                c.drawCircle(q[0].toFloat(), q[1].toFloat(), r.toFloat(), pen(po, k.toFloat(), floatArrayOf(0.1f, (1.7 * k).toFloat())))
                for (t in intArrayOf(0, 90, 180, 270)) {
                    val sn = sin(t * RAD); val cs = -cos(t * RAD)
                    c.drawLine((q[0] + sn * a).toFloat(), (q[1] + cs * a).toFloat(), (q[0] + sn * b).toFloat(), (q[1] + cs * b).toFloat(), pen(po, (0.8 * k).toFloat(), if (farIg[o.i]) floatArrayOf(1.3f, 1.9f) else null))
                }
                h.r = 3.2 * k
            }
            // its name's place: in a ring's hollow, beside a line's middle, on a disc or under a small one, under a point
            var nx = q[0]; var ny = q[1] + 4 * k; var nd = q[2]
            val hp = h.pts
            if (o.shape == 2 && hp != null) {
                val mm = hp.size / 2; val a = hp[max(0, mm - 1)]; val b = hp[min(hp.size - 1, mm + 1)]; val dx = b[0] - a[0]; val dy = b[1] - a[1]
                val dl = sqrt(dx * dx + dy * dy).takeIf { it > 0 } ?: 1.0; val sd = igSide[o.i]; val cc = hp[mm]
                nx = cc[0] + sd * dy / dl * 11 * k; ny = cc[1] - sd * dx / dl * 11 * k + 4 * k; nd = cc[2]
            } else if (o.shape == 4) ny = q[1] + 15 * k
            else if ((o.shape == 0 || o.shape == 3) && o.w <= 8) ny = q[1] + h.r + 11 * k
            igNX[o.i] = nx; igNY[o.i] = ny; igNUp[o.i] = V[2] >= 0
            farIgN[o.i] = if (farIgN[o.i]) nd < 0.03 else nd < -0.03
            hs.add(h)
        }
        for (j in 0 until 8) {
            val path = nearW[j] ?: continue
            val so = (IG_DOT_O * dim * (if (j and 4 != 0) IG_QUIET else 1.0) * (if (j and 2 != 0) IG_DOT_UNDER else 1.0)).toFloat()
            val sw = (if (j and 1 != 0) IG_DOT_FAR else 2 * IG_DOT_R) * k
            c.drawPath(path, pen(so, sw.toFloat()))
        }
        hits = hs
        // the circle's name: at its seat, which only pickIg changes; a seat, so a house's number needn't give way to it
        val sgm = sc.labels.marks[Labels.SG]; val ss = SG_SEATS
        if (ss != null && sc.tier >= 5) {
            val sv = mul(m, ss[sgSeat]); val sq = P.at(sv, R); farSg = if (farSg) sq[2] < 0.03 else sq[2] < -0.03
            sgm.X = sq[0]; sgm.Y = sq[1]; sgm.r = 3.0; sgm.far = farSg; sgm.depth = sq[2]; sgUp = sv[2] >= 0; sgm.on = true
        } else sgm.on = false
        // the heading: a flight path marker (a ring, two wings, a tail), steady by day, fainter under the ground, dashed and thinner on the far side. A seat too (the author, 2026-11-29): a house's number doesn't give way to it
        val hdm = sc.labels.marks[Labels.HD]; val hd = HEAD
        if (hd != null && sc.tier >= 5) {
            val hv = mul(m, hd); val hq = P.at(hv, R); farHd = if (farHd) hq[2] < 0.03 else hq[2] < -0.03
            val ho = (if (hv[2] >= 0) 1.0 else low).toFloat()
            val r2 = (3 * k).toFloat(); val wd = if (farHd) (if (phone) 1.2f else 0.8f) else (if (phone) 1.65f else 1.1f)
            val dsh = if (farHd) floatArrayOf(1.3f, 1.9f) else null
            val x = hq[0].toFloat(); val y = hq[1].toFloat()
            c.drawCircle(x, y, r2, pen(ho, wd, dsh))
            c.drawLine(x - r2, y, x - r2 - (3.4 * k).toFloat(), y, pen(ho, wd, dsh))
            c.drawLine(x + r2, y, x + r2 + (3.4 * k).toFloat(), y, pen(ho, wd, dsh))
            c.drawLine(x, y - r2, x, y - r2 - (2.6 * k).toFloat(), pen(ho, wd, dsh))
            hdm.X = hq[0]; hdm.Y = hq[1]; hdm.r = 6.5 * k; hdm.far = farHd; hdm.depth = hq[2]; hdUp = hv[2] >= 0; hdm.on = true
        } else hdm.on = false
        // the solar apex: the same marker at AP_K of its size and AP_O of its strength, by the heading's rules; a seat too
        val apm = sc.labels.marks[Labels.AP]; val ap = APEX
        if (ap != null && sc.tier >= 3) {
            val av = mul(m, ap); val aq = P.at(av, R); farAp = if (farAp) aq[2] < 0.03 else aq[2] < -0.03
            val ao = ((if (av[2] >= 0) 1.0 else low) * AP_O).toFloat()
            val r3 = (3 * k * AP_K).toFloat(); val wd = if (farAp) (if (phone) 1.2f else 0.8f) else (if (phone) 1.65f else 1.1f)
            val dsh = if (farAp) floatArrayOf(1.3f, 1.9f) else null
            val x = aq[0].toFloat(); val y = aq[1].toFloat()
            c.drawCircle(x, y, r3, pen(ao, wd, dsh))
            c.drawLine(x - r3, y, x - r3 - (3.4 * k * AP_K).toFloat(), y, pen(ao, wd, dsh))
            c.drawLine(x + r3, y, x + r3 + (3.4 * k * AP_K).toFloat(), y, pen(ao, wd, dsh))
            c.drawLine(x, y - r3, x, y - r3 - (2.6 * k * AP_K).toFloat(), pen(ao, wd, dsh))
            apm.X = aq[0]; apm.Y = aq[1]; apm.r = 6.5 * k * AP_K; apm.far = farAp; apm.depth = aq[2]; apUp = av[2] >= 0; apm.on = true
        } else apm.on = false
    }

    /**
     * igHit: the structure a touch at x, y (glass units) lies on, if any: nearest first. Inside a disc or the patch
     * counts as half the reach, so a line, a ring or a point near the touch wins over the disc it lies in; among discs,
     * the smaller. Null for none within reach.
     */
    fun igHit(x: Double, y: Double, reach: Double): Ig? {
        var best: Ig? = null; var bd = Double.MAX_VALUE
        for (h in hits) {
            val o = h.o; var d: Double; var inside = false
            val pts = h.pts
            if (pts != null) {
                d = Double.MAX_VALUE; for (i in 0 until pts.size - 1) d = min(d, seg(x, y, pts[i], pts[i + 1]))
                if (o.shape == 0 || o.shape == 3) { var j = pts.size - 1; for (i in pts.indices) { val A = pts[i]; val B = pts[j]; if ((A[1] > y) != (B[1] > y) && x < (B[0] - A[0]) * (y - A[1]) / (B[1] - A[1]) + A[0]) inside = !inside; j = i } }
            } else d = max(0.0, sqrt((x - h.x) * (x - h.x) + (y - h.y) * (y - h.y)) - h.r)
            if (inside) d = 0.0
            if (d > reach) continue
            val score = if (inside) reach / 2 + h.r * 1e-3 else d
            if (score < bd) { bd = score; best = o }
        }
        return best
    }

    /**
     * bhMark: one black hole's mark, s of Sagittarius A*'s size. The disc in the ground's colour, the ring, its heavier
     * side, the four ticks. Line weights stay the mark's own, whatever its size. br: the breath, on the ring alone.
     * cand: a candidate nobody has confirmed, so its ring is dotted on either side of the sphere (.mwq).
     */
    private fun bhMark(c: Canvas, x: Double, y: Double, s: Double, k: Double, o0: Float, far: Boolean, cand: Boolean, br: Float) {
        val r = (BH_R * k * s).toFloat(); val tk = (2.4 * k * s).toFloat()
        val back = floatArrayOf(1.3f, 1.9f); val ring = if (cand) floatArrayOf(0.1f, 1.5f) else if (far) back else null
        c.save(); c.translate(x.toFloat(), y.toFloat())
        fl.reset(); fl.isAntiAlias = true; fl.style = Paint.Style.FILL; fl.color = Picture.col(Picture.GROUND, o0); c.drawCircle(0f, 0f, r, fl)
        c.drawCircle(0f, 0f, r, pen(o0 * br, 0.8f, ring))
        c.drawArc(RectF(-r, -r, r, r), 110f, 120f, false, pen(o0 * br, 1.9f, ring))   // 200 to 320 degrees clockwise from twelve: the heavier side
        for (d in intArrayOf(45, 135, 225, 315)) { val sn = sin(d * RAD).toFloat(); val cs = -cos(d * RAD).toFloat(); c.drawLine(sn * (r + tk), cs * (r + tk), sn * (r + 2.3f * tk), cs * (r + 2.3f * tk), pen(o0, 0.9f, if (far) back else null)) }
        c.restore()
    }
}
