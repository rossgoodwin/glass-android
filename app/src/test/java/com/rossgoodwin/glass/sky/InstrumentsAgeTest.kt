package com.rossgoodwin.glass.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.sin

/*
 * The readings' holder (Readings) and how the instruments age what it holds (Instruments), with the holder filled by
 * hand as the app's sources would fill it:
 *   - a source silent for 75 minutes: its instruments still on the glass, going to dots; past two hours gone; back
 *     and whole once it answers
 *   - a source with no time counts as fresh
 *   - the whole ring keeps eight places: one with no reading, or aged out, stands empty and never moves
 *   - the figures print as JavaScript prints them
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InstrumentsAgeTest {
    private val T0 = java.time.Instant.parse("2026-06-21T05:00:00Z").toEpochMilli()
    private val MIN = 60000L
    private val SRC = listOf("wx", "gnd", "spc", "tone", "hush")

    private fun sample(t: Long): Readings {
        val r = Readings()
        r.wx = Readings.Wx(1015.0, "steady", 270.0, 8.0, 18.0, 40.0)
        r.kp = 2.3; r.tone = 0.8; r.hush = 20.0
        r.sea = Readings.Sea((0 until 72).map { sin(it / 2.0) }, 24, "rising")
        for (k in SRC) r.got[k] = t
        return r
    }

    @Test fun theHolderStartsEmpty() {
        val r = Readings()
        assertTrue(r.wx == null && r.kp == null && r.tone == null && r.hush == null && r.sea == null)
        assertEquals("c", r.units); assertTrue(r.got.isEmpty())
        val I = Instruments(); I.read(r, T0)
        assertTrue("nothing to draw", I.live.isEmpty())
        assertEquals(Loc("Lisbon, PT", 38.72, -9.14), Loc("Lisbon, PT", 38.72, -9.14))
    }

    @Test fun readingsAgeAndComeBack() {
        val r = sample(T0); val I = Instruments(); I.read(r, T0)
        assertEquals("all eight on the glass", Instruments.GAUGES.map { it.id }.toSet(), I.live.map { it.g.id }.toSet())
        for (g in Instruments.GAUGES) assertEquals("${g.id} fresh", 0.0, I.gaugeOld(g.id, T0), 0.0)
        assertEquals("solid at half an hour", 0.0, I.gaugeOld("kp", T0 + Instruments.AGE_DOT), 0.0)

        var now = T0 + 75 * MIN; I.read(r, now)
        for (id in listOf("cloud", "kp", "tide", "tone", "hush")) {
            assertTrue("$id still on the glass at 75 minutes", I.haveGauge(id, now)); assertTrue("$id dotted at 75 minutes", I.gaugeOld(id, now) > 0.3)
        }
        assertEquals("half way to gone", 0.5, I.gaugeOld("kp", now), 1e-12)
        assertNotNullSea(r)

        now = T0 + 135 * MIN; I.read(r, now)
        for (id in listOf("cloud", "kp", "tide")) assertFalse("$id gone past two hours", I.haveGauge(id, now))

        now += 16 * MIN; for (k in SRC) r.got[k] = now
        I.read(r, now)
        for (id in listOf("cloud", "kp", "tide", "tone", "hush")) { assertTrue("$id back", I.haveGauge(id, now)); assertEquals("$id fresh", 0.0, I.gaugeOld(id, now), 0.0) }
    }
    private fun assertNotNullSea(r: Readings) = assertTrue("the holder keeps the sea's last reading while its source is silent", r.sea != null)

    @Test fun aSourceWithNoTimeCountsAsFresh() {
        val r = sample(T0); r.got.clear()
        val I = Instruments(); val now = T0 + 300 * MIN; I.read(r, now)
        for (g in Instruments.GAUGES) { assertTrue("${g.id} on the glass", I.haveGauge(g.id, now)); assertEquals(0.0, I.gaugeOld(g.id, now), 0.0) }
    }

    @Test fun oneSourceStopping() {
        val r = sample(T0); val I = Instruments(); I.read(r, T0)
        val now = T0 + 60 * MIN; for (k in SRC) if (k != "spc") r.got[k] = now
        I.read(r, now)
        val kp = I.live.first { it.g.id == "kp" }
        assertTrue("Kp dotting", kp.k > 0 && kp.mask)
        assertEquals("its holes by its age", Instruments.AGE_CELL / 2 * (1.5 - 1.05 * kp.k), kp.dotR.to, 1e-12)
        for (s in I.live) if (s.g.id != "kp") { assertEquals("${s.g.id} solid", 0.0, s.k, 0.0); assertFalse(s.mask) }
    }

    @Test fun theWholeRingKeepsEightPlaces() {
        val I = Instruments(); I.whole = true
        val r = sample(T0); r.sea = null; r.tone = null; r.hush = null     // no sea, no tone, no chatter
        I.read(r, T0)
        assertEquals("all eight stand", Instruments.GAUGES.map { it.id }, I.live.map { it.g.id })
        fun st(id: String) = I.live.first { it.g.id == id }
        for (id in listOf("cloud", "kp", "baro")) { assertTrue("$id drawn", st(id).live); assertEquals(1.0, st(id).have.to, 0.0) }
        for (id in listOf("tide", "tone", "hush")) { assertFalse("$id stands empty", st(id).live); assertEquals(0.0, st(id).have.to, 0.0) }
        val x = st("cloud").x; val y = st("cloud").y
        val later = T0 + 135 * MIN; I.read(r, later)
        assertEquals("still eight past two hours", 8, I.live.size)
        assertFalse("cloud stands empty once its reading is gone", st("cloud").live); assertEquals(0.0, st("cloud").have.to, 0.0)
        assertEquals("and nothing moved", x, st("cloud").x, 0.0); assertEquals(y, st("cloud").y, 0.0)
        val back = later + 16 * MIN
        r.got["wx"] = back; r.tone = 1.0; r.got["tone"] = back
        I.read(r, back)
        assertTrue("cloud back", st("cloud").live); assertEquals(1.0, st("cloud").have.to, 0.0)
        assertTrue("the tone in", st("tone").live); assertEquals(1.0, st("tone").have.to, 0.0)
    }

    @Test fun figuresPrintAsJavaScriptDoes() {
        assertEquals("0.3", Instruments.fixed1(0.25)); assertEquals("-0.3", Instruments.fixed1(-0.25))
        assertEquals("1.8", Instruments.fixed1(1.75)); assertEquals("2.4", Instruments.fixed1(2.44))
        assertEquals("-0.0", Instruments.fixed1(-0.04)); assertEquals("3.0", Instruments.fixed1(3.0))
        assertEquals("998", Instruments.js(998.0)); assertEquals("16.9", Instruments.js(16.9))
        assertEquals(-2.0, Instruments.jsRound(-2.5), 0.0)
    }
}
