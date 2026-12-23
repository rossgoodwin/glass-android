package com.rossgoodwin.glass.core.instruments

import com.rossgoodwin.glass.core.instruments.TypedAltitude.Unit.FEET
import com.rossgoodwin.glass.core.instruments.TypedAltitude.Unit.METERS
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The typed altitude: feet or meters, whole meters kept, the Dead Sea to above Everest and nothing outside, and the
 *  order the altitudes are taken in. */
class TypedAltitudeTest {
    @Test fun feetOnlyForUSCustomary() {
        assertEquals(FEET, TypedAltitude.unit("ussystem"))
        assertEquals(FEET, TypedAltitude.unit("USSystem"))
        assertEquals(METERS, TypedAltitude.unit("uksystem"))
        assertEquals(METERS, TypedAltitude.unit("metric"))
        assertEquals(METERS, TypedAltitude.unit(null))
        assertEquals(METERS, TypedAltitude.unit(metric = true)); assertEquals(FEET, TypedAltitude.unit(metric = false))
    }

    @Test fun typedFiguresKeptInWholeMeters() {
        assertEquals(300, TypedAltitude.meters(300.0, METERS))
        assertEquals(305, TypedAltitude.meters(1000.0, FEET))
        assertEquals(-423, TypedAltitude.meters(-1388.0, FEET), "the Dead Sea's shore")
        assertEquals(8849, TypedAltitude.meters(29032.0, FEET), "Everest")
        assertEquals(0, TypedAltitude.meters(0.0, FEET))
    }

    @Test fun nothingOutsideTheRange() {
        assertNull(TypedAltitude.meters(-451.0, METERS))
        assertNull(TypedAltitude.meters(9001.0, METERS))
        assertNull(TypedAltitude.meters(30000.0, FEET))
        assertNull(TypedAltitude.meters(Double.NaN, METERS))
        assertNull(TypedAltitude.meters(Double.POSITIVE_INFINITY, FEET))
    }

    @Test fun shownBackInTheUnit() {
        assertEquals(1001, TypedAltitude.shown(305, FEET))
        assertEquals(305, TypedAltitude.shown(305, METERS))
        for (f in listOf(0, 12, 1000, 5280, -200)) {
            val m = assertNotNull(TypedAltitude.meters(f.toDouble(), FEET))
            assertTrue(abs(TypedAltitude.shown(m, FEET) - f) <= 2, "$f ft round trip, within a meter")
        }
    }

    @Test fun aKeptValueIsReadOnlyInRange() {
        assertEquals(120.0, TypedAltitude.read(120))
        assertEquals(120.0, TypedAltitude.read(120.0))
        assertEquals(-20.0, TypedAltitude.read(-20L))
        assertNull(TypedAltitude.read(null))
        assertNull(TypedAltitude.read("120"))
        assertNull(TypedAltitude.read(20000))
        assertNull(TypedAltitude.read(Double.NaN))
    }

    @Test fun aDevicesOwnAltitudeWins() {
        assertEquals(50.0, TypedAltitude.used(50.0, 300.0))
        assertEquals(300.0, TypedAltitude.used(null, 300.0))
        assertNull(TypedAltitude.used(null, null))
    }

    @Test fun theTypedOneComesFirstThenTheGroundsThenTheWeathers() {
        assertEquals(TypedAltitude.From.TYPED to 300.0, TypedAltitude.pick(300.0, 14.0, 20.0))
        assertEquals(TypedAltitude.From.GROUND to 14.0, TypedAltitude.pick(null, 14.0, 20.0))
        assertEquals(TypedAltitude.From.WEATHER to 20.0, TypedAltitude.pick(null, null, 20.0))
        assertNull(TypedAltitude.pick(null, null, null))
    }
}

/** The altitude from the weather service's sea-level pressure: `seaLevel` turned round, and nothing silly. */
class WeatherAltitudeTest {
    @Test fun theReductionTurnedRound() {
        for (h in listOf(-400.0, 0.0, 120.0, 300.0, 1600.0, 4000.0)) {
            val p = 1013.25 / Barometer.seaLevel(1.0, h)   // the station pressure that reduces to 1013.25
            val back = assertNotNull(Barometer.altitude(p, 1013.25))
            assertEquals(h, back, 0.01)
        }
        assertEquals(300.0, assertNotNull(Barometer.altitude(977.72, 1013.2)), 3.0)
    }

    @Test fun nothingFromFiguresThatArentPressures() {
        assertNull(Barometer.altitude(0.0, 1013.0))
        assertNull(Barometer.altitude(1000.0, Double.NaN))
        assertNull(Barometer.altitude(300.0, 1013.0), "about 9 km up: past the range")
        assertNull(Barometer.altitude(1100.0, 1013.0), "far below the Dead Sea")
    }

    @Test fun theWeathersPressureTakenOnlyWhenItIsOne() {
        assertEquals(1016.4, Weather.seaLevel(1016.4))
        assertNull(Weather.seaLevel(101.6), "kilopascals by mistake")
        assertNull(Weather.seaLevel(Double.NaN))
        assertNull(Weather.seaLevel(null))
    }
}
