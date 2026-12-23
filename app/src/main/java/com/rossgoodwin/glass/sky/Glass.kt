package com.rossgoodwin.glass.sky

import com.rossgoodwin.glass.core.tuning.Tuning
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal const val RAD = PI / 180

/*
 * The compass card and the heavy balls, ported from the page's ui.js (the map in the port's map: cpsTurn,
 * ballStep, BALLS, cpsMat, cpsPose, the compass). Names follow the page's so a diff of one points at the other:
 *   mat      cpsMat      the ball's turn and lean as one flat map about its centre
 *   proj     skyProj     a point on a sphere of radius R about the card's centre, as it lands on the glass
 *   pose     cpsPose     a phone's heading with the lean taken out, and the lean
 *   lean     cpsLean     the lean, smoothed, with a wobble of about a degree ignored
 *   heading  cpsRead     the heading, smoothed, with a wobble under 1.5 degrees ignored, corrected to true north
 *   shake    cpsShake    a jolt sideways pushes the weight in the ball's base
 *   step     cpsTurn     one frame of both balls; true once both have come to rest
 * The author's rules hold as on the page: the balls are heavy, in thick fluid, pass their resting place once by a
 * little and never swing visibly again (BALLS); nothing in the sky moves under a finger (voice ruling FC 44).
 * The phone's readings come from Senses.java, the same readings and the same dead band the page gets.
 */
class Ball {
    var shown: Double? = null
    var qh = 0.0; var vel = 0.0
    var tx = 0.0; var ty = 0.0; var qx = 0.0; var qy = 0.0; var vx = 0.0; var vy = 0.0
}

class BallK(val w: Double, val z: Double, val tf: Double, val sh: Double)

/** cpsMat's result: x' = a x + c y, y' = b x + d y; p is the lean alone (the hour ring's map). */
class Mat(val a: Double, val b: Double, val c: Double, val d: Double, val p: DoubleArray)

/** skyProj's result: at(v, R) is [x, y on the glass, toward the eye in radii]. sin and cos: the lean drawn. */
class Proj(private val cx: Double, private val cy: Double, private val M: Mat, private val x: Double, private val y: Double,
           private val k: Double, private val ch: Double, private val sh: Double, val sin: Double, val cos: Double) {
    fun at(v: DoubleArray, R: Double): DoubleArray {
        val px = R * v[0]; val py = -R * v[1]; val u = R * v[2] * k
        val gx = ch * px + sh * py; val gy = -sh * px + ch * py
        return doubleArrayOf(cx + M.a * px + M.c * py + u * x, cy + M.b * px + M.d * py + u * y, v[2] * cos - k * (gx * x + gy * y) / R)
    }
}

class Glass {
    val big = Ball()
    val small = Ball()
    var aim: Double? = null
    var ax: Double? = null; var ay: Double? = null
    var shx = 0.0; var shy = 0.0
    var calm = false
    var dec = 0.0                      // the magnetic declination where the visitor is (declination)
    var uzs = 1.0                      // which way the screen faces: 1 up out of it, -1 into it (youDraw, step 5)
    var live = false                   // a compass heading has arrived
    var level: Double? = null          // the battery, 0 to 1, or null with no reading (the page's BAT.level)
    var heavy = 1.0                    // the balls' weight as a share of lead's, gliding toward weight(level) (BAT.heavy)
    private var sx = 0.0; private var sy = 0.0; private var seen = 0L
    private var fx = 0.0; private var fy = 0.0; private var lt = 0L

    companion object {
        const val CPS_MAX = 50.0       // degrees of lean drawn with the phone standing upright
        @JvmField val BIG = BallK(3.0, 0.75, 0.12, 0.25)
        @JvmField val SMALL = BallK(4.6, 0.75, 0.07, 0.4)
        // The balls' weight follows the battery (the author, 2026-11-30; the page's BAT_LEAD, BAT_OSM, BAT_GLIDE and
        // batWeight in the page's ui.js, where the note has his brief): lead at a full battery, osmium at an empty
        // one, the same factor for each percent; the ball's rate falls and the fluid's lag stretches by the square root of
        // the weight with z held, so the motion keeps its shape and plays out slower (1.41 times at empty). Glides over minutes; no reading leaves it at lead.
        const val BAT_LEAD = 11.34
        const val BAT_OSM = 22.59
        const val BAT_GLIDE = 120.0
        fun weight(level: Double?): Double = if (level == null) 1.0 else (BAT_OSM / BAT_LEAD).pow(1 - max(0.0, min(1.0, level)))
        fun wrap(a: Double): Double { val r = a % 360; return if (r < 0) r + 360 else r }
        fun diff(a: Double, b: Double): Double { val d = wrap(a - b); return if (d > 180) d - 360 else d }
    }

