package com.rossgoodwin.glass.core.instruments

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * Which of the board's two news tones a phone draws (Tone.kt): by its region setting, the English one in the United
 * States and the United Kingdom, the world's everywhere else, and the English one sooner than nothing when the
 * world's is missing or too old to draw. The ring's own figures for each are held in the app's tests.
 */
class ToneTest {
    companion object {
        val t0 = Board.ms("2026-12-03T05:00:00.000Z")!!
        const val MIN = 60000L

        fun board(tone: Pair<Double, String>?, world: Pair<Double, String>?): Board {
            fun one(r: Pair<Double, String>?) = r?.let { """{"z":${it.first},"fetched":"${it.second}","source":"search"}""" } ?: "null"
            return Board.decode("""{"kp":null,"tone":${one(tone)},"hush":null,"world":${one(world)}}""")
        }
    }

    @Test fun theUnitedStatesItsTerritoriesAndTheUnitedKingdomReadTheEnglishTone() {
        for (r in listOf("US", "us", "PR", "GU", "VI", "AS", "MP", "UM", "GB", "gb")) assertEquals(Tone.Reading.ENGLISH, Tone.wants(r), r)
        assertEquals(setOf("US", "PR", "GU", "VI", "AS", "MP", "UM", "GB"), Tone.english, "and no other region")
    }

    @Test fun everyOtherRegionReadsTheWorlds() {
        // English-speaking or not, next door or not: the rule goes by the region alone
        for (r in listOf("FR", "DE", "JP", "BR", "IN", "CA", "AU", "IE", "NZ", "MX", "JE", "GG", "IM", "419", "001")) {
            assertEquals(Tone.Reading.WORLD, Tone.wants(r), r)
        }
    }

    @Test fun aPhoneThatNamesNoRegionReadsTheEnglishTone() {
        assertEquals(Tone.Reading.ENGLISH, Tone.wants(null))
        assertEquals(Tone.Reading.ENGLISH, Tone.wants(""))
    }

    @Test fun theBoardsAnswerCarriesBoth() {
        val b = Board.decode(BoardTest.board)
        assertEquals(2.34, b.tone?.z); assertEquals(1.58, b.world?.z); assertEquals("search", b.world?.source)
        val t = Board.ms(b.world!!.fetched)!!
        assertEquals(2.34, Tone.pick(b, "US", t)?.one?.z)
        assertEquals(Tone.Reading.ENGLISH, Tone.pick(b, "GB", t)?.reading)
        assertEquals(1.58, Tone.pick(b, "FR", t)?.one?.z)
        assertEquals(Tone.Reading.WORLD, Tone.pick(b, "FR", t)?.reading)
    }

    @Test fun inTheHolderEachPhoneDrawsItsOwn() {
        val b = Board.decode(BoardTest.board); val t = Board.ms(b.kp!!.fetched)!!
        fun ring(region: String?): String? { val r = Readings(); b.apply(r, region, t); return r.tone?.let { Readings.fixed1(it) } }
        assertEquals("2.3", ring("US")); assertEquals("2.3", ring("GB")); assertEquals("2.3", ring(null))
        assertEquals("1.6", ring("JP")); assertEquals("1.6", ring("DE"))
    }

    @Test fun aBoardFromBeforeTheWorldsToneDrawsTheEnglishOneEverywhere() {
        val old = Board.decode("""{"kp":null,"tone":{"z":0.7,"fetched":"2026-12-03T05:00:00.000Z","source":"search"},"hush":null}""")
        assertNull(old.world)
        for (r in listOf("US", "FR", null)) {
            val got = Tone.pick(old, r, t0)
            assertEquals(0.7, got?.one?.z); assertEquals(Tone.Reading.ENGLISH, got?.reading)
        }
    }

