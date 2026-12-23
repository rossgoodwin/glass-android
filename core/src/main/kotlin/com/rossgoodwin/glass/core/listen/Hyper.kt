package com.rossgoodwin.glass.core.listen

import com.rossgoodwin.glass.core.tuning.Tuning
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/*
 * The hypercube graph Q4 (the tesseract's corners and edges): sixteen corners, one for each string of four bits, and
 * an edge wherever two strings differ in one bit. Laid out by its most even picture: the four directions 45 degrees
 * apart, which puts eight corners on an octagon and eight on a smaller one inside it. The outer eight fall exactly
 * where the eight instruments stand (the j-th of eight at (j + 0.5) / 8 of a turn).
 *
 * px, py: a corner on the picture's plane, the outer ring at radius 1 (the inner at the square root of 2, less 1).
 * qx, qy: the same corner along the two directions the picture hides. The four rows are square to each other, so
 * turning between them is a true turn in four dimensions. Hyper takes a corner's depth from these two.
 */
object Q4 {
    const val N = 16
    const val IN = 0.41421356237309503          // the inner octagon's radius, the outer's being 1
    private const val OUT = 1.3065629648763766  // an outer corner's distance before scaling
    @JvmField val px = DoubleArray(N)
    @JvmField val py = DoubleArray(N)
    @JvmField val qx = DoubleArray(N)
    @JvmField val qy = DoubleArray(N)
    @JvmField val outer = BooleanArray(N)
    /** An outer corner's place on the ring, 0 to 7 clockwise from the top; -1 for an inner one. */
    @JvmField val slot = IntArray(N)

    init {
        for (v in 0 until N) {
            var x = 0.0; var y = 0.0; var a = 0.0; var b = 0.0
            for (k in 0 until 4) {
                val s = if (((v shr k) and 1) == 1) 0.5 else -0.5
                x += s * cos(k * PI / 4); y += s * sin(k * PI / 4)
                a += s * cos(3 * k * PI / 4); b += s * sin(3 * k * PI / 4)
            }
            px[v] = x / OUT; py[v] = y / OUT; qx[v] = a / OUT; qy[v] = b / OUT
            outer[v] = hypot(px[v], py[v]) > 0.7
            val deg = atan2(px[v], py[v]) * 180 / PI   // clockwise from the top
            slot[v] = if (outer[v]) floor((((deg % 360) + 360) % 360) / 45).toInt() else -1
        }
    }

    /** A corner's four bits, the highest first. */
    fun label(v: Int): String {
        val sb = StringBuilder(4)
        for (k in 3 downTo 0) sb.append(if (((v shr k) and 1) == 1) '1' else '0')
        return sb.toString()
    }

    /**
     * The thirty-two edges in the order they get drawn from a starting corner: outward by the number of bits changed,
     * so the cube grows from one corner to the opposite one (4 edges, 12, 12, 4). Each is [from, to, the bit that
     * flips], and the pen travels from `from` to `to`.
     */
    fun order(start: Int): Array<IntArray> {
        val out = ArrayList<IntArray>(32)
        for (d in 0 until 4) for (u in 0 until N) {
            if (Integer.bitCount(u xor start) != d) continue
            for (k in 0 until 4) { val w = u xor (1 shl k); if (Integer.bitCount(w xor start) == d + 1) out.add(intArrayOf(u, w, k)) }
        }
        return out.toTypedArray()
    }
}

