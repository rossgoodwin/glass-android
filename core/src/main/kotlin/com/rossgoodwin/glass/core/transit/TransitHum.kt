package com.rossgoodwin.glass.core.transit

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * The engine hum: a tone worked out here sample by sample, with a switch of its own. It is not music: no recording,
 * no sample, no piece of anyone's, nothing made ahead of time. From TransitHum.swift.
 *
 * What it sounds like follows the flight:
 *   holding, crashed   silence. At a crash the level falls away in about 30 ms, so it stops dead without a click.
 *   under way          a low drone. Its fundamental rises from 40 Hz at rest to 76 Hz at the craft's limit, and its
 *                      level rises with the speed from a quiet idle. Eight sine partials on the first six harmonics,
 *                      some a fraction of a hertz off true, so they beat slowly against each other. A phone's speaker
 *                      gives little below 150 Hz, so the harmonics carry it there.
 *   speeding up        a faint layer of noise between about 200 and 900 Hz, the "air", scaled by the acceleration.
 *   turning            the side away from the turn falls by up to 30%, a slight lean.
 *
 * Every figure that changes reaches its new value through a ramp, so no change clicks. The loudest sample this can
 * make is `Hum.peak`, by the sum of its parts, and a clamp at `Hum.ceiling` stands behind that. The same inputs give
 * the same samples: the noise is a counted sequence.
 *
 * The app calls `render` from the sound's own thread and hands the craft's figures in from the frame.
 */
class Hum(rate: Double) {
    /** What the hum follows, as of the last frame. */
    data class Input(
        /** The craft's speed as a part of its limit, 0 to 1. */
        val speed: Double = 0.0,
        /** How hard it is speeding up or slowing, as a part of the engine's most, 0 to 1. */
        val push: Double = 0.0,
        /** The turn, -1 (hard left) to 1 (hard right). */
        val turn: Double = 0.0,
        /** Under way. A craft holding, or one whose flight is over, makes no sound. */
        val running: Boolean = false,
        /** The flight is over: the level falls at once. */
        val cut: Boolean = false,
        /** The switch's level, 0 to 1: 1 as a rule, less while the microphone listens (`Hum.under`). */
        val level: Double = 1.0,
    )

    /** A partial: the harmonic, how far off true in Hz, and its share. The shares sum to 1. */
    data class Partial(val harmonic: Double, val off: Double, val share: Double)

    /** Two sides of sound. */
    class Sides(val left: FloatArray, val right: FloatArray)

    val rate: Double = max(8000.0, rate)
    /** Where the hum is headed. The app sets it each frame. */
    @Volatile var input: Input = Input()
    // where it is now
    private var level = 0.0
    private var speed = 0.0
    private var push = 0.0
    private var turn = 0.0
    private var gain = 1.0
    private val phase = DoubleArray(partials.size)
    private var seed = 0x2545_F491
    private var lowpass = 0.0
    private var highpass = 0.0

    /** True when nothing sounds and nothing is asked to. */
    val silent: Boolean get() = level < 1e-5 && !(input.running && input.level > 0)

    /**
     * The next `count` samples into both sides from `offset`, -1 to 1. Returns true when all of them are zero. It
     * allocates nothing, so the sound's own thread may call it.
     */
    fun render(left: FloatArray, right: FloatArray, count: Int, offset: Int = 0): Boolean {
        val input = this.input
        if (level < 1e-5 && !(input.running && input.level > 0)) {
            level = 0.0
            for (i in 0 until count) { left[offset + i] = 0f; right[offset + i] = 0f }
            return true
        }
        val dt = 1 / rate
        val want = if (input.running) loudness(input.speed) else 0.0
        val kUp = 1 - exp(-dt / rise); val kDown = 1 - exp(-dt / (if (input.cut) stop else fall))
        val kGlide = 1 - exp(-dt / glide); val kBreath = 1 - exp(-dt / breath); val kSway = 1 - exp(-dt / sway)
        val kGain = 1 - exp(-dt / fall)
        // the air's band: a low-pass at 900 Hz, then what a low-pass at 200 Hz leaves of it taken away
        val kLow = 1 - exp(-2 * Math.PI * 900 * dt); val kHigh = 1 - exp(-2 * Math.PI * 200 * dt)
        val wantPush = if (input.running) input.push else 0.0; val wantTurn = if (input.running) input.turn else 0.0
        val n = partials.size
        for (i in 0 until count) {
            level += (want - level) * (if (want > level) kUp else kDown)
            speed += (input.speed - speed) * kGlide
            push += (wantPush - push) * kBreath
            turn += (wantTurn - turn) * kSway
            gain += (input.level - gain) * kGain
            val f = pitch(speed)
            var tone = 0.0
            for (k in 0 until n) {
                var ph = phase[k] + 2 * Math.PI * (f * harmonics[k] + offs[k]) * dt
                if (ph > 2 * Math.PI) ph -= 2 * Math.PI
                phase[k] = ph
                tone += shares[k] * sin(ph)
            }
            seed = seed * 1_664_525 + 1_013_904_223          // 32 bits, wrapping
            val white = seed.toDouble() / 2_147_483_648.0
            lowpass += (white - lowpass) * kLow
            highpass += (lowpass - highpass) * kHigh
            // the band keeps about a third of the noise's size, so it is brought back up, and held inside its share
            val band = max(-1.0, min(1.0, (lowpass - highpass) * 2.2))
            val x = (tone * drone + band * air * push) * level * gain
            val y = max(-ceiling, min(ceiling, x))
            left[offset + i] = (y * (1 - max(0.0, turn) * 0.3)).toFloat()
            right[offset + i] = (y * (1 - max(0.0, -turn) * 0.3)).toFloat()
        }
        return false
    }

