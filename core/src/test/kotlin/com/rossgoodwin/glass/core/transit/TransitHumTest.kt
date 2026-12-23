package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Look
import com.rossgoodwin.glass.core.draw.Pict
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The engine hum (TransitHum.kt) and the display moving to the radio (TransitDance.kt). With TRANSIT_HUM set to a
// file's path, a spool from rest to the limit and a hold are written there as a WAV to listen to. From
// TransitHumTests.swift. (That file's test of the declaration's row needs the app's declaration and its words.)
class TransitHumTest {
    private val rate = 48_000.0

    /** A spool from rest to the limit in the engine's own 30 seconds, sped up `quick` times, then steady. */
    private fun spool(seconds: Double, quick: Double = 1.0, steady: Double = 0.0): Hum.Sides {
        val hum = Hum(rate)
        val n = (rate * (1.0 / 60)).toInt()
        var l = FloatArray(0); var r = FloatArray(0)
        val step = 1.0 / 60
        var t = 0.0
        while (t < seconds + steady) {
            val speed = min(1.0, t * quick / Envelope.spool)
            hum.input = Hum.Input(running = true, speed = speed, push = if (speed < 1) min(1.0, quick) else 0.0)
            val part = hum.render(n)
            l += part.left; r += part.right
            t += step
        }
        return Hum.Sides(l, r)
    }

    /** The run the click test makes: a fast spool, hard turns, the level dropped for the microphone, a crash, a start again. */
    private fun hardRun(): Hum.Sides {
        val hum = Hum(rate)
        val l = FloatArray(600 * 800); val r = FloatArray(600 * 800)
        for (k in 0 until 600) {
            val t = k.toDouble() / 60
            hum.input = Hum.Input(
                running = !(t >= 5 && t < 6), cut = t >= 5 && t < 6, speed = min(1.0, t / 3), push = if (t < 3) 1.0 else 0.0,
                turn = if (k / 30 % 3 == 0) 1.0 else if (k / 30 % 3 == 1) -1.0 else 0.0, level = if (t >= 7 && t < 8) Hum.under else 1.0)
            hum.render(l, r, 800, k * 800)
        }
        return Hum.Sides(l, r)
    }

    @Test fun silentAtRest() {
        val hum = Hum(rate)
        val a = hum.render(4800)
        assertTrue(a.left.all { it == 0f } && a.right.all { it == 0f }, "a craft holding makes no sound")
        assertTrue(hum.silent)
        // holding at speed is still holding, and a switch at nothing is silence under way
        hum.input = hum.input.copy(speed = 1.0); assertTrue(hum.render(480).left.all { it == 0f })
        hum.input = hum.input.copy(running = true, level = 0.0)
        assertTrue(hum.render(480).left.all { it == 0f })
    }

    @Test fun itSpoolsUpWithTheSpeed() {
        assertEquals(40.0, Hum.pitch(0.0)); assertEquals(76.0, Hum.pitch(1.0))
        assertEquals(76.0, Hum.pitch(5.0)); assertEquals(40.0, Hum.pitch(-1.0))
        for (k in 0 until 10) assertTrue(Hum.pitch(k.toDouble() / 10) < Hum.pitch((k + 1).toDouble() / 10))
        assertEquals(Hum.idle, Hum.loudness(0.0)); assertEquals(1.0, Hum.loudness(1.0))
        assertEquals(1.0, Hum.partials.fold(0.0) { a, p -> a + p.share }, 1e-12)
        // louder at the limit than at idle, by what is heard: the mean square of a second of each
        fun power(speed: Double): Double {
            val hum = Hum(rate)
            hum.input = hum.input.copy(running = true, speed = speed)
            hum.render(rate.toInt() * 3)
            val x = hum.render(rate.toInt()).left
            return x.fold(0.0) { a, v -> a + v.toDouble() * v.toDouble() } / x.size.toDouble()
        }
        val idle = power(0.0); val top = power(1.0)
        assertTrue(idle > 0)
        assertTrue(top > idle * 10)
    }

    @Test fun noClicksNoClippingNoOffset() {
        // the hardest run there is: a spool ten times the engine's own, a hard turn each way, the switch's level
        // dropped for the microphone, a crash at the limit, and a start again
        val run = hardRun(); val l = run.left; val r = run.right
        var most = 0.0; var step = 0.0; var sum = 0.0
        for (side in listOf(l, r)) {
            for (i in side.indices) {
                most = max(most, abs(side[i].toDouble()))
                if (i > 0) step = max(step, abs(side[i].toDouble() - side[i - 1].toDouble()))
                sum += side[i].toDouble()
            }
        }
        assertTrue(most <= Hum.peak, "the loudest sample is the sum of the parts")
        assertTrue(Hum.peak < Hum.ceiling); assertTrue(Hum.ceiling < 0.3, "well under full scale")
        // the steepest a sample may follow another: the highest partial at full level, and the air's band
        val steepest = 2 * Math.PI * (76 * 6 + 1) / rate * Hum.drone + 2 * Hum.air * 0.2
        assertTrue(step < steepest * 1.5, "no sample jumps from the last: no click")
        assertTrue(abs(sum / (l.size * 2).toDouble()) < 1e-3, "no offset")
        // the crash at 5 s: silent 60 ms later, having been sounding before it
        val at = 5 * 48_000
        assertTrue(((at - 4800) until at).maxOf { abs(l[it]) } > 0.02f)
        assertTrue(((at + 2880) until (at + 4800)).maxOf { abs(l[it]) } < 0.001f, "a crash stops it dead")
    }

