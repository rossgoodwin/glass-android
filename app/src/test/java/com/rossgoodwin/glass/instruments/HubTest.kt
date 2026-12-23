package com.rossgoodwin.glass.instruments

import com.rossgoodwin.glass.core.units.TempUnit
import com.rossgoodwin.glass.units.UnitsBook
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Looper
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.instruments.Barometer
import com.rossgoodwin.glass.core.instruments.PressureRecord
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.sky.Instruments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor
import com.rossgoodwin.glass.sky.Readings as SkyReadings

/*
 * The hub with fake sources: a network that answers from a script, a barometer fed by hand, a clock set by the test.
 * What reaches the ring, what the book keeps, and that nothing runs before start or after stop.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HubTest {
    private val min = Samples.MIN
    private val noon = Samples.NOON
    private val oslo = 59.91 to 10.75
    private lateinit var c: Context
    private lateinit var book: Book

    @Before fun fresh() {
        c = org.robolectric.RuntimeEnvironment.getApplication()
        book = Book(c); book.prefs.edit().clear().commit()
    }

    private fun works(net: FakeNet, pressure: PressureSource) = Works(WeatherSource(net, "1.0"), BoardSource(net), SeaSource(net), pressure)
    private fun barometer(): SensorManager {
        val m = c.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        shadowOf(m).addSensor(ShadowSensor.newInstance(Sensor.TYPE_PRESSURE))
        return m
    }

    @Test fun oneRoundFillsAllEightOnAPhoneWithNoBarometer() {
        val net = FakeNet(); Samples.all(net)
        val p = PressureSource(book, null); assertFalse(p.available)
        val w = works(net, p)
        assertTrue(w.round(oslo, noon))
        val r = w.copy()
        assertEquals(Readings.GAUGES, Readings.GAUGES.filter { r.have(it, noon) })
        assertEquals("the weather service's sea-level pressure stands in", Readings.Wx(1008.0, null, 216.0, 8.0, -2.4, 88.0), r.wx)
        assertEquals(3, net.asks.size)
        assertFalse("nothing changed twenty seconds on", w.round(oslo, noon + 20_000))
        assertTrue("the minute turned: the ring hears, so it can age what it has", w.round(oslo, noon + 60_000))
        assertEquals("and no source was asked again", 3, net.asks.size)
        // on the ring itself
        val ring = Instruments(); ring.whole = true
        ring.read(Skyward.sky(r, noon), noon)
        for (g in Instruments.GAUGES) assertTrue(g.id, ring.haveGauge(g.id, noon + min))
        assertEquals(listOf("1008", "8 kt", "-2°", "", "2.0", "-0.2", "38/s", "88%"), ring.live.map { it.text })
    }

    @Test fun withNoPlaceOnlyTheBoardsThreeAreAsked() {
        val net = FakeNet(); Samples.all(net)
        val w = works(net, PressureSource(book, null))
        assertTrue(w.round(null, noon))
        assertEquals(listOf("https://board.rossgoodwin.com/board"), net.asks.map { it.url })
        val r = w.copy()
        assertEquals(listOf("kp", "tone", "hush"), Readings.GAUGES.filter { r.have(it, noon) })
        assertNull(Skyward.sky(r, noon).wx)
    }

    @Test fun theBarometerReadsAtSeaLevelOnceTheGroundsHeightIsKnown() {
        val net = FakeNet(); Samples.all(net)
        val p = PressureSource(book, barometer()); assertTrue(p.available)
        val w = works(net, p)
        assertFalse("no height yet: no sea-level figure", p.station(1010.0, noon - 1000))
        val before = Readings(); p.into(before); assertNull(before.wx)
        assertTrue(w.round(oslo, noon))                         // the weather's answer brings the ground's height, 14 m
        val sl = Barometer.seaLevel(1010.0, 14.0)
        assertEquals(1011.7, sl, 0.05)
        assertEquals("the phone's own reading, not the weather service's 1008", 1012.0, w.copy().wx!!.baro!!, 0.0)
        assertEquals(noon, w.copy().got["baro"])
        // the record: the sea-level figure and the minute, nothing else
        val kept = PressureRecord.from(book.prefs.getString(Book.PRESSURE, null))
        assertEquals(listOf(PressureRecord.Sample(noon / 60000, Math.round(sl * 10).toInt())), kept.samples)
        assertEquals(setOf("samples"), book.json(Book.PRESSURE)!!.keys().asSequence().toSet())
        assertFalse(book.prefs.getString(Book.PRESSURE, "")!!.contains("1010"))
        // a second later the same figure: nothing to tell; a new whole figure: told
        assertFalse(p.station(1010.02, noon + 1000))
        assertTrue(p.station(1012.0, noon + 2000))
        assertTrue(w.pressed(oslo, noon + 2000)); assertEquals(1014.0, w.copy().wx!!.baro!!, 0.0)
    }

    @Test fun theArrowComesAfterThreeHoursAndGoesWhenTheRecordIsDeleted() {
        val p = PressureSource(book, barometer())
        p.altitude(0.0, noon)
        var t = noon
        while (t <= noon + 179 * min) { p.station(1010.0, t); t += min }
        var r = Readings(); p.station(1012.0, noon + 179 * min); p.into(r)
        assertNull("a minute short of three hours", r.wx!!.trend)
        p.station(1012.0, noon + 180 * min); p.into(r)
        assertEquals("rising", r.wx!!.trend); assertEquals(1012.0, r.wx!!.baro!!, 0.0)
        val kept = PressureRecord.from(book.prefs.getString(Book.PRESSURE, null)).samples
        assertEquals("one every five minutes", 37, kept.size)
        // another source picks the record up where this one left it
        val again = PressureSource(book, barometer()); again.altitude(0.0, noon)
        again.station(1008.5, noon + 185 * min); r = Readings(); again.into(r)
        assertEquals("falling", r.wx!!.trend)
        // the declaration deletes it
        book.delete(Book.PRESSURE); again.forgot()
        again.station(1008.5, noon + 186 * min); again.into(r)
        assertNull(r.wx!!.trend)
        assertEquals(1, PressureRecord.from(book.prefs.getString(Book.PRESSURE, null)).samples.size)
    }

    @Test fun theRingsOneWeatherTimeIsTheStalestFigures() {
        val r = Readings()
        r.wx = Readings.Wx(1012.0, "steady", 216.0, 8.0, -2.4, 88.0)
        r.got["baro"] = noon + 40 * min; for (g in listOf("wind", "temp", "cloud")) r.got[g] = noon
        var s: SkyReadings = Skyward.sky(r, noon + 40 * min)
        assertEquals(noon, s.got["wx"]); assertEquals(noon + 40 * min, s.got["baro"]); assertEquals(8.0, s.wx!!.windKt!!, 0.0)
        // past two hours the weather's three leave, and Pressure stands by its own time
        s = Skyward.sky(r, noon + 121 * min)
        assertEquals(1012.0, s.wx!!.baro!!, 0.0); assertNull(s.wx!!.windKt); assertNull(s.wx!!.tempC); assertNull(s.wx!!.cloud)
        assertEquals(noon + 40 * min, s.got["wx"])
        // all four gone: no weather at all
        assertNull(Skyward.sky(r, noon + 200 * min).wx)
    }

    @Test fun theHubRunsOnlyWhileStartedAndDeliversOnTheMainThread() {
        val net = FakeNet(); Samples.all(net)
        book.place(59.913_868, 10.752_245, noon)
        val hub = InstrumentHub(c, book, net) { noon }
        Thread.sleep(150); shadowOf(Looper.getMainLooper()).idle()
        assertEquals("nothing is asked before start", 0, net.asks.size)
        val got = ArrayList<SkyReadings>(); var onMain = true
        hub.start { got.add(it); if (Looper.myLooper() != Looper.getMainLooper()) onMain = false }
        val until = System.currentTimeMillis() + 10_000
        while (got.isEmpty() && System.currentTimeMillis() < until) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() }
        assertEquals(1, got.size); assertTrue(onMain)
        assertEquals(8.0, got[0].wx!!.windKt!!, 0.0); assertEquals(2.0, got[0].kp!!, 0.0); assertNotNull(got[0].sea)
        assertTrue("the place went out rounded, to MET Norway alone", net.asks.all { "59.91386" !in it.url && "10.7522" !in it.url })
        assertEquals(1, net.asks.count { it.url.endsWith("?lat=59.91&lon=10.75") })
        assertEquals(8, InstrumentWords.lines(c, hub.latest, noon).size)
        hub.stop()
        val asked = net.asks.size
        Thread.sleep(150); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, got.size); assertEquals(asked, net.asks.size)
        // back on screen a moment later: the sources remember, and nothing is asked again
        hub.start { got.add(it) }
        Thread.sleep(300); shadowOf(Looper.getMainLooper()).idle()
        hub.stop()
        assertEquals(asked, net.asks.size)
    }

    @Test fun talkBacksLinesForAllEight() {
        val net = FakeNet(); Samples.all(net)
        val w = works(net, PressureSource(book, null)); w.round(oslo, noon)
        // this made-up phone is set to the United States, so the Air is spoken in Fahrenheit, as the ring prints it
        UnitsBook.forget(Book.of(c))
        assertEquals("28 degrees Fahrenheit", InstrumentWords.lines(c, w.copy(), noon).first { it.id == "temp" }.value)
        // the words read the app's one book (Book.of), which on this made-up phone may outlive a test: chosen and put back there
        UnitsBook.choose(Book.of(c), TempUnit.c)
        val lines = InstrumentWords.lines(c, w.copy(), noon)
        UnitsBook.forget(Book.of(c))
        assertEquals(listOf(
            "Pressure: 1008 hectopascals", "Wind: From 216 degrees, 8 knots", "Air: -2 degrees Celsius", "Sea: Rising",
            "Kp: 2.0", "News tone: Minus 0.2", "Chatter: 38 posts a second", "Cloud: 88 percent"), lines.map { it.label + ": " + it.value })
        assertEquals(Readings.GAUGES, lines.map { it.id })
        // the ring's own names
        assertEquals(Instruments.GAUGES.associate { it.id to it.lab }, lines.associate { it.id to it.label })
        // nothing yet, and everything let go two hours on: No reading, eight times
        for (said in listOf(InstrumentWords.lines(c, null, noon), InstrumentWords.lines(c, w.copy(), noon + 15 * 60 * min)))
            assertEquals(List(8) { "No reading" }, said.map { it.value })
        val r = w.copy(); r.wx = r.wx!!.copy(trend = "falling")
        assertEquals("1008 hectopascals, falling", InstrumentWords.lines(c, r, noon)[0].value)
    }
}
