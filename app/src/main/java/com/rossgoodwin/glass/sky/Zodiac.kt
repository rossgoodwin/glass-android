package com.rossgoodwin.glass.sky

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import io.github.cosinekitty.astronomy.Aberration
import io.github.cosinekitty.astronomy.Body
import io.github.cosinekitty.astronomy.ConstellationInfo
import io.github.cosinekitty.astronomy.Spherical
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.constellation
import io.github.cosinekitty.astronomy.eclipticGeoMoon
import io.github.cosinekitty.astronomy.equatorialToEcliptic
import io.github.cosinekitty.astronomy.geoVector
import io.github.cosinekitty.astronomy.rotationEctEqj
import io.github.cosinekitty.astronomy.sunPosition
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The zodiac on the glass, ported from the page's ui.js (zSegs, zMode, bodyCon, OPH_D, zrPlace, zrLerp, zrDraw,
 * zrFlat; the notes above buildWS, zrPlace and zrDraw there have the author's rulings). It comes only with a chart: a
 * birth date in the page's record (buildWS: WS.zod).
 *
 * How it is divided (S.zodiac, the Astrology sheet):
 *   trop  twelve equal signs counted from the March equinox
 *   sid   twelve equal signs fixed to the stars, by the Lahiri reckoning (ayan)
 *   con   the constellations the Sun's path crosses, by the IAU's borders the astronomy library carries: thirteen,
 *         unequal, with Ophiuchus between Scorpius and Sagittarius, worked out by walking the Sun's path (zSegs)
 * How it is drawn (S.wheel): by true bearings, a hoop in the sky, a great circle on the sphere at the slant the zodiac
 * really has to the ground at that minute, through the same window as the card; or as the traditional chart, a flat ring
 * outside the dome that never turns or leans, the rising sign at the left, which narrows the sphere to DR 232. The
 * constellations always go by true bearings; with no place under Setup the flat ring stands in.
 *
 * The houses of the sky over the place under Setup cross the hoop as strokes, or run as spokes inside the ring
 * (Houses). The signs' glyphs and the houses' numbers are labels: they come with a touch and fade with the rest.
 *
 * Nothing here answers the pointer by moving (voice ruling FC 44): a touch on a sign shows its name in the glyph's place
 * (Scene.bodyName), and the glyphs' placement never looks at a finger.
 */
class Seg(@JvmField val k: Int, @JvmField val name: String, @JvmField val from: Double) { @JvmField var w = 0.0 }

