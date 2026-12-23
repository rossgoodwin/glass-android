package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.runes.RuneDrawing
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LinesJs: the browser's arithmetic. The twins hold it on the page's own inputs; these hold the rules on their own,
// and the far ranges the twins seldom reach.
class LinesJsTest {
    private val Js = LinesJs

    @Test fun roundGoesHalvesUp() {
        assertEquals(3.0, Js.round(2.5))
        assertEquals(-2.0, Js.round(-2.5))
        assertEquals(-3.0, Js.round(-2.6))
        assertEquals(0.0, Js.round(0.49999999999999994))   // floor(x + 0.5) would say 1
        assertEquals(4503599627370496.0, Js.round(4503599627370495.5))
    }

    @Test fun numWritesAsThePageDoes() {
        assertEquals("12.5", Js.num(12.5, 1))
        assertEquals("12", Js.num(12.04, 1))
        assertEquals("-3", Js.num(-3.0, 2))
        assertEquals("0", Js.num(-0.004, 2))       // never "-0"
        assertEquals("0.11", Js.num(0.105, 2))     // 10.5 after scaling, which rounds up
        assertEquals("1.1", Js.num(1.1, 2))
        assertEquals("1.07", Js.num(1.07, 2))
        assertEquals("-1.2", Js.num(-1.25, 1))     // -12.5 rounds up, to -12
        assertEquals("NaN", Js.num(Double.NaN, 1))
        assertEquals("-Infinity", Js.num(Double.NEGATIVE_INFINITY, 2))
    }

    @Test fun numIsTheRuneEnginesNumber() {
        for (v in listOf(0.0, 1.005, -2.675, 12.345, 99.999, -0.001, 1234.5678, 0.07)) assertEquals(RuneDrawing.f(v), Js.num(v, 2), "$v")
    }

    @Test fun strWritesAsStringDoes() {
        assertEquals("26", Js.str(26.0))
        assertEquals("0", Js.str(-0.0))
        assertEquals("0.55", Js.str(0.55))
        assertEquals("100000000000000000000", Js.str(1e20))
    }

    @Test fun stringWritesAnyDouble() {
        assertEquals("1e+21", Js.string(1e21))
        assertEquals("1.5e-7", Js.string(1.5e-7))
        assertEquals("0.000001", Js.string(1e-6))
        assertEquals("0.1", Js.string(0.1))
        assertEquals("0.30000000000000004", Js.string(0.1 + 0.2))
        assertEquals("123456789012345680000", Js.string(123456789012345680000.0))
        assertEquals("5e-324", Js.string(Double.MIN_VALUE))
        assertEquals("1.7976931348623157e+308", Js.string(Double.MAX_VALUE))
        assertEquals("-2.5", Js.string(-2.5))
        assertEquals("1e+23", Js.string(1e23))
    }

    @Test fun fixedAndGrouped() {
        assertEquals("1.00", Js.fixed(1.005, 2))
        assertEquals("-0.00", Js.fixed(-0.001, 2))
        assertEquals("0.00", Js.fixed(-0.0, 2))
        assertEquals("2.5", Js.fixed(2.45, 1))     // the double is just over
        assertEquals("3", Js.fixed(2.5, 0))
        assertEquals("12.000", Js.fixed(12.0, 3))
        assertEquals("0.1", Js.fixed(0.05, 1))
        assertEquals("4,503,599,627,370,496", Js.grouped(4503599627370496L))
        assertEquals("-1,000", Js.grouped(-1000))
        assertEquals("999", Js.grouped(999))
        assertEquals(4294967295L, Js.uint32(-1.0))
        assertEquals(0L, Js.uint32(4294967296.0))
        assertEquals(0L, Js.uint32(Double.NaN))
    }

    @Test fun powTakesTheTreesPowers() {
        assertEquals(0.33362176000000005, Js.pow(0.76, 4.0))
        assertEquals(1024.0, Js.pow(2.0, 10.0))
        assertEquals(3.0, Js.pow(9.0, 0.5))
        assertTrue(Js.pow(-8.0, 1.0 / 3).isNaN())
        assertEquals(Double.POSITIVE_INFINITY, Js.pow(0.0, -1.0))
        assertEquals(-8.0, Js.pow(-2.0, 3.0))
        assertEquals(1.0, Js.pow(5.0, 0.0))
    }

    @Test fun powIsNeverFarFromTheSystems() {
        val r = Random(1)
        repeat(20_000) {
            val x = r.nextDouble(0.01, 40.0); val y = r.nextDouble(-12.0, 12.0)
            val a = Js.pow(x, y); val b = StrictMath.pow(x, y)
            assertTrue(abs(a - b) <= 2 * Math.ulp(b), "pow($x, $y)")
        }
    }

    @Test fun farArgumentsAreReducedExactly() {
        val want = listOf(
            listOf(1e22, 3.0, 0.5506189342358097, -7.985621383147488e-18),
            listOf(1e7, 6.0, -0.4340490172675572, -2.1635325148744475e-17),
            listOf(5e15, 3.0, -0.44708370221371335, 6.967046892366922e-18),
            listOf(123456.789, 3.0, 0.051695555104518884, -2.625167606020146e-18),
        )
        for ((x, n, y0, y1) in want) {
            val y = DoubleArray(2)
            val got = Js.remPio2(x, y)
            assertEquals(n.toInt(), got and 7, "$x")
            assertEquals(y0, y[0], "$x")
            assertTrue(abs(y[1] - y1) < 1e-26, "$x")
        }
        assertEquals(0.0, Js.sin(0.0))
        assertEquals(1.0, Js.cos(0.0))
        assertEquals(0.0, Js.tan(0.0))
        assertTrue(Js.sin(Double.POSITIVE_INFINITY).isNaN())
        assertTrue(Js.tan(Double.NaN).isNaN())
        assertTrue(1.0 / Js.sin(-0.0) < 0)
    }

    @Test fun trigIsNeverFarFromTheSystems() {
        val r = Random(2)
        for (range in listOf(1.0, 10.0, 1e4, 1e7, 1e15, 1e300)) {
            repeat(5_000) {
                val x = r.nextDouble(-range, range)
                for ((mine, theirs, name) in listOf(Triple(Js.sin(x), StrictMath.sin(x), "sin"), Triple(Js.cos(x), StrictMath.cos(x), "cos")))
                    assertTrue(abs(mine - theirs) <= 2 * maxOf(Math.ulp(theirs), java.lang.Double.MIN_NORMAL), "$name($x)")
                val t = Js.tan(x); val u = StrictMath.tan(x)
                assertTrue(abs(t - u) <= 4 * Math.ulp(u), "tan($x)")
            }
        }
    }

    @Test fun theJSONReaderKeepsNumbersExact() {
        val j = LinesJSON.parse("[0.1, -2.5e-3, 1e22, 0.33362176000000005, true, null, \"a\\u00e9\\n\\\"\", {\"b\": 1, \"a\": 2}]")
        assertEquals(0.1, j[0]?.double)
        assertEquals(-0.0025, j[1]?.double)
        assertEquals(1e22, j[2]?.double)
        assertEquals(0.33362176000000005, j[3]?.double)
        assertEquals(true, j[4]?.bool)
        assertEquals(true, j[5]?.isNull)
        assertEquals("aé\n\"", j[6]?.string)
        assertEquals(listOf("b", "a"), j[7]?.keys)
        assertTrue(runCatching { LinesJSON.parse("[1,]x") }.isFailure)
        assertEquals(j, LinesJSON.parse(j.shown.replace("\n", "\\n")))
    }
}
