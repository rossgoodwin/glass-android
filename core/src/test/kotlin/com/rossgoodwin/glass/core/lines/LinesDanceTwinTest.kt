package com.rossgoodwin.glass.core.lines

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

// The dancing's twin (twins/lines/dance.json), through the shared harness (LinesTwin.run). The page's dance ran under
// a stand-in browser, playing four songs from their bands files; each case is that stand-in's list of steps and what
// the page's dance gave at every frame. The op here plays the same steps into LinesDance:
//   ['p', t, s]  play pressed at clock t (ms), the song at s seconds (the page's play and playing: the anchor drops)
//   ['t', t, s]  a frame at t, the player at s: now() is read, [g, b, m, h] or null, and the seek is over
//   ['k', s]     a seek to s (the player says it is seeking until the next frame)
//   ['s', t]     the song pauses (the page drops it from what plays, and the anchor)
//   ['off'], ['on']  the Dancing switch
// The bands files (twins/lines/bands/) are test fixtures only: four songs' figures, three bytes for each 25th of a
// second. No song comes with them, and nothing of them reaches the app.

internal fun LinesTwin.bands(name: String): LinesDance.Bands = LinesDance.Bands(LinesFixtures.bytes("bands/$name.bands.bin"))

internal fun LinesTwin.songOut(g: LinesPrint.Song?): LJ =
    if (g != null) arr(listOf(n(g.g), n(g.b), n(g.m), n(g.h))) else LinesJSON.Null

/** One case's steps, played as the stand-in plays them into the page. */
internal fun LinesTwin.danceRun(a: LJ): LJ {
    val D = LinesDance()
    val el = LinesDance.Playing(bands = bands(str(a["name"])))
    el.paused = true
    var on = true
    D.allowed = { on }
    val out = ArrayList<LJ>()
    for (s in a["steps"]!!.array!!) {
        when (str(s[0])) {
            "p" -> { el.currentTime = d(s[2]); el.paused = false; D.started(el) }
            "s" -> { el.paused = true; D.stopped(el) }
            "k" -> { el.currentTime = d(s[1]); el.seeking = true }
            "off" -> on = false
            "on" -> on = true
            else -> {
                el.currentTime = d(s[2])
                val g = D.now(d(s[1]))
                el.seeking = false
                out.add(songOut(g))
            }
        }
    }
    return arr(out)
}

internal val LinesTwin.DANCE_OPS: Map<String, (LJ) -> LJ> get() = mapOf("dance.run" to { a -> danceRun(a) })

class LinesDanceTwinTest {
    @Test fun testDance() {
        val r = LinesTwin.run("dance.json", LinesTwin.DANCE_OPS)
        if (r.faults.isNotEmpty()) fail("the port and the page disagree:\n  " + r.faults.joinToString("\n  "))
    }

    @Test fun testDanceHasItsCases() {
        val doc = LinesTwin.load("dance.json")
        assertEquals(8, doc["cases"]?.array?.size)
        // every frame the page read, counted: a short file would pass with nothing to compare
        val frames = doc["cases"]!!.array!!.sumOf { it["out"]!!.array!!.size }
        assertEquals(1761, frames)
    }

    /** The four bands files as the page's tool wrote them: version 1, 25 frames a second, three bytes a frame. */
    @Test fun testBandsFiles() {
        for ((name, frames) in listOf("gauge" to 4995, "leaf" to 3121, "halt" to 3571, "halt-2" to 3771)) {
            val B = LinesTwin.bands(name)
            assertTrue(B.ok, name); assertEquals(25, B.fps, name); assertEquals(frames, B.n, name)
        }
        assertFalse(LinesDance.Bands(byteArrayOf(1, 25, 0)).ok)           // under five bytes: no figures
        assertFalse(LinesDance.Bands(byteArrayOf(2, 25, 0, 0, 0)).ok)     // another version
        assertFalse(LinesDance.Bands(byteArrayOf(1, 0, 0, 0, 0)).ok)      // no frames a second
    }

