package com.rossgoodwin.glass.core.listen

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The ear's sums (Hear), as Glass for iOS tests them. */
class HearTest {
    private fun sine(hz: Double, amp: Double, n: Int = 1024, rate: Double = 48000.0) =
        FloatArray(n) { (amp * sin(2 * Math.PI * hz * it / rate)).toFloat() }

    @Test fun aFullScaleToneReadsInItsOwnBand() {
        val d = Hear.decibels(sine(1000.0, 1.0), 48000.0)
        // 3/8 of a full one's power, summed over the Hann window's bins
        assertEquals(10 * log10(3.0 / 8), d[2], 0.05)
        assertTrue(d[0] < d[2] - 30); assertTrue(d[3] < d[2] - 20)
        val lo = Hear.decibels(sine(80.0, 0.01), 48000.0)
        assertEquals(10 * log10(3.0 / 8) - 40, lo[0], 0.5, "40 dB down for a hundredth the amplitude")
        assertContentEquals(doubleArrayOf(-120.0, -120.0, -120.0, -120.0), Hear.decibels(FloatArray(100), 48000.0), "not a power of two: nothing")
    }

    @Test fun silenceMovesNothing() {
        val h = Hear()
        repeat(100) { assertContentEquals(DoubleArray(4), h.step(doubleArrayOf(-130.0, -130.0, -130.0, -130.0), 0.05)) }
        assertFalse(h.beat)
    }

    /** A fan, a hum: a sound that stays the same, however loud, shuts the gate and moves nothing. */
    @Test fun aSteadySoundShutsTheGate() {
        val h = Hear(); var beats = 0; var last = DoubleArray(4)
        for (i in 0 until 200) {   // ten seconds of a steady hum just under the ceiling, a hair of jitter
            val j = (i % 3) * 0.2
            last = h.step(doubleArrayOf(-40 + j, -44 + j, -50 + j, -56 + j), 0.05)
            if (h.beat) beats++
        }
        assertEquals(0, beats)
        assertTrue(last.max() < 0.05, "the hum moves nothing")
        assertTrue(h.gate < 0.1)
    }

    /** Music in a room: a kick twice a second over a bed, the highs moving. It moves the figures without pinning
     *  them, and the kicks count as beats. */
    @Test fun musicMovesTheFiguresAndBeats() {
        val h = Hear(); var beats = 0; val peak = DoubleArray(4); var sum = 0.0; var n = 0
        for (i in 0 until 400) {   // twenty seconds at twenty slices a second
            val t = i * 0.05; val kick = t % 0.5 < 0.1
            val hats = sin(t * 7) * 4
            val o = h.step(doubleArrayOf(if (kick) -36.0 else -52.0, if (kick) -44.0 else -50.0, -52 + hats, -58 + hats), 0.05)
            if (h.beat) beats++
            if (i > 100) { for (j in 0 until 4) peak[j] = maxOf(peak[j], o[j]); sum += o.sum() / 4; n++ }
        }
        assertTrue(beats > 25, "most of the forty kicks count: $beats")
        assertTrue(peak[0] > 0.5)
        assertTrue(peak.max() < 1, "bent toward 1 above the knee, never pinned there")
        assertTrue(sum / n > 0.1)
        assertTrue(h.gate > 0.3)
    }

    @Test fun sensitivityLowersTheCeiling() {
        fun mean(s: Double): Double {
            val h = Hear(s); var m = 0.0
            for (i in 0 until 300) {
                val t = i * 0.05; val kick = t % 0.5 < 0.1
                val o = h.step(doubleArrayOf(if (kick) -46.0 else -60.0, if (kick) -52.0 else -58.0, -62 + sin(t * 7) * 4, -68 + sin(t * 5) * 4), 0.05)
                if (i > 100) m += o.sum()
            }
            return m
        }
        assertTrue(mean(0.9) > mean(0.5)); assertTrue(mean(0.5) > mean(0.1))
    }

    /** A song held on one texture still opens the gate (the microphone's room would shut it); silence still shuts it,
     *  and the songs' ceilings sit above the microphone's. */
    @Test fun aSongsSteadyTextureStillMovesTheGraph() {
        val room = Hear(); val song = Hear(); song.song(true)
        assertTrue(room.steady); assertFalse(song.steady)
        for (j in 0 until 4) assertTrue(Hear.SONG_CEIL[j] > Hear.CEIL[j])
        assertTrue(Hear.SONG_CEIL_ALL > Hear.CEIL_ALL)
        var r = DoubleArray(4)
        for (i in 0 until 200) {   // ten seconds of one texture at a song's level, a hair of jitter
            val j = (i % 3) * 0.2; val d = doubleArrayOf(-22 + j, -26 + j, -28 + j, -34 + j)
            r = room.step(d, 0.05); song.step(d, 0.05)
        }
        assertTrue(room.gate < 0.1, "the room's ear takes it for a fan")
        assertTrue(song.gate > 0.9, "the song's ear knows it's music")
        assertTrue(r.max() < 0.05)
        song.song(false)
        assertTrue(song.steady); assertContentEquals(Hear.CEIL, song.ceil)
        val quiet = Hear(); quiet.song(true)
        repeat(100) { assertContentEquals(DoubleArray(4), quiet.step(doubleArrayOf(-130.0, -130.0, -130.0, -130.0), 0.05)) }
    }

    @Test fun theKneeNeverReachesOne() {
        assertEquals(0.3, Hear.lift(0.3), 1e-12)
        assertTrue(Hear.lift(1.6) < 1.0); assertTrue(Hear.lift(1.6) > Hear.lift(1.2))
    }
}

