package com.rossgoodwin.glass.core.place

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The typed place: coordinates as people type them, rounded to about a kilometer, and a stale fix never placing
 *  anything. */
class TypedPlaceTest {
    private fun p(lat: Double, lon: Double) = TypedPlace.Point(lat, lon)

    @Test fun coordinatesAsPeopleTypeThem() {
        assertEquals(p(40.71, -74.01), TypedPlace.coordinates("40.7128, -74.0060"))
        assertEquals(p(40.71, -74.01), TypedPlace.coordinates("40.7128 -74.0060"))
        assertEquals(p(40.71, -74.01), TypedPlace.coordinates(" 40.7128,-74.006 "))
        assertEquals(p(40.71, -74.01), TypedPlace.coordinates("40.7128° N, 74.0060° W"))
        assertEquals(p(40.71, -74.01), TypedPlace.coordinates("N 40.7128 W 74.0060"))
        assertEquals(p(-33.87, 151.21), TypedPlace.coordinates("33.8688 S 151.2093 E"))
        assertEquals(p(51.48, 0.0), TypedPlace.coordinates("51.4779, -0.0015"))
        assertEquals(p(-33.87, 151.21), TypedPlace.coordinates("-33.87; 151.21"))
        assertEquals(p(40.71, -74.01), TypedPlace.coordinates("40.7128° n, 74.0060° w"), "small letters too")
    }

    @Test fun anAddressIsNotCoordinates() {
        for (a in listOf("1600 Amphitheatre Parkway, Mountain View", "10 Downing Street", "Boston", "40.7", "1 2 3",
            "74 W, 40 N", "91, 0", "0, 181", "", "40.7 N 3 Main St", "NaN, 0", "1e1, 2", "Infinity 0", "0x10 5")) {
            assertNull(TypedPlace.coordinates(a), a)
        }
    }

    @Test fun keptRoundedAndReadBackCarefully() {
        assertEquals(p(42.36, -71.06), TypedPlace.rounded(42.36012, -71.05891))
        assertNull(TypedPlace.rounded(Double.NaN, 0.0))
        val d = TypedPlace.json(p(42.36, -71.06))
        assertEquals("{\"lat\":42.36,\"lon\":-71.06}", d)
        assertEquals(p(42.36, -71.06), TypedPlace.read(d))
        assertEquals(p(42.36, -71.06), TypedPlace.read("{\"lat\":42.36012,\"lon\":-71.05891}"), "rounded again on the way back")
        assertNull(TypedPlace.read("{\"lat\":95,\"lon\":0}"))
        assertNull(TypedPlace.read("{\"lat\":\"42\",\"lon\":0}"))
        assertNull(TypedPlace.read("nonsense"))
        assertNull(TypedPlace.read(null))
        assertEquals("42.36, -71.06", TypedPlace.shown(p(42.36, -71.06)))
        assertEquals("0.00, 0.00", TypedPlace.shown(TypedPlace.rounded(-0.001, -0.001)!!), "never a minus nothing")
    }

    @Test fun aStaleFixPlacesNothing() {
        assertTrue(Place.fresh(0.0))
        assertTrue(Place.fresh(Place.AGE))
        assertFalse(Place.fresh(Place.AGE + 1), "the phone's memory of where it was")
        assertFalse(Place.fresh(Double.POSITIVE_INFINITY))
        assertTrue(Place.good(65.0))
        assertTrue(Place.good(2000.0), "an approximate fix, as Android gives it")
        assertFalse(Place.good(-1.0), "unknown")
        assertFalse(Place.good(3000.0), "too rough")
    }
}
