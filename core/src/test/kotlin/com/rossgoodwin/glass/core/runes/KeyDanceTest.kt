package com.rossgoodwin.glass.core.runes

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// The keys dancing: the page's waves, driven by Listen's figures; and the ear that lets them start.
class KeyDanceTest {
    private fun dance(kept: Int = 0): KeyDance {
        val k = RuneKeysTest.rich(seed = 7, roll = 3)
        val sheet = k.sheet(21)
        return KeyDance(sheet, sheet.take(kept).map { it.tidied().code }.toSet(), k.drawsWith, seed = 9)
    }

    /** A drum: a beat every half second in the low band, the mid band behind it. */
    private fun play(d: KeyDance, seconds: Double, hz: Double = 120.0, playing: Boolean = true) {
        val dt = 1 / hz
        var t = 0.0
        while (t < seconds) {
            d.step(if (t % 0.5 < 0.08) 0.9 else 0.2, 0.4, playing, dt)
            t += dt
        }
    }

    @Test fun withoutSoundNothingMoves() {
        val d = dance()
        play(d, 3.0, playing = false)
        assertTrue(d.resting)
        d.step(1.0, 1.0, false, 1.0 / 120)
        assertTrue(d.resting)
    }

    @Test fun aBeatSendsAWaveAcrossTheKeysInOrder() {
        val d = dance()
        d.step(0.9, 0.4, true, 1.0 / 120)
        val first = java.util.TreeMap<Int, Int>()
        for (frame in 1..200) {
            d.step(0.2, 0.4, true, 1.0 / 120)
            for (i in d.keys.indices) if (d.keys[i].kick > 0 && i !in first) first[i] = frame
        }
        assertTrue(first.size > 5, "the wave reached several keys")
        val order = first.values.toList()
        assertEquals(order.sorted(), order, "one key after another")
    }

    @Test fun aKeptKeyTracesAndNeverChangesShape() {
        val d = dance(kept = 21)
        var traced = false
        repeat(120 * 4) {
            play(d, 1.0 / 120)
            for (k in d.keys) {
                assertEquals(k.home, k.now)
                k.move?.let { assertTrue(it.isTrace); traced = true }
            }
        }
        assertTrue(traced)
    }

    @Test fun anUnkeptKeyWandersToARelativeAndComesHomeWhenTheSoundStops() {
        val d = dance()
        play(d, 4.0)
        assertTrue(d.keys.any { it.now != it.home || it.move != null }, "some key wandered")
        for (k in d.keys) if (k.now != k.home) assertEquals(k.home.grid, k.now.grid, "a relative keeps the grid")
        play(d, 4.0, playing = false)
        assertTrue(d.resting, "every key home and still")
        for (k in d.keys) assertEquals(k.home, k.now)
    }

    @Test fun theDanceKeepsThePagesPaceAtAnyFrameRate() {
        // A wave's reach after a second is about the same at 60 and 120 frames a second.
        fun reach(hz: Double): Int {
            val d = dance()
            d.step(0.9, 0.4, true, 1 / hz)
            repeat((hz * 0.4).toInt()) { d.step(0.2, 0.4, true, 1 / hz) }
            return d.keys.indexOfLast { it.kick > 0 }
        }
        assertTrue(abs(reach(60.0) - reach(120.0)) <= 2)
    }

    @Test fun thePoseTurnsNeighboursOppositeWays() {
        val d = dance()
        d.step(0.9, 0.4, true, 1.0 / 120)
        repeat(30) { d.step(0.2, 0.4, true, 1.0 / 120) }
        val moving = d.keys.indices.filter { d.keys[it].kick > 0.05 }
        assertTrue(moving.size >= 2)
        for (i in moving) {
            val (lift, turn) = d.pose(i)
            assertTrue(lift > 1)
            assertEquals(i % 2 == 1, turn > 0)
        }
        assertTrue(KeyDance(emptyList(), emptySet(), RuneSelf.baseSettings, seed = 1).resting)
    }

    /** A key kept mid-dance traces from then; delete during the dance: the key whose rune was taken back glides again. */
    @Test fun keptAndTakenBackMidDance() {
        val k = RuneKeysTest.rich(seed = 7, roll = 3)
        val sheet = k.sheet(21)
        val d = KeyDance(sheet, emptySet(), k.drawsWith, seed = 9)
        d.kept(sheet[2].tidied().code)
        assertTrue(d.keys[2].kept)
        d.kept(setOf(sheet[5].tidied().code))
        assertFalse(d.keys[2].kept)
        assertTrue(d.keys[5].kept)
        assertEquals(1, d.keys.count { it.kept })
    }

