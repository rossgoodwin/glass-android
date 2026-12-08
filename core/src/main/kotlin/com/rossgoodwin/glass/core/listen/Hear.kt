package com.rossgoodwin.glass.core.listen

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** What the visualizer hears, apart from Android so a test can stand in for it. */
interface Sound {
    /** Listening now. */
    fun playing(): Boolean
    /** Four bands, low to high, each 0 to 1, as last heard. */
    fun levels(): FloatArray
    /** A count that goes up by one at each beat. */
    val beats: Int
}

/*
 * The sums that turn the microphone's sound into four figures and a beat, with nothing of Android's in them, so the
 * tests can feed them on any JVM. Ported from Glass for iOS (Hear.swift), figure for figure, and held to its answers
 * by HearTwinTest:
 *
 *   - four bands from one slice of the wave: a plain radix-2 transform under a Hann window, then each band's power as
 *     a share of a full-scale tone's, in dB;
 *   - a band's figure mixes how far it has just jumped (a beat) with how high it stands above the quietest it has
 *     been lately. That floor learns upward at FALL dB a second, and the ceiling stays fixed: nothing heard raises it;
 *   - a figure bends toward 1 above KNEE and never sits pinned there;
 *   - a sound that stays the same (a fan, a hum, the microphone's own hiss) shuts a gate, so it moves nothing;
 *   - sensitivity lowers the ceiling, takes a smaller jump for a beat and lets a smaller movement open the gate.
 *
 * The ceilings are a phone microphone's, and a guess: a song from a speaker across a room, read with no gain control.
 * docs/PLAN.md, "On hardware", has the check.
 */
class Hear(@JvmField var sens: Double = 0.5) {
    companion object {
        @JvmField val EDGE = doubleArrayOf(40.0, 160.0, 630.0, 2500.0, 10000.0)   // the bands' edges, Hz
        @JvmField val CEIL = doubleArrayOf(-36.0, -40.0, -46.0, -52.0)            // dB at the middle sensitivity: where music in a room tops out (a guess)
        const val CEIL_ALL = -32.0      // and the whole sound
        // The ceilings for the app's own songs, read from the file as it plays rather than through the air: a little
        // over where N. Hell's twelve pieces sit 95% of the time (-17, -22, -24, -30 and -16 dB, measured slice by slice).
        @JvmField val SONG_CEIL = doubleArrayOf(-14.0, -19.0, -21.0, -27.0)
        const val SONG_CEIL_ALL = -13.0
        @JvmField val W = doubleArrayOf(0.75, 0.5, 0.5, 0.7)                      // the jump's share of each band's figure
        const val QUIET = -100.0        // dB: a band at or under this is silence
        const val FALL = 4.0            // dB a second: how fast the quietest (and loudest) heard lately is forgotten
        const val SPAN_MIN = 12.0       // a band's level is read across at least this many dB
        const val MARGIN = 2.0          // a jump counts from this far above the last BACK captures
        const val RING = 0.2            // seconds a jump rings off over
        const val BACK = 6              // captures a jump is measured against (0.3 s at twenty a second)
        const val KNEE = 0.6
        const val BEAT = 0.3            // the low band's jump, as a share of a full one, that counts as a beat
        const val GAP = 0.22            // seconds between beats at the least
        const val ANY = 0.5             // any other band's jump that counts when the low band has gone quiet
        const val WAIT = 1.0            // for this long
        const val NEAR_UNDER = 40.0     // the gate shuts for anything more than this many dB under the ceiling
        const val NEAR_RAMP = 8.0       // over a ramp of this many
        const val STILL_RAMP = 4.0      // the gate opens as the sound moves by `still` to `still` + this many dB
        const val OPEN = 0.3            // a gate this far open passes the figures whole
        const val NOTHING = -120.0      // dB: what a slice that can't be read gives

        @JvmStatic fun lift(x: Double): Double = if (x <= KNEE) x else KNEE + (1 - KNEE) * (1 - exp(-(x - KNEE) / (1 - KNEE)))

        /** A power spectrum (|X|² of a Hann-windowed transform, bins 0 to n/2 - 1) into four bands in dB. rate: Hz. */
        @JvmStatic fun bands(power: DoubleArray, n: Int, rate: Double): DoubleArray {
            val hz = rate / n; val full = n.toDouble() * n / 4
            val sum = DoubleArray(4)
            for (k in 1 until min(power.size, n / 2)) {
                val f = k * hz
                if (f < EDGE[0] || f >= EDGE[4]) continue
                val b = if (f < EDGE[1]) 0 else if (f < EDGE[2]) 1 else if (f < EDGE[3]) 2 else 3
                sum[b] += power[k] / full
            }
            for (b in 0 until 4) sum[b] = 10 * log10(sum[b] + 1e-12)
            return sum
        }

        /** One slice of the wave (-1 to 1, a power of two long, at least 64) into four bands in dB: a plain radix-2
         *  transform under a Hann window. rate: Hz. */
        @JvmStatic fun decibels(wave: FloatArray, rate: Double): DoubleArray {
            val n = wave.size
            if (n < 64 || n and (n - 1) != 0) return DoubleArray(4) { NOTHING }
            val re = DoubleArray(n); val im = DoubleArray(n)
            for (i in 0 until n) re[i] = wave[i].toDouble() * (0.5 - 0.5 * cos(2 * Math.PI * i / (n - 1)))
            // the samples into bit-reversed order, then joined up two at a time, four, eight...
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
                j = j xor bit
                if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
            }
            var len = 2
            while (len <= n) {
                val ang = -2 * Math.PI / len; val wr = cos(ang); val wi = sin(ang)
                var i = 0
                while (i < n) {
                    var cr = 1.0; var ci = 0.0
                    for (k in 0 until len / 2) {
                        val a = i + k; val b = a + len / 2
                        val xr = re[b] * cr - im[b] * ci; val xi = re[b] * ci + im[b] * cr
                        re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi
                        val t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t
                    }
                    i += len
                }
                len = len shl 1
            }
            val power = DoubleArray(n / 2) { re[it] * re[it] + im[it] * im[it] }
            return bands(power, n, rate)
        }

