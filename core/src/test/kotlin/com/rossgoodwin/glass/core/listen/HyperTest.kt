package com.rossgoodwin.glass.core.listen

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The hypercube's pen (Hyper): the graph is Q4, its outer corners are the instruments' places, and the pen draws
 *  every edge once and takes them straight back. A stand-in plays the music. */
class HyperTest {
    private class Tune(var on: Boolean) : Sound {
        var n = 0
        var l = floatArrayOf(0.3f, 0.25f, 0.2f, 0.15f)
        override fun playing() = on
        override fun levels() = l
        override val beats: Int get() = n
    }

    @Test fun graph() {
        val seen = HashSet<Int>()
        for (s in 0 until 16) {
            val E = Q4.order(s)
            assertEquals(32, E.size)
            assertEquals(s, E[0][0], "it grows from the starting corner")
            val set = HashSet<Int>(); val reached = HashSet<Int>(); reached.add(s)
            for (e in E) {
                assertEquals(1, Integer.bitCount(e[0] xor e[1]), "one bit apart")
                assertEquals(1 shl e[2], e[0] xor e[1])
                assertTrue(e[0] in reached, "the pen leaves a corner it has reached"); reached.add(e[1])
                assertTrue(set.add(minOf(e[0], e[1]) * 16 + maxOf(e[0], e[1])), "each edge once")
            }
            assertEquals(16, reached.size)
        }
        var s = 0; repeat(16) { seen.add(s); s = (s + Hyper.STEP) and 15 }
        assertEquals(16, seen.size, "every corner gets a turn to start")
        assertEquals("0110", Q4.label(6)); assertEquals("1000", Q4.label(8)); assertEquals("1010", Q4.label(0b1010))
    }

    @Test fun places() {
        val slots = HashSet<Int>(); var inner = 0
        for (v in 0 until 16) {
            val r = hypot(Q4.px[v], Q4.py[v]); val q = hypot(Q4.qx[v], Q4.qy[v])
            if (Q4.outer[v]) {
                assertEquals(1.0, r, 1e-9); assertEquals(Q4.IN, q, 1e-9)
                // the instrument's own place: the j-th of eight at (j + 0.5) / 8 of a turn, 400 out
                val j = Q4.slot[v]; val a = (j + 0.5) * 360 / 8 * Math.PI / 180
                assertEquals(sin(a), Q4.px[v], 1e-9); assertEquals(cos(a), Q4.py[v], 1e-9)
                assertEquals(400 * sin(a), Hyper.RING * Q4.px[v], 1e-6)
                assertTrue(slots.add(j))
            } else { inner++; assertEquals(Q4.IN, r, 1e-9); assertEquals(1.0, q, 1e-9); assertEquals(-1, Q4.slot[v]) }
        }
        assertEquals(8, slots.size); assertEquals(8, inner)
    }

    /** The pen goes by the screen's refreshes where it gets them, and asks for frames by what it is doing. */
    @Test fun clock() {
        val h = Hyper(Tune(true))
        var ms = 1_000_000L; var ns = 5_000_000_000L
        repeat(200) { ms += 8; ns += 8_333_333L; h.step(ms, false, ns) }
        assertEquals(Hyper.FRAME, h.every(), "drawing out: sixty a second at most")
        val e = h.e; val p = h.p
        assertTrue(e > 0 || p > 0.0, "the pen has moved")
        h.step(ms + 50, false, ns)   // a second draw inside one refresh
        assertEquals(e, h.e); assertEquals(p, h.p, 0.0, "the pen stays where it was")
        // the same stretch of time in refreshes of any length carries the pen the same way
        val a = Hyper(Tune(true)); val b = Hyper(Tune(true))
        var na = 1_000_000_000L; var nb = 1_000_000_000L
        a.step(1L, false, na); b.step(1L, false, nb)
        repeat(480) { na += 8_333_333L; a.step(1L, false, na) }
        repeat(240) { nb += 16_666_666L; b.step(1L, false, nb) }
        assertEquals(a.e + a.p, b.e + b.p, 0.05, "at 120 and at 60 the pen keeps one pace")
        while (h.phase != 2) { ms += 8; ns += 8_333_333L; h.step(ms, false, ns) }
        assertEquals(0L, h.every(), "going back: every refresh")
        h.step(ms + 8, true, ns + 8_333_333L)
        assertEquals(Hyper.CALM, h.every(), "standing under Remove animations: ten a second")
    }

