package com.rossgoodwin.glass.core.instruments

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * Wind, Air and Cloud from MET Norway: what goes out, when, and how the answer reaches the holder; and the reading of
 * Locationforecast 2.0's "compact" answer, against a small hand-made copy of its documented shape.
 */
class WeatherTest {
    private val min = 60000L
    private val noon = 1_796_644_800_000   // 2026-12-07T12:00:00Z

    @Test fun thePlaceSentIsRoundedToAboutAKilometer() {
        val s = Weather.Spot(51.477_928, -0.001_545)
        assertEquals(51.48, s.lat, 1e-9)
        assertEquals(0.0, s.lon, 1e-9)
        assertEquals("51.48", s.latText); assertEquals("0.00", s.lonText, "never a minus on nothing")
        assertEquals(Weather.Spot(-33.8688, 151.2093), Weather.Spot(-33.871, 151.211), "a few hundred meters: the same place")
        assertNotEquals(Weather.Spot(-33.8688, 151.2093), Weather.Spot(-33.8888, 151.2093))
        assertEquals(-170.0, Weather.Spot(0.0, 190.0).lon, 1e-9, "longitude wrapped")
        assertEquals("-33.87", Weather.Spot(-33.8688, 151.2093).latText); assertEquals("151.21", Weather.Spot(-33.8688, 151.2093).lonText)
        assertEquals("-0.05", Weather.Spot(-0.049, 7.004).latText); assertEquals("7.00", Weather.Spot(-0.049, 7.004).lonText)
        // never finer than the grid, wherever the fix came from
        var lat = -89.9
        while (lat < 89.9) {
            val t = Weather.Spot(lat, lat * 2)
            assertTrue(Regex("-?\\d+\\.\\d\\d").matches(t.latText) && Regex("-?\\d+\\.\\d\\d").matches(t.lonText), "$t")
            assertEquals(lat, t.lat, 0.005 + 1e-9)
            lat += 7.31
        }
    }

    @Test fun theRequestCarriesTheRoundedPlaceAndNothingElse() {
        assertEquals("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=59.91&lon=10.75", Met.url(Weather.Spot(59.9139, 10.7522)))
        assertEquals("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=-33.87&lon=151.21", Met.url(Weather.Spot(-33.8688, 151.2093)))
        assertEquals("Glass-Android/1.0 github.com/rossgoodwin/glass-android", Met.agent("1.0"))
    }

    @Test fun nothingIsAskedOffScreenOrWithoutAPlace() {
        val a = Weather.Asking(); val p = Weather.Spot(40.0, -74.0)
        assertNull(a.due(null, true, 0), "no place, no ask")
        assertNull(a.due(p, false, 0), "not on screen, no ask")
        assertEquals(5, a.due(p, true, 5), "first showing with a place: now")
    }

    @Test fun askedNoMoreOftenThanEveryFifteenMinutes() {
        val a = Weather.Asking(); val p = Weather.Spot(40.0, -74.0)
        assertEquals(15 * min, Weather.FLOOR)
        a.asked()
        assertNull(a.due(p, true, 1), "one ask out at a time")
        a.answered(p, 0, 31 * min)
        assertEquals(31 * min, a.due(p, true, 1), "the answer's expiry")
        a.answered(p, 0, 2 * min)
        assertEquals(Weather.FLOOR, a.due(p, true, 1), "never sooner than the floor")
        a.answered(p, 0, null)
        assertEquals(Weather.FLOOR, a.due(p, true, 1))
        // the glass off the screen and back within the expiry: no new ask
        a.answered(p, 0, 20 * min)
        assertNull(a.due(p, false, 3 * min))
        assertEquals(20 * min, a.due(p, true, 4 * min))
    }

    @Test fun aMoveToAnotherPlaceAsksAtOnce() {
        val a = Weather.Asking(); val p = Weather.Spot(40.0, -74.0)
        a.answered(p, 0, 20 * min)
        assertEquals(20 * min, a.due(Weather.Spot(40.001, -74.001), true, min), "the same rounded place")
        assertEquals(min, a.due(Weather.Spot(40.05, -74.0), true, min), "a new place: now")
    }

    @Test fun aFailureWaitsBeforeAskingAgain() {
        val a = Weather.Asking(); val p = Weather.Spot(40.0, -74.0)
        a.asked(); a.failed(10 * min)
        assertEquals(10 * min + Weather.RETRY, a.due(p, true, 11 * min))
        a.answered(p, 16 * min, 30 * min)
        assertEquals(31 * min, a.due(p, true, 17 * min), "the floor past the answer")
    }

    @Test fun theAnswerInTheRingsUnits() {
        assertEquals(Weather.Reading(0.0, 7.0, 12.3, 37.0), Weather.Reading.from(359.6, 7.4, 12.345, 0.374))
        assertEquals(Weather.Reading(270.0, 0.0, null, 100.0), Weather.Reading.from(-90.0, -1.0, Double.NaN, 1.2))
    }