    /** The next `count` samples as arrays, for the tests and for a file to listen to. */
    fun render(count: Int): Sides {
        val l = FloatArray(count); val r = FloatArray(count)
        render(l, r, count)
        return Sides(l, r)
    }

    companion object {
        /** The fundamental at rest and at the limit, Hz. */
        const val low = 40.0
        const val high = 76.0
        /** The level under way with no speed, as a part of the level at the limit. */
        const val idle = 0.18
        /** The drone's and the air's most, as parts of full scale. Their sum is the loudest sample there can be. */
        const val drone = 0.16
        const val air = 0.03
        val peak: Double get() = drone + air
        /** The clamp behind the sum, which no sample reaches. */
        const val ceiling = 0.25
        /**
         * The level while the microphone listens: a quarter (12 dB down), so the phone's own speaker adds little to
         * what the microphone hears and the instruments move to the room.
         */
        const val under = 0.25
        /** The turn that counts as a full lean, radians a second. */
        const val fullTurn = 10.0 * Math.PI / 180
        /** The ramps, seconds: the level coming up, going down, and cut; the pitch; the air; the lean. */
        internal const val rise = 0.4
        internal const val fall = 0.15
        internal const val stop = 0.01
        internal const val glide = 0.25
        internal const val breath = 0.12
        internal const val sway = 0.15

        /** The partials: the harmonic, how far off true in Hz, and its share. The shares sum to 1. */
        val partials: List<Partial> = table()
        internal fun table(): List<Partial> {
            val raw = listOf(doubleArrayOf(1.0, 0.0, 0.50), doubleArrayOf(1.0, 0.37, 0.34), doubleArrayOf(2.0, -0.29, 0.42), doubleArrayOf(2.0, 0.53, 0.26),
                doubleArrayOf(3.0, 0.19, 0.30), doubleArrayOf(4.0, -0.41, 0.18), doubleArrayOf(5.0, 0.67, 0.11), doubleArrayOf(6.0, -0.23, 0.07))
            var sum = 0.0
            for (p in raw) sum += p[2]
            return raw.map { Partial(it[0], it[1], it[2] / sum) }
        }
        // the same table as plain arrays, for the sound's own thread
        private val harmonics = DoubleArray(partials.size) { partials[it].harmonic }
        private val offs = DoubleArray(partials.size) { partials[it].off }
        private val shares = DoubleArray(partials.size) { partials[it].share }

        /** The fundamental for a speed, Hz: gently up, most of the rise early. */
        fun pitch(speed: Double): Double = low + (high - low) * Math.pow(max(0.0, min(1.0, speed)), 0.7)
        /** The drone's level for a speed, 0 to 1, under way. */
        fun loudness(speed: Double): Double = idle + (1 - idle) * Math.pow(max(0.0, min(1.0, speed)), 0.6)

        /** What the hum follows, from the craft a moment ago and the craft now. */
        fun input(from: Craft, to: Craft, status: Status, level: Double = 1.0): Input {
            val lv = max(0.0, min(1.0, level))
            var running = false; var cut = false
            when (status) {
                Status.Flying -> running = true
                is Status.Held -> running = false
                is Status.Crashed, is Status.Spent -> { running = false; cut = true }
            }
            val i = Input(speed = max(0.0, min(1.0, to.speed / Transit.topSpeed)), running = running, cut = cut, level = lv)
            val dt = to.t - from.t
            if (!(running && dt > 1e-6 && dt < 5)) return i
            val push = max(0.0, min(1.0, abs(to.speed - from.speed) / dt / Envelope.thrust))
            // the nose's swing toward the craft's right, radians a second
            val swing = (to.nose - from.nose).dot(from.right) / dt
            return i.copy(push = push, turn = max(-1.0, min(1.0, swing / fullTurn)))
        }

        /** Two sides as a 16-bit WAV file's bytes, so a session can write the hum out and someone can listen to it. */
        fun wav(left: FloatArray, right: FloatArray, rate: Double): ByteArray {
            val n = min(left.size, right.size)
            val out = ByteArray(44 + n * 4)
            var at = 0
            fun u32(v: Int) { out[at++] = v.toByte(); out[at++] = (v shr 8).toByte(); out[at++] = (v shr 16).toByte(); out[at++] = (v shr 24).toByte() }
            fun u16(v: Int) { out[at++] = v.toByte(); out[at++] = (v shr 8).toByte() }
            fun text(s: String) { for (c in s) out[at++] = c.code.toByte() }
            val r = rate.toInt()
            text("RIFF"); u32(36 + n * 4); text("WAVEfmt "); u32(16); u16(1); u16(2)
            u32(r); u32(r * 4); u16(4); u16(16); text("data"); u32(n * 4)
            for (i in 0 until n) {
                u16(roundAway(max(-1f, min(1f, left[i])).toDouble() * 32767).toInt() and 0xFFFF)
                u16(roundAway(max(-1f, min(1f, right[i])).toDouble() * 32767).toInt() and 0xFFFF)
            }
            return out
        }
    }
}