class Zodiac {
    companion object {
        const val OPH = 12
        @JvmField val SIGNS = arrayOf("Aries", "Taurus", "Gemini", "Cancer", "Leo", "Virgo", "Libra", "Scorpio", "Sagittarius", "Capricorn", "Aquarius", "Pisces")
        private val CON = arrayOf("Ari", "Tau", "Gem", "Cnc", "Leo", "Vir", "Lib", "Sco", "Sgr", "Cap", "Aqr", "Psc")
        const val Z_LOW = 0.42f         // how faint the half under the ground is drawn
        const val ZO_MS = 1800L         // .ws .zo, .ho: a glyph or number going or coming back
        const val FAR_MS = 2500L        // the hollow look, as the bodies'
        const val MARK_MS = 4000L       // .ws .zb: the traditional ring's marks fade in when the glass is built
        /** zSide: which side of the hoop a glyph stands on, 1 outside to -1 inside, by where its sign's middle lands
         *  (r from the glass's centre): a smooth step over one glyph either side of R - lim. Never by a clock, so a
         *  glyph moves only as the sphere does (the author saw Sagittarius drift on a timed crossing, 2026-11-27). */
        fun zSide(r: Double, R: Double, lim: Double, f: Double): Double { val k = max(0.0, min(1.0, (r - (R - lim - f)) / (2 * f))); return 1 - 2 * k * k * (3 - 2 * k) }

        fun zMode(s: String?) = if (s == "sid") "sid" else if (s == "con") "con" else "trop"
        fun ayan(ms: Long): Double { val T = (ms / 864e5 + 2440587.5 - 2451545) / 36525; return 23.85306 + 1.396971 * T + 0.000308 * T * T }
        private fun time(ms: Long) = Time.fromMillisecondsSince1970(ms)

        /** eclCon: the constellation a point on the Sun's path (tropical longitude of date) lies in. */
        fun eclCon(L: Double, ms: Long): ConstellationInfo {
            val t = time(ms); val q = rotationEctEqj(t).rotate(Spherical(0.0, L, 1.0).toVector(t)).toEquatorial()
            return constellation(q.ra, q.dec)
        }
        /** bodyCon: the constellation a body really stands in, which can lie off the Sun's path. */
        fun bodyCon(b: Body, ms: Long): ConstellationInfo { val q = geoVector(b, time(ms), Aberration.Corrected).toEquatorial(); return constellation(q.ra, q.dec) }
        private fun conK(c: ConstellationInfo) = if (c.symbol == "Oph") OPH else CON.indexOf(c.symbol)

        private val ZC = HashMap<String, List<Seg>>()
        /** zSegs: the division as segments along the Sun's path, from Aries; worked out once a month or so. */
        @JvmStatic fun zSegs(ms: Long, mode: String): List<Seg> {
            val key = mode + round(ms / 2.6e9).toLong()
            synchronized(ZC) { ZC[key]?.let { return it } }
            val s = ArrayList<Seg>()
            if (mode == "con") {
                var prev = eclCon(0.0, ms).symbol; var L = 0.5
                while (L < 360.01) {
                    val c = eclCon(L % 360, ms)
                    if (c.symbol != prev) {
                        var a = L - 0.5; var b = L
                        for (i in 0 until 12) { val m = (a + b) / 2; if (eclCon(m % 360, ms).symbol == prev) a = m else b = m }
                        s.add(Seg(conK(c), c.name, b % 360)); prev = c.symbol
                    }
                    L += 0.5
                }
                var i = 0; while (i < s.size && s[0].k != 0) { s.add(s.removeAt(0)); i++ }
            } else { val o = if (mode == "sid") ayan(ms) else 0.0; for (i in 0 until 12) s.add(Seg(i, SIGNS[i], (i * 30 + o) % 360)) }
            s.forEachIndexed { j, x -> x.w = Glass.wrap(s[(j + 1) % s.size].from - x.from) }
            synchronized(ZC) { ZC[key] = s }
            return s
        }

        /** lonOf: a body's tropical longitude of date, as positions() gives it. */
        fun lonOf(name: String, ms: Long): Double {
            val t = time(ms)
            return when (name) {
                "Sun" -> sunPosition(t).elon
                "Moon" -> eclipticGeoMoon(t).lon
                else -> equatorialToEcliptic(geoVector(Sky.body(name), t, Aberration.Corrected)).elon
            }
        }

        /** OPH_D: Ophiuchus, which no face can be counted on to carry, drawn in a 16-unit box about its middle. */
        @JvmField val OPH_D: Path = Path().apply {
            moveTo(-4.2f, -6.6f); lineTo(-4.2f, 1.4f)
            arcTo(android.graphics.RectF(-4.2f, -2.8f, 4.2f, 5.6f), 180f, -180f, false)   // a4.2 4.2 0 0 0 8.4 0: round through the bottom
            lineTo(4.2f, -6.6f)
            moveTo(-7.4f, -0.6f); rCubicTo(2.2f, -2.6f, 4.4f, -2.6f, 7.4f, 0f); rCubicTo(3f, 2.6f, 5.2f, 2.6f, 7.4f, 0f)
        }
        fun glyph(k: Int) = if (k in 0..11) String(Character.toChars(0x2648 + k)) + "︎" else ""
    }

    // ---------------------------------------------------------------- the settings (the page's record)
    @JvmField var zod = false          // WS.zod: a chart, so a zodiac
    @JvmField var mode = "trop"
    @JvmField var wheel = "true"
    @JvmField var hs = false           // S.houses === 'plac'

    /** zTrue: by true bearings (the constellations always are), given a place. */
    fun ztrue(hasLoc: Boolean) = (wheel != "trad" || mode == "con") && hasLoc

    /** Settings from the record; true if anything changed, so the glass builds again. */
    fun set(birth: Boolean, zodiac: String?, wh: String?, houses: String?): Boolean {
        val m = zMode(zodiac); val w = if (wh == "trad") "trad" else "true"; val h = houses == "plac"
        if (birth == zod && m == mode && w == wheel && h == hs) return false
        zod = birth; mode = m; wheel = w; hs = h; reset(); return true
    }
    fun reset() { A = null; B = null; FA = null; FB = null; sg = emptyList(); key = ""; tFade.clear(); zFade.clear(); kFade.clear(); mFade.clear() }

    // ---------------------------------------------------------------- the hoop (zrPlace's z.at, zrLerp)
    class HoopAt(@JvmField val t: Long, @JvmField val arc: Array<Array<DoubleArray>>, @JvmField val edge: Array<DoubleArray>, @JvmField val tick: Array<Array<DoubleArray>>,
                 @JvmField val mid: Array<DoubleArray>, @JvmField val hk: Array<Array<DoubleArray>>, @JvmField val hm: Array<DoubleArray>)
    class FlatAt(@JvmField val t: Long, @JvmField val asc: Double, @JvmField val lon: DoubleArray, @JvmField val hc: DoubleArray?)