    /** How long it stands: a strong change in the spectrum turns it after HOLD_MIN, music that hardly changes holds it
     *  to the cap, and holds that run to the cap bring the cap down a second at a time. */
    @Test fun hold() {
        val t = Tune(true); val h = Hyper(t)
        var ms = 1_000_000L
        fun tick() { ms += 16; h.step(ms, false) }
        fun whole() { var n = 0; while (h.phase != 1 && n < 200_000) { tick(); n++ }; assertEquals(1, h.phase) }
        fun stand(): Double { var s = 0.0; while (h.phase == 1) { tick(); s += 0.016 }; return s }
        fun home() { while (h.phase == 2) tick() }
        val caps = ArrayList<Double>()
        repeat(6) { whole(); caps.add(stand()); home() }
        for ((i, want) in listOf(8.0, 7.0, 6.0, 5.0, 4.0, 4.0).withIndex()) assertEquals(want, caps[i], 0.05, "hold $i")
        // a strong change after the least: it turns at once, and the cap goes back to the most
        whole(); repeat((2.5 / 0.016).toInt()) { tick() }; assertEquals(1, h.phase)
        t.l = floatArrayOf(0.9f, 0.8f, 0.7f, 0.6f); var n = 0; while (h.phase == 1 && n < 30) { tick(); n++ }
        assertEquals(2, h.phase, "a surge turns it back"); assertEquals(Hyper.HOLD_MAX, h.cap, 0.0)
        // a surge inside the least doesn't cut it short
        home(); t.l = floatArrayOf(0.3f, 0.25f, 0.2f, 0.15f); whole(); repeat(20) { tick() }
        t.l = floatArrayOf(0.9f, 0.8f, 0.7f, 0.6f); val s = stand()
        assertTrue(s >= Hyper.HOLD_MIN - 0.02, "never under the least: $s")
    }

    @Test fun pen() {
        val t = Tune(false); val h = Hyper(t)
        var now = 1_000_000L
        fun run(ms: Long) { val end = now + ms; while (now < end) { now += 33; h.step(now, false); h.place(0.3, -0.5, 50.0, 30.0, 272.0) } }
        run(2000)
        assertEquals(0.0, h.a, 0.0, "not listening: nothing"); assertTrue(!h.moving())
        assertEquals(-1.0, h.runeTrace(), 0.0); assertEquals(1.0, h.runeSwell(), 0.0); assertEquals(1.0, h.runeHeavy(), 0.0)
        t.on = true; run(500)
        assertTrue(h.a > 0.0); assertTrue(h.moving())
        // the outer corners never leave the instruments' middles, however the glass leans
        for (v in 0 until 16) if (Q4.outer[v]) {
            assertEquals(500 + 400 * Q4.px[v], h.X[v], 1e-9); assertEquals(500 - 400 * Q4.py[v], h.Y[v], 1e-9)
        } else assertTrue(hypot(h.X[v] - 500, h.Y[v] - 500) < 272, "an inner corner stays inside the large sphere")
        var whole = false; var again = false; var lastE = 0; var one = true; var stood = 0; var back = 0; var drew = 0
        for (i in 0 until 4000) {
            run(33); if (i % 20 == 0) t.n++
            if (h.phase == 0 && h.e - lastE > 1) one = false
            if (h.phase == 0 && !whole) drew++
            if (h.phase == 2) { back++; if (lastE - h.e > 1) one = false }
            lastE = h.e
            if (h.phase == 1) { whole = true; stood++; for (v in 0 until 16) assertTrue(h.lit[v] != 0L); for (k in 0 until 32) assertEquals(1.0, h.share(k), 0.0) }
            if (whole && h.phase == 0 && h.start != 0) { again = true; break }
        }
        assertTrue(whole, "the whole cube stands"); assertTrue(again, "then it starts from another corner")
        assertTrue(one, "edges come and go one at a time")
        assertTrue(stood * 33 >= Hyper.HOLD_MIN * 1000, "whole, it stands at least its least"); assertTrue(stood * 33 <= Hyper.HOLD_MAX * 1000 + 100, "and never past the cap")
        assertTrue(back * 33 > 1500, "it goes back edge by edge, not all at once")
        assertTrue(back * 6 < drew, "and several times faster than it drew")
        assertEquals(Hyper.STEP, h.start)
        assertEquals(1.0, h.a, 1e-9); assertEquals(Hyper.HEAVY, h.runeHeavy(), 1e-9, "the rune runs heavier while the graph shows")
        // the listening stops (Listen off, the glass gone, Battery Saver): it fades out over three seconds and is gone
        t.on = false; run(1000); assertTrue(h.a > 0.0 && h.a < 1.0); assertTrue(h.moving())
        run(3000); assertEquals(0.0, h.a, 0.0); assertTrue(!h.moving())
        // "Remove animations": the whole cube at once, standing
        t.on = true; now += 33; h.step(now, true)
        assertEquals(1.0, h.a, 0.0); assertEquals(32, h.e); assertEquals(1, h.phase); assertTrue(abs(h.share(31) - 1.0) < 1e-12)
        assertEquals(-1.0, h.runeTrace(), 0.0, "and the rune stands still")
        t.on = false; now += 33; h.step(now, true); assertEquals(0.0, h.a, 0.0)
    }