    @Test fun theWorldsToneMissingOrTooOldGivesWayToTheEnglishOne() {
        val fresh = "2026-12-03T05:00:00.000Z"; val old = "2026-12-03T02:59:00.000Z"   // 121 minutes before t0
        var b = board(0.7 to fresh, null)
        assertEquals(Tone.Reading.ENGLISH, Tone.pick(b, "FR", t0)?.reading, "none sent")
        b = board(0.7 to fresh, -1.2 to old)
        assertEquals(Tone.Reading.ENGLISH, Tone.pick(b, "FR", t0)?.reading, "past what the ring keeps")
        assertEquals(Tone.Reading.WORLD, Tone.pick(b, "FR", t0 - MIN)?.reading, "at two hours exactly it still draws")
        assertEquals(Readings.AGE_GONE, Tone.STALE)
        // a world's tone that draws in dots (past AGE_DOT) is still the world's: only one the ring would drop gives way
        b = board(0.7 to fresh, -1.2 to "2026-12-03T04:00:00.000Z")
        assertEquals(-1.2, Tone.pick(b, "FR", t0)?.one?.z)
        // nothing better: the old world's tone is handed on, and the holder ages it out by its own rule
        b = board(null, -1.2 to old)
        assertEquals(Tone.Reading.WORLD, Tone.pick(b, "FR", t0)?.reading)
        assertNull(Tone.pick(board(null, null), "FR", t0))
    }

    @Test fun anAmericanPhoneNeverDrawsTheWorlds() {
        val b = board(null, -1.2 to "2026-12-03T05:00:00.000Z")
        assertNull(Tone.pick(b, "US", t0), "no English tone: no tone, as before there were two")
        val r = Readings(); b.apply(r, "GB", t0)
        assertNull(r.tone); assertNull(r.got["tone"])
    }

    @Test fun theHolderTakesThePickedToneWithItsOwnTime() {
        val b = board(0.7 to "2026-12-03T05:00:00.000Z", -1.2 to "2026-12-03T04:45:00.000Z")
        val r = Readings(); b.apply(r, "FR", t0)
        assertEquals(-1.2, r.tone); assertEquals(t0 - 15 * MIN, r.got["tone"], "aged from the world's own fetch time")
        val e = Readings(); b.apply(e, "US", t0)
        assertEquals(0.7, e.tone); assertEquals(t0, e.got["tone"])
        assertEquals(t0, b.newest)
        assertEquals(t0 + 15 * MIN, board(null, 1.0 to "2026-12-03T05:15:00.000Z").newest, "the world's time counts toward the board's newest")
    }

    // ---------------------------------------------------------------- the card: why this tone, and how old
    @Test fun whyEachPhoneDrawsItsTone() {
        val fresh = "2026-12-03T05:00:00.000Z"; val old = "2026-12-03T02:59:00.000Z"
        val both = board(0.7 to fresh, -1.2 to fresh)
        assertEquals(Tone.Why.ENGLISH, Tone.pick(both, "US", t0)?.why)
        assertEquals(Tone.Why.ENGLISH, Tone.pick(both, "GB", t0)?.why)
        assertEquals(Tone.Why.UNSET, Tone.pick(both, null, t0)?.why, "no region: the card can't say it is the United States")
        assertEquals(Tone.Why.WORLD, Tone.pick(both, "FR", t0)?.why)
        assertEquals(Tone.Why.MISSING, Tone.pick(board(0.7 to fresh, null), "FR", t0)?.why)
        assertEquals(Tone.Why.OLD, Tone.pick(board(0.7 to fresh, -1.2 to old), "FR", t0)?.why)
        for (w in Tone.Why.entries) {
            assertEquals(if (w == Tone.Why.WORLD) Tone.Reading.WORLD else Tone.Reading.ENGLISH, w.reading)
            assertEquals("tone.card.which.${w.raw}", w.key)
        }
        assertEquals(listOf("english", "unset", "world", "missing", "old"), Tone.Why.entries.map { it.raw })
    }

    @Test fun theHolderSaysWhatItTookForTheCard() {
        val b = board(0.7 to "2026-12-03T05:00:00.000Z", -1.2 to "2026-12-03T04:00:00.000Z")
        val r = Readings()
        assertEquals(Tone.Shown(Tone.Why.WORLD, t0 - 60 * MIN), b.apply(r, "FR", t0))
        // an older answer than the holder's changes nothing, and says so by giving nothing back
        val older = board(null, -0.3 to "2026-12-03T03:30:00.000Z")
        assertNull(older.apply(r, "FR", t0 + MIN)); assertEquals(-1.2, r.tone)
        assertNull(board(null, null).apply(Readings(), "FR", t0))
    }