/*
 * The hypercube's pen, with no drawing in it: a music-driven drawing of the graph across the nine spheres. This half
 * is the arithmetic (when it shows, where the pen is, where each corner stands and how deep); the app's Visualizer
 * puts it on a canvas.
 *
 *   corners    the outer eight at the instruments' middles, and they never leave them; the inner eight on a ring
 *              inside the large sphere, leaning with the ball, each above or below it by its place in the two hidden
 *              directions.
 *   edges      draw themselves one at a time, the music setting the pace: the pen has a speed, an acceleration and a
 *              jerk. The speed aims at the pace (0.35 + 1.65 of the bands' mean); the acceleration follows how fast
 *              the low band rises or falls; the jerk follows the sudden changes in the two high bands, and a beat is
 *              a short pulse of it, sized to carry the pen KICK of an edge further. The speed never goes under FLOOR
 *              of its aim, so the pen never stops or turns back. The sums run in steps of SUB at most, so a slow
 *              frame and a fast one carry the pen alike.
 *   standing   the whole cube stands HOLD_MIN, then turns back at the next strong change in the spectrum (the four
 *              bands' rises, taken over T_FF, passing SURGE times the same over T_FS, and F_MIN), or at the cap;
 *              each hold in a row that runs to the cap brings the next cap down a second, to HOLD_LOW.
 *   going back at BACK times the pace it drew at, then it starts again seven corners on, which visits all sixteen.
 *   depth      from the phone's lean and the heading, which turns the cube through its hidden directions.
 *   the music  the four bands, one to each of the cube's four directions; the low band swells the inner ring, the
 *              next lifts the inner corners, the whole level slowly turns the hidden turn.
 *   the phone  a twist about the screen's own axis spins the hidden turn; a push toward or away springs the ring.
 *   the rune   on a beat it traces its own lines again and swells a little (trace, swell, heavy).
 *
 * In over a second and a half, out over three. Calm ("Remove animations"): the whole cube stands still while it
 * listens, and nothing moves.
 */
class Hyper(private val ear: Sound) {
    companion object {
        const val RING = 400.0        // the instruments' ring
        const val ZED = 120.0         // how far an inner corner can sit off the ring, glass units
        const val SWELL = 0.12        // the low band's swell of the inner ring
        const val LIFT = 0.5          // the second band's lift of the inner corners
        const val RATE = 1.5          // edges a second at full pace factor 1
        const val KICK = 0.18         // a beat jumps the pen this share of an edge (going back; drawing out, a surge)
        const val HOLD_MIN = 1.0      // the whole cube stands at least this long, seconds
        /** And at most this, while the music keeps changing now and then: 8 (the tuning panel's). */
        val HOLD_MAX: Double get() = Tuning.now["listen.holdMax"]
        const val HOLD_LOW = 4.0      // the most comes down a second a time, to this, while hold after hold runs to it
        const val SURGE = 2.5         // a strong change: the spectrum moving this many times faster than it has lately
        const val F_MIN = 0.3         // and at least this fast, the four bands' rises a second added up
        const val T_FF = 0.08         // the spectrum's movement now is taken over this long, seconds
        const val T_FS = 4.0          // and lately over this long
        /** The way back, as a multiple of the pace it drew at: 8 (the tuning panel's). */
        val BACK: Double get() = Tuning.now["listen.back"]
        const val FRAME = 15_000_000L // ns between frames while it draws or stands: sixty a second on a 60 or 120 Hz screen
        const val CALM = 100_000_000L // and under "Remove animations", where nothing moves
        const val IN_S = 1.5; const val OUT_S = 3.0
        const val GYRO = 0.5          // the hidden turn's share of a twist about the screen's axis
        const val DRIFT = 0.22        // radians a second of hidden turn at full level
        const val PUSH = 0.012        // a push's reach on the inner ring, per m/s²
        const val STEP = 7            // the next starting corner
        const val TRACE = 0.14        // the rune's swell on a beat
        /** The pace, the drift and the rune's pen go by the four bands' mean times this (to 1 at most): 1.65 (the
         *  tuning panel's). */
        val GO: Double get() = Tuning.now["listen.pace"]
        const val W1 = 30.0           // the acceleration follows its aim at this rate, a second
        const val W2 = 8.0            // the speed's spring back to its aim, a second
        const val K_A = 1.2           // acceleration for the low band's rate of change
        const val K_J = 2.0           // jerk for the high bands' second rate of change
        const val J_MAX = 200.0       // and the most of it
        const val T_LOW = 0.15        // the time the low band's rate is taken over, seconds
        const val T_HI = 0.1          // and the high bands'
        const val BEAT_T = 0.05       // a beat's pulse of jerk lasts this long
        const val BEAT_A = KICK * W1 * W2 / RATE   // and adds this much acceleration in all, which carries the pen KICK of an edge
        const val FLOOR = 0.3         // the least speed, as a share of its aim
        const val CAP = 6.0           // and the most, in the pace's own units
        const val SUB = 1.0 / 120     // the sums' longest step, seconds
        const val HEAD = 0.45         // the arrowhead's half angle at an even speed, radians
        const val HEAD_K = 0.5        // how far the acceleration narrows or opens it
        const val HEAD_A = 6.0        // the acceleration that moves it most of the way
        const val HEAVY = 1.7         // the rune's line while this shows, as a multiple of its own weight

        fun clamp(v: Double, lo: Double, hi: Double) = if (v < lo) lo else if (v > hi) hi else v
        fun ease(x0: Double): Double { val x = if (x0 < 0) 0.0 else if (x0 > 1) 1.0 else x0; return x * x * (3 - 2 * x) }
    }

