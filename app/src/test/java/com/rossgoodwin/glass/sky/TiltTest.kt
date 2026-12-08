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
 * The angle set by hand, for a screen with no tilt sensor (Tilt, Glass.tilt).
 *   - the angle read from the record (Tilt.KEY) as the page reads it: 90 with nothing given, a broken record or one
 *     outside 0 to 90
 *   - the rule: the angle applies only while no tilt sensor is listed and none has reported
 *   - the lean it gives the balls: the page's tiltApply (across 0, up sin(angle), north at the top)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TiltTest {
    private fun rec(v: Any) = """{"v":1,"g":{"tilt":{"v":$v,"at":1764300000000,"from":"settings"}}}"""

    @Test fun angle() {
        assertEquals("nothing given", 90.0, Tilt.deg(null), 0.0)
        assertEquals("empty", 90.0, Tilt.deg(""), 0.0)
        assertEquals("broken", 90.0, Tilt.deg("{"), 0.0)
        assertEquals("another version", 90.0, Tilt.deg("""{"v":2,"g":{"tilt":{"v":30}}}"""), 0.0)
        assertEquals("only a height", 90.0, Tilt.deg("""{"v":1,"g":{"height":{"v":198}}}"""), 0.0)
        assertEquals("set at 35", 35.0, Tilt.deg(rec(35)), 0.0)
        assertEquals("flat", 0.0, Tilt.deg(rec(0)), 0.0)
        assertEquals("past the limit", 90.0, Tilt.deg(rec(120)), 0.0)
        assertEquals("under it", 90.0, Tilt.deg(rec(-4)), 0.0)
        assertEquals("not a number", 90.0, Tilt.deg(rec("\"x\"")), 0.0)
    }

    @Test fun rule() {
        assertTrue("no sensor listed, none reported", Tilt.applies(false, false))
        assertFalse("a sensor reported", Tilt.applies(false, true))
        assertFalse("a sensor listed", Tilt.applies(true, false))
    }

    @Test fun lean() {
        for (d in listOf(0.0, 35.0, 90.0)) {
            val g = Glass(); g.tilt(d); g.settle()
            assertEquals("aim north at $d", 0.0, g.aim!!, 0.0)
            assertEquals("across at $d", 0.0, g.big.tx, 1e-12)
            assertEquals("up at $d", sin(d * RAD), g.big.ty, 1e-12)
            assertEquals("small ball up at $d", sin(d * RAD), g.small.ty, 1e-12)
        }
        val g = Glass(); g.tilt(90.0); g.settle(); g.tilt(20.0)
        var t = 0; while (!g.step(1 / 60.0) && t < 60 * 30) t++
        assertEquals("a new angle: the spring carries it there", sin(20 * RAD), g.big.ty, 1e-3)
        assertTrue("and comes to rest", t < 60 * 30)
    }
}