    @Test fun anAgeInWholeMinutesNeverBelowZero() {
        assertEquals(0, Tone.minutes(t0, t0 + 59_999))
        assertEquals(1, Tone.minutes(t0, t0 + MIN))
        assertEquals(65, Tone.minutes(t0, t0 + 65 * MIN + 30_000))
        assertEquals(0, Tone.minutes(t0 + 15 * MIN, t0), "a fetch time ahead of the clock")
    }

    // ---------------------------------------------------------------- no dots for the feed's own lag
    /** The tone's dots, 0 whole to 1 all dots, and whether it is drawn, at `now`. */
    private fun drawn(r: Readings, now: Long, id: String = "tone") = r.old(id, now) to r.have(id, now)

    @Test fun aReadingTheBoardStillHandsOverDrawsWholeHoweverOldItIs() {
        // the world's tone 65 minutes old, as the translated files run; Kp fetched just now
        val b = Board.decode("""{"kp":{"v":3,"fetched":"2026-12-03T05:00:00.000Z"},"tone":{"z":0.7,"fetched":"2026-12-03T05:00:00.000Z","source":"files"},"hush":null,"world":{"z":-1.2,"fetched":"2026-12-03T03:55:00.000Z","source":"files"}}""")
        val fr = Readings(); b.apply(fr, "FR", t0)
        assertEquals(-1.2, fr.tone)
        assertEquals(0.0, drawn(fr, t0).first, "past AGE_DOT by its age, and whole: the board handed it over just now")
        assertTrue(drawn(fr, t0).second)
        assertEquals(0.0, drawn(fr, t0 + 29 * MIN).first)
        // at two hours of its own age it leaves, whole to the end
        assertTrue(drawn(fr, t0 + 55 * MIN).second); assertFalse(drawn(fr, t0 + 56 * MIN).second)
        // the English tone the same way
        val us = Readings(); b.apply(us, "US", t0 + 40 * MIN)
        assertEquals(0.0, drawn(us, t0 + 40 * MIN).first, "40 minutes old and whole")
    }

    @Test fun theDotsComeOnlyWhenThePhoneStopsHearingFromTheBoard() {
        val b = Board.decode(BoardTest.board); val t = Board.ms(b.kp!!.fetched)!!
        val r = Readings(); b.apply(r, "FR", t)
        // the board gone quiet from t: the three break into dots together, by the same clock, and leave together
        for (m in listOf(0L, 30, 45, 90, 120)) {
            val now = t + m * MIN
            assertEquals(drawn(r, now, "kp").first, drawn(r, now).first, 1e-9, "$m minutes")
            assertEquals(drawn(r, now, "hush").first, drawn(r, now).first, 1e-9)
        }
        assertEquals(0.0, drawn(r, t + 30 * MIN).first); assertEquals(0.5, drawn(r, t + 75 * MIN).first, 1e-9)
        assertTrue(drawn(r, t + 120 * MIN).second); assertFalse(drawn(r, t + 121 * MIN).second)
        assertFalse(drawn(r, t + 121 * MIN, "kp").second)
        // the board answering again with the same reading: whole again, while Kp's dots go by its own age
        b.apply(r, "FR", t + 45 * MIN)
        assertEquals(0.0, drawn(r, t + 45 * MIN).first); assertTrue(drawn(r, t + 45 * MIN, "kp").first > 0)
    }

    @Test fun aHolderThatNeverHeardAgesByTheReading() {
        val r = Readings(); r.tone = 1.0; r.got["tone"] = t0
        assertEquals(0.5, drawn(r, t0 + 75 * MIN).first, 1e-9)
        val b = Board.decode(BoardTest.board); val q = Readings(); b.apply(q)
        assertTrue(q.heard.isEmpty(), "with no clock handed in, nothing is marked heard")
    }
}
