package com.rossgoodwin.glass.instruments

import com.rossgoodwin.glass.core.instruments.Board
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.core.instruments.Sea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.nio.ByteBuffer

/** A network that answers from a script and writes down everything asked of it. */
class FakeNet : Net {
    class Ask(val url: String, val headers: Map<String, String>)
    val asks = ArrayList<Ask>()
    var answer: (Ask) -> Reply = { Reply(404, ByteArray(0)) }
    override fun get(url: String, headers: Map<String, String>): Reply { val a = Ask(url, headers); asks.add(a); return answer(a) }
    fun to(path: String) = asks.filter { it.url.endsWith(path) }
}

object Samples {
    const val MIN = 60000L
    const val NOON = 1_796_644_800_000   // 2026-12-07T12:00:00Z

    /** A forecast of the documented shape: three hours from noon, the ground 14 m up. */
    fun met(wind: Double = 4.2, pressure: Double = 1008.4) = """{"type":"Feature","geometry":{"type":"Point","coordinates":[10.75,59.91,14]},
        "properties":{"meta":{"updated_at":"2026-12-07T11:30:12Z"},"timeseries":[
        {"time":"2026-12-07T12:00:00Z","data":{"instant":{"details":{"air_pressure_at_sea_level":$pressure,"air_temperature":-2.35,"cloud_area_fraction":87.5,"wind_from_direction":215.6,"wind_speed":$wind}}}},
        {"time":"2026-12-07T13:00:00Z","data":{"instant":{"details":{"air_pressure_at_sea_level":1007.9,"air_temperature":-2.0,"cloud_area_fraction":100.0,"wind_from_direction":359.7,"wind_speed":0.2}}}},
        {"time":"2026-12-07T14:00:00Z","data":{"instant":{"details":{"air_pressure_at_sea_level":1007.1,"air_temperature":-1.6,"wind_from_direction":12.0,"wind_speed":6.0}}}}]}}"""

    fun metReply(body: String = met(), expires: String = "Mon, 07 Dec 2026 12:31:00 GMT") =
        Reply(200, body.toByteArray(), mapOf("expires" to expires, "last-modified" to "Mon, 07 Dec 2026 11:30:12 GMT"))

    const val BOARD = """{"kp":{"v":2,"fetched":"2026-12-07T11:45:03.807Z"},"tone":{"z":-0.2,"fetched":"2026-12-07T11:45:00.000Z","source":"files"},"hush":{"v":37.8,"fetched":"2026-12-07T11:45:10.086Z"}}"""

    /** The sea's copy as the board packs it: one forecast place off Oslo, a level every hour from a day before noon
     *  to a day after, climbing a centimeter an hour. */
    fun sea(lat: Float = 59.9f, lon: Float = 10.7f): ByteArray {
        val hours = 49; val b = ByteBuffer.allocate(24 + 8 + hours * 2)
        b.put("SEA1".toByteArray()); b.putDouble((NOON - 24 * 60 * MIN) / 1000.0); b.putDouble(NOON / 1000.0)
        b.putShort(hours.toShort()); b.putShort(1); b.putFloat(lat); b.putFloat(lon)
        for (k in 0 until hours) b.putShort((k - 24).toShort())
        return b.array()
    }

    /** MET Norway, the board and the sea all answering. */
    fun all(net: FakeNet) {
        net.answer = { a -> when {
            a.url.startsWith("https://api.met.no/") -> metReply()
            a.url == Board.URL -> Reply(200, BOARD.toByteArray())
            a.url == Sea.URL -> Reply(200, sea())
            else -> Reply(404, ByteArray(0))
        } }
    }
}

class SourcesTest {
    private val min = Samples.MIN
    private val noon = Samples.NOON
    private val oslo = 59.91 to 10.75