    fun mat(sm: Boolean = false): Mat {
        val B = if (sm) small else big
        val h = (B.shown ?: 0.0) * RAD; val ch = cos(h); val sh = sin(h)
        val x = B.tx; val y = -B.ty; val m2 = x * x + y * y
        val q = if (m2 > 1e-9) (1 - cos(CPS_MAX * RAD * sqrt(m2))) / m2 else 0.0   // the card narrows along the way the phone leans
        val p = doubleArrayOf(1 - q * x * x, -q * x * y, 1 - q * y * y)
        return Mat(p[0] * ch - p[1] * sh, p[1] * ch - p[2] * sh, p[0] * sh + p[1] * ch, p[1] * sh + p[2] * ch, p)
    }

    /** cpsRot: a point on the card, as it sits on the glass after the turn and the lean. */
    fun rot(x: Double, y: Double): DoubleArray {
        val dx = x - 500; val dy = y - 500; val M = mat()
        return doubleArrayOf(500 + M.a * dx + M.c * dy, 500 + M.b * dx + M.d * dy)
    }

    fun proj(cx: Double = 500.0, cy: Double = 500.0, sm: Boolean = false): Proj {
        val B = if (sm) small else big; val M = mat(sm)
        val x = B.tx; val y = -B.ty; val m = sqrt(x * x + y * y)
        val th = CPS_MAX * RAD * min(1.0, m)
        val k = if (m > 1e-6) sin(th) / m else 0.0; val c = if (m > 1e-6) cos(th) else 1.0
        val h = (B.shown ?: 0.0) * RAD
        return Proj(cx, cy, M, x, y, k, cos(h), sin(h), k * m, c)
    }

    /** cpsPose: [heading or NaN, lean across, lean up, up out of the screen]. Angles in degrees, screen: its rotation. */
    fun pose(al: Double, be: Double, ga: Double, screen: Int): DoubleArray {
        val a = al * RAD; val b = be * RAD; val g = ga * RAD
        val ca = cos(a); val sa = sin(a); val cb = cos(b); val sb = sin(b); val cg = cos(g); val sg = sin(g)
        val u = wrap(screen.toDouble()) * RAD; val su = sin(u); val cu = cos(u)
        fun scr(x: Double, y: Double, z: Double) = doubleArrayOf(x * cu - y * su, x * su + y * cu, z)
        val E = scr(ca * cg - sa * sb * sg, -cb * sa, cg * sa * sb + ca * sg)
        val N = scr(cg * sa + ca * sb * sg, ca * cb, sa * sg - ca * cg * sb)
        val U = scr(-cb * sg, sb, cb * cg)
        val s = max(0.0, -U[2]); val ph = s * s * (3 - 2 * s) * 180 * RAD; val ry = sin(ph); val rz = cos(ph)
        val c = U[1] * ry + U[2] * rz
        val w = doubleArrayOf(U[1] * rz - U[2] * ry, -U[0] * rz, U[0] * ry)
        if (1 + c < 0.03) return doubleArrayOf(Double.NaN, U[0], U[1], U[2])
        fun top(v: DoubleArray): Double {
            val k = (w[0] * v[0] + w[1] * v[1] + w[2] * v[2]) / (1 + c)
            return (c * v[1] + w[2] * v[0] - w[0] * v[2] + w[1] * k) * rz - (c * v[2] + w[0] * v[1] - w[1] * v[0] + w[2] * k) * ry
        }
        return doubleArrayOf(wrap(atan2(top(E), top(N)) / RAD), U[0], U[1], U[2])
    }

    fun lean(x: Double, y: Double, now: Long) {
        val dt = if (lt != 0L) min(1.0, (now - lt) / 1000.0) else 1.0; val k = 1 - exp(-dt / max(0.001, Tuning.now["compass.leanSmooth"]))
        if (lt == 0L || now - lt > 3000) { fx = x; fy = y } else { fx += k * (x - fx); fy += k * (y - fy) }
        lt = now
        val a = ax; val b = ay
        if (a == null || b == null || (fx - a) * (fx - a) + (fy - b) * (fy - b) > 0.0004) { ax = fx; ay = fy }
    }