        private fun clamp(v: Double) = if (v < 0) 0.0 else if (v > 1) 1.0 else v
    }

    /** Where the sound tops out, by band and whole: a microphone's (the default) or a song's played in the app. */
    var ceil: DoubleArray = CEIL; private set
    var ceilAll = CEIL_ALL; private set
    /** Whether a steady sound shuts the gate (the microphone's room), or only silence does (a song's). */
    var steady = true; private set
    /** The ceilings for a song played inside the app, or for the microphone. A song's figures skip the gate's
     *  steadiness test: the app knows it's music, and a piece that holds one texture read as a fan to it and stood
     *  the graph still most of the way through. Silence still shuts it. */
    fun song(on: Boolean) { ceil = if (on) SONG_CEIL else CEIL; ceilAll = if (on) SONG_CEIL_ALL else CEIL_ALL; steady = !on }

    // sensitivity, 0 to 1: the boost, the ceiling's shift, a full jump, the gate's opening
    private val boost: Double get() = 0.6 + 2 * sens
    private val shift: Double get() = 12 - 24 * sens
    private val top: Double get() = 14 - 6 * sens
    private val still: Double get() = max(1.5, 5 - 4 * sens)

    private var n = 0
    private val lo = DoubleArray(4); private val hi = DoubleArray(4); private val sm = DoubleArray(4); private val ring = DoubleArray(4)
    private var alo = 0.0; private var ahi = 0.0; private var asm = 0.0
    private val past = Array(4) { DoubleArray(BACK) }; private var held = 0
    private var t = 0.0; private var beatAt = -9.0; private var was = 0.0; private var wasAny = 0.0
    private val d = DoubleArray(4)
    /** The four figures, 0 to 1, as of the last step. */
    @JvmField val out = DoubleArray(4)
    /** How far the gate stands open, 0 to 1, as of the last step. */
    @JvmField var gate = 0.0
    /** True when the last step was a beat. */
    @JvmField var beat = false

    fun reset() {
        n = 0; held = 0; t = 0.0; beatAt = -9.0; was = 0.0; wasAny = 0.0; beat = false; gate = 0.0
        for (j in 0 until 4) { ring[j] = 0.0; out[j] = 0.0 }
    }

    /** d0: the four bands in dB. dt: seconds since the last slice. Gives the four figures, 0 to 1. */
    fun step(d0: DoubleArray, dt: Double): DoubleArray {
        var pw = 0.0
        for (j in 0 until 4) { d[j] = if (d0[j] > -200) d0[j] else -200.0; pw += 10.0.pow(d[j] / 10) }
        val all = 10 * log10(pw + 1e-20)
        val k = 1 - exp(-dt / 0.1); t += dt; beat = false
        if (n == 0) { for (j in 0 until 4) { lo[j] = d[j]; hi[j] = d[j]; sm[j] = d[j] }; alo = all; ahi = all; asm = all }
        n++
        asm += (all - asm) * k; ahi = max(asm, ahi - FALL * dt); alo = min(asm, alo + FALL * dt)
        var span = ahi - alo
        for (j in 0 until 4) {
            sm[j] += (d[j] - sm[j]) * k
            hi[j] = max(sm[j], hi[j] - FALL * dt); lo[j] = min(sm[j], lo[j] + FALL * dt)
            if (j > 0) span = max(span, hi[j] - lo[j])   // the low band has too few frequencies to tell a noise from a beat
        }
        gate = (if (steady) clamp((span - still) / STILL_RAMP) else 1.0) * clamp((all - (ceilAll + shift - NEAR_UNDER)) / NEAR_RAMP)
        val pass = clamp(gate / OPEN)
        var any = 0.0
        for (j in 0 until 4) {
            var sum = 0.0; for (i in 0 until held) sum += past[j][i]
            val jump = if (held > 0) max(0.0, d[j] - sum / held - MARGIN) else 0.0
            val hit = min(1.0, jump / top) * pass
            ring[j] = max(hit, ring[j] * exp(-dt / RING))
            val level = clamp((d[j] - lo[j]) / max(SPAN_MIN, ceil[j] + shift - lo[j]))
            out[j] = if (d[j] <= QUIET) 0.0 else lift((W[j] * ring[j] + (1 - W[j]) * level) * boost) * pass
            if (j == 0) {
                if (hit >= BEAT && was < BEAT && t - beatAt > GAP) { beat = true; beatAt = t }
                was = hit
            } else any = max(any, hit)
        }
        if (!beat && any >= ANY && wasAny < ANY && t - beatAt > WAIT) { beat = true; beatAt = t }
        wasAny = any
        // the captures a jump is measured against, oldest out
        for (j in 0 until 4) { val p = past[j]; if (held < BACK) p[held] = d[j] else { for (i in 1 until BACK) p[i - 1] = p[i]; p[BACK - 1] = d[j] } }
        if (held < BACK) held++
        return out
    }
}

