package com.rossgoodwin.glass.sky

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import io.github.cosinekitty.astronomy.Aberration
import io.github.cosinekitty.astronomy.Body
import io.github.cosinekitty.astronomy.EquatorEpoch
import io.github.cosinekitty.astronomy.Observer
import io.github.cosinekitty.astronomy.Refraction
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.Vector
import io.github.cosinekitty.astronomy.equator
import io.github.cosinekitty.astronomy.geoVector
import io.github.cosinekitty.astronomy.horizon
import io.github.cosinekitty.astronomy.illumination
import io.github.cosinekitty.astronomy.moonPhase
import io.github.cosinekitty.astronomy.rotationAxis
import io.github.cosinekitty.astronomy.rotationEqjHor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * The bodies on the central sphere, ported from the page's ui.js (skyDraw, bodyIcon, SURF, shows, BOD_KM, bodSize;
 * the notes above BOD_KM and SURF there have the author's rulings). Each body is a tiny sphere where it really stands,
 * sized by one power of its real diameter, lit on the side that faces the Sun, its north pole where it points, with the
 * markings a telescope shows at the size it is drawn on this screen. One colour. The astronomy is Astronomy Engine's
 * Kotlin port, the same library and the same calls as the page (altAz, bodyFrame), so the sky comes out the same.
 *
 * A body's drawing is a list of Ops in its own frame (x to the right, y down, as seen from the middle of the sphere
 * with its up at the top), which Picture sets on the glass by the body's up and right, as skyDraw does with a matrix.
 */
enum class Ink { BL, BG, BB, BB2, BR, BR2, BR3, BK, BW, BS, BF, BF_THIN, BO, BH, SKG }

/** One shape of a body's drawing. clip: drawn only inside it; out: drawn only outside it. bo: the lit side's strength. */
class Op(@JvmField val path: Path, @JvmField val ink: Ink, @JvmField val clip: Path? = null, @JvmField val out: Boolean = false,
         @JvmField val bo: Float = 0.3f, @JvmField val r: Float = 0f)

/** bodyIcon's result: the drawing, the body's up and right as directions in the sky, how far it reaches, its radius. */
class Art(@JvmField val ops: List<Op>, @JvmField val up: DoubleArray, @JvmField val rt: DoubleArray, @JvmField val ext: Double, @JvmField val r: Double)

/** skyAt's result: each body's direction (east, north, up) and its drawing, at t. */
class SkyAt(@JvmField val t: Long, @JvmField val sunAlt: Double, @JvmField val v: Array<DoubleArray>, @JvmField val fr: Array<Art>)

object Sky {
    /** PL in ui.js: each body's name and glyph, in the page's order. */
    @JvmField val PL = arrayOf("Sun" to "☉", "Moon" to "☽", "Mercury" to "☿", "Venus" to "♀", "Mars" to "♂",
        "Jupiter" to "♃", "Saturn" to "♄", "Uranus" to "♅", "Neptune" to "♆", "Pluto" to "♇")
    private val BODY = mapOf("Sun" to Body.Sun, "Moon" to Body.Moon, "Mercury" to Body.Mercury, "Venus" to Body.Venus, "Mars" to Body.Mars,
        "Jupiter" to Body.Jupiter, "Saturn" to Body.Saturn, "Uranus" to Body.Uranus, "Neptune" to Body.Neptune, "Pluto" to Body.Pluto)

    fun body(name: String): Body = BODY.getValue(name)

    @JvmField val BOD_KM = mapOf("Sun" to 1392700.0, "Moon" to 3474.8, "Mercury" to 4879.4, "Venus" to 12103.6, "Mars" to 6779.0,
        "Jupiter" to 139820.0, "Saturn" to 116460.0, "Uranus" to 50724.0, "Neptune" to 49244.0, "Pluto" to 2376.6)
    const val BR_MIN = 2.4
    const val BR_MAX = 36.0
    private val PLUTO = BOD_KM.getValue("Pluto")
    @JvmField val BR_POW = ln(BR_MAX / BR_MIN) / ln(BOD_KM.getValue("Sun") / PLUTO)
    fun bodSize(km: Double) = BR_MIN * (km / PLUTO).pow(BR_POW)