    // ---------------------------------------------------------------- the weather
    @Test fun theWeatherAsksWithTheRoundedPlaceAndSaysWhoItIs() {
        val net = FakeNet(); net.answer = { Samples.metReply() }
        val w = WeatherSource(net, "1.0")
        assertFalse("no place, no ask", w.poll(null, noon)); assertEquals(0, net.asks.size)
        assertTrue(w.poll(59.913_868 to 10.752_245, noon))
        val a = net.asks.single()
        assertEquals("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=59.91&lon=10.75", a.url)
        assertEquals("Glass-Android/1.0 github.com/rossgoodwin/glass-android", a.headers["User-Agent"])
        assertEquals(setOf("User-Agent", "Accept"), a.headers.keys)
        val r = Readings(); w.into(r, oslo, noon)
        assertEquals(Readings.Wx(windDir = 216.0, windKt = 8.0, tempC = -2.4, cloud = 88.0), r.wx)
        assertEquals(noon, r.got["wind"]); assertEquals(noon, r.got["temp"]); assertEquals(noon, r.got["cloud"])
        assertEquals(14.0, w.altitude(oslo)!!, 0.0)
        assertEquals(1008.4 to noon, w.pressure(oslo, noon))
    }

    @Test fun theWeatherWaitsForExpiresAndNeverAsksInsideFifteenMinutes() {
        val net = FakeNet(); net.answer = { Samples.metReply(expires = "Mon, 07 Dec 2026 12:05:00 GMT") }
        val w = WeatherSource(net, "1.0")
        assertTrue(w.poll(oslo, noon))
        var t = noon; while (t < noon + 15 * min) { assertFalse(w.poll(oslo, t)); t += 20_000 }
        assertEquals("an early expiry still waits out the quarter hour", 1, net.asks.size)
        assertTrue(w.poll(oslo, noon + 15 * min)); assertEquals(2, net.asks.size)
        // a later expiry is honored past the quarter hour
        net.answer = { Samples.metReply(expires = "Mon, 07 Dec 2026 12:50:00 GMT") }
        assertTrue(w.poll(oslo, noon + 30 * min))
        assertFalse(w.poll(oslo, noon + 49 * min)); assertTrue(w.poll(oslo, noon + 50 * min))
        // an hour on screen from noon asked four times in all
        assertEquals(4, net.asks.size)
    }

    @Test fun anUnchangedForecastComesBackShortAndStillCounts() {
        val net = FakeNet(); net.answer = { Samples.metReply() }
        val w = WeatherSource(net, "1.0")
        w.poll(oslo, noon)
        assertNull("the first ask has nothing to compare", net.asks[0].headers["If-Modified-Since"])
        net.answer = { Reply(304, ByteArray(0), mapOf("expires" to "Mon, 07 Dec 2026 13:10:00 GMT")) }
        assertTrue(w.poll(oslo, noon + 31 * min))
        assertEquals("Mon, 07 Dec 2026 11:30:12 GMT", net.asks[1].headers["If-Modified-Since"])
        val r = Readings(); w.into(r, oslo, noon + 31 * min)
        assertEquals("the 13:00 hour of the forecast held", Readings.Wx(windDir = 0.0, windKt = 0.0, tempC = -2.0, cloud = 100.0), r.wx)
        assertEquals("confirmed at 12:31, so fresh from then", noon + 31 * min, r.got["wind"])
        assertFalse(w.poll(oslo, noon + 69 * min)); assertTrue(w.poll(oslo, noon + 70 * min))
    }

    @Test fun aNewPlaceAsksAtOnceWithNothingToCompareAndTheOldWeatherLeaves() {
        val net = FakeNet(); net.answer = { Samples.metReply() }
        val w = WeatherSource(net, "1.0")
        w.poll(oslo, noon)
        val r = Readings(); w.into(r, oslo, noon)
        val bergen = 60.39 to 5.32
        w.into(r, bergen, noon + min)
        assertFalse("Oslo's wind is not Bergen's", r.have("wind", noon + min))
        assertNull(w.altitude(bergen)); assertNull(w.pressure(bergen, noon + min))
        assertTrue(w.poll(bergen, noon + min))
        assertEquals("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=60.39&lon=5.32", net.asks[1].url)
        assertNull(net.asks[1].headers["If-Modified-Since"])
        assertFalse("a few hundred meters on: the same rounded place", w.poll(60.3912 to 5.3215, noon + 2 * min))
    }