    @Test fun theSameInputsGiveTheSameSamples() {
        val a = spool(1.0, quick = 20.0); val b = spool(1.0, quick = 20.0)
        assertTrue(a.left.contentEquals(b.left)); assertTrue(a.right.contentEquals(b.right))
        assertTrue(a.left.size == 60 * 800 || a.left.size == 61 * 800)
    }

    @Test fun aTurnLeansAndTheMicrophoneLevelIsLower() {
        fun sides(turn: Double, level: Double): Pair<Double, Double> {
            val hum = Hum(rate)
            hum.input = hum.input.copy(running = true, speed = 0.5, turn = turn, level = level)
            hum.render(96_000)
            val x = hum.render(48_000)
            fun rms(v: FloatArray): Double = sqrt(v.fold(0.0) { a, s -> a + s.toDouble() * s.toDouble() } / v.size.toDouble())
            return rms(x.left) to rms(x.right)
        }
        val straight = sides(0.0, 1.0); val right = sides(1.0, 1.0); val left = sides(-1.0, 1.0)
        assertEquals(straight.second, straight.first, 1e-9)
        assertEquals(0.7, right.first / right.second, 0.01, "a right turn leans right")
        assertEquals(0.7, left.second / left.first, 0.01)
        assertEquals(Hum.under, sides(0.0, Hum.under).first / straight.first, 0.01)
    }

    @Test fun theInputComesFromTheCraft() {
        val a = Craft(100.0, V.zero, V(1.0, 0.0, 0.0), V(0.0, 0.0, 1.0), own = 0.0)
        a.speed = 0.0
        val b = a.copy()
        b.t = 100.5; b.speed = Envelope.thrust * 0.25      // half the engine's most
        b.nose = (a.nose + a.right * (Hum.fullTurn * 0.5 * 0.5)).unit()
        val i = Hum.input(a, b, Status.Flying)
        assertTrue(i.running); assertFalse(i.cut)
        assertEquals(0.5, i.push, 1e-9)
        assertEquals(0.5, i.turn, 0.01)
        assertEquals(b.speed / Transit.topSpeed, i.speed, 1e-12)
        val held = Hum.input(a, b, Status.Held(Body.earth, V.zero))
        assertFalse(held.running); assertEquals(0.0, held.push)
        val over = Hum.input(a, b, Status.Crashed(Body.moon), level = 3.0)
        assertTrue(over.cut && !over.running); assertEquals(1.0, over.level)
    }

    @Test fun theWavIsAWav() {
        val w = Hum.wav(floatArrayOf(0f, 0.5f, -1f), floatArrayOf(0f, -0.5f, 1f), 48_000.0)
        assertEquals(44 + 12, w.size)
        assertEquals("RIFF", String(w, 0, 4, Charsets.UTF_8))
        assertEquals("WAVEfmt ", String(w, 8, 8, Charsets.UTF_8))
        assertEquals(listOf(0x01, 0x80, 0xFF, 0x7F), (52 until 56).map { w[it].toInt() and 0xFF })
    }

    @Test fun writeTheHumWhenAsked() {
        val path = System.getenv("TRANSIT_HUM")
        if (path.isNullOrEmpty()) return
        // from rest to the limit in the engine's own 30 seconds, 6 seconds steady there, then holding: 2 seconds of nothing
        val s = spool(30.0, steady = 6.0)
        File(path).writeBytes(Hum.wav(s.left + FloatArray(96_000), s.right + FloatArray(96_000), rate))
    }

    // ---- the display moving to the radio

    @Test fun withNoLevelsThePictureIsAsItWas() {
        val sky = Ephemeris()
        for ((name, f) in PicRead.frames(sky)) {
            val o = Picture.Options()
            val plain = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            assertNull(o.levels)
            o.levels = null
            assertEquals(plain.ops, Picture.draw(f, sky, picW, picH, f.craft.t, options = o).ops, name)
        }
    }

