package com.rossgoodwin.glass.core.instruments

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * The Sea, read on the phone from the board's copy. The copy is the board's own output (sea.bin, from six real places
 * of NOAA's 2026-12-05 00z run and the 18z and 12z before it); the twin is an independent reading of it
 * (sea-twin.json); and the truth is NOAA's own six-minute levels for the same places from the run's time on
 * (sea-truth.json). Each of the copy's hours is NOAA's own figure at that hour; the bounds below would catch a copy
 * whose hours ran six minutes off (Brest, 11 cm at worst).
 */
class SeaTest {
    companion object {
        val copy = Sea.decode(BoardTest.fixture("sea.bin"))
        fun json(name: String) = Json.obj(Json.parse(String(BoardTest.fixture(name))))!!
        const val RUN = 1_796_428_800_000          // 2026-12-05T00:00Z
        const val H = 3_600_000L
    }

    @Test fun theBoardsCopyDecodes() {
        val c = copy
        assertEquals(5, c.places, "the broken point dropped by the board")
        assertEquals(61, c.hours)
        assertEquals(RUN - 12 * H, c.t0)
        assertEquals(RUN + 8 * H, c.fetched)
        assertEquals(48.38, c.lat[0].toDouble(), 0.01); assertEquals(-4.5, c.lon[0].toDouble(), 0.01)
        assertTrue(Sea.NONE !in c.cm)
        assertFailsWith<Sea.Bad> { Sea.decode("SEA2".toByteArray() + ByteArray(20)) }
        assertFailsWith<Sea.Bad> { Sea.decode(BoardTest.fixture("sea.bin").dropLast(1).toByteArray()) }
        assertFailsWith<Sea.Bad> { Sea.decode(ByteArray(3)) }
    }

    /** The twin: this curve against the independent one, every six minutes across the copy, every place. */
    @Test fun theCurveMatchesItsTwin() {
        val t = json("sea-twin.json"); val want = Json.list(t["cm"])!!; val step = Json.num(t["every_h"])!!
        assertEquals(copy.places, want.size)
        for ((j, w) in want.withIndex()) for ((k, v) in Json.list(w)!!.withIndex()) {
            assertEquals(Json.num(v)!!, Sea.level(copy.series(j), k * step)!!, 1e-6, "place $j, hour ${k * step}")
        }
        assertNull(Sea.level(copy.series(0), -0.1)); assertNull(Sea.level(copy.series(0), 60.1))
        assertNull(Sea.level(copy.series(0), Double.NaN))
    }

    /** Against NOAA's own six-minute levels from the run's time on. */
    @Test fun theCurveAgainstNOAAsOwnFigures() {
        val truth = Json.list(json("sea-truth.json")["meters"])!!
        val all = ArrayList<Double>()
        for (j in 0 until copy.places) {
            var worst = 0.0
            for ((k, any) in Json.list(truth[j])!!.withIndex()) {
                if (k > 480) break                                    // the copy reaches 48 hours past the run
                val m = Json.num(any) ?: continue; val got = Sea.level(copy.series(j), 12 + k / 10.0) ?: continue
                val e = abs(got - m * 100); worst = max(worst, e); all.add(e)
            }
            // Anchorage's tide rises fastest (a 9 m range): 17 cm at worst there, under 4 cm at the others
            assertTrue(worst < (if (j == 2) 20 else 4), "place $j: $worst")
        }
        assertTrue(sqrt(all.sumOf { it * it } / all.size) < 3, "RMS over the five places, Anchorage included")
        assertEquals(5 * 481, all.size)
    }

    @Test fun theNearestPlaceWithinTheLimit() {
        val brest = assertNotNull(Sea.nearest(copy, 48.39, -4.49))
        assertEquals(0, brest.place); assertTrue(brest.km < 2)
        assertEquals(1, assertNotNull(Sea.nearest(copy, 40.75, -73.99), "Manhattan, 5 km from the Battery").place)
        assertNull(Sea.nearest(copy, 48.86, 2.35), "Paris, inland: nothing")
        val near = assertNotNull(Sea.nearest(copy, 48.0, -4.0), "about 55 km from Brest: within the limit")
        assertEquals(0, near.place); assertEquals(55.0, near.km, 5.0)
        assertNull(Sea.nearest(copy, 47.6, -3.0), "about 140 km from Brest: past it")
        assertEquals(111.19, Sea.km(0.0, 0.0, 0.0, 1.0), 0.01)
    }

    /** The ring's 25 hours with the dot on now, moving with the clock. */
    @Test fun theRingsSeaCenteredOnNow() {
        val c = copy; val now = RUN + 9 * H + 17 * 60000
        val s = assertNotNull(Sea.reading(c, 0, now))
        assertEquals(25, s.sl.size); assertEquals(12, s.i)
        assertEquals(Sea.level(c.series(0), 21 + 17.0 / 60)!! / 100, s.sl[12]!!, 1e-12)
        assertEquals(Sea.level(c.series(0), 9 + 17.0 / 60)!! / 100, s.sl[0]!!, 1e-12)
        val up = Sea.level(c.series(0), 21 + 23.0 / 60)!! >= Sea.level(c.series(0), 21 + 17.0 / 60)!!
        assertEquals(if (up) "rising" else "falling", s.state)
        assertNull(Sea.reading(c, 0, RUN - 1 * H), "12 hours back runs off the copy")
        assertNull(Sea.reading(c, 0, RUN + 37 * H), "12 ahead runs off it")
        assertNotNull(Sea.reading(c, 0, RUN + 36 * H), "a copy serves a day and a half")
    }

    @Test fun theSeaInTheHolder() {
        val r = Readings(); val now = RUN + 9 * H
        Sea.apply(copy, 3, r, now)
        assertEquals(now, r.got["gnd"])
        assertEquals(listOf("tide"), Readings.GAUGES.filter { r.have(it, now) })
        assertEquals(0, r.age("tide", now), "fresh while the copy covers now")
        Sea.apply(copy, null, r, now)
        assertNull(r.sea, "no place near enough: the Sea empty")
        assertNull(r.got["gnd"])
    }

    @Test fun askedNoMoreOftenThanTheCopyChanges() {
        val a = Sea.Asking()
        assertNull(a.due(true, false, 0), "no place: nothing to read, nothing asked")
        assertNull(a.due(false, true, 0))
        assertEquals(5, a.due(true, true, 5))
        a.asked(); assertNull(a.due(true, true, 6))
        val c = copy; val at = c.fetched + 2 * H
        a.answered(c, at)
        assertEquals(c.fetched + 6 * H, a.due(true, true, at), "when NOAA's next run can be there")
        a.asked(); a.answered(c, c.fetched + 6 * H + 60000)   // the same copy: the run hadn't landed
        assertEquals(c.fetched + 7 * H + 60000, a.due(true, true, 0), "then hourly, as the board looks")
        a.asked(); a.failed(1000)
        assertEquals(1000 + 60000L, a.due(true, true, 2000), "a minute after a failure")
        a.again()
        assertEquals(1000 + 60000L, a.due(true, true, 2000), "with a copy held, again waits as before")
    }

    @Test fun aFailureWaitsLongerEachTimeAndAgainAsksAtOnce() {
        assertEquals(listOf(1L, 2, 4, 8, 16, 30, 30), (1..7).map { Sea.wait(it) / 60000 })
        val a = Sea.Asking()
        a.asked(); a.failed(0)
        assertEquals(60000L, a.due(true, true, 10))
        a.asked(); a.failed(60000)
        assertEquals(60000L + 2 * 60000, a.due(true, true, 60010))
        a.again()
        assertEquals(70000L, a.due(true, true, 70000), "no copy yet: a new place or Try again asks now")
        a.asked(); a.again()
        assertNull(a.due(true, true, 70001), "never while one is out")
        a.failed(80000)
        assertEquals(80000L + 4 * 60000, a.due(true, true, 80001), "the misses still count")
        a.asked(); a.answered(copy, 90000)
        assertEquals(0, a.misses)
    }

    @Test fun theTiersKeysAndTheVoice() {
        assertEquals(listOf("sea.card.line", "sea.card.line.gauge", "sea.card.line.model"), Sea.Tier.entries.map { it.lineKey })
        assertEquals(listOf("sea.card.from", "sea.card.from.gauge", "sea.card.from.model"), Sea.Tier.entries.map { it.fromKey })
        assertEquals("sea.voice.empty", Sea.voiceKey(null))
        assertEquals("sea.voice.rising", Sea.voiceKey(Readings.Sea(emptyList(), 0, "rising")))
        assertEquals("sea.voice.falling.tide", Sea.voiceKey(Readings.Sea(emptyList(), 0, "falling", Sea.Tier.MODEL)))
        assertEquals(InstrumentVoice.Said.Sea(true, true), InstrumentVoice.said("tide", Readings().also { it.sea = Readings.Sea(emptyList(), 0, "rising", Sea.Tier.GAUGE) }, true))
    }
}
