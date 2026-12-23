package com.rossgoodwin.glass.instruments

import android.content.Context
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.core.instruments.Sea
import com.rossgoodwin.glass.core.instruments.Tone
import com.rossgoodwin.glass.sky.Instruments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import com.rossgoodwin.glass.units.UnitsBook
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/*
 * The Sea's three tiers, the news tone's two, and their cards' words, in the app: the tables read from the app's own
 * assets, the sources fed by a scripted network, and what reaches the ring and the cards.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeaToneTest {
    private val min = Samples.MIN
    private val noon = Samples.NOON
    private val oslo = 59.91 to 10.75
    private val mumbai = 18.94 to 72.84
    private val paris = 48.86 to 2.35
    private lateinit var c: Context
    private val tables by lazy { TideTables.read(c.assets) }

    @Before fun fresh() { c = org.robolectric.RuntimeEnvironment.getApplication() }

    private fun sea(net: FakeNet) = SeaSource(net) { tables }

    // ---------------------------------------------------------------- the Sea
    @Test fun theAppCarriesBothTables() {
        assertEquals(2515, tables.gauges?.places); assertEquals(31497, tables.coast?.places)
        assertTrue("the tables' credit rides with them", c.assets.open("tide/SOURCES.txt").use { String(it.readBytes()) }.contains("CC BY 4.0"))
    }

    @Test fun noaaFirstWhereItHasAPlace() {
        val net = FakeNet(); Samples.all(net)
        val s = sea(net)
        // before the copy lands: the tide at once, from Oslo's gauge
        val r = Readings(); s.into(r, oslo, noon)
        assertEquals(Sea.Tier.GAUGE, r.sea?.from); assertEquals(25, r.sea?.sl?.size); assertEquals(noon, r.got["gnd"])
        var st = s.state(oslo, noon)
        assertEquals(Sea.Tier.GAUGE, st.from); assertNull(st.made); assertFalse(st.empty); assertFalse(st.missing); assertTrue(st.km!! < 3)
        // the copy lands with a place in reach: NOAA's forecast
        assertTrue(s.poll(oslo, noon)); s.into(r, oslo, noon)
        assertEquals(Sea.Tier.NOAA, r.sea?.from); assertFalse(r.sea!!.tide)
        st = s.state(oslo, noon)
        assertEquals(Sea.Tier.NOAA, st.from); assertEquals(noon, st.made); assertTrue(st.km!! < 5)
        // the copy run out: the tide again
        s.into(r, oslo, noon + 13 * 60 * min); assertEquals(Sea.Tier.GAUGE, r.sea?.from)
        assertEquals("only the board's one address was asked", listOf(Sea.URL), net.asks.map { it.url })
    }

    @Test fun theOpenCoastsModelWhereNoGaugeStandsAndNothingInland() {
        val net = FakeNet(); Samples.all(net)
        val s = sea(net)
        assertTrue(s.poll(mumbai, noon))
        val r = Readings(); s.into(r, mumbai, noon)
        assertEquals(Sea.Tier.MODEL, r.sea?.from); assertTrue(r.sea!!.tide)
        assertEquals(Sea.Tier.MODEL, s.state(mumbai, noon).from)
        s.into(r, paris, noon); assertNull(r.sea); assertNull(r.got["gnd"])
        val st = s.state(paris, noon)
        assertTrue("every tier asked, none answers", st.empty); assertNull(st.from); assertNull(st.km)
        assertEquals(SeaState(), s.state(null, noon))
    }

    @Test fun aFailedCopyIsNotMissingWhereTheTideStandsIn() {
        val bad = FakeNet()
        val s = sea(bad)
        assertFalse(s.poll(oslo, noon))
        assertFalse("the tide stands in", s.state(oslo, noon).missing)
        assertFalse("inland the copy can't yet say there is nothing", s.state(paris, noon).empty)
        assertFalse(s.poll(paris, noon + 1000)); assertEquals("a new place asks at once", 2, bad.asks.size)
        assertTrue(s.state(paris, noon + 1000).missing)
    }

    @Test fun theHubsRoundCarriesTheTideAndTheCardsState() {
        val net = FakeNet(); Samples.all(net)
        val book = Book(c); book.prefs.edit().clear().commit()
        val w = Works(WeatherSource(net, "1.0"), BoardSource(net) { "FR" }, sea(net), PressureSource(book, null))
        assertTrue(w.round(mumbai, noon))
        val r = w.copy(); val cards = w.cards()
        assertEquals(Sea.Tier.MODEL, r.sea?.from); assertEquals(Sea.Tier.MODEL, cards.first.from)
        assertEquals("the sample board sends no world's tone: the English one for now", Tone.Why.MISSING, cards.second?.why)
        assertEquals(noon, r.heard["tone"])
        val lines = InstrumentWords.lines(c, r, noon).associate { it.id to it.value }
        assertTrue(lines["tide"], lines["tide"] == "Rising, the tide alone" || lines["tide"] == "Falling, the tide alone")
    }

    // ---------------------------------------------------------------- the news tone
    private val both = """{"kp":{"v":3,"fetched":"2026-12-07T12:00:00.000Z"},"tone":{"z":0.7,"fetched":"2026-12-07T12:00:00.000Z","source":"files"},"hush":{"v":20,"fetched":"2026-12-07T12:00:00.000Z"},"world":{"z":-1.2,"fetched":"2026-12-07T10:55:00.000Z","source":"files"}}"""

    private fun board(region: String?): Pair<BoardSource, Readings> {
        val net = FakeNet(); net.answer = { Reply(200, both.toByteArray()) }
        val b = BoardSource(net) { region }
        assertTrue(b.poll(noon)); val r = Readings(); b.into(r)
        return b to r
    }

    @Test fun eachPhoneDrawsTheToneItsRegionPicks() {
        fun ring(region: String?): String? {
            val (_, r) = board(region); val i = Instruments(); i.read(Skyward.sky(r, noon), noon)
            return i.live.firstOrNull { it.g.id == "tone" }?.text
        }
        assertEquals("+0.7", ring("US")); assertEquals("+0.7", ring("GB")); assertEquals("+0.7", ring(null))
        assertEquals("-1.2", ring("FR")); assertEquals("-1.2", ring("JP"))
        assertEquals(Tone.Why.WORLD, board("FR").first.shown?.why); assertEquals(noon - 65 * min, board("FR").first.shown?.fetched)
        assertEquals(Tone.Why.ENGLISH, board("US").first.shown?.why); assertEquals(Tone.Why.UNSET, board(null).first.shown?.why)
    }

    @Test fun noDotsForTheFeedsOwnLagOnTheRing() {
        val (b, r) = board("FR")
        fun drawn(now: Long, id: String = "tone"): Pair<Double, Boolean> {
            b.into(r)      // the hub gathers on every round; nothing new was heard
            val i = Instruments(); i.read(Skyward.sky(r, now), now)
            return i.gaugeOld(id, now) to i.haveGauge(id, now)
        }
        assertEquals("65 minutes old by its reading, and whole: the board handed it over just now", 0.0, drawn(noon).first, 0.0)
        assertEquals(0.0, drawn(noon + 29 * min).first, 0.0)
        assertEquals("the board quiet for 45 minutes: dots, with Kp's", drawn(noon + 45 * min, "kp").first, drawn(noon + 45 * min).first, 1e-9)
        assertTrue(drawn(noon + 45 * min).first > 0)
        assertTrue(drawn(noon + 55 * min).second); assertFalse("at two hours of its own age it leaves", drawn(noon + 56 * min).second)
        assertTrue(drawn(noon + 56 * min, "kp").second)
    }

    @Test fun thePhonesRegionIsItsLocales() {
        // the one reading of the phone's region, the units' (UnitsBook): the tone's pick goes by it
        assertEquals("US", UnitsBook.phone(java.util.Locale.US).region)
        assertEquals("FR", UnitsBook.phone(java.util.Locale.FRANCE).region)
        assertNull(UnitsBook.phone(java.util.Locale.ENGLISH).region)
    }

    // ---------------------------------------------------------------- the cards' words
    @Test fun aDistanceInKilometersOrMiles() {
        assertEquals("59 km", CardWords.distance(c, 59.2, metric = true)); assertEquals("37 mi", CardWords.distance(c, 59.2, metric = false))
        assertEquals("1 km", CardWords.distance(c, 0.2, metric = true)); assertEquals("1 mi", CardWords.distance(c, 0.2, metric = false))
        assertEquals("From NOAA's forecast place 59 km away.", CardWords.seaFrom(c, SeaState(km = 59.2, from = Sea.Tier.NOAA), true))
        assertEquals("From a tide gauge 2 mi away.", CardWords.seaFrom(c, SeaState(km = 3.0, from = Sea.Tier.GAUGE), false))
        assertEquals("From the model's point on the coast 12 km away.", CardWords.seaFrom(c, SeaState(km = 12.4, from = Sea.Tier.MODEL), true))
        assertNull(CardWords.seaFrom(c, SeaState(empty = true), true))
        assertEquals(R.string.sea_card_line_gauge, CardWords.seaLine(SeaState(from = Sea.Tier.GAUGE)))
        assertEquals(R.string.sea_card_line_model, CardWords.seaLine(SeaState(from = Sea.Tier.MODEL)))
        assertEquals(R.string.sea_card_line, CardWords.seaLine(SeaState(from = Sea.Tier.NOAA)))
        assertEquals("empty: the card speaks of NOAA's forecast", R.string.sea_card_line, CardWords.seaLine(SeaState(empty = true)))
    }

    @Test fun anAgeSpelledOut() {
        assertEquals("35 minutes", CardWords.span(c, 35)); assertEquals("1 minute", CardWords.span(c, 1))
        assertEquals("1 hour, 5 minutes", CardWords.span(c, 65)); assertEquals("2 hours", CardWords.span(c, 120))
        assertEquals("26 hours, 1 minute", CardWords.span(c, 1561)); assertEquals("1 day, 2 hours", CardWords.span(c, 1561, days = true))
        val noaa = SeaState(km = 5.0, from = Sea.Tier.NOAA, made = noon)
        assertEquals("The board made its copy of that forecast 5 hours, 12 minutes ago.", CardWords.seaAge(c, noaa, noon + 312 * min))
        assertEquals("The board made its copy of that forecast under a minute ago.", CardWords.seaAge(c, noaa, noon + 59_000))
        assertNull("the tide alone has no copy", CardWords.seaAge(c, SeaState(km = 5.0, from = Sea.Tier.GAUGE), noon))
        val shown = Tone.Shown(Tone.Why.WORLD, noon)
        assertEquals("The reading is 1 hour, 5 minutes old.", ToneWords.age(c, shown, noon + 65 * min + 30_000))
        assertEquals("The reading is less than a minute old.", ToneWords.age(c, shown, noon + 59_000))
        assertEquals("a fetch time ahead of the clock", "The reading is less than a minute old.", ToneWords.age(c, shown, noon - 15 * min))
        for (w in Tone.Why.entries) assertNotNull(c.getString(ToneWords.which(w)))
        assertTrue(c.getString(ToneWords.which(Tone.Why.WORLD)).startsWith("This phone shows the tone of news in every language"))
    }
}