    @Test fun theDisplayMovesAndNoFigureDoes() {
        val sky = Ephemeris()
        fun texts(p: Pict): List<String> = p.flat.mapNotNull { op ->
            if (op is DrawOp.Text && op.words.fill != null) "${op.words.text} ${op.words.x} ${op.words.y} ${op.words.size}" else null
        }
        for ((name, f) in PicRead.frames(sky).take(3)) {
            val o = Picture.Options(began = f.craft.t - 100)
            val plain = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            o.levels = listOf(0.0, 0.0, 0.0, 0.0)
            val quiet = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            o.levels = listOf(1.0, 0.6, 0.8, 0.3)
            val loud = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            assertNotEquals(plain.ops, quiet.ops, "$name: the meter stands with the radio on")
            assertNotEquals(quiet.ops, loud.ops, "$name: the display moves to the sound")
            // every fixed readout is where it was, word for word: the tape's figures, the speed, the height, the clocks
            val fixed = texts(plain)
            val now = texts(loud).toSet()
            val kept = fixed.filter { it in now }
            assertTrue(kept.size >= fixed.size - 8, "$name: at most a body's name gives way to the meter or the ring")
            assertTrue(loud.ops.size > plain.ops.size)
        }
        // the three that move, by their own figures
        assertEquals(0.0, Dance.ticks(null)); assertEquals(4.0, Dance.ticks(listOf(0.0, 0.0, 1.0, 0.0))); assertEquals(0.0, Dance.ticks(listOf(1.0, 1.0, 0.0, 1.0)))
        assertEquals(1.0, Dance.level(listOf(2.0, -1.0, Double.NaN), 0)); assertEquals(0.0, Dance.level(listOf(2.0, -1.0, Double.NaN), 1))
        assertEquals(0.0, Dance.level(listOf(2.0, -1.0, Double.NaN), 2)); assertEquals(0.0, Dance.level(listOf(1.0), 3))
        val g = Pict(100.0, 100.0)
        val room = Dance.meter(g, listOf(1.0, 1.0, 1.0, 1.0), x = 10.0, y = 50.0, look = Look(), halo = null)
        assertEquals(50.0 - 12 - 3, room.y0); assertEquals(10.0 + 18 + 3, room.x1)
        val silent = Pict(100.0, 100.0)
        Dance.ring(silent, listOf(0.0, 1.0, 1.0, 1.0), cx = 50.0, cy = 50.0, look = Look(), halo = null)
        assertTrue(silent.ops.isEmpty(), "no ring in silence")
    }

    @Test fun theDanceCostsNextToNothing() {
        val sky = Ephemeris()
        val o = Picture.Options(began = testDay)
        val f = Flight.over(Body.earth, 35_786.0, testDay, sky)
        f.file(Plan(listOf(Leg.To(Body.jupiter, 500_000.0))))
        f.advance(testDay + 3000, sky)
        fun time(): Double {
            Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            val c0 = picThreadCPU()
            for (i in 0 until 200) Picture.draw(f, sky, picW, picH, f.craft.t + i.toDouble() / 120, options = o)
            return (picThreadCPU() - c0) / 200
        }
        val before = time()
        o.levels = listOf(0.9, 0.5, 0.7, 0.4)
        val after = time()
        println("Picture: %.3f ms a frame cruising, %.3f ms with the radio's levels".format(before * 1000, after * 1000))
        assertTrue(after < before + 0.002, "before $before, after $after")
    }

    /**
     * The same samples the Swift makes: every 997th sample of both sides of the hardest run, written by the Swift
     * itself (twin_hum.json), with the pitch, the level and the partials' shares.
     */
    @Test fun theSwiftsSamples() {
        val twin = JSONObject(TransitHumTest::class.java.getResourceAsStream("/transit/twin_hum.json")!!.use { String(it.readBytes(), Charsets.UTF_8) })
        val run = hardRun()
        assertEquals(twin.getInt("count"), run.left.size)
        val samples = twin.getJSONArray("samples")
        var worst = 0.0; var sounding = 0
        for (k in 0 until samples.length()) {
            val s = samples.getJSONArray(k); val i = s.getInt(0)
            worst = max(worst, abs(s.getDouble(1) - run.left[i].toDouble()))
            worst = max(worst, abs(s.getDouble(2) - run.right[i].toDouble()))
            if (s.getDouble(1) != 0.0) sounding += 1
        }
        println("The hum against the Swift's: ${samples.length()} samples a side, $sounding sounding, the widest difference $worst")
        assertTrue(sounding > samples.length() / 2)
        assertTrue(worst < 1e-6, "the widest difference from the Swift's samples: $worst")
        val speeds = listOf(0.0, 0.1, 0.5, 0.9, 1.0)
        for ((k, v) in speeds.withIndex()) {
            assertEquals(twin.getJSONArray("pitch").getDouble(k), Hum.pitch(v), 1e-12)
            assertEquals(twin.getJSONArray("loudness").getDouble(k), Hum.loudness(v), 1e-12)
        }
        for ((k, p) in Hum.partials.withIndex()) assertEquals(twin.getJSONArray("shares").getDouble(k), p.share, 1e-15)
    }
}