    @JvmField var a = 0.0                 // the whole drawing's strength, 0 to 1
    private var last = 0L
    private var lastV = 0L
    @JvmField var still = false
    @JvmField var start = 0
    @JvmField var edges = Q4.order(0)
    @JvmField var e = 0                   // edges drawn whole
    @JvmField var p = 0.0                 // the share of the next one drawn (or, going back, of the last one undone)
    @JvmField var phase = 0               // 0 drawing, 1 whole, 2 going back
    private var held = 0.0
    @JvmField var cap = HOLD_MAX          // the longest it may stand this time
    private var capped = 0                // how many holds in a row ran to the most
    private val pl = DoubleArray(4)       // the bands at the last step, for the spectrum's movement
    private var fNow = 0.0; private var fLate = 0.0; private var hot = false
    @JvmField val lit = LongArray(Q4.N)   // when the pen first reached each corner, or 0
    @JvmField val lv = DoubleArray(4)     // the four bands as it draws them: up fast, down slowly
    private var all = 0.0
    private var beatsSeen = -1
    private var spin = 0.0; private var spinV = 0.0
    private var push = 0.0; private var pushV = 0.0
    private var gz = 0.0; private var az = 0.0
    @JvmField var trace = -1.0            // the rune tracing itself again, 0 to 1 (-1 not)
    @JvmField var kick = 0.0              // a beat, ringing off
    @JvmField var v = -1.0                // the pen's speed drawing out, in the pace's units; under 0, not set yet
    @JvmField var aim = 0.0               // the speed it aims at: the pace the music sets
    @JvmField var acc = 0.0               // its acceleration
    @JvmField var head = HEAD             // the arrowhead's half angle
    private var lowS = 0.0; private var hiS = 0.0; private var dHiS = 0.0; private var beatLeft = 0.0
    @JvmField val X = DoubleArray(Q4.N) { 500.0 }; @JvmField val Y = DoubleArray(Q4.N) { 500.0 }; @JvmField val D = DoubleArray(Q4.N)

    /** Whether it wants frames: listening, or still fading out. */
    fun moving(): Boolean = ear.playing() || a > 0.0

    /** The least nanoseconds between two frames: going back, every refresh the screen gives; drawing out or standing,
     *  sixty a second at most; calm, ten. */
    fun every(): Long = if (still) CALM else if (phase == 2) 0L else FRAME

    /** The rune's dance as of the last step: the share of its lines traced again (under 0 for none), its swell, and
     *  its line's weight as a multiple of its own. With the tuning panel's rune dance off, the rune rests. */
    private fun dances(): Boolean = a > 0.0 && Tuning.now["listen.dance"] == 1.0
    fun runeTrace(): Double = if (dances()) trace else -1.0
    fun runeSwell(): Double = if (dances()) 1 + TRACE * kick * a else 1.0
    fun runeHeavy(): Double = if (dances()) 1 + (HEAVY - 1) * a else 1.0

    /** The phone's own movement: the rate about the screen's axis (radians a second), and linear acceleration toward
     *  or away from the user (m/s²). Read only while it draws. */
    fun sensed(g: Double?, z: Double?) {
        if (a <= 0.0) return
        if (g != null) gz = clamp(g, -6.0, 6.0)
        if (z != null) az = clamp(z, -8.0, 8.0)
    }

    /** The glass left the screen: the clocks start over, so the time away isn't taken for one long frame. */
    fun away() { last = 0L; lastV = 0L }

    private fun fresh(from: Int) {
        start = from and 15; edges = Q4.order(start); e = 0; p = 0.0; phase = 0; held = 0.0
        for (i in 0 until Q4.N) lit[i] = 0L
    }