/*
 * Hear against its original: twins/hear.json holds what the Swift Hear of Glass for iOS answers for the same made-up
 * captures (whole numbers, so both sides build them bit for bit): the four bands in dB, the four figures, the gate and
 * the beat, capture by capture, at three sensitivities, for a sound that stays the same, and with a song's ceilings. If the two drift apart,
 * this fails. docs/PORT.md says how the file was written.
 */
class HearTwinTest {
    /** A bass square wave that swells on a kick, a middle one, and noise on top, about as loud as a room. */
    private fun made(i: Int, still: Boolean, scale: Double): FloatArray {
        var x = i * 7919 + 17
        fun next(): Int { x = (x * 1103515245 + 12345) and 0x7fffffff; return ((x shr 8) % 201) - 100 }
        val kick = i % 10 < 2
        val ab = if (still) 60 else if (kick) 90 else 30; val am = if (still) 12 else if (kick) 20 else 12
        val ah = if (still) 0 else if (i % 5 == 0) 8 else 3
        return FloatArray(1024) { n ->
            val v = (if ((n shr 8) and 1 != 0) ab else -ab) + (if ((n / 24) and 1 != 0) am else -am) + ah * next() / 100
            (v / scale).toFloat()
        }
    }

    private val twin = JSONObject(javaClass.getResource("/twins/hear.json")!!.readText())

    @Test fun everyCaptureAnswersAsTheOriginalDoes() {
        val runs = twin.getJSONArray("runs")
        assertEquals(6, runs.length())
        for (r in 0 until runs.length()) {
            val run = runs.getJSONObject(r); val name = run.getString("name")
            val h = Hear(run.getDouble("sens")); val still = run.getBoolean("still"); val scale = run.getDouble("scale")
            h.song(run.getBoolean("song"))
            val rows = run.getJSONArray("rows"); var beats = 0
            assertEquals(240, rows.length())
            for (i in 0 until rows.length()) {
                val want = rows.getJSONArray(i)
                val d = Hear.decibels(made(i, still, scale), 48000.0)
                val o = h.step(d, 0.05)
                for (j in 0 until 4) {
                    assertTrue(abs(want.getDouble(j) - d[j]) < 1e-7, "$name, capture $i, band $j in dB: ${want.getDouble(j)} against ${d[j]}")
                    assertTrue(abs(want.getDouble(4 + j) - o[j]) < 1e-8, "$name, capture $i, figure $j: ${want.getDouble(4 + j)} against ${o[j]}")
                    assertTrue(o[j] in 0.0..1.0)
                }
                assertTrue(abs(want.getDouble(8) - h.gate) < 1e-8, "$name, capture $i, the gate")
                assertEquals(want.getInt(9) == 1, h.beat, "$name, capture $i, the beat")
                if (h.beat) beats++
            }
            if (still) assertEquals(0, beats, "a sound that stays the same never beats") else assertEquals(23, beats, "$name: a beat for nearly every kick")
        }
    }

    @Test fun theKneeIsTheOriginals() {
        val lifts = twin.getJSONArray("lift")
        for (i in 0 until lifts.length()) assertEquals(lifts.getDouble(i), Hear.lift(i * 0.125), 1e-11)
    }
}

/** Samples in, slices out (Slices): twenty a second from the last 1,024 samples, and nothing kept past stop(). */
class SlicesTest {
    private fun song(from: Int, n: Int, rate: Double) = FloatArray(n) { k ->
        val t = (from + k) / rate; val kb = t % 0.5
        (0.05 * Math.exp(-kb / 0.09) * sin(2 * Math.PI * 70 * kb) + 0.004 * sin(2 * Math.PI * 1200 * t) * (1 + sin(2 * Math.PI * 3 * t))).toFloat()
    }

    @Test fun twentySlicesASecondHoweverTheSamplesArrive() {
        for (chunk in intArrayOf(160, 480, 1024, 4096)) {
            val s = Slices(); s.start(0.5); var at = 0
            while (at < 48000 * 4) { s.feed(song(at, chunk, 48000.0), chunk, 48000.0); at += chunk }
            assertTrue(abs(s.slices - 80) <= 2, "chunks of $chunk: ${s.slices} slices in four seconds")
            assertTrue(s.beats >= 4, "the kicks count: ${s.beats}")
        }
    }

    @Test fun nothingOutlivesStop() {
        val s = Slices(); s.start(0.5); var at = 0; val L = FloatArray(4); var peak = 0f
        while (at < 48000 * 3) { s.feed(song(at, 480, 48000.0), 480, 48000.0); at += 480; s.levels(L); peak = maxOf(peak, L.max()) }
        assertTrue(peak > 0.2f, "the song moved the figures: $peak")
        s.stop(); s.levels(L)
        assertContentEquals(FloatArray(4), L); assertEquals(0f, s.gate); assertEquals(0, s.slices)
        for (f in Slices::class.java.declaredFields) {
            if (f.type != FloatArray::class.java) continue
            f.isAccessible = true
            assertTrue((f.get(s) as FloatArray).all { it == 0f }, "${f.name} is wiped")
        }
    }

    @Test fun aRateOfFortyFourOneWorksToo() {
        val s = Slices(); s.start(0.5); var at = 0
        while (at < 44100 * 2) { s.feed(song(at, 441, 44100.0), 441, 44100.0); at += 441 }
        assertTrue(abs(s.slices - 40) <= 2)
    }
}