    // ---------------------------------------------------------------- the ear

    private fun feed(e: DanceEar, low: Double, mid: Double = 0.0, listening: Boolean = true, seconds: Double) {
        var t = 0.0
        while (t < seconds) { e.step(low, mid, listening, 1.0 / 60); t += 1.0 / 60 }
    }

    @Test fun aNewEarHasHeardNothing() = assertFalse(DanceEar().heard)

    /** Listen on in a quiet room: the keys stay a keyboard. */
    @Test fun quietNeverStartsTheDance() {
        val e = DanceEar()
        feed(e, 0.0, seconds = 10.0)
        assertFalse(e.heard)
        feed(e, DanceEar.LEVEL * 0.8, DanceEar.LEVEL * 0.8, seconds = 10.0)
        assertFalse(e.heard)
    }

    /** A click or a cough, shorter than HOLD, starts nothing; sound held that long does. */
    @Test fun aBlipStartsNothingButSoundHeldDoes() {
        val e = DanceEar()
        repeat(20) {
            feed(e, 0.9, seconds = DanceEar.HOLD * 0.5)
            feed(e, 0.0, seconds = 0.5)
        }
        assertFalse(e.heard)
        feed(e, 0.0, 0.6, seconds = DanceEar.HOLD + 0.05)
        assertTrue(e.heard)
    }

    /** Once heard, a quiet stretch doesn't stop it: it dances until the user says stop. */
    @Test fun onceHeardItStaysThroughSilence() {
        val e = DanceEar()
        feed(e, 0.5, seconds = 1.0)
        assertTrue(e.heard)
        feed(e, 0.0, seconds = 120.0)
        assertTrue(e.heard)
    }

    /** Without Listen nothing is heard, however loud the figures; Listen turned off forgets, so it must hear again. */
    @Test fun listenOffHearsNothingAndForgets() {
        val e = DanceEar()
        feed(e, 1.0, 1.0, listening = false, seconds = 3.0)
        assertFalse(e.heard)
        feed(e, 0.5, seconds = 1.0)
        assertTrue(e.heard)
        e.step(0.0, 0.0, false, 1.0 / 60)
        assertFalse(e.heard)
    }

    /** A frame's time is held to a quarter second, so one late frame can't count as sound held; bad figures read as
     *  silence. */
    @Test fun oneLongFrameIsNotSoundHeldAndNotANumberIsSilence() {
        val e = DanceEar()
        e.step(0.9, 0.0, true, 5.0)
        assertFalse(e.heard)
        val n = DanceEar()
        feed(n, Double.NaN, Double.POSITIVE_INFINITY, seconds = 2.0)
        assertFalse(n.heard)
    }

    // ---------------------------------------------------------------- frame by frame

    /** Unfed, the keyboard is a keyboard: nothing starts. Fed sound, it starts once the ear has heard, moves, and
     *  when switched off comes home and stops. */
    @Test fun theDanceStartsOnlyOnceSoundIsHeardAndStopsWhenTurnedOff() {
        val k = RuneKeysTest.rich(seed = 7, roll = 3)
        val sheet = k.sheet(21)
        val make = { KeyDance(sheet, emptySet(), k.drawsWith, seed = 9) }
        val d = KeyDancing()
        repeat(600) { assertEquals(KeyDancing.Frame.LISTENING, d.step(0.0, 0.0, sounding = false, on = true, dt = 1.0 / 60, make = make)) }
        assertEquals(KeyDancing.Frame.STOP, d.step(0.9, 0.9, sounding = true, on = false, dt = 1.0 / 60, make = make))
        val frames = ArrayList<KeyDancing.Frame>()
        var t = 0.0
        while (t < 3) { frames.add(d.step(if (t % 0.5 < 0.08) 0.9 else 0.2, 0.4, sounding = true, on = true, dt = 1.0 / 60, make = make)); t += 1.0 / 60 }
        assertEquals(1, frames.count { it == KeyDancing.Frame.STARTED })
        assertTrue(frames.contains(KeyDancing.Frame.MOVED))
        d.off()
        var last = KeyDancing.Frame.MOVED
        repeat(600) { if (last != KeyDancing.Frame.STOP) last = d.step(0.0, 0.0, sounding = false, on = false, dt = 1.0 / 60, make = make) }
        assertEquals(KeyDancing.Frame.STOP, last)
        assertTrue(d.dance!!.resting)
    }
}