    /**
     * One step to `now` (ms): the fade, the music's levels, the pen. calm: Android's "Remove animations". vsync: the
     * refresh this frame is for, in nanoseconds, where a frame loop gives one; the pen then moves by the time between
     * refreshes, and a second draw inside one refresh moves nothing.
     */
    fun step(now: Long, calm: Boolean, vsync: Long = 0L) {
        val dt = if (vsync != 0L) { val d = if (lastV == 0L) 0.0 else min(0.1, max(0L, vsync - lastV) / 1e9); lastV = vsync; d }
                 else if (last == 0L) 0.0 else min(0.1, max(0L, now - last) / 1000.0)
        last = now; still = calm
        val on = ear.playing()
        if (calm) {   // the whole cube, standing, for as long as it listens
            a = if (on) 1.0 else 0.0
            if (on) { e = 32; p = 0.0; phase = 1; for (i in 0 until Q4.N) if (lit[i] == 0L) lit[i] = now - 60000 }
            else fresh(start)
            for (k in 0 until 4) lv[k] = 0.0
            all = 0.0; trace = -1.0; kick = 0.0; v = -1.0; acc = 0.0; beatLeft = 0.0; head = HEAD
            return
        }
        a = clamp(a + (if (on) dt / IN_S else -dt / OUT_S), 0.0, 1.0)
        if (a <= 0.0 && !on) {
            if (e != 0 || p != 0.0 || phase != 0) fresh(start + STEP)
            for (k in 0 until 4) lv[k] = 0.0
            all = 0.0; spinV = 0.0; push = 0.0; pushV = 0.0; trace = -1.0; kick = 0.0; beatsSeen = -1
            v = -1.0; acc = 0.0; beatLeft = 0.0; head = HEAD
            fNow = 0.0; fLate = 0.0; hot = false; capped = 0; cap = HOLD_MAX; for (k in 0 until 4) pl[k] = 0.0
            return
        }
        // the four bands: up fast, down slowly
        val L = ear.levels(); var sum = 0.0
        for (k in 0 until 4) {
            val t = (if (on && k < L.size) L[k].toDouble() else 0.0)
            lv[k] += (t - lv[k]) * (1 - exp(-dt / (if (t > lv[k]) 0.06 else 0.35)))
            sum += lv[k]
        }
        all = sum / 4
        // how fast the spectrum moves, now and lately: a strong change is the moment it starts moving SURGE times
        // faster than lately (and at least F_MIN)
        var surge = false
        if (dt > 0.0) {
            var fl = 0.0
            for (k in 0 until 4) { fl += max(0.0, lv[k] - pl[k]) / dt; pl[k] = lv[k] }
            fNow += (fl - fNow) * (1 - exp(-dt / T_FF)); fLate += (fl - fLate) * (1 - exp(-dt / T_FS))
            val h = on && fNow > SURGE * fLate && fNow > F_MIN
            surge = h && !hot; hot = h
        }
        val go = min(1.0, all * GO)
        val b = ear.beats; val beat = beatsSeen >= 0 && b != beatsSeen && on; beatsSeen = b
        // the hidden turn: the music's slow drift, and a twist of the phone, which dies away
        spinV += ((gz * GYRO + DRIFT * go) - spinV) * (1 - exp(-dt / 0.5)); spin += spinV * dt
        gz *= exp(-dt / 0.3)
        // a push toward or away: a soft spring on the inner ring
        pushV += (-36.0 * push - 9.0 * pushV + az * PUSH * 36.0) * dt; push = clamp(push + pushV * dt, -0.2, 0.2)
        az *= exp(-dt / 0.15)
        // the rune: a beat starts it tracing itself again, at the music's pace
        if (beat) { kick = 1.0; if (trace < 0.0) trace = 0.0 }
        kick *= exp(-dt / 0.22)
        if (trace >= 0.0) { trace += dt * (1.5 + 3.9 * go); if (trace >= 1.0) trace = -1.0 }
        // the pen: its speed, acceleration and jerk
        val pace = 0.35 + 1.65 * go
        val hi = (lv[2] + lv[3]) / 2
        aim = pace
        if (v < 0.0) { v = pace; acc = 0.0; lowS = lv[0]; hiS = hi; dHiS = 0.0 }
        if (beat) beatLeft = BEAT_T
        var dp = 0.0
        if (dt > 0.0) {
            val n = max(1, ceil(dt / SUB - 1e-9).toInt()); val h = dt / n
            val kl = 1 - exp(-h / T_LOW); val kh = 1 - exp(-h / T_HI); val ka = 1 - exp(-h * W1)
            for (i in 0 until n) {
                val dLow = (lv[0] - lowS) / T_LOW; lowS += (lv[0] - lowS) * kl
                val dHi = (hi - hiS) / T_HI; hiS += (hi - hiS) * kh
                val ddHi = (dHi - dHiS) / T_HI; dHiS += (dHi - dHiS) * kh
                var j = clamp(K_J * ddHi, -J_MAX, J_MAX)
                if (beatLeft > 0.0) { val u = min(h, beatLeft); j += BEAT_A / BEAT_T * (u / h); beatLeft -= u }
                acc += (W2 * (pace - v) + K_A * dLow + j / W1 - acc) * ka
                v += acc * h
                if (v < FLOOR * pace) { v = FLOOR * pace; if (acc < 0.0) acc = 0.0 }
                if (v > CAP) { v = CAP; if (acc > 0.0) acc = 0.0 }
                dp += h * RATE * v
            }
            head += (HEAD * exp(-HEAD_K * tanh(acc / HEAD_A)) - head) * (1 - exp(-dt / 0.05))
        }
        when (phase) {
            0 -> {
                if (lit[start] == 0L) lit[start] = now
                p += dp
                while (p >= 1.0 && e < edges.size) { val w = edges[e][1]; if (lit[w] == 0L) lit[w] = now; e++; p -= 1.0 }
                if (e >= edges.size) { p = 0.0; phase = 1; held = 0.0 }
            }
            1 -> {   // whole: it stands at least HOLD_MIN, then turns back at the next strong change, or at cap
                held += dt
                if (held >= cap || (surge && held >= HOLD_MIN)) {
                    capped = if (held >= cap) capped + 1 else 0
                    cap = max(HOLD_LOW, HOLD_MAX - capped)
                    phase = 2; p = 0.0
                }
            }
            else -> {   // back the way it came, BACK times as fast as it drew
                p += dt * RATE * pace * BACK + (if (beat) KICK else 0.0)
                while (p >= 1.0 && e > 0) {
                    e--; p -= 1.0
                    val w = edges[e][1]; var kept = false
                    for (i in 0 until e) if (edges[i][1] == w) { kept = true; break }
                    if (!kept) lit[w] = 0L
                }
                if (e == 0) fresh(start + STEP)
            }
        }
    }