    private class BR(val r: Double, val shade: Double = 1.0, val scale: Boolean = false)
    private fun bodR(name: String, k: Double): BR {
        val km = BOD_KM.getValue(name); val t = bodSize(km)
        if (name == "Sun") return BR(t * k)
        if (km < BOD_KM.getValue("Neptune")) return BR(t * k, 0.55 + 0.4 * min(1.0, ln(km / PLUTO) / ln(BOD_KM.getValue("Venus") / PLUTO)))
        return BR(t * k, scale = true)
    }

    fun skyVec(az: Double, alt: Double): DoubleArray { val a = az * RAD; val h = alt * RAD; val c = cos(h); return doubleArrayOf(c * sin(a), c * cos(a), sin(h)) }

    // ---------------------------------------------------------------- vectors, as v3 in ui.js
    internal fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    internal fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    internal fun mix(a: DoubleArray, ka: Double, b: DoubleArray, kb: Double) = doubleArrayOf(a[0] * ka + b[0] * kb, a[1] * ka + b[1] * kb, a[2] * ka + b[2] * kb)
    internal fun unit(a: DoubleArray): DoubleArray? { val l = sqrt(dot(a, a)); return if (l > 1e-9) doubleArrayOf(a[0] / l, a[1] / l, a[2] / l) else null }

    private fun time(ms: Long) = Time.fromMillisecondsSince1970(ms)
    private fun hor(R: io.github.cosinekitty.astronomy.RotationMatrix, a: DoubleArray, t: Time): DoubleArray {
        val q = R.rotate(Vector(a[0], a[1], a[2], t)); return doubleArrayOf(-q.y, q.x, q.z)   // the library's horizon frame runs north, west, up
    }

    /** altAz: the body's place in the sky, of date, with aberration and normal refraction, as [azimuth, altitude]. */
    fun altAz(name: String, obs: Observer, t: Time): DoubleArray {
        val e = equator(BODY.getValue(name), t, obs, EquatorEpoch.OfDate, Aberration.Corrected)
        val h = horizon(t, obs, e.ra, e.dec, Refraction.Normal)
        return doubleArrayOf(h.azimuth, h.altitude)
    }

    /** Where everything stands at ms: k is bodK (a narrow upright phone draws the bodies half as large again), ppu detPx. */
    fun at(ms: Long, lat: Double, lon: Double, k: Double, ppu: Double): SkyAt {
        val obs = Observer(lat, lon, 0.0); val t = time(ms)
        val sun = altAz("Sun", obs, t); val sv = skyVec(sun[0], sun[1])
        val v = ArrayList<DoubleArray>(); val fr = ArrayList<Art>()
        PL.forEachIndexed { j, p ->
            val hz = if (j == 0) sun else altAz(p.first, obs, t)
            val bv = skyVec(hz[0], hz[1]); v.add(bv); fr.add(bodyIcon(p.first, bv, sv, ms, obs, k, ppu))
        }
        return SkyAt(ms, sun[1], v.toTypedArray(), fr.toTypedArray())
    }

    /** skLerpV: between two directions, kept a unit. */
    fun lerpV(a: DoubleArray, b: DoubleArray, k: Double) = unit(mix(a, 1 - k, b, k)) ?: a