    /** A beat starts the rune tracing itself and swelling; the trace runs out. */
    @Test fun aBeatMakesTheRuneDance() {
        val t = Tune(true); val h = Hyper(t)
        var ns = 1_000_000_000L; var ms = 1000L
        fun frame() { ns += 8_333_333L; ms += 8; h.step(ms, false, ns) }
        repeat(240) { frame() }
        assertTrue(h.runeTrace() < 0)
        t.n++; frame(); frame()
        assertTrue(h.runeTrace() >= 0); assertTrue(h.runeSwell() > 1)
        repeat(240) { frame() }
        assertTrue(h.runeTrace() < 0, "the trace runs out")
    }

    /** How the pen moves drawing out: a speed, an acceleration and a jerk, fed by the music. It never turns back,
     *  reaches every corner, keeps the pace it had over a song, and the arrowhead shows the acceleration. A stand-in
     *  song: a drum twice a second, the low band swelling on it, the highs flickering. */
    @Test fun kinematics() {
        for (hz in intArrayOf(30, 60, 120)) {
            val t = Tune(true); val h = Hyper(t)
            val dn = 1_000_000_000L / hz; var ns = 1_000_000_000L; var ms = 1L
            h.step(ms, false, ns)
            var sec = 0.0; var ref = 0.0; var was = 0.0; var drum = 0.0; var nextDrum = 0.25; var nextCap = 0.0; var k = 0
            var surged = false; var narrow = Hyper.HEAD; var wide = Hyper.HEAD; var fastest = 0.0; var steps = 0
            while (h.phase == 0 && steps < hz * 120) {
                steps++; sec += 1.0 / hz; ns += dn; ms += 1000L / hz
                var beat = false
                if (sec >= nextDrum) { nextDrum += 0.5; drum = sec; t.n++; beat = true }
                if (sec >= nextCap) {   // the bands change twenty times a second, as the ear's do
                    nextCap += 0.05; k++
                    val hit = exp(-(sec - drum) / 0.12).toFloat()
                    t.l = floatArrayOf(0.2f + 0.6f * hit, 0.3f, if (k % 3 == 0) 0.6f else 0.2f, if (k % 5 < 2) 0.7f else 0.15f)
                }
                h.step(ms, false, ns)
                val at = h.e + h.p
                if (h.phase == 0) {
                    assertTrue(at >= was - 1e-12, "the pen never turns back"); was = at
                    ref += Hyper.RATE * h.aim / hz
                }
                assertTrue(h.v >= Hyper.FLOOR * h.aim - 1e-9, "never under its floor"); assertTrue(h.v <= Hyper.CAP + 1e-9)
                if (h.v > h.aim * 1.15) surged = true
                fastest = maxOf(fastest, h.v)
                narrow = minOf(narrow, h.head); wide = maxOf(wide, h.head)
                if (beat && h.phase == 0) ref += Hyper.KICK
            }
            assertEquals(1, h.phase, "it reaches every corner"); for (v in 0 until 16) assertTrue(h.lit[v] != 0L)
            assertEquals(32.0, ref, 32.0 * 0.06, "over a song it draws at the pace it had, at $hz a second")
            assertTrue(surged, "a beat is a surge"); assertTrue(fastest < 4.0, "and no jump: the speed stays in reach")
            assertTrue(narrow < Hyper.HEAD - 0.05, "the arrowhead narrows as the pen gathers speed")
            assertTrue(wide > Hyper.HEAD + 0.03, "and opens as it brakes")
            assertTrue(narrow > 0.2 && wide < 0.8)
        }
        // an even sound and no drum: the plain pace, to the edge
        val h = Hyper(Tune(true))
        var ns = 1_000_000_000L; h.step(1L, false, ns)
        repeat(240) { ns += 16_666_666L; h.step(1L, false, ns) }
        assertEquals(h.aim, h.v, 0.01, "with nothing changing the speed sits on its aim"); assertEquals(0.0, h.acc, 0.05)
        assertEquals(Hyper.HEAD, h.head, 0.01)
    }
}
