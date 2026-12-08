package com.rossgoodwin.glass.core.dream

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DriftTest {
    @Test fun itStartsAtTheMiddle() {
        assertContentEquals(intArrayOf(0, 0), Drift.at(0L, 3f))
        assertContentEquals(intArrayOf(0, 0), Drift.at(-5L, 3f))
    }

    @Test fun itNeverStraysPastItsReachAndMovesAtMostAPixelOrSoAStep() {
        val dens = 3f; val reach = (Drift.REACH_DP * dens).toInt()
        var was = Drift.at(0L, dens); val seen = HashSet<Pair<Int, Int>>()
        var t = 0L
        while (t <= 12 * 3_600_000L) {
            val d = Drift.at(t, dens)
            assertTrue(abs(d[0]) <= reach && abs(d[1]) <= reach, "within reach at $t")
            assertTrue(abs(d[0] - was[0]) <= 2 && abs(d[1] - was[1]) <= 2, "no jump at $t")
            seen.add(d[0] to d[1]); was = d; t += Drift.STEP_MS
        }
        assertTrue(seen.size > 100, "a night's drift rests on many places, not a few: ${seen.size}")
    }

    @Test fun theStepsFallOnTheHalfMinutes() {
        assertEquals(30_050L, Drift.wait(0L))
        assertEquals(50L + 1_000L, Drift.wait(29_000L))
        assertEquals(50L + 10_000L, Drift.wait(1_765_000_020_000L + 20_000L))
    }
}