    // ---------------------------------------------------------------- what each surface shows (SURF, shows)
    const val DET_MIN = 1.25
    private class Band(val lo: Double, val hi: Double, val ink: Ink, val c: Double, val hair: Double? = null, val gap: Double = 0.0)
    private class Spot(val lat: Double, val lon: Double, val hh: Double, val hw: Double, val ink: Ink, val c: Double)
    private class Surf(val bands: List<Band> = emptyList(), val spots: List<Spot> = emptyList())
    private fun b(a: Double, z: Double, ink: Ink, c: Double, h: Double? = null, g: Double = 0.0) = Band(a, z, ink, c, h, g)
    private val SURF = mapOf(
        "Jupiter" to Surf(listOf(b(7.0, 17.0, Ink.BB, 1.0), b(-20.0, -7.0, Ink.BB, 1.0), b(45.0, 90.0, Ink.BB2, 0.7), b(-90.0, -45.0, Ink.BB2, 0.7),
            b(24.0, 30.0, Ink.BB2, 0.8, 27.0, 0.16), b(-32.0, -27.0, Ink.BB2, 0.8, -30.0, 0.16), b(35.0, 39.0, Ink.BB2, 0.6), b(-41.0, -37.0, Ink.BB2, 0.6))),
        "Saturn" to Surf(listOf(b(62.0, 90.0, Ink.BB2, 0.7), b(-90.0, -62.0, Ink.BB2, 0.7), b(20.0, 32.0, Ink.BB2, 0.8), b(-32.0, -20.0, Ink.BB2, 0.8), b(-42.0, -38.0, Ink.BB2, 0.6))),
        "Uranus" to Surf(listOf(b(50.0, 90.0, Ink.BB2, 0.6))),
        "Mars" to Surf(listOf(b(80.0, 90.0, Ink.BW, 1.0), b(-90.0, -85.0, Ink.BW, 1.0)),
            listOf(Spot(10.0, 70.0, 10.0, 8.0, Ink.BK, 0.8), Spot(45.0, 330.0, 10.0, 16.0, Ink.BK, 0.7), Spot(-5.0, 15.0, 5.0, 18.0, Ink.BK, 0.7),
                Spot(-22.0, 135.0, 8.0, 25.0, Ink.BK, 0.6), Spot(-25.0, 320.0, 8.0, 18.0, Ink.BK, 0.6))),
        "Moon" to Surf(spots = listOf(Spot(33.0, -16.0, 18.0, 17.0, Ink.BK, 0.9), Spot(18.0, -57.0, 20.0, 16.0, Ink.BK, 0.9), Spot(28.0, 17.0, 10.0, 10.0, Ink.BK, 0.9),
            Spot(8.0, 31.0, 12.0, 11.0, Ink.BK, 0.9), Spot(17.0, 59.0, 8.0, 10.0, Ink.BK, 0.9), Spot(-8.0, 51.0, 13.0, 8.0, Ink.BK, 0.9), Spot(-21.0, -17.0, 10.0, 10.0, Ink.BK, 0.9),
            Spot(-15.0, 35.0, 5.0, 5.0, Ink.BK, 0.8), Spot(-24.0, -39.0, 5.0, 5.0, Ink.BK, 0.8), Spot(56.0, 0.0, 4.0, 30.0, Ink.BK, 0.8))))
    private val POLED = setOf("Jupiter", "Saturn", "Uranus", "Neptune")

    /** WS.ppu: CSS pixels to a unit of the glass, in steps of a fortieth, a little more on a sharp screen. */
    fun detPx(cssMin: Double, dpr: Double) = round(cssMin / 1000 * (if (dpr >= 2) 1.15 else 1.0) * 40) / 40

    // ---------------------------------------------------------------- the Great Red Spot (jupCM2, GRS_L2)
    private const val GRS_AT = 1780272000000L   // Date.UTC(2026, 5, 1)
    private const val GRS_LON = 91.0; private const val GRS_PER_MONTH = 1.75; private const val GRS_LAT = -22.0
    fun jupCM2(ms: Long): Double {
        val d = ms / 864e5 + 2440587.5 + 69.2 / 86400 - 2451545
        fun sn(x: Double) = sin(x * RAD)
        fun cs(x: Double) = cos(x * RAD)
        val V = 172.74 + 0.00111588 * d; val M = 357.529 + 0.9856003 * d; val N = 20.020 + 0.0830853 * d + 0.329 * sn(V); val J = 66.115 + 0.9025179 * d - 0.329 * sn(V)
        val Aa = 1.915 * sn(M) + 0.020 * sn(2 * M); val B = 5.555 * sn(N) + 0.168 * sn(2 * N); val K = J + Aa - B
        val Re = 1.00014 - 0.01671 * cs(M) - 0.00014 * cs(2 * M); val rj = 5.20872 - 0.25208 * cs(N) - 0.00611 * cs(2 * N); val dl = sqrt(rj * rj + Re * Re - 2 * rj * Re * cs(K))
        val psi = asin(Re / dl * sn(K)) / RAD
        return Glass.wrap(187.23 + 870.1869088 * (d - dl / 173) + psi - B)
    }