    @JvmField var sg: List<Seg> = emptyList()
    private var A: HoopAt? = null; private var B: HoopAt? = null
    private var FA: FlatAt? = null; private var FB: FlatAt? = null
    private var key = ""
    /** True once the glass has a hoop to draw this frame (else the flat ring, or nothing). */
    @JvmField var hoop = false
    @JvmField var flat = false

    private fun hoopAt(t: Long, lat: Double, lon: Double, hsOn: Boolean): HoopAt {
        val asc = Houses.ascendant(t, lat, lon)
        fun h(L: Double, Bb: Double): DoubleArray { val q = Houses.eclHor(L, Bb, t, lat, lon); return Sky.skyVec(q[0], q[1]) }
        val arc = Array(2) { s -> Array(37) { h(asc + s * 180 + it * 5, 0.0) } }
        val edge = Array(sg.size) { h(sg[it].from, 0.0) }
        val tick = Array(sg.size) { arrayOf(h(sg[it].from, -1.6), h(sg[it].from, 1.6)) }
        val mid = Array(sg.size) { h(sg[it].from + sg[it].w / 2, 0.0) }
        val hc = if (hsOn) Houses.placidus(t, lat, lon) else null
        val hk = if (hc != null) Array(12) { arrayOf(h(hc[it], -3.2), h(hc[it], 3.2)) } else emptyArray()
        val hm = if (hc != null) Array(12) { val sp = Glass.wrap(hc[(it + 1) % 12] - hc[it]); h(hc[it] + sp / 2, 0.0) } else emptyArray()
        return HoopAt(t, arc, edge, tick, mid, hk, hm)
    }
    private fun flatAt(t: Long, lat: Double?, lon: Double?, hsOn: Boolean): FlatAt {
        val ok = lat != null && lon != null
        return FlatAt(t, if (ok) Houses.ascendant(t, lat!!, lon!!) else sg[0].from, DoubleArray(Sky.PL.size) { lonOf(Sky.PL[it].first, t) },
            if (hsOn && ok) Houses.placidus(t, lat!!, lon!!) else null)
    }

    /** buildWS' WS.hs: houses only with a place, and only where Placidus has an answer for it. */
    private var hsOk = false

    // the hoop as it stands this frame (zrLerp's z.arc, z.edge, z.tick, z.mid, z.hk, z.hm)
    private var arc: Array<Array<DoubleArray>> = emptyArray(); private var edge: Array<DoubleArray> = emptyArray()
    private var tick: Array<Array<DoubleArray>> = emptyArray(); private var mid: Array<DoubleArray> = emptyArray()
    private var hk: Array<Array<DoubleArray>> = emptyArray(); private var hm: Array<DoubleArray> = emptyArray()
    private var flatK = 0.0

    /**
     * The zodiac at ms (zrPlace, zrLerp; zrFlat's minute): worked out for this minute and the next, and set that fraction
     * of the way between, as the sky is (skyTick). True if there is anything to draw.
     */
    fun at(ms: Long, lat: Double?, lon: Double?): Boolean {
        hoop = false; flat = false
        if (!zod) return false
        try {
            val ok = lat != null && lon != null; val tb = ztrue(ok)
            val k = "$mode:$wheel:$hs:$lat:$lon"
            if (k != key || sg.isEmpty()) {
                key = k; sg = zSegs(ms, mode); A = null; B = null; FA = null; FB = null
                hsOk = hs && ok && Houses.placidus(ms, lat!!, lon!!) != null
                off.clear(); hoff.clear(); sFar.clear(); hFar.clear(); sFade.clear(); hFade.clear(); fFade.clear(); gFade.clear()
            }
            if (tb) {
                var a = A; var b = B
                if (a == null || b == null) { a = hoopAt(ms, lat!!, lon!!, hsOk); b = hoopAt(ms + Scene.SKY_STEP, lat, lon, hsOk) }
                else if (ms > b.t) { a = if (ms - b.t < 5 * Scene.SKY_STEP) b else hoopAt(ms, lat!!, lon!!, hsOk); b = hoopAt(max(ms, a.t) + Scene.SKY_STEP, lat!!, lon!!, hsOk) }
                A = a; B = b
                val t = max(0.0, min(1.0, (ms - a.t).toDouble() / ((b.t - a.t).takeIf { it != 0L } ?: 1L)))
                fun L(p: DoubleArray, q: DoubleArray) = Sky.lerpV(p, q, t)
                arc = Array(2) { i -> Array(a.arc[i].size) { n -> L(a.arc[i][n], b.arc[i][n]) } }
                edge = Array(a.edge.size) { L(a.edge[it], b.edge[it]) }
                tick = Array(a.tick.size) { arrayOf(L(a.tick[it][0], b.tick[it][0]), L(a.tick[it][1], b.tick[it][1])) }
                mid = Array(a.mid.size) { L(a.mid[it], b.mid[it]) }
                hk = Array(a.hk.size) { if (it < b.hk.size) arrayOf(L(a.hk[it][0], b.hk[it][0]), L(a.hk[it][1], b.hk[it][1])) else a.hk[it] }
                hm = Array(a.hm.size) { if (it < b.hm.size) L(a.hm[it], b.hm[it]) else a.hm[it] }
                hoop = true
            } else {
                var a = FA; var b = FB
                if (a == null || b == null) { a = flatAt(ms, lat, lon, hsOk); b = flatAt(ms + Scene.SKY_STEP, lat, lon, hsOk) }
                else if (ms > b.t) { a = if (ms - b.t < 5 * Scene.SKY_STEP) b else flatAt(ms, lat, lon, hsOk); b = flatAt(max(ms, a.t) + Scene.SKY_STEP, lat, lon, hsOk) }
                FA = a; FB = b
                flatK = max(0.0, min(1.0, (ms - a.t).toDouble() / ((b.t - a.t).takeIf { it != 0L } ?: 1L)))
                flat = true
            }
            return true
        } catch (e: Exception) {
            android.util.Log.w("Glass", "native glass: no zodiac", e); reset(); return false
        }
    }