    /** Each reading lands with its fetch time and ages by the ring's rules; Pressure keeps its own. */
    @Test fun eachAgesByItsFetchTime() {
        val r = Readings()
        r.wx = Readings.Wx(baro = 1016.0, trend = "rising"); r.got["baro"] = 100 * min
        Weather.apply(Weather.Reading(250.0, 12.0, 8.5, 60.0), r, 0)
        assertEquals(Readings.Wx(1016.0, "rising", 250.0, 12.0, 8.5, 60.0), r.wx)
        for (g in Weather.GAUGES) {
            assertTrue(r.have(g, 10 * min), g)
            assertTrue(r.age(g, 60 * min) > Readings.AGE_DOT, "$g dotting past half an hour")
            assertTrue(!r.have(g, 121 * min), "$g gone past two hours")
        }
        assertTrue(r.have("baro", 121 * min), "Pressure ages by its own time")
        // a figure missing from the next answer clears its instrument
        Weather.apply(Weather.Reading(null, null, 9.0, 55.0), r, 5 * min)
        assertTrue(!r.have("wind", 6 * min))
        assertTrue(r.have("temp", 6 * min))
    }

    @Test fun theMostAsksAVisitCanMake() {
        assertEquals(1, Weather.mostCalls(0))
        assertEquals(1, Weather.mostCalls(14))
        assertEquals(5, Weather.mostCalls(60))
        assertEquals(6, Weather.mostCalls(60, moves = 1))
    }

    // ---------------------------------------------------------------- MET Norway's answer
    private val fixture: String get() = String(BoardTest.fixture("met-compact.json"))

    @Test fun theForecastReads() {
        val f = Met.parse(fixture)
        assertEquals(4, f.hours.size)
        assertEquals(noon, f.hours[0].at)
        assertEquals(14.0, f.altitude, "the ground's height at the place, meters")
        val h = f.hours[0]
        assertEquals(215.6, h.windFrom); assertEquals(4.2, h.windMs); assertEquals(-2.35, h.tempC); assertEquals(87.5, h.cloudPct); assertEquals(1008.4, h.seaLevelHPa)
    }

    @Test fun windInKnotsAirCloudAndPressureNow() {
        val f = Met.parse(fixture)
        // 4.2 m/s is 8.16 knots; -2.35 rounds away from zero at a tenth; 87.5 percent rounds up
        assertEquals(Weather.Reading(216.0, 8.0, -2.4, 88.0), f.reading(noon + 10 * min))
        assertEquals(1008.4, f.pressure(noon + 10 * min))
        // 13:00's hour is nearest from 12:31 on: 359.7 degrees is north again, 0.2 m/s is calm
        assertEquals(Weather.Reading(0.0, 0.0, -2.0, 100.0), f.reading(noon + 31 * min))
        assertEquals(1007.9, f.pressure(noon + 31 * min))
        // an hour with no cloud figure: Cloud stands empty, the rest read (6 m/s is 11.66 knots)
        assertEquals(Weather.Reading(12.0, 12.0, -1.6, null), f.reading(noon + 2 * 60 * min))
        // an hour with nothing in it
        assertEquals(Weather.Reading(null, null, null, null), f.reading(noon + 3 * 60 * min))
        assertNull(f.pressure(noon + 3 * 60 * min))
        // an answer held too long is no reading
        assertNotNull(f.reading(noon - 2 * 60 * min))
        assertNull(f.reading(noon + 6 * 60 * min)); assertNull(f.pressure(noon - 3 * 60 * min))
        assertEquals(1.9438, Met.KT_MS, 0.0001)
    }

    @Test fun aBrokenAnswerIsNoForecast() {
        assertFailsWith<Json.Bad> { Met.parse("<html>Too many requests</html>") }
        assertFailsWith<Json.Bad> { Met.parse("{}") }
        assertFailsWith<Json.Bad> { Met.parse("""{"properties":{"timeseries":[]}}""") }
        assertFailsWith<Json.Bad> { Met.parse("""{"properties":{"timeseries":[{"time":"soon","data":{}}]}}""") }
        // no geometry: the forecast reads, with no height; a pressure no air has is dropped
        val f = Met.parse("""{"properties":{"timeseries":[{"time":"2026-12-07T12:00:00Z","data":{"instant":{"details":{"air_temperature":3,"air_pressure_at_sea_level":0}}}}]}}""")
        assertNull(f.altitude); assertEquals(3.0, f.hours[0].tempC); assertNull(f.hours[0].seaLevelHPa)
    }

    @Test fun theAnswersDates() {
        assertEquals(noon + 31 * min + 9000, Met.httpDate("Mon, 07 Dec 2026 12:31:09 GMT"))
        assertNull(Met.httpDate(null)); assertNull(Met.httpDate("0")); assertNull(Met.httpDate("-1"))
    }

    @Test fun theSmallReader() {
        val o = Json.obj(Json.parse(""" {"a":[1,-2.5e1,true,false,null,"x\né\"y"],"b":{}, "c":[]} """))!!
        assertEquals(listOf(1.0, -25.0, true, false, null, "x\né\"y"), o["a"])
        assertEquals(emptyMap<String, Any?>(), o["b"]); assertEquals(emptyList<Any?>(), o["c"])
        for (bad in listOf("", "{", "[1,]", "{\"a\":1,}", "{\"a\" 1}", "nul", "\"open", "1 2", "{a:1}")) assertFailsWith<Json.Bad>(bad) { Json.parse(bad) }
    }
}
