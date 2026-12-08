package com.rossgoodwin.glass.core.wallpaper

import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PaceTest {
    /** A rotation vector for a turn of deg about the z axis. */
    private fun turn(deg: Double, withW: Boolean = true): FloatArray {
        val h = Math.toRadians(deg) / 2
        return if (withW) floatArrayOf(0f, 0f, sin(h).toFloat(), cos(h).toFloat()) else floatArrayOf(0f, 0f, sin(h).toFloat())
    }

    @Test fun turnedMeasuresTheAngleBetweenTwoReadings() {
        assertEquals(0.0, Pace.turned(turn(10.0), turn(10.0)), 0.05)
        assertEquals(5.0, Pace.turned(turn(10.0), turn(15.0)), 0.01)
        assertEquals(5.0, Pace.turned(turn(10.0, false), turn(15.0)), 0.01)   // a sensor that gives no w
        val q = turn(40.0); val neg = FloatArray(4) { -q[it] }                // the same orientation, written the other way
        assertEquals(0.0, Pace.turned(q, neg), 0.05)
    }

    @Test fun aTremorIsNotMovement() {
        val at = turn(30.0)
        assertTrue(Pace.sends(at, null, null), "the first reading always goes")
        assertFalse(Pace.sends(turn(30.5), at, null), "half a degree is a hand's tremor")
        assertTrue(Pace.sends(turn(31.0), at, null), "a degree is a turn")
        assertFalse(Pace.sends(turn(30.2), at, floatArrayOf(0.2f, 0.2f, 0.1f)), "a small jolt is ignored")
        assertTrue(Pace.sends(turn(30.2), at, floatArrayOf(0.6f, 0f, 0f)), "a jolt past SHAKE goes")
        assertFalse(Pace.sends(null, null, null), "no orientation and no jolt: nothing to draw")
    }

    @Test fun asleepWakesOnlyOnARealTurn() {
        val ref = turn(100.0)
        assertFalse(Pace.wakes(turn(102.0), ref))
        assertTrue(Pace.wakes(turn(103.0), ref))
    }

    @Test fun lowIsTwentyPercentOrUnderAndNotCharging() {
        assertTrue(Pace.low(20, 100, false))
        assertFalse(Pace.low(21, 100, false))
        assertFalse(Pace.low(5, 100, true), "charging is never low")
        assertTrue(Pace.low(40, 200, false))
        assertFalse(Pace.low(-1, 100, false), "no reading is not low")
    }

    @Test fun theMinutesMomentFallsJustAfterTheMinute() {
        assertEquals(60_300L, Pace.minuteWait(0L))
        assertEquals(1_300L, Pace.minuteWait(59_000L))
        assertEquals(15_300L, Pace.minuteWait(1_765_000_020_000L + 45_000L))
    }

    @Test fun theNextFrame() {
        assertEquals(Pace.Next.VSYNC, Pace.next(moving = true, easing = false, loops = false, drawing = false))
        assertEquals(Pace.Next.SLOW, Pace.next(moving = false, easing = true, loops = false, drawing = false), "an easing needle finishes even asleep")
        assertEquals(Pace.Next.SLOW, Pace.next(moving = false, easing = false, loops = true, drawing = true))
        assertEquals(Pace.Next.NONE, Pace.next(moving = false, easing = false, loops = true, drawing = false), "asleep, the breath holds")
        assertEquals(Pace.Next.NONE, Pace.next(moving = false, easing = false, loops = false, drawing = true), "settled, nothing is drawn")
    }

    // ---------------------------------------------------------------- the pacer

    @Test fun outOfViewNothingDraws() {
        val p = Pacer()
        assertEquals(Pace.Mode.OFF, p.mode); assertFalse(p.drawing(0))
        p.touched(10); p.moment(10); p.stirred(10)
        assertEquals(Pace.Mode.OFF, p.mode); assertFalse(p.drawing(11))
        p.shown(true, 100); assertTrue(p.drawing(100))
        p.shown(false, 200)
        assertEquals(Pace.Mode.OFF, p.mode); assertFalse(p.drawing(200))
    }

    @Test fun stillForThreeSecondsItSleepsAndATurnWakesIt() {
        val p = Pacer(); p.shown(true, 1_000)
        assertEquals(Pace.Mode.AWAKE, p.mode)
        assertFalse(p.tick(3_900)); p.sent(3_900)                     // the phone moved: the count starts over
        assertFalse(p.tick(6_900))
        assertTrue(p.tick(6_901))
        assertEquals(Pace.Mode.ASLEEP, p.mode); assertFalse(p.drawing(6_901))
        assertFalse(p.tick(10_000), "asleep, the tick does nothing")
        p.stirred(20_000)
        assertEquals(Pace.Mode.AWAKE, p.mode); assertTrue(p.drawing(20_000))
        assertFalse(p.tick(23_000)); assertTrue(p.tick(23_001))
    }

    @Test fun aTouchHoldsItAwake() {
        val p = Pacer(); p.shown(true, 0)
        p.touched(2_000)
        assertFalse(p.tick(10_000), "the labels are still up")
        assertFalse(p.tick(11_000))
        assertTrue(p.tick(11_001))
        p.touched(12_000)
        assertEquals(Pace.Mode.AWAKE, p.mode)
        assertFalse(p.tick(20_000)); assertTrue(p.tick(21_001))
    }

    @Test fun asleepItDrawsForAMomentEachMinute() {
        val p = Pacer(); p.shown(true, 0); assertTrue(p.tick(3_001))
        p.moment(60_000)
        assertTrue(p.drawing(60_000)); assertTrue(p.drawing(61_499)); assertFalse(p.drawing(61_500))
        assertEquals(Pace.Mode.ASLEEP, p.mode)
    }

    @Test fun batterySaverFreezesIt() {
        val p = Pacer(); p.shown(true, 0)
        p.power(saver = true, low = false, now = 500)
        assertEquals(Pace.Mode.FROZEN, p.mode)
        assertTrue(p.drawing(500), "a moment on the way in"); assertFalse(p.drawing(2_000))
        assertFalse(p.tick(50_000)); p.stirred(50_000)
        assertEquals(Pace.Mode.FROZEN, p.mode, "frozen, no turn wakes it")
        p.touched(60_000)
        assertEquals(Pace.Mode.FROZEN, p.mode); assertTrue(p.drawing(68_999)); assertFalse(p.drawing(69_000))
        p.power(saver = true, low = true, now = 70_000)
        assertEquals(Pace.Mode.FROZEN, p.mode)
        p.power(saver = false, low = true, now = 71_000)
        assertEquals(Pace.Mode.FROZEN, p.mode, "a low battery holds it by itself")
        p.power(saver = false, low = false, now = 72_000)
        assertEquals(Pace.Mode.AWAKE, p.mode)
    }

    @Test fun batterySaverSetOutOfViewHoldsWhenItComesBack() {
        val p = Pacer()
        p.power(saver = false, low = true, now = 0)
        assertEquals(Pace.Mode.OFF, p.mode)
        p.shown(true, 1_000)
        assertEquals(Pace.Mode.FROZEN, p.mode)
        p.shown(false, 2_000); p.power(saver = false, low = false, now = 3_000); p.shown(true, 4_000)
        assertEquals(Pace.Mode.AWAKE, p.mode)
    }
}