    // ---------------------------------------------------------------- where the glyphs and numbers go (zrDraw, zrFlat)
    /** A sign's glyph: its middle (x, y), the baseline below it (base), its opacity's aim, and its far side. */
    class Sign(@JvmField val i: Int, @JvmField val k: Int, @JvmField val name: String, @JvmField var x: Double, @JvmField var y: Double, @JvmField var base: Double,
               @JvmField var op: Float, @JvmField var far: Boolean)
    /** A house's stroke on the glass, solid at the four angles, and its number's middle, opacity's aim and far side. */
    class House(@JvmField val n: Int, @JvmField val x0: Double, @JvmField val y0: Double, @JvmField val x1: Double, @JvmField val y1: Double, @JvmField val solid: Boolean,
                @JvmField val low: Boolean, @JvmField var x: Double, @JvmField var y: Double, @JvmField var op: Float, @JvmField var far: Boolean)

    @JvmField val signs = ArrayList<Sign>()
    @JvmField val houses = ArrayList<House>()
    @JvmField var hoopPts: List<List<DoubleArray>> = emptyList(); @JvmField var hoopLow = 0
    @JvmField val ticks = ArrayList<DoubleArray>()   // x0, y0, x1, y1, under the ground (1) or not (0)
    @JvmField var f = 13.0             // a sign's glyph size (.zs: 13, 20 on a phone)
    private val off = HashMap<Int, Boolean>(); private val hoff = HashMap<Int, Boolean>()
    private val sFar = HashMap<Int, Boolean>(); private val hFar = HashMap<Int, Boolean>()
    private val sFade = HashMap<Int, Fade>(); private val hFade = HashMap<Int, Fade>()
    private val fFade = HashMap<Int, Fade>(); private val gFade = HashMap<Int, Fade>()
    // the lines crossing the horizon (.ztk, #zh0 and #zh1, .hk: opacity over 1.8 seconds), and the ring's marks coming in
    private val tFade = HashMap<Int, Fade>(); private val zFade = HashMap<Int, Fade>(); private val kFade = HashMap<Int, Fade>()
    private val mFade = HashMap<Int, Fade>()
    private var lastT = 0L

    private fun far(map: HashMap<Int, Boolean>, i: Int, d: Double): Boolean {   // skFar: some slack, so one on the edge does not come and go
        val was = map[i] ?: false; val now = if (was) d < 0.03 else d < -0.03; map[i] = now; return now
    }

    /**
     * zrDraw, for the hoop: every point worked out where it lands through the window P. letters: the compass letters on
     * the glass; box: the clock's and the time aloft's places; bods: each body on the sphere [x, y, reach]. still: reduced
     * motion. Sets signs, houses, the hoop and the ticks.
     */
    fun lay(P: Proj, R: Double, fz: Double, lf: Double, letters: List<DoubleArray>, box: List<DoubleArray>, bods: List<DoubleArray>, now: Long, still: Boolean, hold: Boolean = false) {
        signs.clear(); houses.clear(); ticks.clear(); f = fz
        if (hoop) layHoop(P, R, lf, letters, box, bods, now, still, hold) else if (flat) layFlat(R, lf, letters, bods, now)
        lastT = now
    }

