package com.rossgoodwin.glass.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/*
 * Nothing on the glass jumps or stands still where the page moves.
 *   - the breath and the needle's sway on the glass's own running time, held under reduced motion
 *   - that running time passing only while awake, at most a quarter second at a time, so waking never jumps
 *   - the hour ring sweeping on over a second instead of stepping, and not restarting its sweep every frame
 *   - the traditional ring's marks coming in over four seconds, at once under reduced motion
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LoopsTest {
    private fun near(what: String, want: Double, got: Double, tol: Double = 1e-3) = assertEquals(what, want, got, tol)

    @Test fun breathAndSway() {
        val s = Scene(null, null)
        s.loopT = 0.0; near("breath at its smallest", 0.0, s.breath()); near("needle at -16", -16.0, s.sway())
        s.loopT = 0.45 * 11000; near("breath full at 45%", 1.0, s.breath())
        s.loopT = 11000.0; near("breath round again", 0.0, s.breath())
        s.loopT = 0.2 * 11000; val b = s.breath(); assertTrue("breath partway: $b", b > 0.05 && b < 0.95)
        s.loopT = 28000.0; near("needle at 14", 14.0, s.sway())
        s.loopT = 42000.0; near("needle back at the middle", -1.0, s.sway(), 0.01)
        s.loopT = 56000.0; near("needle home", -16.0, s.sway())
        s.glass.calm = true
        near("reduced motion: breath full", 1.0, s.breath()); near("reduced motion: needle straight", 0.0, s.sway())
        assertFalse("reduced motion: no frames for them", s.looping(true))
        s.glass.calm = false
        assertTrue("awake: frames", s.looping(true)); assertFalse("asleep: none", s.looping(false))
    }

    @Test fun runningTime() {
        val s = Scene(null, null)
        s.loop(1000, true); near("the first draw starts the count", 0.0, s.loopT)
        s.loop(1100, true); near("100 ms awake", 100.0, s.loopT)
        s.loop(5100, true); near("a long gap counts a quarter second at most", 350.0, s.loopT)
        s.loop(5200, false); near("asleep: nothing passes", 350.0, s.loopT)
        s.loop(90000, true); near("waking: nothing jumps", 350.0, s.loopT)
        s.loop(90100, true); near("and on from there", 450.0, s.loopT)
    }

    @Test fun hourRingSweeps() {
        val c = Clock(); c.takeoff = 0L
        val t0 = 10 * 60_000L
        c.tick(t0, 282.0); near("first draw: where it has got to", 60.0, c.shown(t0))
        val t1 = t0 + 5000; c.tick(t1, 282.0)
        near("five seconds on, it hasn't moved yet", 60.0, c.shown(t1))
        near("half a second in, halfway", 60.25, c.shown(t1 + 500))
        assertTrue("moving while it sweeps", c.moving(t1 + 500, false))
        c.tick(t1 + 100, 282.0); near("a frame inside the sweep doesn't start it over", 60.25, c.shown(t1 + 500))
        near("there after a second", 60.5, c.shown(t1 + 1000))
        assertFalse("at rest after", c.moving(t1 + 1000, false))
        val t2 = t1 + 60_000; c.tick(t2, 282.0)   // a minute's moment asleep: six degrees behind
        near("asleep a minute: it sweeps from where it was", 60.5, c.shown(t2))
        near("and gets there in a second", 66.5, c.shown(t2 + 1000), 0.01)
    }

    @Test fun ringMarksComeIn() {
        val z = Zodiac()
        near("in at nothing", 0.0, z.markAlpha(0, 1000, false).toDouble())
        val mid = z.markAlpha(0, 3000, false).toDouble(); assertTrue("halfway in: $mid", mid > 0.2 && mid < 0.8)
        assertTrue("fading meanwhile", z.fading(3000))
        near("in after four seconds", 1.0, z.markAlpha(0, 5000, false).toDouble())
        assertFalse("done", z.fading(5000))
        near("reduced motion: at once", 1.0, z.markAlpha(1, 1000, true).toDouble())
        z.reset(); near("a new ring comes in again", 0.0, z.markAlpha(0, 9000, false).toDouble())
    }
}