    // ---------------------------------------------------------------- outlines on a body's surface
    private class Frame(val n: DoubleArray, val at: (Double, Double) -> DoubleArray)
    private fun bodyFrame(name: String, ms: Long, obs: Observer): Frame {
        var lt = 0.0
        if (name != "Moon") try { val g = geoVector(BODY.getValue(name), time(ms), Aberration.Corrected); lt = sqrt(g.x * g.x + g.y * g.y + g.z * g.z) / 173.1446 * 864e5 } catch (x: Exception) {}
        val ra = rotationAxis(BODY.getValue(name), time(ms - lt.toLong()))
        val n = doubleArrayOf(ra.north.x, ra.north.y, ra.north.z); val N = unit(cross(doubleArrayOf(0.0, 0.0, 1.0), n))!!; val Q = cross(n, N)
        val t = time(ms); val R = rotationEqjHor(t, obs)
        val hn = hor(R, n, t); val hN = hor(R, N, t); val hQ = hor(R, Q, t); val W = ra.spin
        return Frame(hn) { lat, lon -> val c = cos(lat * RAD); val th = (W + lon) * RAD; mix(mix(hN, c * cos(th), hQ, c * sin(th)), 1.0, hn, sin(lat * RAD)) }
    }
    private fun surfLoop(pts: List<DoubleArray>, e: DoubleArray, xy: (DoubleArray) -> DoubleArray): Path {
        val p = Path()
        pts.forEachIndexed { k, p0 ->
            var q0 = p0; val s = dot(q0, e); if (s < 0) q0 = unit(mix(q0, 1.0, e, -s)) ?: q0
            val q = xy(q0); if (k == 0) p.moveTo(q[0].toFloat(), q[1].toFloat()) else p.lineTo(q[0].toFloat(), q[1].toFloat())
        }
        p.close(); return p
    }
    private fun capLoop(lat: Double, at: (Double, Double) -> DoubleArray) = (0 until 48).map { at(lat, it * 7.5) }
    private fun spotLoop(s: Spot, at: (Double, Double) -> DoubleArray): List<DoubleArray> {
        val cl = max(0.2, cos(s.lat * RAD))
        return (0 until 20).map { val t = it / 20.0 * 2 * PI; at(s.lat + s.hh * sin(t), s.lon + s.hw * cos(t) / cl) }
    }
    private fun line(pts: List<DoubleArray>, close: Boolean = false): Path {
        val p = Path(); pts.forEachIndexed { k, q -> if (k == 0) p.moveTo(q[0].toFloat(), q[1].toFloat()) else p.lineTo(q[0].toFloat(), q[1].toFloat()) }
        if (close) p.close(); return p
    }
    private fun circle(r: Double) = Path().apply { addCircle(0f, 0f, r.toFloat(), Path.Direction.CW) }

    /** moonPath: the lit part of a disc of radius r at this phase, lit on the right, then turned by ang degrees. */
    private fun moonPath(phase: Double, r: Double, ang: Double): Path {
        val wax = phase <= 180; val p = if (wax) phase else 360 - phase; val kk = cos(p * RAD); val flip = if (wax) 1f else -1f
        val rf = r.toFloat(); val path = Path()
        path.moveTo(0f, -rf)
        path.arcTo(RectF(-rf, -rf, rf, rf), -90f, 180f, false)                     // down the right edge
        val e = (abs(kk) * r).toFloat()
        if (e < 1e-3f) path.lineTo(0f, -rf)
        else path.arcTo(RectF(-e, -rf, e, rf), 90f, if (kk > 0) -180f else 180f, false)   // the terminator, back to the top
        path.close()
        path.transform(Matrix().apply { setScale(flip, 1f); postRotate(ang.toFloat()) })
        return path
    }