    /* hold: the labels show, so which glyphs and numbers show stays as it is and each only rides the sphere; the choice
       is made again once they have faded (zrDraw's hold, the author, 2026-11-27; ruling 44's second half). */
    private fun layHoop(P: Proj, R: Double, lf: Double, letters: List<DoubleArray>, box: List<DoubleArray>, bods: List<DoubleArray>, now: Long, still: Boolean, hold: Boolean) {
        val G = f; val lim = f * 1.6
        hoopPts = arc.map { s -> s.map { P.at(it, R) } }
        hoopLow = if (arc.isNotEmpty() && arc[0].size > 18 && arc[0][18][2] < 0) 0 else 1
        val n = edge.size; val E = edge.map { P.at(it, R) }
        class Cand(val i: Int, val x: Double, val y: Double, val room: Double)
        val cand = ArrayList<Cand>()
        for (i in 0 until n) {
            val a = P.at(tick[i][0], R); val b = P.at(tick[i][1], R)
            ticks.add(doubleArrayOf(a[0], a[1], b[0], b[1], if (edge[i][2] < 0) 1.0 else 0.0))
            val q = P.at(mid[i], R); val dx = q[0] - 500; val dy = q[1] - 500; val r = sqrt(dx * dx + dy * dy).takeIf { it > 0 } ?: 1.0
            val s = zSide(r, R, lim, f)   // outside the hoop, unless that would put it over the horizon ring
            val o = G * s * (1.5 - 0.5 * s * s); val e2 = E[(i + 1) % n]; val x = q[0] + dx / r * o; val y = q[1] + dy / r * o
            cand.add(Cand(i, x, y, hypot(E[i][0] - q[0], E[i][1] - q[1]) + hypot(e2[0] - q[0], e2[1] - q[1])))
            signs.add(Sign(i, sg[i].k, sg[i].name, x, y, f * 0.35, 1f, false))
        }
        val kept = ArrayList<Cand>()
        for (c in cand.sortedByDescending { it.room }) {
            val was = off[c.i] ?: false; val m = if (was) 1.25 else 1.0
            val held = hold && off.containsKey(c.i)
            var hit = if (held) was else c.room < f * 1.2 * m; val pad = f * 0.6 * m
            if (!held && !hit) hit = box.any { c.x > it[0] - pad && c.x < it[2] + pad && c.y > it[1] - pad && c.y < it[3] + pad }
            if (!held && !hit) hit = letters.any { abs(it[0] - c.x) < (f * 0.55 + lf * 0.6) * m && abs(it[1] - c.y) < (f * 0.55 + lf * 0.6) * m }
            if (!held && !hit) hit = kept.any { abs(it.x - c.x) < f * 1.15 * m && abs(it.y - c.y) < f * 1.15 * m }
            if (!hit) kept.add(c)
            off[c.i] = hit
            val sgn = signs[c.i]
            sgn.op = if (hit) 0f else if (mid[c.i][2] < 0) Z_LOW else 1f
            sgn.far = far(sFar, c.i, P.at(mid[c.i], R)[2])   // a sign on the far side of the sphere is drawn hollow, like a body there
        }
        // the houses' numbers: the other side of the hoop from the signs, at the middle of each house, smaller, giving way to anything already kept
        if (hk.isNotEmpty()) {
            val hf = f * 0.78; val placed = ArrayList<DoubleArray>()
            for (i in hk.indices) {
                val a = P.at(hk[i][0], R); val b = P.at(hk[i][1], R); val up = (hk[i][0][2] + hk[i][1][2]) / 2
                val m = P.at(hm[i], R); val mx = m[0] - 500; val my = m[1] - 500; val mr = sqrt(mx * mx + my * my).takeIf { it > 0 } ?: 1.0
                val inner = -zSide(mr, R, lim, f); val x = m[0] + mx / mr * hf * 1.25 * inner; val y = m[1] + my / mr * hf * 1.25 * inner
                val was = hoff[i] ?: false; val mm = if (was) 1.25 else 1.0
                val held = hold && hoff.containsKey(i)
                var hit = if (held) was else box.any { x > it[0] - hf * mm && x < it[2] + hf * mm && y > it[1] - hf * mm && y < it[3] + hf * mm }
                if (!held && !hit) hit = letters.any { abs(it[0] - x) < (hf * 0.5 + lf * 0.6) * mm && abs(it[1] - y) < (hf * 0.5 + lf * 0.6) * mm }
                if (!held && !hit) hit = kept.any { abs(it.x - x) < (f * 0.6 + hf * 0.5) * mm && abs(it.y - y) < (f * 0.6 + hf * 0.5) * mm }
                if (!held && !hit) hit = placed.any { abs(it[0] - x) < hf * 1.1 * mm && abs(it[1] - y) < hf * 1.1 * mm }
                if (!held && !hit) hit = bods.any { hypot(it[0] - x, it[1] - y) < it[2] * mm }
                if (!hit) placed.add(doubleArrayOf(x, y))
                hoff[i] = hit
                houses.add(House(i + 1, a[0], a[1], b[0], b[1], i % 3 == 0, up < 0, x, y, if (hit) 0f else if (hm[i][2] < 0) Z_LOW else 1f, far(hFar, i, m[2])))
            }
        }
    }