    /** Where every corner stands on the glass and how deep, from the large ball's lean (each -1 to 1), the most lean
     *  drawn in degrees, the heading in degrees, and the large sphere's radius. */
    fun place(leanX: Double, leanY: Double, leanMax: Double, heading: Double, DR: Double) {
        val x = leanX; val y = -leanY; val m = hypot(x, y)
        val th = leanMax * PI / 180 * min(1.0, m)
        val k = if (m > 1e-6) sin(th) / m else 0.0
        val cs = if (m > 1e-6) cos(th) else 1.0
        val q = if (m > 1e-6) (1 - cs) / (m * m) else 0.0
        val p0 = 1 - q * x * x; val p1 = -q * x * y; val p2 = 1 - q * y * y   // the lean alone
        val phi = (if (Tuning.now["listen.heading"] == 1.0) heading * PI / 180 else 0.0) + spin
        val cp = cos(phi); val sp = sin(phi)
        val rin = RING * (1 + SWELL * lv[0] + push)
        val zed = ZED * (1 + LIFT * lv[1])
        for (c in 0 until Q4.N) {
            val z = zed * (Q4.qx[c] * cp + Q4.qy[c] * sp)   // the corner's place along the hidden direction now facing us
            if (Q4.outer[c]) {
                val sx = RING * Q4.px[c]; val sy = -RING * Q4.py[c]
                X[c] = 500 + sx; Y[c] = 500 + sy
                D[c] = clamp(1.4 * (z * cs - k * (sx * x + sy * y)) / DR, -1.0, 1.0)
            } else {
                val sx = rin * Q4.px[c]; val sy = -rin * Q4.py[c]
                X[c] = 500 + p0 * sx + p1 * sy + z * k * x
                Y[c] = 500 + p1 * sx + p2 * sy + z * k * y
                D[c] = clamp(1.4 * (z * cs - k * (sx * x + sy * y)) / DR, -1.0, 1.0)
            }
        }
    }

    /** How much of edge i is drawn, 0 to 1. */
    fun share(i: Int): Double = when (phase) {
        0 -> if (i < e) 1.0 else if (i == e) clamp(p, 0.0, 1.0) else 0.0
        1 -> 1.0
        else -> if (i < e - 1) 1.0 else if (i == e - 1) clamp(1 - p, 0.0, 1.0) else 0.0
    }
}