    @Test fun failuresWaitAndToldToWaitWaitsLonger() {
        val net = FakeNet(); net.answer = { throw IOException("no network") }
        val w = WeatherSource(net, "1.0")
        assertFalse(w.poll(oslo, noon))
        assertFalse(w.poll(oslo, noon + 4 * min)); assertEquals(1, net.asks.size)
        net.answer = { Reply(429, ByteArray(0)) }
        assertFalse(w.poll(oslo, noon + 5 * min)); assertEquals(2, net.asks.size)
        net.answer = { Samples.metReply() }
        assertFalse("half an hour of quiet after being told to wait", w.poll(oslo, noon + 34 * min)); assertEquals(2, net.asks.size)
        assertTrue(w.poll(oslo, noon + 35 * min))
        // an answer that is no forecast counts as a failure, and nothing is put on the ring
        val bad = FakeNet(); bad.answer = { Reply(200, "<html>".toByteArray()) }
        val w2 = WeatherSource(bad, "1.0")
        assertFalse(w2.poll(oslo, noon)); val r = Readings(); w2.into(r, oslo, noon); assertNull(r.wx)
    }

    // ---------------------------------------------------------------- the board and the sea
    @Test fun theBoardsRequestsCarryNothing() {
        val net = FakeNet(); Samples.all(net)
        val b = BoardSource(net); val s = SeaSource(net)
        assertTrue(b.poll(noon)); assertTrue(s.poll(oslo, noon))
        assertEquals(listOf("https://board.rossgoodwin.com/board", "https://board.rossgoodwin.com/sea"), net.asks.map { it.url })
        for (a in net.asks) {
            assertEquals("the same three headers from every Glass", mapOf("User-Agent" to "Glass", "Accept" to "application/json", "Accept-Language" to "en"), a.headers)
            assertFalse("no query", '?' in a.url)
            assertFalse("no place", "59" in a.url || "10.7" in a.url)
        }
        val r = Readings(); b.into(r); s.into(r, oslo, noon)
        assertEquals(2.0, r.kp!!, 0.0); assertEquals(-0.2, r.tone!!, 0.0); assertEquals(37.8, r.hush!!, 0.0)
        assertEquals(Board.ms("2026-12-07T11:45:03.807Z"), r.got["spc"])
        assertEquals(25, r.sea!!.sl.size); assertEquals("rising", r.sea!!.state); assertEquals(0.0, r.sea!!.sl[12]!!, 1e-9)
        assertEquals(noon, r.got["gnd"])
    }

    @Test fun theBoardIsAskedNoMoreOftenThanItChanges() {
        val net = FakeNet(); Samples.all(net)
        val b = BoardSource(net); val s = SeaSource(net)
        var t = noon
        while (t <= noon + 60 * min) { b.poll(t); s.poll(oslo, t); t += 20_000 }
        // the board in this script never changes, so: on showing, then once each quarter hour, 12:00 to 13:00
        assertEquals(5, net.to("/board").size)
        assertEquals("the sea's copy changes every six hours", 1, net.to("/sea").size)
    }

    @Test fun theSeaWaitsForAPlaceAndStandsEmptyInland() {
        val net = FakeNet(); Samples.all(net)
        val s = SeaSource(net)
        assertFalse(s.poll(null, noon)); assertEquals(0, net.asks.size)
        assertTrue(s.poll(oslo, noon))
        val r = Readings(); s.into(r, 61.5 to 10.75, noon)
        assertNull("177 km inland: no forecast place within 75 km", r.sea)
        s.into(r, oslo, noon); assertEquals("rising", r.sea?.state)
        s.into(r, oslo, noon + 13 * 60 * min); assertNull("the copy no longer reaches 12 hours ahead", r.sea)
        // a broken copy is a failure: a minute's wait, then two, four, up to half an hour
        val bad = FakeNet(); bad.answer = { Reply(200, "No sea yet.".toByteArray()) }
        val s2 = SeaSource(bad)
        assertFalse(s2.poll(oslo, noon)); assertFalse(s2.poll(oslo, noon + 59_000)); assertEquals(1, bad.asks.size)
        assertFalse(s2.poll(oslo, noon + min)); assertEquals(2, bad.asks.size)
        assertFalse(s2.poll(oslo, noon + 2 * min + 59_000)); assertEquals("two minutes after the second", 2, bad.asks.size)
        assertFalse(s2.poll(oslo, noon + 3 * min)); assertEquals(3, bad.asks.size)
        // Try again, or the glass back on screen: at once; and so does a new place
        s2.again(); assertFalse(s2.poll(oslo, noon + 3 * min + 1000)); assertEquals(4, bad.asks.size)
        assertFalse(s2.poll(59.0 to 10.0, noon + 3 * min + 2000)); assertEquals(5, bad.asks.size)
        assertTrue("with nothing standing in, the card says the copy is missing", s2.state(oslo, noon + 4 * min).missing)
    }
}