    /** The traditional chart's ring (zrFlat): set flat, never turned or leaned, the rising sign at the left. */
    @JvmField val ringAt = ArrayList<DoubleArray>()   // each body's mark on the ring, x, y
    @JvmField var ringR = 0.0
    private fun layFlat(R: Double, lf: Double, letters: List<DoubleArray>, bods: List<DoubleArray>, now: Long) {
        val a = FA ?: return; val b = FB ?: return; val k = flatK
        fun mix(p: Double, q: Double) = p + Glass.diff(q, p) * k
        val asc0 = mix(a.asc, b.asc)
        fun ang(L: Double) = Glass.wrap(270 - (L - asc0))   // degrees clockwise from the top
        fun at(an: Double, r: Double) = doubleArrayOf(500 + r * sin(an * RAD), 500 - r * cos(an * RAD))
        ringR = R + 44; hoopPts = emptyList()
        for (i in sg.indices) {
            val bi = ang(sg[i].from); val w = -sg[i].w; val p0 = at(bi, R + 38); val p1 = at(bi, R + 50); val m = at(bi + w / 2, R + 62)
            ticks.add(doubleArrayOf(p0[0], p0[1], p1[0], p1[1], 0.0))
            signs.add(Sign(i, sg[i].k, sg[i].name, m[0], m[1], 5.0, 1f, false))
        }
        // the houses as spokes inside the ring; each number at the middle of its house, giving way to a compass letter or a body
        val ah = a.hc; val bh = b.hc
        if (ah != null && bh != null) {
            val hf = f * 0.78; val hc = DoubleArray(12) { mix(ah[it], bh[it]) }
            for (i in 0 until 12) {
                val a0 = ang(hc[i]); val q0 = at(a0, R + 27); val q1 = at(a0, if (i % 3 != 0) R + 37 else R + 44); val sp = Glass.wrap(hc[(i + 1) % 12] - hc[i]); val nm = at(ang(hc[i] + sp / 2), R + 31)
                val hit = letters.any { abs(it[0] - nm[0]) < hf * 0.5 + lf * 0.7 && abs(it[1] - nm[1]) < hf * 0.5 + lf * 0.7 } ||
                    bods.any { hypot(it[0] - nm[0], it[1] - nm[1]) < it[2] }
                // zrFlat sets the number's baseline hf * 0.35 below its middle, as the hoop's numbers go
                houses.add(House(i + 1, q0[0], q0[1], q1[0], q1[1], i % 3 == 0, false, nm[0], nm[1], if (hit) 0f else 1f, false))
            }
        }
        ringAt.clear()
        for (j in a.lon.indices) ringAt.add(at(ang(mix(a.lon[j], b.lon[j])), R + 44))
    }

    // ---------------------------------------------------------------- the fades (.zo, .ho, their far looks)
    /** One of the fades below: set to v, eased over ms (Fade, in Cal.kt), or at once the first time and under reduced motion. */
    private fun fade(map: HashMap<Int, Fade>, i: Int, v: Float, ms: Long, now: Long, still: Boolean): Float {
        val f = map[i]
        if (f == null || still) { val g = f ?: Fade().also { map[i] = it }; g.jump(v); return v }
        f.set(v, ms, now); return f.value(now)
    }
    fun signAlpha(s: Sign, now: Long, still: Boolean) = fade(sFade, s.i, s.op, ZO_MS, now, still)
    fun signFar(s: Sign, now: Long, still: Boolean) = fade(fFade, s.i, if (s.far) 1f else 0f, FAR_MS, now, still)
    fun houseAlpha(h: House, now: Long, still: Boolean) = fade(hFade, h.n, h.op, ZO_MS, now, still)
    fun houseFar(h: House, now: Long, still: Boolean) = fade(gFade, h.n, if (h.far) 1f else 0f, FAR_MS, now, still)
    fun moving(now: Long) = sFade.values.any { it.moving(now) } || hFade.values.any { it.moving(now) } || fFade.values.any { it.moving(now) } || gFade.values.any { it.moving(now) }
    /** The lines' fades and the marks' coming in: slow enough for ten frames a second (NativeGlass's CAL_FRAME_MS). */
    fun fading(now: Long) = listOf(tFade, zFade, kFade, mFade).any { m -> m.values.any { it.moving(now) } }
    /** The lines' fades and the marks' coming in, finished at once: for the picture test, whose page picture waits. */
    fun settle() { listOf(tFade, zFade, kFade, mFade).forEach { m -> m.values.forEach { it.end() } } }
    /** A mark on the traditional ring: in over four seconds the first time the ring is drawn (zrFlat's opacity 1 on a
     *  .zb that starts at 0), at once under reduced motion. Cleared with the ring (reset), so a new ring fades in again. */
    fun markAlpha(k: Int, now: Long, still: Boolean): Float {
        val f = mFade.getOrPut(k) { Fade().also { if (still) it.jump(1f) else it.set(1f, MARK_MS, now) } }
        return f.value(now)
    }