    /** A magnetic heading in degrees: smoothed, corrected by the declination, and aimed at past a 1.5 degree wobble
     *  (the three figures are the tuning panel's, at their defaults in a build without it). */
    fun heading(mag: Double, now: Long) {
        live = true
        val T = Tuning.now
        val dt = if (seen != 0L) min(1.0, (now - seen) / 1000.0) else 1.0; val k = 1 - exp(-dt / max(0.001, T["compass.headingSmooth"]))
        val hd = wrap(mag + (if (T.trueNorth) dec else 0.0))
        if (seen == 0L || now - seen > 3000) { sx = sin(hd * RAD); sy = cos(hd * RAD) }
        else { sx += k * (sin(hd * RAD) - sx); sy += k * (cos(hd * RAD) - sy) }
        seen = now
        val sm = wrap(atan2(sx, sy) / RAD)
        val a = aim
        if (a == null || abs(diff(sm, a)) > T["compass.headingWobble"]) aim = sm
    }

    /** cpsShake: the phone's linear acceleration across and up the screen (already turned for the screen), m/s². */
    fun shake(x: Double, y: Double): Boolean {
        if (calm) return false
        fun dz(v0: Double): Double { val v = max(-6.0, min(6.0, v0)); return if (abs(v) < 0.5) 0.0 else (v - (if (v > 0) 0.5 else -0.5)) / 9.81 }
        shx += 0.35 * (dz(x) - shx); shy += 0.35 * (dz(y) - shy)
        if (abs(shx) < 0.002 && abs(shy) < 0.002) { shx = 0.0; shy = 0.0; return false }
        return true
    }

    /** No tilt sensor: the lean a phone held at deg would get, and north at the top (tiltApply). NativeGlass calls it
     *  only while Tilt.applies (step 7c). */
    fun tilt(deg: Double) {
        ax = 0.0; ay = sin(max(0.0, min(90.0, deg)) * RAD)
        if (aim == null) aim = 0.0
    }

    /** Both balls straight to where they belong, as before the glass is up. */
    fun settle() { val a = aim ?: 0.0; ballStep(big, BIG, a, 0.0, true); ballStep(small, SMALL, a, 0.0, true) }

    /** One frame of dt seconds; true once both balls are at rest and no jolt is pending. */
    fun step(dt: Double): Boolean {
        val a = aim ?: return true
        val t = weight(level); heavy += (t - heavy) * (1 - exp(-dt / BAT_GLIDE)); if (abs(t - heavy) < 1e-4) heavy = t   // batGlide
        val r1 = ballStep(big, BIG, a, dt, false); val r2 = ballStep(small, SMALL, a, dt, false)
        return r1 && r2 && shx == 0.0 && shy == 0.0
    }

    private fun ballStep(B: Ball, K: BallK, aim: Double, dt: Double, snap: Boolean): Boolean {
        val lean = ax != null
        val gx = if (lean) ax!! + shx * K.sh else 0.0; val gy = if (lean) ay!! + shy * K.sh else 0.0
        if (snap || B.shown == null) { B.shown = aim; B.qh = aim; B.vel = 0.0; B.tx = gx; B.qx = gx; B.ty = gy; B.qy = gy; B.vx = 0.0; B.vy = 0.0; return false }
        val z = if (calm) 1.0 else K.z; val n = max(1, ceil(dt / 0.008).toInt()); val h = dt / n
        val w = K.w / sqrt(heavy); val kf = 1 - exp(-h / (K.tf * sqrt(heavy))); val w2 = w * w; val c = 2 * z * w
        var shown = B.shown!!
        for (i in 0 until n) {
            B.qh = wrap(B.qh + kf * diff(aim, B.qh)); B.vel += (w2 * diff(B.qh, shown) - c * B.vel) * h; shown = wrap(shown + B.vel * h)
            B.qx += kf * (gx - B.qx); B.vx += (w2 * (B.qx - B.tx) - c * B.vx) * h; B.tx += B.vx * h
            B.qy += kf * (gy - B.qy); B.vy += (w2 * (B.qy - B.ty) - c * B.vy) * h; B.ty += B.vy * h
        }
        B.shown = shown
        val rest = abs(diff(shown, aim)) < 0.05 && abs(B.vel) < 0.05 && abs(diff(B.qh, aim)) < 0.05 &&
            abs(B.tx - gx) < 0.001 && abs(B.ty - gy) < 0.001 && abs(B.vx) < 0.001 && abs(B.vy) < 0.001 && abs(B.qx - gx) < 0.001 && abs(B.qy - gy) < 0.001
        if (rest) { B.shown = aim; B.qh = aim; B.vel = 0.0; B.tx = gx; B.qx = gx; B.ty = gy; B.qy = gy; B.vx = 0.0; B.vy = 0.0 }
        return rest
    }
}