    /** bodyIcon: one body's small sphere. v: where it stands; sv: where the Sun stands (east, north, up). */
    fun bodyIcon(name: String, v: DoubleArray, sv: DoubleArray?, ms: Long, obs: Observer, k: Double, ppu: Double): Art {
        val B = bodR(name, k); val r = B.r; val e = doubleArrayOf(-v[0], -v[1], -v[2]); val t = time(ms)
        fun shows(units: Double, c: Double = 1.0) = units * ppu * c >= DET_MIN
        var n: DoubleArray? = null
        if (name in POLED) try { val nv = rotationAxis(BODY.getValue(name), t).north; n = unit(hor(rotationEqjHor(t, obs), doubleArrayOf(nv.x, nv.y, nv.z), t)) } catch (x: Exception) {}
        val zUp = doubleArrayOf(0.0, 0.0, 1.0); val pole = n ?: zUp
        val up = unit(mix(pole, 1.0, v, -dot(pole, v))) ?: unit(mix(doubleArrayOf(0.0, 1.0, 0.0), 1.0, v, -v[1]))!!
        val rt = cross(v, up)
        val xy = { f: DoubleArray -> doubleArrayOf(r * dot(f, rt), -r * dot(f, up)) }
        val ops = ArrayList<Op>(); var ext = r
        // the lit side: drawn lit on the right, then turned to where the Sun lies from it on the sky
        var lit: Path? = null
        if (name != "Sun" && sv != null) {
            var ph: Double = try { if (name == "Moon") 180 - abs(180 - moonPhase(t)) else 180 - illumination(BODY.getValue(name), t).phaseAngle } catch (x: Exception) { 180.0 }
            ph = max(0.0, min(180.0, ph))
            val ts = unit(mix(sv, 1.0, v, -dot(sv, v))); val ang = if (ts != null) atan2(-dot(ts, up), dot(ts, rt)) / RAD else 0.0
            lit = moonPath(ph, r, ang)
        }
        if (name == "Sun") {
            ops.add(Op(circle(r * 2.2), Ink.BH, r = (r * 2.2).toFloat()))
            ops.add(Op(circle(r), Ink.BF_THIN))
            return Art(ops, up, rt, r * 1.5, r)
        }
        if (!B.scale) {                                // a dot: its shade, and its largest markings where it is drawn large enough
            ops.add(Op(circle(r), Ink.BG))
            if (lit != null) ops.add(Op(lit, Ink.BL, bo = B.shade.toFloat()))
            val sf = SURF[name]
            if (sf != null && lit != null) try {
                val F = bodyFrame(name, ms, obs); val sinP = dot(F.n, e)
                for (bd in sf.bands) {
                    val cap = if (bd.hi == 90.0) bd.lo else if (bd.lo == -90.0) bd.hi else null
                    if (cap == null) continue
                    val th = r * max(1 - sin(abs(cap) * RAD), cos(cap * RAD) * max(0.0, if (cap > 0) sinP else -sinP))
                    if (shows(th, bd.c)) ops.add(Op(surfLoop(capLoop(cap, F.at), e, xy), bd.ink, clip = lit))
                }
                for (sp in sf.spots) {
                    val c = F.at(sp.lat, sp.lon); val cz = dot(c, e); if (cz < 0.1) continue
                    if (shows(r * 2 * sin(min(sp.hh, sp.hw) * RAD) * max(0.3, cz), sp.c)) ops.add(Op(surfLoop(spotLoop(sp, F.at), e, xy), sp.ink, clip = lit))
                }
            } catch (x: Exception) {}
            return Art(ops, up, rt, r, r)
        }
        // drawn at scale: glass, a pale lit side, and its own lines
        val disc = circle(r)
        val back = ArrayList<Op>(); val front = ArrayList<Op>(); val inner = ArrayList<Op>()
        val sinD = if (n != null) dot(n, e) else 0.0
        val a = if (n != null) unit(mix(e, 1.0, n, -sinD)) else null; val bb = if (a != null) cross(n!!, a) else null
        if (a != null && bb != null) {
            val nn: DoubleArray = n!!; val a0: DoubleArray = a; val b0: DoubleArray = bb
            fun at(lat: Double, lon: Double, rho: Double = 1.0): DoubleArray {
                val c = cos(lat * RAD) * rho; val s = sin(lat * RAD) * rho
                return mix(mix(a0, c * cos(lon * RAD), b0, c * sin(lon * RAD)), 1.0, nn, s)
            }
            fun seen(lat: Double): Double { val tt = -tan(lat * RAD) * sinD / sqrt(1 - sinD * sinD); return if (tt >= 1) 0.0 else if (tt <= -1) 180.0 else acos(tt) / RAD }
            fun arc(lat: Double, rev: Boolean = false): List<DoubleArray> { val w = seen(lat); return (0..12).map { xy(at(lat, (if (rev) 1 else -1) * w * (1 - it / 6.0))) } }
            for (bd in SURF[name]?.bands ?: emptyList()) {
                val lo = min(bd.lo, bd.hi); val hi = max(bd.lo, bd.hi); val cap = if (hi == 90.0) lo else if (lo == -90.0) hi else null
                var th = r * (sin(hi * RAD) - sin(lo * RAD))
                if (cap != null) th = max(th, r * cos(cap * RAD) * max(0.0, if (cap > 0) sinD else -sinD))
                if (shows(th, bd.c)) inner.add(Op(if (cap != null) surfLoop(capLoop(cap) { la, lo2 -> at(la, lo2) }, e, xy) else line(arc(lo) + arc(hi, true), true), bd.ink, clip = disc))
                else if (bd.hair != null && shows(r * bd.gap)) inner.add(Op(line(arc(bd.hair)), Ink.BF_THIN, clip = disc))
            }
            if (name == "Jupiter") {                   // the Great Red Spot, on the southern belt's far edge, when it faces us
                val lon = jupCM2(ms) - (GRS_LON + GRS_PER_MONTH * (ms - GRS_AT) / (864e5 * 30.4375)); val c0 = at(GRS_LAT, lon)
                if (dot(c0, e) > 0.12 && shows(r * 0.19)) inner.add(Op(line((0 until 14).map { xy(at(GRS_LAT + 5.5 * sin(it / 14.0 * 2 * PI), lon + 8 * cos(it / 14.0 * 2 * PI))) }, true), Ink.BS, clip = disc))
            }
            // rings, in the planet's own radii: [inner, outer, ink] for a band, [radius, thin] for a hairline
            val rings = ArrayList<Triple<Double, Double, Ink>>(); val edges = ArrayList<Pair<Double, Boolean>>()
            if (name == "Saturn") {
                if (shows(r * 0.29, 0.3)) rings.add(Triple(1.239, 1.527, Ink.BR3))
                if (shows(r * 0.074)) { rings.add(Triple(1.527, 1.951, Ink.BR)); rings.add(Triple(2.025, 2.267, Ink.BR2)) }
                else { rings.add(Triple(1.527, 1.951, Ink.BR)); rings.add(Triple(1.951, 2.267, Ink.BR2)); if (shows(r * 0.074, 1.6)) edges.add(1.99 to true) }
                edges.add(1.527 to false); edges.add(2.267 to false)
            } else if (name == "Uranus") edges.add(2.0 to true)
            if (rings.isNotEmpty() || edges.isNotEmpty()) {
                fun half(rho: Double, t0: Double, t1: Double) = (0..16).map { xy(at(0.0, t0 + (t1 - t0) * it / 16, rho)) }
                for ((t0, t1, isBack) in listOf(Triple(90.0, 270.0, true), Triple(-90.0, 90.0, false))) {
                    val to = if (isBack) back else front
                    for (g in rings) to.add(Op(line(half(g.second, t0, t1) + half(g.first, t1, t0), true), g.third, clip = if (isBack) disc else null, out = isBack))
                    for (g in edges) to.add(Op(line(half(g.first, t0, t1)), if (g.second) Ink.BF_THIN else Ink.BF, clip = if (isBack) disc else null, out = isBack))
                }
                for (g in rings) ext = max(ext, r * g.second)
                for (g in edges) ext = max(ext, r * g.first)
            }
        }
        ops.addAll(back)                               // the far half of a ring goes behind the planet
        ops.add(Op(circle(r), Ink.SKG, r = r.toFloat()))
        if (lit != null) ops.add(Op(lit, Ink.BL, bo = 0.2f))
        ops.addAll(inner)
        ops.add(Op(circle(r), Ink.BO))
        ops.addAll(front)
        return Art(ops, up, rt, ext, r)
    }
}
