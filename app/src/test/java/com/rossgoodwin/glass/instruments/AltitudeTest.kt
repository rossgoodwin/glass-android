package com.rossgoodwin.glass.instruments

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.instruments.Barometer
import com.rossgoodwin.glass.core.instruments.PressureRecord
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.core.instruments.TypedAltitude
import com.rossgoodwin.glass.core.instruments.TypedAltitude.From
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import com.rossgoodwin.glass.units.UnitsBook
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor
import java.util.Locale

/*
 * Pressure's altitude: the typed one first, then the ground's height, then one worked out from the weather's
 * pressure; what the phone keeps of it; and Pressure on a phone with no barometer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AltitudeTest {
    private val min = Samples.MIN
    private val noon = Samples.NOON
    private val oslo = 59.91 to 10.75
    private lateinit var c: Context
    private lateinit var book: Book

    @Before fun fresh() {
        c = org.robolectric.RuntimeEnvironment.getApplication()
        book = Book(c); book.prefs.edit().clear().commit()
    }

    private fun barometer(): SensorManager {
        val m = c.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        shadowOf(m).addSensor(ShadowSensor.newInstance(Sensor.TYPE_PRESSURE))
        return m
    }
    private fun baro(p: PressureSource): Double? { val r = Readings(); p.into(r); return r.wx?.baro }

    // ---------------------------------------------------------------- the record
    @Test fun theTypedAltitudeIsOneWholeNumberOfMeters() {
        assertNull(AltitudeBook.typed(book.prefs))
        assertEquals("kept in whole meters, and shown back from them", true to "1001", AltitudeBook.commit(book.prefs, "1,000", TypedAltitude.Unit.FEET, Locale.US))
        assertEquals(305, book.prefs.all[AltitudeBook.TYPED]); assertEquals(305.0, AltitudeBook.typed(book.prefs))
        assertEquals("the same figure again changes nothing", false to "1001", AltitudeBook.commit(book.prefs, "1000", TypedAltitude.Unit.FEET, Locale.US))
        assertEquals("305", AltitudeBook.shown(book.prefs, TypedAltitude.Unit.METERS)); assertEquals("1001", AltitudeBook.shown(book.prefs, TypedAltitude.Unit.FEET))
        assertEquals("past Everest: what stands stays", false to "305", AltitudeBook.commit(book.prefs, "9001", TypedAltitude.Unit.METERS, Locale.US))
        assertEquals("not a figure", false to "305", AltitudeBook.commit(book.prefs, "high up", TypedAltitude.Unit.METERS, Locale.US))
        assertEquals(true to "-423", AltitudeBook.commit(book.prefs, " -423 ", TypedAltitude.Unit.METERS, Locale.US))
        assertEquals("emptied: cleared", true to "", AltitudeBook.commit(book.prefs, "  ", TypedAltitude.Unit.METERS, Locale.US))
        assertFalse(book.prefs.contains(AltitudeBook.TYPED))
        assertEquals(false to "", AltitudeBook.commit(book.prefs, "", TypedAltitude.Unit.METERS, Locale.US))
        assertEquals(setOf("altitude.typed"), AltitudeBook.keys)
    }

    @Test fun aFigureAsAPersonTypesIt() {
        assertEquals(1250.0, AltitudeBook.number("1,250", Locale.US)!!, 0.0)
        assertEquals(1250.0, AltitudeBook.number("1.250", Locale.GERMANY)!!, 0.0)
        assertEquals(12.5, AltitudeBook.number("12,5", Locale.FRANCE)!!, 0.0)
        assertEquals(-20.0, AltitudeBook.number("−20", Locale.US)!!, 0.0)
        for (bad in listOf("", "12 m", "abc", "NaN", "1e3x", "--5")) assertNull(bad, AltitudeBook.number(bad, Locale.US))
    }

    @Test fun aKeptValueOfAnotherKindIsNoAltitude() {
        book.prefs.edit().putString(AltitudeBook.TYPED, "305").commit(); assertNull(AltitudeBook.typed(book.prefs))
        book.prefs.edit().putInt(AltitudeBook.TYPED, 20000).commit(); assertNull(AltitudeBook.typed(book.prefs))
    }

    @Test fun feetOnlyWhereHeightsAreMeasuredInThem() {
        // the app's units decide (UnitsBook): feet where the phone measures the US way, meters everywhere else
        assertFalse(UnitsBook.metric(Locale.US)); assertTrue(UnitsBook.metric(Locale.UK)); assertTrue(UnitsBook.metric(Locale.FRANCE))
        assertTrue("a US phone set to metric", UnitsBook.metric(Locale.forLanguageTag("en-US-u-ms-metric")))
    }

    // ---------------------------------------------------------------- which altitude
    @Test fun theTypedAltitudeComesBeforeTheGroundsHeight() {
        val p = PressureSource(book, barometer())
        p.altitude(14.0, noon)
        assertTrue(p.station(1010.0, noon)); assertEquals(From.GROUND, p.state().from)
        assertEquals(Math.round(Barometer.seaLevel(1010.0, 14.0)).toDouble(), baro(p)!!, 0.0)
        // typed: used at once, with the reading the barometer already gave
        AltitudeBook.keep(book.prefs, 300)
        assertTrue(p.typedChanged(noon + 1000)); assertEquals(From.TYPED, p.state().from)
        assertEquals(Math.round(Barometer.seaLevel(1010.0, 300.0)).toDouble(), baro(p)!!, 0.0)
        // cleared: the ground's height again
        AltitudeBook.forget(book.prefs)
        assertTrue(p.typedChanged(noon + 2000)); assertEquals(From.GROUND, p.state().from)
        assertEquals(1012.0, baro(p)!!, 0.0)
        // the record never holds the altitude or the phone's own pressure
        val kept = book.prefs.getString(Book.PRESSURE, "")!!
        assertEquals(setOf("samples"), book.json(Book.PRESSURE)!!.keys().asSequence().toSet())
        assertFalse(kept.contains("300") || kept.contains("\"p\":10100"))
        assertEquals(1, PressureRecord.from(kept).samples.size)
    }

    @Test fun aTypedAltitudeAloneBringsTheBarometerToSeaLevel() {
        AltitudeBook.keep(book.prefs, 300)
        val p = PressureSource(book, barometer())
        assertTrue("no ground's height, no weather: the typed one is enough", p.station(977.72, noon))
        assertEquals(1013.0, baro(p)!!, 0.0); assertEquals(PressureSource.State(true, From.TYPED, false), p.state())
    }

    @Test fun withNoAltitudeTheBarometerWaitsThenAsksForOne() {
        val p = PressureSource(book, barometer())
        assertFalse(p.station(1010.0, noon)); assertNull(baro(p))
        assertEquals(PressureSource.State(true, null, false), p.state())
        assertFalse(p.station(1010.0, noon + TypedAltitude.WAIT - 1000)); assertFalse(p.state().wantsAltitude)
        assertFalse(p.station(1010.0, noon + TypedAltitude.WAIT)); assertTrue("twenty seconds with none", p.state().wantsAltitude)
        assertEquals(R.string.pressure_card_altitude_none, pressureLine(p.state()))
        p.altitude(14.0, noon + TypedAltitude.WAIT + 1000)
        assertEquals(PressureSource.State(true, From.GROUND, false), p.state())
    }

    @Test fun theWeathersPressureGivesAnAltitudeOnceWhereThereIsNoOther() {
        val p = PressureSource(book, barometer())
        assertFalse("no reading of the barometer yet: nothing to work with", p.fallback(1013.2, noon, noon))
        assertFalse(p.station(977.72, noon))
        assertTrue(p.fallback(1013.2, noon, noon + 1000)); assertEquals(From.WEATHER, p.state().from)
        assertEquals("the weather's figure sets where it starts", 1013.0, baro(p)!!, 0.0)
        // from there the barometer moves the needle, and a new figure from the weather moves nothing
        assertFalse(p.fallback(1020.0, noon + min, noon + min))
        assertTrue(p.station(975.72, noon + min)); assertEquals(1011.0, baro(p)!!, 0.0)
        // the ground's height, once known, comes first
        assertTrue(p.altitude(250.0, noon + min + 1000)); assertEquals(From.GROUND, p.state().from)
        // the place moved: the altitude worked out for the old one goes
        p.altitude(null, noon + 2 * min); p.placeMoved()
        assertFalse(p.station(975.72, noon + 2 * min)); assertNull(p.state().from)
        assertTrue(p.fallback(1000.0, noon + 2 * min, noon + 2 * min)); assertEquals(1000.0, baro(p)!!, 0.0)
        // and it goes with the glass
        p.stop(); assertFalse(p.station(975.72, noon + 3 * min)); assertNull(p.state().from)
    }

    @Test fun aStaleReadingIsNotReducedAgain() {
        val p = PressureSource(book, barometer())
        p.station(1010.0, noon)
        assertFalse(p.altitude(14.0, noon + PressureSource.STALE + 1)); assertNull(baro(p))
        AltitudeBook.keep(book.prefs, 300)
        assertFalse(p.typedChanged(noon + PressureSource.STALE + 1)); assertNull(baro(p))
    }

    // ---------------------------------------------------------------- no barometer
    @Test fun withNoBarometerPressureIsTheWeathersAndAnAltitudeChangesNothing() {
        val net = FakeNet(); Samples.all(net)
        val p = PressureSource(book, null)
        val w = Works(WeatherSource(net, "1.0"), BoardSource(net), SeaSource(net), p)
        assertTrue(w.round(oslo, noon)); assertEquals(1008.0, w.copy().wx!!.baro!!, 0.0)
        assertEquals(PressureSource.State(false, null, false), p.state())
        assertEquals(R.string.pressure_card_none, pressureLine(p.state()))
        AltitudeBook.keep(book.prefs, 300)
        assertFalse(w.typed(noon + 1000)); assertEquals(1008.0, w.copy().wx!!.baro!!, 0.0)
        assertEquals("the same answer that gave Wind, Air and Cloud: no call of its own", 1, net.asks.count { it.url.contains("api.met.no") })
    }

    // ---------------------------------------------------------------- through the hub's work
    @Test fun aTypedAltitudeReachesTheRingBetweenRounds() {
        val net = FakeNet(); Samples.all(net)
        val p = PressureSource(book, barometer())
        val w = Works(WeatherSource(net, "1.0"), BoardSource(net), SeaSource(net), p)
        p.station(1010.0, noon - 1000)
        assertTrue(w.round(oslo, noon)); assertEquals(1012.0, w.copy().wx!!.baro!!, 0.0)
        AltitudeBook.keep(book.prefs, 300)
        assertTrue(w.typed(noon + 1000))
        assertEquals(Math.round(Barometer.seaLevel(1010.0, 300.0)).toDouble(), w.copy().wx!!.baro!!, 0.0)
        assertFalse("nothing changed: nothing to tell", w.typed(noon + 2000))
    }

    @Test fun theWordsForEachSource() {
        assertEquals(R.string.pressure_card_altitude_typed, pressureLine(PressureSource.State(true, From.TYPED, false)))
        assertEquals(R.string.pressure_card_altitude_ground, pressureLine(PressureSource.State(true, From.GROUND, false)))
        assertEquals(R.string.pressure_card_altitude_weather, pressureLine(PressureSource.State(true, From.WEATHER, false)))
        assertNull(pressureLine(PressureSource.State(true, null, false)))
    }
}