/*
 * The magnetic declination, from the World Magnetic Model (NOAA and the BGS, WMM-2025, good to 2030): degrees east of
 * true north at sea level, from the model's main field. The page's declination(), with its coefficients copied by
 * script; the heading itself never leaves the phone.
 */
object Wmm {
    private const val EPOCH = 2025.0
    private val G = doubleArrayOf(
        0.0, -29351.8, -1410.8, -2556.6, 2951.1, 1649.3, 1361.0, -2404.1, 1243.8, 453.6, 895.0, 799.5, 55.7, -281.1, 12.1, -233.2,
        368.9, 187.2, -138.7, -142.0, 20.9, 64.4, 63.8, 76.9, -115.7, -40.9, 14.9, -60.7, 79.5, -77.0, -8.8, 59.3,
        15.8, 2.5, -11.1, 14.2, 23.2, 10.8, -17.5, 2.0, -21.7, 16.9, 15.0, -16.8, 0.9, 4.6, 7.8, 3.0,
        -0.2, -2.5, -13.1, 2.4, 8.6, -8.7, -12.9, -1.3, -6.4, 0.2, 2.0, -1.0, -0.6, -0.9, 1.5, 0.9,
        -2.7, -3.9, 2.9, -1.5, -2.5, 2.4, -0.6, -0.1, -0.6, -0.1, 1.1, -1.0, -0.2, 2.6, -2.0, -0.2,
        0.3, 1.2, -1.3, 0.6, 0.6, 0.5, -0.1, -0.4, -0.2, -1.3, -0.7)
    private val H = doubleArrayOf(
        0.0, 0.0, 4545.4, 0.0, -3133.6, -815.1, 0.0, -56.6, 237.5, -549.5, 0.0, 278.6, -133.9, 212.0, -375.6, 0.0,
        45.4, 220.2, -122.9, 43.0, 106.1, 0.0, -18.4, 16.8, 48.8, -59.8, 10.9, 72.7, 0.0, -48.9, -14.4, -1.0,
        23.4, -7.4, -25.1, -2.3, 0.0, 7.1, -12.6, 11.4, -9.7, 12.7, 0.7, -5.2, 3.9, 0.0, -24.8, 12.2,
        8.3, -3.3, -5.2, 7.2, -0.6, 0.8, 10.0, 0.0, 3.3, 0.0, 2.4, 5.3, -9.1, 0.4, -4.2, -3.8,
        0.9, -9.1, 0.0, 0.0, 2.9, -0.6, 0.2, 0.5, -0.3, -1.2, -1.7, -2.9, -1.8, -2.3, 0.0, -1.3,
        0.7, 1.0, -1.4, 0.0, 0.6, -0.1, 0.8, 0.1, -1.0, 0.1, 0.2)
    private val GD = doubleArrayOf(
        0.0, 12.0, 9.7, -11.6, -5.2, -8.0, -1.3, -4.2, 0.4, -15.6, -1.6, -2.4, -6.0, 5.6, -7.0, 0.6,
        1.4, 0.0, 0.6, 2.2, 0.9, -0.2, -0.4, 0.9, 1.2, -0.9, 0.3, 0.9, 0.0, -0.1, -0.1, 0.5,
        -0.1, -0.8, -0.8, 0.8, -0.1, 0.2, 0.0, 0.5, -0.1, 0.3, 0.2, 0.0, 0.2, 0.0, -0.1, 0.1,
        0.3, -0.3, 0.0, 0.3, -0.1, 0.1, -0.1, 0.1, 0.0, 0.1, 0.1, 0.0, -0.3, 0.0, -0.1, -0.1,
        0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -0.1, 0.0, 0.0, -0.1, -0.1, -0.1, -0.1, 0.0, 0.0,
        0.0, 0.0, 0.0, 0.0, 0.1, 0.0, 0.0, 0.0, -0.1, 0.0, -0.1)
    private val HD = doubleArrayOf(
        0.0, 0.0, -21.5, 0.0, -27.7, -12.1, 0.0, 4.0, -0.3, -4.1, 0.0, -1.1, 4.1, 1.6, -4.4, 0.0,
        -0.5, 2.2, 0.4, 1.7, 1.9, 0.0, 0.3, -1.6, -0.4, 0.9, 0.7, 0.9, 0.0, 0.6, 0.5, -0.8,
        0.0, -1.0, 0.6, -0.2, 0.0, -0.2, 0.5, -0.4, 0.4, -0.5, -0.6, 0.3, 0.2, 0.0, -0.3, 0.3,
        -0.3, 0.3, 0.2, -0.1, -0.2, 0.4, 0.1, 0.0, 0.0, 0.0, -0.2, 0.1, -0.1, 0.1, 0.0, -0.1,
        0.2, 0.0, 0.0, 0.0, 0.1, 0.0, 0.1, 0.0, 0.0, 0.1, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
        0.0, -0.1, 0.1, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -0.1)