/*
 * Samples in, slices out: the last SLICE samples of the wave, read PER_SECOND times a second into Hear's sums. It
 * takes the microphone's samples, or a song's as the app plays it, the same way. It
 * holds SLICE samples and no more, each overwritten by the next; stop() wipes them, so nothing heard outlives the
 * listening. One thread feeds it; any thread may read levels().
 */
class Slices(sens: Double = 0.5) {
    companion object {
        const val SLICE = 1024
        const val PER_SECOND = 20.0
    }
    private val hear = Hear(sens)
    private val ring = FloatArray(SLICE); private val wave = FloatArray(SLICE)
    private var filled = 0; private var since = 0
    private val lock = Any()
    private val out = FloatArray(4); private var gateNow = 0f; private var count = 0
    /** How many slices have gone through the sums since start(). */
    @Volatile var slices = 0; private set

    /** song: the samples are a song's played in the app (its ceilings, the gate on silence only), not the microphone's. */
    fun start(sens: Double, song: Boolean = false) { hear.sens = sens; hear.song(song); hear.reset(); wipe() }
    fun stop() { hear.reset(); wipe() }
    private fun wipe() {
        ring.fill(0f); wave.fill(0f); filled = 0; since = 0; slices = 0
        synchronized(lock) { out.fill(0f); gateNow = 0f }
    }

    /** n samples from x (-1 to 1), at rate Hz. */
    fun feed(x: FloatArray, n: Int, rate: Double) {
        val hop = max(1, (rate / PER_SECOND).toInt())
        for (i in 0 until n) {
            ring[filled % SLICE] = x[i]; filled++; since++
            if (filled >= SLICE && since >= hop) {
                val dt = since / rate; since = 0
                val at = filled % SLICE
                for (k in 0 until SLICE) wave[k] = ring[(at + k) % SLICE]
                val o = hear.step(Hear.decibels(wave, rate), min(0.25, max(0.02, dt)))
                synchronized(lock) {
                    for (j in 0 until 4) out[j] = o[j].toFloat()
                    gateNow = hear.gate.toFloat(); if (hear.beat) count++
                }
                slices++
            }
        }
        if (filled > 1 shl 30) filled = SLICE + filled % SLICE
    }

    /** The four figures into `to`. */
    fun levels(to: FloatArray) { synchronized(lock) { for (j in 0 until 4) to[j] = out[j] } }
    val gate: Float get() = synchronized(lock) { gateNow }
    val beats: Int get() = synchronized(lock) { count }
}