    // ---------------------------------------------------------------- the drawing
    private val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val gl = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private fun pen(a: Float, w: Float, dash: FloatArray?, round: Boolean): Paint {
        st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE
        st.color = Picture.col(Picture.CUR, Picture.LINE_A * a); st.strokeWidth = w
        if (round) st.strokeCap = Paint.Cap.ROUND
        if (dash != null) st.pathEffect = DashPathEffect(dash, 0f)
        return st
    }
    private fun poly(pts: List<DoubleArray>) = Path().apply { pts.forEachIndexed { n, q -> if (n == 0) moveTo(q[0].toFloat(), q[1].toFloat()) else lineTo(q[0].toFloat(), q[1].toFloat()) } }

    /** The lines: the hoop's two halves (dotted, the one under the ground faint) or the ring, the signs' strokes, the houses'. */
    fun drawLines(c: Canvas, now: Long, still: Boolean) {
        if (!hoop && !flat) return
        // On the hoop a line going under the ground or coming up fades to its new strength over 1.8 seconds, as the page's
        // .ztk, #zh0, #zh1 and .hk do (the author, 2026-11-27: nothing on the glass jumps); the first time, at once.
        if (hoop) hoopPts.forEachIndexed { i, s -> c.drawPath(poly(s), pen(fade(zFade, i, if (i == hoopLow) Z_LOW else 1f, ZO_MS, now, still), 1.2f, floatArrayOf(1f, 6f), true)) }
        else c.drawCircle(500f, 500f, ringR.toFloat(), pen(1f, 1.2f, floatArrayOf(1f, 6f), true))
        ticks.forEachIndexed { i, t ->   // .ztk on the hoop; on the ring the strokes are dotted (.dot)
            val p = if (hoop) pen(fade(tFade, i, if (t[4] > 0) Z_LOW else 1f, ZO_MS, now, still), 1f, null, true) else pen(1f, 1.2f, floatArrayOf(1f, 6f), true)
            c.drawLine(t[0].toFloat(), t[1].toFloat(), t[2].toFloat(), t[3].toFloat(), p)
        }
        for (h in houses) {   // .hk dotted, .hka solid and heavier
            val a = if (hoop) fade(kFade, h.n, if (h.low) Z_LOW else 1f, ZO_MS, now, still) else 1f
            val p = if (h.solid) pen(a, 1.5f, null, true) else pen(a, 1f, floatArrayOf(0.5f, 3f), true)
            c.drawLine(h.x0.toFloat(), h.y0.toFloat(), h.x1.toFloat(), h.y1.toFloat(), p)
        }
    }

