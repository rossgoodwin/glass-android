package com.rossgoodwin.glass.goat

import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.apple.AppleBook
import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.apple.AppleIntro
import com.rossgoodwin.glass.core.apple.AppleRecord
import com.rossgoodwin.glass.core.apple.AppleStage
import com.rossgoodwin.glass.core.goat.Goat
import com.rossgoodwin.glass.core.goat.GoatChooser
import com.rossgoodwin.glass.core.goat.GoatRecord
import com.rossgoodwin.glass.core.goat.GoatTest
import com.rossgoodwin.glass.core.goat.GoatTier
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.ZoneId

/*
 * The two records as the app keeps them, in the book. The sky test's (GoatBook, key `sky`): nothing until a sitting
 * ends, then the sky, who chose it and the day, and no answers; a retake replaces it; deleting it brings the test
 * back. The apple's (AppleBook, key `first`): a bite each calendar day since the glass was first opened, nothing for a
 * day already counted or a clock set back, and no more than Apple.bites.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoatBookTest {
    private lateinit var book: Book
    private val utc = ZoneId.of("UTC")
    private val noon = 1_796_299_200_000L          // 2026-12-03 12:00 UTC
    private fun day(n: Int) = noon + n * 86_400_000L

    @Before fun fresh() { book = Book(RuntimeEnvironment.getApplication()); book.prefs.edit().clear().commit() }

    @Test fun theRecordKeepsTheSkyWhoChoseItAndTheDayAndNothingElse() {
        assertTrue("the test shows until finished once", Goat.mustTake(GoatBook.record(book)))
        assertEquals("and the glass draws the card only", GoatTier.compass, Goat.sky(GoatBook.record(book)))

        var t = GoatTest()
        for (q in t.questions.take(4)) t = t.answer(q.right)
        assertTrue("a half-finished sitting keeps nothing", book.prefs.all.isEmpty())
        for (q in t.questions.drop(4)) t = t.answer(q.right)

        GoatBook.keep(book, t.result!!, noon, utc)
        assertEquals(GoatRecord(GoatTier.universe, GoatChooser.score, Apple.day(noon, utc)), GoatBook.record(book))
        assertFalse(Goat.mustTake(GoatBook.record(book)))
        assertEquals("one key", setOf(Book.SKY), book.prefs.all.keys)
        assertEquals("three values, never the answers", setOf("sky", "by", "day"), book.json(Book.SKY)!!.keys().asSequence().toSet())
    }

    @Test fun aRetakeReplacesItAndForgettingBringsTheTestBack() {
        var a = GoatTest(); for (q in a.questions) a = a.answer(q.right)
        GoatBook.keep(book, a.result!!, noon, utc)
        val b = GoatTest().answer(0).askThePilot(GoatTier.sunAndMoon)
        GoatBook.keep(book, b.result!!, day(1), utc)
        assertEquals(GoatRecord(GoatTier.sunAndMoon, GoatChooser.pilot, Apple.day(day(1), utc)), GoatBook.record(book))
        GoatBook.forget(book)
        assertTrue(Goat.mustTake(GoatBook.record(book)))
        assertTrue(book.prefs.all.isEmpty())
    }

    @Test fun anUnreadableRecordCountsAsNeverTaken() {
        book.put(Book.SKY, JSONObject().put("sky", "everything").put("by", "score").put("day", 3))
        assertEquals(GoatRecord(), GoatBook.record(book))
        book.prefs.edit().putString(Book.SKY, "not a record").commit()
        assertEquals(GoatRecord(), GoatBook.record(book))
    }

    // ---------------------------------------------------------------- the apple

    @Test fun aBiteEachNewDayAndNoneForAClockSetBack() {
        assertTrue("nobody has met the apple", AppleIntro.due(AppleBook.record(book)))
        assertEquals("the first day shows it whole", 0, AppleBook.opened(book, day(0), utc))
        assertFalse(AppleIntro.due(AppleBook.record(book)))
        assertEquals("the same day again", 0, AppleBook.opened(book, day(0) + 3_600_000, utc))
        assertEquals(1, AppleBook.opened(book, day(1), utc))
        assertEquals("a clock set back never bites", 1, AppleBook.opened(book, day(-5), utc))
        assertEquals("and the record keeps the latest day", AppleRecord(Apple.day(day(0), utc), Apple.day(day(1), utc)), AppleBook.record(book))
        assertEquals("real days since the first open, opened or not", 4, AppleBook.opened(book, day(4), utc))
        assertEquals(4, AppleBook.taken(book))
        assertEquals("the core, and no further", Apple.bites, AppleBook.opened(book, day(30), utc))
        assertEquals(AppleStage.Core, Apple.stage(AppleBook.record(book)))
        assertEquals("one key", setOf(Book.FIRST), book.prefs.all.keys)
        assertEquals("two whole numbers", setOf("firstDay", "lastDay"), book.json(Book.FIRST)!!.keys().asSequence().toSet())
    }

    @Test fun openedOnceThenEightDaysLaterIsTheCore() {
        AppleBook.opened(book, day(0), utc)
        assertEquals(Apple.bites, AppleBook.opened(book, day(8), utc))
    }

    @Test fun deletingTheAppleBringsANewOne() {
        for (n in 0 until 4) AppleBook.opened(book, day(n), utc)
        AppleBook.forget(book)
        assertNull(book.json(Book.FIRST))
        assertTrue("introduced again", AppleIntro.due(AppleBook.record(book)))
        assertEquals("whole again", 0, AppleBook.opened(book, day(5), utc))
    }

    @Test fun theDayIsThePhonesOwn() {
        // 2026-12-03 04:15 UTC is still the evening of 2 December in Los Angeles
        val t = 1_796_271_300_000L
        AppleBook.opened(book, t, ZoneId.of("America/Los_Angeles"))
        assertEquals(Apple.civil(2026, 12, 2), AppleBook.record(book).firstDay)
    }
}
