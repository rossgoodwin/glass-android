package com.rossgoodwin.glass.core.place

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The place the sky is drawn for: a fix good enough, the first, or one that has really moved; and "Where is Mars". */
class PlaceTest {
    @Test fun distance() {
        assertEquals(111.2, Place.km(0.0, 0.0, 1.0, 0.0), 0.1, "a degree of latitude")
        assertEquals(5570.0, Place.km(51.4779, -0.0015, 40.6892, -74.0445), 15.0, "Greenwich to the Statue of Liberty")
        assertEquals(21.9, Place.km(10.0, 179.9, 10.0, -179.9), 0.2, "across the date line, the short way")
    }

    @Test fun whatPlacesTheSky() {
        assertTrue(Place.takes(40.7, -74.0, 65.0, null), "the first good fix")
        assertTrue(Place.takes(40.7, -74.0, 2000.0, null), "an approximate fix, as Android gives it")
        assertFalse(Place.takes(40.7, -74.0, 5000.0, null), "a fix too rough")
        assertFalse(Place.takes(40.7, -74.0, -1.0, null), "no fix")
        assertFalse(Place.takes(40.7, -74.0, Double.NaN, null))
        assertFalse(Place.takes(Double.NaN, -74.0, 10.0, null))
        assertFalse(Place.takes(91.0, -74.0, 10.0, null))
        assertFalse(Place.takes(40.72, -74.01, 10.0, 40.7 to -74.0), "2.3 km: the sky stays")
        assertTrue(Place.takes(40.8, -74.0, 10.0, 40.7 to -74.0), "11 km: the sky moves")
    }

    @Test fun roundedToAboutAKilometer() {
        assertEquals(51.48, Place.round(51.477_928)); assertEquals(-0.0, Place.round(-0.001_545), 0.0)
        assertEquals(-33.87, Place.round(-33.8688)); assertEquals(151.21, Place.round(151.2093))
        var d = -179.99
        while (d < 180) { val r = Place.round(d); assertEquals(Math.rint(r * 100), r * 100, 1e-6, "$d"); assertEquals(d, r, 0.005 + 1e-9); d += 3.337 }
    }

    // ---------------------------------------------------------------- where
    private val sky: (String, Double, Double) -> DoubleArray? = { b, _, _ -> if (b == "Sun") doubleArrayOf(181.4, 38.6) else doubleArrayOf(-45.2, -12.5) }
    private val planets: (String) -> Boolean = { it in setOf("Sun", "Moon", "Mars") }

    @Test fun theGatesComeInOrderBeforeThePlace() {
        val here = 51.48 to 0.0
        assertEquals(Where.Answer.Risk, Where.answer("Mars", false, planets, here, sky), "the risk screen first")
        assertEquals(Where.Answer.NoSky, Where.answer("Mars", true, null, here, sky), "no sky chosen, no answer")
        assertEquals(Where.Answer.Past, Where.answer("Pluto", true, planets, here, sky))
        assertEquals(Where.Answer.Past, Where.answer("Vulcan", true, planets, here, sky), "no such body")
        assertEquals(Where.Answer.NoPlace, Where.answer("Mars", true, planets, null, sky))
        assertNull(Where.gate("Mars", true, planets))
        var read = false
        Where.answer("Mars", false, planets, here) { _, _, _ -> read = true; null }
        assertFalse(read, "a refused answer reads nothing")
    }

    @Test fun aBodyIsPlacedByTheSkysOwnFigures() {
        val here = 51.48 to 0.0
        assertEquals(Where.Answer.Up(4, 181, 39), Where.answer("Sun", true, planets, here, sky), "south, 39 degrees up")
        assertEquals(Where.Answer.Down(7, 315, 13), Where.answer("Mars", true, planets, here, sky), "northwest, below the horizon")
        assertEquals(Where.Answer.NoPlace, Where.locate(null))
        assertEquals(Where.Answer.NoPlace, Where.locate(doubleArrayOf(Double.NaN, 3.0)))
        assertEquals(Where.Answer.Up(0, 0, 0), Where.locate(doubleArrayOf(359.6, 0.0)), "360 is north again; on the horizon counts as up")
    }

    @Test fun eightPoints() {
        assertEquals(0, Where.point(0.0)); assertEquals(0, Where.point(22.4)); assertEquals(1, Where.point(22.5))
        assertEquals(4, Where.point(180.0)); assertEquals(0, Where.point(337.5)); assertEquals(0, Where.point(359.9))
        assertEquals(6, Where.point(292.0)); assertEquals(7, Where.point(293.0))
        assertEquals("where.point.southeast", Where.pointKey(3))
    }
}