    /**
     * The labels: each sign's glyph (near, filled at 0.6; far, hollow), or its name while a touch shows it, and each
     * house's number (DM Mono, near at 0.7). lab: the labels' own fade. named: the sign whose name shows, or -1.
     */
    fun drawLabels(c: Canvas, lab: Float, phone: Boolean, now: Long, still: Boolean, named: Int, word: Paint) {
        if (!hoop && !flat) return
        for (s in signs) {
            val zo = signAlpha(s, now, still); val kf = signFar(s, now, still); val a = lab * zo
            if (a < 0.003f) continue
            if (s.i == named) { nameDraw(c, s, a, kf, phone, word); continue }
            if (s.k == OPH) {
                c.save(); c.translate(s.x.toFloat(), s.y.toFloat()); val sc = (f / 17).toFloat(); c.scale(sc, sc)
                st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE; st.strokeWidth = 1.3f; st.strokeCap = Paint.Cap.ROUND; st.strokeJoin = Paint.Join.ROUND
                st.color = Picture.col(Picture.CUR, Picture.TEXT_A * a * (0.6f + 0.4f * kf)); if (kf > 0.5f) st.pathEffect = DashPathEffect(floatArrayOf(1.3f, 1.9f), 0f)
                c.drawPath(OPH_D, st); c.restore(); continue
            }
            if (s.k < 0) continue
            val t = glyph(s.k); val y = (s.y + s.base).toFloat()
            gl.textSize = f.toFloat()
            val fa = (1 - kf) * 0.6f * Picture.TEXT_A * a
            if (fa > 0.002f) { gl.style = Paint.Style.FILL; gl.color = Picture.col(Picture.CUR, fa); c.drawText(t, s.x.toFloat(), y, gl) }
            val sa = kf * Picture.TEXT_A * a
            if (sa > 0.002f) { gl.style = Paint.Style.STROKE; gl.strokeWidth = if (phone) 1.1f else 0.7f; gl.color = Picture.col(Picture.CUR, sa); c.drawText(t, s.x.toFloat(), y, gl) }
            gl.style = Paint.Style.FILL
        }
        val hf = f * 0.78
        for (h in houses) {
            val a = lab * houseAlpha(h, now, still); if (a < 0.003f) continue
            val kf = houseFar(h, now, still)
            word.textSize = if (phone) 15f else 10f; word.letterSpacing = 0.04f; word.textAlign = Paint.Align.CENTER
            val y = (h.y + hf * 0.35).toFloat()
            val fa = (1 - kf) * 0.7f * Picture.TEXT_A * a
            if (fa > 0.002f) { word.style = Paint.Style.FILL; word.color = Picture.col(Picture.CUR, fa); c.drawText(h.n.toString(), h.x.toFloat(), y, word) }
            val sa = kf * Picture.TEXT_A * a
            if (sa > 0.002f) { word.style = Paint.Style.STROKE; word.strokeWidth = 0.6f; word.color = Picture.col(Picture.CUR, sa); c.drawText(h.n.toString(), h.x.toFloat(), y, word) }
            word.style = Paint.Style.FILL; word.textAlign = Paint.Align.LEFT
        }
    }

    /** A sign's name in place of its glyph: its middle on the glyph's middle (.zn, as .lab.nm). */
    private fun nameDraw(c: Canvas, s: Sign, a: Float, kf: Float, phone: Boolean, word: Paint) {
        word.textSize = if (phone) 21f else 11f; word.letterSpacing = if (phone) 0.06f else 0.12f; word.textAlign = Paint.Align.CENTER
        val fm = word.fontMetrics; val y = (s.y - (fm.ascent + fm.descent) / 2).toFloat(); val t = s.name.uppercase()
        val fa = (1 - kf) * Picture.TEXT_A * a
        if (fa > 0.002f) { word.style = Paint.Style.FILL; word.color = Picture.col(Picture.CUR, fa); c.drawText(t, s.x.toFloat() - word.letterSpacing * word.textSize / 2, y, word) }
        val sa = kf * Picture.TEXT_A * a
        if (sa > 0.002f) { word.style = Paint.Style.STROKE; word.strokeWidth = if (phone) 1.1f else 0.7f; word.color = Picture.col(Picture.CUR, sa); c.drawText(t, s.x.toFloat() - word.letterSpacing * word.textSize / 2, y, word) }
        word.style = Paint.Style.FILL; word.textAlign = Paint.Align.LEFT
    }

    /** What fitLabels keeps clear of the bodies' glyphs: every sign's glyph being drawn, and every house number. */
    fun boxes(out: MutableList<DoubleArray>, phone: Boolean) {
        if (!hoop && !flat) return
        gl.textSize = f.toFloat(); val fm = gl.fontMetrics
        for (s in signs) {
            if (s.op == 0f || s.k == OPH || s.k < 0) continue   // the drawn Ophiuchus is no text, so the page's search never sees it
            val w = gl.measureText(glyph(s.k)); val y = s.y + s.base
            out.add(doubleArrayOf(s.x - w / 2, y + fm.top, s.x + w / 2, y + fm.bottom))
        }
        val hf = f * 0.78; val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Picture.mono; textSize = if (phone) 15f else 10f; letterSpacing = 0.04f }; val hm = p.fontMetrics
        for (h in houses) {
            if (h.op == 0f) continue
            val w = p.measureText(h.n.toString()); val y = h.y + hf * 0.35
            out.add(doubleArrayOf(h.x - w / 2, y + hm.top, h.x + w / 2, y + hm.bottom))
        }
    }

    /** bodyName's half for the signs: the sign whose glyph lies within reach of x, y, or -1. Only one being drawn. */
    fun signAt(x: Double, y: Double, reach: Double, lab: Boolean): Pair<Int, Double>? {
        if (!lab) return null
        var best = -1; var bd = Double.MAX_VALUE
        for (s in signs) { if (s.op == 0f || s.k < 0) continue; val d = hypot(x - s.x, y - s.y); if (d < f * 0.5 + reach && d < bd) { bd = d; best = s.i } }
        return if (best < 0) null else best to bd
    }
}