    // ---- what the twin can't see (it plays every case at gain 1, the rate 1, and never to a song's end)

    /** The gain: clamped to 0...1 and NaN read as 1; it scales the three bands and leaves g alone. */
    @Test fun testGain() {
        fun run(gain: Double): LinesPrint.Song {
            val D = LinesDance()
            val el = LinesDance.Playing(bands = LinesTwin.bands("leaf"), currentTime = 30.0)
            D.gain = gain
            D.started(el)
            var t = 1000.0
            var last: LinesPrint.Song? = null
            repeat(200) { t += 16; el.currentTime += 0.016; last = D.now(t) }
            return last!!
        }
        val one = run(1.0); val half = run(0.5)
        assertEquals(one.g, half.g)
        assertEquals(one.b * 0.5, half.b, 1e-15)
        assertEquals(one, run(3.0))
        assertEquals(one, run(Double.NaN))
        val none = run(-1.0)
        assertEquals(listOf(0.0, 0.0, 0.0), listOf(none.b, none.m, none.h)); assertEquals(one.g, none.g)
    }

    /** A song that has ended stops dancing as a paused one does, and hands back across FALL. */
    @Test fun testEndedHandsBack() {
        val D = LinesDance()
        val el = LinesDance.Playing(bands = LinesTwin.bands("gauge"), currentTime = 30.0)
        D.started(el)
        var t = 1000.0
        repeat(150) { t += 16; el.currentTime += 0.016; D.now(t) }
        assertEquals(1.0, D.now(t + 16)?.g)
        assertTrue(D.on())
        el.ended = true
        t += 32
        assertTrue(D.now(t)!!.g < 1)
        t += 0.9 * 1000
        assertNull(D.now(t))
        assertFalse(D.on())
    }

    /** The player's rate: the clock between reports runs at the rate the song plays. */
    @Test fun testRate() {
        val D = LinesDance()
        val el = LinesDance.Playing(bands = LinesTwin.bands("gauge"), currentTime = 50.0)
        el.rate = 2.0
        D.started(el)
        assertEquals(50.0, D.mediaTime(el, 1000.0))
        assertEquals(50.2, D.mediaTime(el, 1100.0), 1e-12)        // the report stayed at 50; the clock ran on
        assertEquals(50.0, D.mediaTime(el, 1200.0))               // 0.4 s apart, over a third: back in line
    }

    /** The edge the twin can't see: the clock falls back in line past 0.33 s. */
    @Test fun testBackInLineAtAThird() {
        val D = LinesDance()
        val el = LinesDance.Playing(bands = LinesTwin.bands("gauge"), currentTime = 50.0)
        D.started(el)
        assertEquals(50.0, D.mediaTime(el, 1000.0))
        assertEquals(50.325, D.mediaTime(el, 1325.0), 1e-12)      // 0.325 apart: the clock runs on
        assertEquals(50.0, D.mediaTime(el, 1335.0))               // 0.335 apart: back in line
        el.seeking = true
        assertEquals(50.0, D.mediaTime(el, 1400.0))               // a seek always re-anchors
        el.seeking = false
        assertEquals(50.016, D.mediaTime(el, 1416.0), 1e-12)
    }

    /** Several asks in one frame (under 8 ms apart) get the same answer and move nothing. */
    @Test fun testOneFrameOneAnswer() {
        val D = LinesDance()
        val el = LinesDance.Playing(bands = LinesTwin.bands("halt"), currentTime = 20.0)
        D.started(el)
        var t = 1000.0
        repeat(40) { t += 16; el.currentTime += 0.016; D.now(t) }
        val a = D.now(t + 16); val b = D.now(t + 20); val c = D.now(t + 23.9)
        assertEquals(a, b); assertEquals(a, c)
        assertNotEquals(a, D.now(t + 24))
    }
}
