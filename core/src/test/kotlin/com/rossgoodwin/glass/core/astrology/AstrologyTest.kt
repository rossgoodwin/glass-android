package com.rossgoodwin.glass.core.astrology

import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.goat.SkyLayer
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * Astrology's rules (Astrology.kt), ported from Glass for iOS (AstrologyTests): no zodiac without a birth date, a date
 * picked for a user who won't give one, the view's own switch over every tier of the sky test, and the record the
 * glass is handed. The tests that draw the glass or read the Sun's sign are the app's (AstrologyBookTest).
 */
class AstrologyTest {
    private val d = BirthDate(1984, 3, 14)

    // ---------------------------------------------------------------- the date

    @Test fun aDatesDaysGoBothWays() {
        for ((y, m, day) in listOf(Triple(1970, 1, 1), Triple(1900, 1, 1), Triple(2000, 2, 29), Triple(1999, 12, 31), Triple(2026, 12, 12), Triple(1600, 3, 1))) {
            val b = BirthDate(y, m, day)
            assertEquals(b, BirthDate.ofDays(b.days))
        }
        assertEquals(86_400_000L + 43_200_000L, BirthDate(1970, 1, 2).noon)
    }

    @Test fun thePickedDateIsARealDayInItsRange() {
        val seen = HashSet<Int>()
        var roll = 0L
        while (roll < 0xffffffffL - 9_000_000L) {
            val b = Astrology.pick(roll, 2026)
            assertTrue(b.year in Astrology.FIRST_YEAR..2025, "$b")
            assertTrue(b.month in 1..12 && b.day in 1..31, "$b")
            assertEquals(b, BirthDate.ofDays(b.days), "a day the calendar has")
            seen.add(b.days)
            roll += 8_999_999L
        }
        assertTrue(seen.size > 400, "the rolls spread over the years")
        // the two ends, and the same roll the same date
        assertEquals(BirthDate(1900, 1, 1), Astrology.pick(0, 2026))
        val span = (Apple.civil(2026, 1, 1) - Apple.civil(1900, 1, 1)).toLong()
        assertEquals(BirthDate(2025, 12, 31), Astrology.pick(span - 1, 2026))
        assertEquals(Astrology.pick(77, 2026), Astrology.pick(77, 2026))
        // a roll as the phone's randomness gives it, a signed 32 bits: read from 0 up, never a day before the first
        assertEquals(Astrology.pick(0xffffffffL, 2026), Astrology.pick(-1L, 2026))
        assertTrue(Astrology.pick(Int.MIN_VALUE.toLong(), 2026).year in Astrology.FIRST_YEAR..2025)
    }

    // ---------------------------------------------------------------- given, declined, switched

    @Test fun noZodiacWithoutABirthDate() {
        assertFalse(Astrology.shows(AstrologyRecord()))
        assertFalse(Astrology.shows(AstrologyRecord(on = true)), "the switch alone shows nothing")
        assertFalse(Astrology.shows(AstrologyRecord(on = false, birth = d)), "the switch off")
        assertTrue(Astrology.shows(AstrologyRecord(on = true, birth = d)))
    }

    @Test fun aGivenDateIsKeptAsGivenAndTurnsTheZodiacOn() {
        val r = Astrology.given(AstrologyRecord(read = ZodiacRead.sid), d)
        assertEquals(AstrologyRecord(on = true, birth = d, picked = false, read = ZodiacRead.sid), r)
        // a picked date swapped for the user's own
        val p = Astrology.declined(AstrologyRecord(), 5, 2026)
        assertEquals(d, Astrology.given(p, d).birth)
        assertFalse(Astrology.given(p, d).picked)
    }

    @Test fun aRefusedDateGetsOnePickedAndSaysSo() {
        val r = Astrology.declined(AstrologyRecord(), 12345, 2026)
        assertEquals(Astrology.pick(12345, 2026), r.birth)
        assertTrue(r.picked, "the record says the app picked it, so the view can say which")
        assertTrue(Astrology.shows(r), "and the zodiac shows")
        // a date already there is never replaced by a pick
        assertEquals(d, Astrology.declined(Astrology.given(AstrologyRecord(), d), 9, 2026).birth)
    }

