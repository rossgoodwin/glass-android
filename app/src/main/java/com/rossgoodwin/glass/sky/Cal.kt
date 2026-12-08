package com.rossgoodwin.glass.sky

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Does the compass need calibrating? Ported from the page's ui.js (CAL, calSet, calReset, calMat, calYaw, calLean,
 * calGyro), the Android path only: an Android phone reports no figure for its compass, so the page carries the phone's
 * pose forward on the gyroscope for about fifteen seconds at a time and compares headings. A compass in good order
 * agrees with the gyroscope to a degree or two; one that needs calibrating drags the blended heading away. Over 9
 * degrees counts as a miss; two misses in the last six stretches, or one over 20, bring the square up, and six clean
 * stretches in a row take it away. A gyroscope that twice proves untrustworthy stops the test for good (dead), and a
 * lot of turning on more than one axis (a figure eight) takes the square away at once. calIos, the iPhone's path, has
 * no place here. The page's own comment above CAL has the reasoning in full.
 *
 * The square fades in and out over eight seconds (styles.css, #ws-cal). Up for three minutes without a change it
 * fades anyway (cal-rest) and from then on shows only with the labels, coming in over 0.8 seconds as they do.
 * Its needle sways as on the page (ws-sway, 28 seconds each way) on the glass's own running time (Scene.sway), which
 * passes only while the wallpaper is awake.
 *
 * Times: calGyro counts on the uptime clock the readings come with (performance.now on the page); the fades go by the
 * wall clock the picture is drawn for (Picture.Frame.time).
 */
class Cal {
    @JvmField var on = false
    @JvmField var dead = false
    @JvmField var last = Double.NaN
    @JvmField var calm = false                 // reduced motion: the fades take 1.2 seconds (styles.css)
    private var onAt = 0L                      // wall clock: when the square last came up (cal-rest three minutes on)
    private var F: Array<DoubleArray>? = null; private var ft = 0L
    private var P: Array<DoubleArray>? = null; private var F0: Array<DoubleArray>? = null
    private var t = 0L; private var t0 = 0L; private var q = 0L
    private var fast = false
    private val turn = DoubleArray(3)
    private var uF: DoubleArray? = null; private var uP: DoubleArray? = null
    private var tF = 0.0; private var tP = 0.0
    private val w = ArrayList<Int>()
    private var sus = 0
    private val fade = Fade()

    companion object {
        const val REST_MS = 180000L
        const val FADE_MS = 8000L
        const val LAB_IN_MS = 800L
        const val CALM_MS = 1200L

        /** calMat: the phone's pose as three rows (east, north and up) in the phone's own axes, from alpha, beta, gamma. */
        @JvmStatic fun mat(al: Double, be: Double, ga: Double): Array<DoubleArray> {
            val a = al * RAD; val b = be * RAD; val g = ga * RAD
            val ca = cos(a); val sa = sin(a); val cb = cos(b); val sb = sin(b); val cg = cos(g); val sg = sin(g)
            return arrayOf(doubleArrayOf(ca * cg - sa * sb * sg, -cb * sa, cg * sa * sb + ca * sg),
                doubleArrayOf(cg * sa + ca * sb * sg, ca * cb, sa * sg - ca * cg * sb),
                doubleArrayOf(-cb * sg, sb, cb * cg))
        }
        /** calYaw: how far pose A is turned from pose B about the vertical, counter-clockwise, in degrees. */
        @JvmStatic fun yaw(A: Array<DoubleArray>, B: Array<DoubleArray>): Double =
            atan2(A[1][0] * B[0][0] + A[1][1] * B[0][1] + A[1][2] * B[0][2] - A[0][0] * B[1][0] - A[0][1] * B[1][1] - A[0][2] * B[1][2],
                A[0][0] * B[0][0] + A[0][1] * B[0][1] + A[0][2] * B[0][2] + A[1][0] * B[1][0] + A[1][1] * B[1][1] + A[1][2] * B[1][2]) / RAD
        /** calLean: the angle between two poses' ideas of up. */
        @JvmStatic fun lean(A: Array<DoubleArray>, B: Array<DoubleArray>): Double = ang(A[2], B[2])
        private fun ang(a: DoubleArray, b: DoubleArray) = acos(max(-1.0, min(1.0, a[0] * b[0] + a[1] * b[1] + a[2] * b[2]))) / RAD
    }

    /** calSet. wall: the clock the fades go by. */
    fun set(v: Boolean, wall: Long) { if (on == v) return; on = v; if (v) onAt = wall }

    /** calReset: each flight starts the test over (cpsOn). The native glass runs one flight for as long as it lives. */
    fun reset() { on = false; sus = 0; t = 0; P = null; F = null; w.clear(); dead = false; last = Double.NaN }

    /** The pose from the rotation vector (deviceorientationabsolute's alpha, beta, gamma), as cpsRead keeps CAL.F. */
    fun pose(al: Double, be: Double, ga: Double, now: Long) { F = mat(al, be, ga); ft = now }

    /** calGyro: the gyroscope alone (rotationRate: alpha about z, beta about x, gamma about y, degrees a second). */
    fun gyro(rr: DoubleArray?, now: Long, wall: Long) {
        val F = F
        if (dead || F == null || rr == null || rr.size < 3 || now - ft > 500) { P = null; return }
        val dt = (now - t) / 1000.0; t = now
        var P = P
        if (P == null || dt > 0.25 || dt < 0) {
            this.P = Array(3) { F[it].clone() }; F0 = F; t0 = now; fast = false; turn.fill(0.0); q = now; uF = F[2]; uP = F[2]; tF = 0.0; tP = 0.0
            return
        }
        val wx = rr[1] * RAD * dt; val wy = rr[2] * RAD * dt; val wz = rr[0] * RAD * dt; val th = sqrt(wx * wx + wy * wy + wz * wz)
        if (th / dt > 500 * RAD) fast = true    // shaken: the sums cannot keep up
        turn[0] += abs(wx); turn[1] += abs(wy); turn[2] += abs(wz)
        if (th > 1e-9) {                        // turn the carried pose by what the gyroscope felt
            val s = sin(th) / th; val c = (1 - cos(th)) / (th * th)
            val Q = arrayOf(doubleArrayOf(1 - c * (wy * wy + wz * wz), c * wx * wy - s * wz, c * wx * wz + s * wy),
                doubleArrayOf(c * wx * wy + s * wz, 1 - c * (wx * wx + wz * wz), c * wy * wz - s * wx),
                doubleArrayOf(c * wx * wz - s * wy, c * wy * wz + s * wx, 1 - c * (wx * wx + wy * wy)))
            val p0 = P
            P = Array(3) { i -> val r = p0[i]; DoubleArray(3) { j -> r[0] * Q[0][j] + r[1] * Q[1][j] + r[2] * Q[2][j] } }
            this.P = P
        }
        if (now - q >= 250) {                   // four times a second: how far each account says the phone has tilted
            tF += ang(F[2], uF!!); tP += ang(P[2], uP!!); uF = F[2]; uP = P[2]; q = now
        }
        val age = (now - t0) / 1000.0
        val sum = turn[0] + turn[1] + turn[2]
        if (on && turn.count { it > 2 } >= 2 && sum > 9) { set(false, wall); w.clear(); this.P = null; return }   // about a turn and a half in all, on two axes or more: a figure eight, most likely
        if (age < 15 || (th / dt > 30 * RAD && age < 25)) return   // a stretch ends once the phone is nearly still
        val F0 = F0!!
        val D = yaw(F, P); val tilt = lean(F, P); val moved = lean(F, F0); val turned = yaw(F, F0); val felt = yaw(P, F0)
        val ok = !fast && th / dt <= 30 * RAD
        val none = sum == 0.0                   // not one twitch in fifteen seconds: this phone sends no gyroscope readings
        this.P = null; last = D
        if (!ok) return
        if (none) { if (++sus >= 2) { dead = true; set(false, wall) }; return }
        if ((tF > 25 && (tP < 0.5 * tF || tP > 2 * tF)) || (moved > 15 && tilt > 0.5 * moved) || (abs(felt) > 20 && abs(turned) > 20 && felt * turned < 0)) {
            if (++sus >= 2) { dead = true; set(false, wall) }; return   // the gyroscope and the phone disagree about plain tilting, or which way it turned
        }
        if (tilt > 6) return
        w.add(if (abs(D) > 9) 1 else 0); if (w.size > 6) w.removeAt(0)
        if (abs(D) > 20 || w.sum() >= 2) set(true, wall)
        else if (w.size >= 6 && w.none { it != 0 }) set(false, wall)
    }

    /** How strongly the square shows at wall (the #ws-cal rules in styles.css). labels: the glass has its labels class. */
    fun alpha(wall: Long, labels: Boolean): Float {
        val rest = on && wall - onAt >= REST_MS
        val to = if (!on) 0f else if (!rest || labels) 1f else 0f
        val dur = if (calm) CALM_MS else if (to == 1f && rest) LAB_IN_MS else FADE_MS
        fade.set(to, dur, wall)
        return fade.value(wall)
    }
    fun moving(wall: Long) = fade.moving(wall)
    /** When the square next changes by itself (it goes to rest), so the glass can wake for it; 0 for never. */
    fun nextAt(): Long = if (on) onAt + REST_MS else 0L
}

/** A CSS opacity transition: from wherever it stands to a new value, over a time, eased. */
class Fade {
    private var from = 0f; private var to = 0f; private var at = 0L; private var dur = 1L
    fun set(target: Float, ms: Long, now: Long) {
        if (target == to) return
        from = value(now); to = target; at = now; dur = max(1L, ms)
    }
    fun value(now: Long): Float = if (now >= at + dur) to else from + (to - from) * Picture.ease((now - at).toDouble() / dur).toFloat()
    fun moving(now: Long) = now < at + dur && from != to
    /** Straight to a value, with no easing (a glyph's first showing, or reduced motion). */
    fun jump(target: Float) { from = target; to = target; at = 0L; dur = 1L }
    /** Straight to where it is going (the picture test, which draws a settled glass as the page's picture is). */
    fun end() { from = to; at = 0L; dur = 1L }
}
