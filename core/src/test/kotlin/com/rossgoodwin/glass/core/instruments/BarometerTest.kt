package com.rossgoodwin.glass.core.instruments

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * The barometer: the reduction to sea level against the standard atmosphere's own figures, the record's keeping, the
 * three-hour rule, and no trend until three hours exist.
 */
class BarometerTest {
    @Test fun seaLevelFollowsTheStandardAtmosphere() {
        assertEquals(1013.25, Barometer.seaLevel(1013.25, 0.0), 1e-9)
        // the standard atmosphere's own pressures: 300 m at 977.72 hPa, 1000 m at 898.75, 2000 m at 794.95
        assertEquals(1013.25, Barometer.seaLevel(977.72, 300.0), 0.1)
        assertEquals(1013.25, Barometer.seaLevel(898.75, 1000.0), 0.1)
        assertEquals(1013.25, Barometer.seaLevel(794.95, 2000.0), 0.1)
        // below sea level the sea-level figure is lower than the station's
        assertTrue(Barometer.seaLevel(1065.0, -430.0) < 1065)
    }

    @Test fun theRecordKeepsOneEveryStepAndNothingPastThreeHoursAndASlack() {
        var r = PressureRecord()
        for (m in 0L..400L) r = Barometer.keep(r, 1000 + m / 100.0, 1_000_000 + m)
        assertEquals(1_000_000 + 400 - Barometer.KEEP, r.samples.first().minute, "nothing older than the span and its slack")
        assertEquals(1_000_400, r.samples.last().minute)
        for ((a, b) in r.samples.zipWithNext()) assertEquals(Barometer.STEP, b.minute - a.minute)
        assertEquals(10040, r.samples.last().tenths, "tenths of a hectopascal")
        assertTrue(r.samples.size <= (Barometer.KEEP / Barometer.STEP).toInt() + 1)
        // a clock set back starts it over
        r = Barometer.keep(r, 1000.0, 999_000)
        assertEquals(listOf(PressureRecord.Sample(999_000, 10000)), r.samples)
    }

    @Test fun noTrendUntilThreeHoursExist() {
        var r = PressureRecord(); val m = 2_000_000L
        for (i in 0..36) r = Barometer.keep(r, 1010.0, m + i * 5)   // 0 to 180 minutes
        assertNull(Barometer.change(r, 1014.0, m + 160), "two hours forty: no arrow")
        assertNull(Barometer.trend(Barometer.change(r, 1014.0, m + 179)), "a minute short of three hours: none")
        assertEquals(4.0, Barometer.change(r, 1014.0, m + 180)!!, 1e-9, "three hours: the arrow")
        assertEquals(4.0, Barometer.change(r, 1014.0, m + 182)!!, 1e-9, "the latest from three hours back or more")
        // a gap: the app wasn't open three hours ago
        val gap = PressureRecord(listOf(PressureRecord.Sample(m, 10100), PressureRecord.Sample(m + 300, 10100)))
        assertNull(Barometer.change(gap, 1010.0, m + 320), "nothing from 180 to 195 minutes back")
        assertEquals(2.0, Barometer.change(gap, 1012.0, m + 190)!!, 1e-9, "the reading 190 minutes back stands within the slack")
        assertNull(Barometer.change(gap, 1012.0, m + 196), "196 minutes back is past the slack")
    }

    @Test fun theRule() {
        assertEquals("rising", Barometer.trend(1.2))
        assertEquals("steady", Barometer.trend(1.0), "past +1")
        assertEquals("steady", Barometer.trend(1.04), "compared at a tenth")
        assertEquals("rising", Barometer.trend(1.06))
        assertEquals("steady", Barometer.trend(-1.0))
        assertEquals("falling", Barometer.trend(-1.5))
        assertEquals("falling", Barometer.trend(-1.06))
        assertEquals("steady", Barometer.trend(0.0))
        assertNull(Barometer.trend(null))
        val w = Barometer.wx(1016.6, -2.0)
        assertEquals(1017.0, w.baro, "whole hectopascals")
        assertEquals("falling", w.trend)
        assertNull(w.windDir); assertNull(w.tempC); assertNull(w.cloud)
    }

    @Test fun theRecordHoldsNoPlaceAndNoAltitude() {
        val r = Barometer.keep(PressureRecord(), Barometer.seaLevel(950.0, 540.0), 3_000_000)
        val s = Json.obj(Json.list(Json.obj(Json.parse(r.json()))!!["samples"])!![0])!!
        assertEquals(setOf("m", "p"), s.keys, "the minute and the sea-level pressure, nothing else")
        assertEquals(r, PressureRecord.from(r.json()))
        assertEquals(PressureRecord(), PressureRecord.from(null))
        assertEquals(PressureRecord(), PressureRecord.from("{\"samples\":"), "an unreadable record starts over")
        assertEquals(PressureRecord(), PressureRecord.from("{}"))
    }

    @Test fun pressureAgesByItsOwnTimeWhereItHasOne() {
        val r = Readings(); r.wx = Barometer.wx(1000.0, null)
        r.got["wx"] = 0; r.got["baro"] = 50 * 60000L
        assertEquals(10 * 60000L, r.age("baro", 60 * 60000L), "its own time")
        assertEquals(60 * 60000L, r.age("wind", 60 * 60000L), "the weather's")
        r.got.remove("baro")
        assertEquals(60 * 60000L, r.age("baro", 60 * 60000L), "with the weather")
        assertTrue(r.have("baro", 60 * 60000L))
        assertTrue(!r.have("wind", 60 * 60000L), "Wind stands empty")
    }
}