    @Test fun theSwitchOnWithNoDatePicksOne() {
        val r = Astrology.switched(AstrologyRecord(), true, 31, 2026)
        assertTrue(r.on && r.picked)
        assertEquals(Astrology.pick(31, 2026), r.birth)
        val off = Astrology.switched(r, false, 99, 2026)
        assertFalse(Astrology.shows(off))
        assertEquals(r.birth, off.birth, "off keeps the date")
        assertEquals(r, Astrology.switched(off, true, 99, 2026), "and on again brings the same one back")
        assertEquals(AstrologyRecord(), Astrology.switched(AstrologyRecord(), false, 1, 2026), "off with no date keeps nothing new")
    }

    // ---------------------------------------------------------------- the switch over the sky test

    @Test fun noTierAddsTheZodiac() {
        for (t in GoatTier.entries) assertFalse(SkyLayer.zodiac in t.shows, "$t: the sky test doesn't gate the zodiac")
    }

    // ---------------------------------------------------------------- what the glass is handed

    @Test fun theChartCarriesTheGlasssValues() {
        assertEquals(ZodiacChart(false, "trop", "true", null), Astrology.chart(AstrologyRecord()), "the defaults")
        assertEquals(ZodiacChart(true, "con", "trad", "plac"),
            Astrology.chart(AstrologyRecord(on = true, birth = d, read = ZodiacRead.con, draw = ZodiacDraw.ring, houses = true)))
        assertEquals(ZodiacChart(false, "sid", "true", null), Astrology.chart(AstrologyRecord(on = false, birth = d, read = ZodiacRead.sid)), "the switch off: no chart")
        assertEquals(listOf("trop", "sid", "con"), ZodiacRead.entries.map { it.raw })
        assertEquals(listOf("true", "trad"), ZodiacDraw.entries.map { it.raw })
        assertEquals(listOf("astrology.read.trop", "astrology.read.sid", "astrology.read.con"), ZodiacRead.entries.map { it.nameKey })
        assertEquals(listOf("astrology.draw.hoop", "astrology.draw.ring"), ZodiacDraw.entries.map { it.nameKey })
    }

    /** The stored shape is the one Glass for iOS keeps: read here from that app's own JSON, and written back the same. */
    private fun read(j: JSONObject): AstrologyRecord? {
        val b = j.optJSONObject("birth")
        fun bool(k: String) = j.opt(k) as? Boolean
        fun int(k: String) = (b?.opt(k) as? Number)?.toInt()
        return AstrologyRecord.read(bool("on"), j.has("birth"), int("year"), int("month"), int("day"), bool("picked"), j.opt("read") as? String, j.opt("draw") as? String, bool("houses"))
    }

    @Test fun theRecordGoesThroughItsFields() {
        val r = AstrologyRecord(on = true, birth = BirthDate(1961, 8, 4), picked = true, read = ZodiacRead.con, draw = ZodiacDraw.ring, houses = true)
        assertEquals(r, read(JSONObject(JSONObject(r.fields()).toString())))
        assertEquals(AstrologyRecord(), read(JSONObject(JSONObject(AstrologyRecord().fields()).toString())))
        assertFalse(AstrologyRecord().fields().containsKey("birth"), "no date, nothing of one kept")
        val ios = """{"on":true,"birth":{"year":1961,"month":8,"day":4},"picked":true,"read":"con","draw":"trad","houses":true}"""
        assertEquals(r, read(JSONObject(ios)))
        assertEquals(JSONObject(ios).toMap(), JSONObject(r.fields()).toMap())
    }

    @Test fun anUnreadableRecordIsNone() {
        assertNull(read(JSONObject("""{"on":true}""")))
        assertNull(read(JSONObject("""{"on":true,"picked":false,"read":"stars","draw":"true","houses":false}""")))
        assertNull(read(JSONObject("""{"on":true,"picked":false,"read":"trop","draw":"flat","houses":false}""")))
        assertNull(read(JSONObject("""{"on":true,"birth":{"year":1984},"picked":false,"read":"trop","draw":"true","houses":false}""")))
        assertNull(read(JSONObject("""{"on":"yes","picked":false,"read":"trop","draw":"true","houses":false}""")))
    }
}