    @JvmStatic fun declination(lat: Double, lon: Double, whenMs: Long): Double {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = whenMs }
        val y = cal.get(java.util.Calendar.YEAR)
        val y0 = java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC")).apply { clear(); set(y, 0, 1) }.timeInMillis
        val t = y + (whenMs - y0) / 315576e5 - EPOCH
        val a = 6378.137; val e2 = 0.00669437999014; val sl = sin(lat * RAD); val rc = a / sqrt(1 - e2 * sl * sl)
        val px = rc * cos(lat * RAD); val pz = rc * (1 - e2) * sl; val r = sqrt(px * px + pz * pz); val ct = pz / r; val st = px / r
        val P = Array(13) { DoubleArray(13) }; val dP = Array(13) { DoubleArray(13) }; val Sc = Array(13) { DoubleArray(13) }
        P[0][0] = 1.0; Sc[0][0] = 1.0
        var X = 0.0; var Y = 0.0; val ar = 6371.2 / r
        for (n in 1..12) {
            Sc[n][0] = Sc[n - 1][0] * (2 * n - 1) / n
            for (m in 0..n) {
                if (m > 0) Sc[n][m] = Sc[n][m - 1] * sqrt((n - m + 1).toDouble() * (if (m == 1) 2 else 1) / (n + m))
                if (n == m) { P[n][m] = st * P[n - 1][m - 1]; dP[n][m] = st * dP[n - 1][m - 1] + ct * P[n - 1][m - 1] }
                else {
                    val K = if (m <= n - 2) ((n - 1) * (n - 1) - m * m).toDouble() / ((2 * n - 1) * (2 * n - 3)) else 0.0
                    P[n][m] = ct * P[n - 1][m] - (if (K != 0.0) K * P[n - 2][m] else 0.0)
                    dP[n][m] = ct * dP[n - 1][m] - st * P[n - 1][m] - (if (K != 0.0) K * dP[n - 2][m] else 0.0)
                }
                val k = n * (n + 1) / 2 + m
                val g = (G[k] + t * GD[k]) * Sc[n][m]; val h = (H[k] + t * HD[k]) * Sc[n][m]
                val f = ar.pow(n + 2); val cm = cos(m * lon * RAD); val sm = sin(m * lon * RAD)
                X += f * (g * cm + h * sm) * dP[n][m]
                if (st > 1e-9) Y += f * m * (g * sm - h * cm) * P[n][m] / st
            }
        }
        return atan2(Y, X) / RAD
    }
}

/*
 * The angle set by hand (step 7c; the page's TILT, tiltDeg and tiltApply in the page's ui.js). A screen that
 * reports no tilt sensor leans by the angle the visitor set on the settings (`tilt` in
 * glass.given, 90 until moved, 0 to 90), copied here by the bridge (Records). The rule is the page's: the angle applies
 * only while no tilt sensor has reported; the first reading ends it for good (tiltSensor), and the sensor leans the glass
 * from then on. One addition, the AI's: a phone that lists a rotation vector counts as having one before it reports,
 * so a phone that starts frozen (Battery Saver, a low battery: no sensors) keeps the lean it had, as before, instead of
 * standing at the hand-set angle until its first reading. voice ruling FC 41: tilt goes by the sensor the device has.
 */
object Tilt {
    const val KEY = "glass.given"
    const val DEFAULT = 90.0

    /** tiltDeg: the angle kept in glass.given (GIVEN.value('tilt', 90)), within its limits, or 90. */
    @JvmStatic fun deg(raw: String?): Double {
        if (raw.isNullOrEmpty()) return DEFAULT
        return try {
            val r = org.json.JSONObject(raw)
            if (r.optInt("v", 0) != 1) return DEFAULT
            val e = r.optJSONObject("g")?.optJSONObject("tilt") ?: return DEFAULT
            val v = e.optDouble("v", Double.NaN)
            if (v.isNaN() || v.isInfinite() || v < 0 || v > 90) DEFAULT else v   // GIVEN's ok(): outside the limits counts as never given
        } catch (e: org.json.JSONException) { DEFAULT }
    }

    /** TILT.sensor !== true: no tilt sensor listed and none has reported. */
    @JvmStatic fun applies(listed: Boolean, reported: Boolean): Boolean = !listed && !reported
}
