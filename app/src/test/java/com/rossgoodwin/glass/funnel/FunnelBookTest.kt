package com.rossgoodwin.glass.funnel

import android.content.Intent
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.funnel.Funnel
import com.rossgoodwin.glass.core.funnel.FunnelRecord
import com.rossgoodwin.glass.core.funnel.FunnelSheet
import com.rossgoodwin.glass.core.funnel.FunnelStep
import com.rossgoodwin.glass.core.goat.GoatBank
import com.rossgoodwin.glass.core.goat.GoatChooser
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.goat.GoatBook
import com.rossgoodwin.glass.risk.RiskBook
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

/*
 * The funnel's record as the app keeps it (FunnelBook, key `glass.funnel`): one small piece of JSON rewritten at every
 * step; the sky kept before the place at the end; the declaration's delete; and the Debug flags' places.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FunnelBookTest {
    private lateinit var book: Book
    private val perfect = GoatBank.draft.map { it.right }

    @Before fun fresh() { book = Book(RuntimeEnvironment.getApplication()); book.prefs.edit().clear().commit() }

    @Test fun nothingIsKeptUntilAStepIsTaken() {
        assertNull(FunnelBook.record(book))
        assertEquals(FunnelRecord(), FunnelBook.settled(book))
        assertEquals("the risk screen comes before everything", FunnelStep.Risk, FunnelBook.step(book, boarded = true))
        assertTrue(book.prefs.all.isEmpty())
    }

    @Test fun thePlaceIsKeptUnderOneKeyAndReadsBack() {
        RiskBook(book).accept()
        assertEquals(FunnelStep.Intro, FunnelBook.step(book, boarded = false))
        var f = Funnel.readIntro(FunnelBook.settled(book)); FunnelBook.keep(book, f)
        assertEquals(FunnelStep.Fares, FunnelBook.step(book, boarded = false))
        assertEquals(FunnelStep.Opening, FunnelBook.step(book, boarded = true))
        f = Funnel.read(f); f = Funnel.answer(f, 1); f = Funnel.read(f); f = Funnel.answer(f, 2)
        FunnelBook.keep(book, f)
        assertEquals(f, FunnelBook.record(book))
        assertNull("no sky for the glass while the funnel shows", FunnelBook.sky(book))
        assertEquals("""{"intro":true,"opening":true,"sheets":1,"answers":[1,2],"skipped":false,"done":false}""", book.prefs.getString("glass.funnel", null))
        assertEquals(setOf(Book.RISK, FunnelBook.KEY), book.prefs.all.keys)
        assertEquals("a phone that closes Glass partway opens on the step it left", FunnelStep.Sheet(FunnelSheet.weather), FunnelBook.step(book, boarded = true))
        assertEquals("the fares again when a pass runs out, wherever the funnel stands", FunnelStep.Fares, FunnelBook.step(book, boarded = false))
    }

    @Test fun theEndKeepsTheSkyAndDropsTheAnswers() {
        RiskBook(book).accept()
        val end = Funnel.finish(FunnelRecord(intro = true, opening = true, sheets = 6, answers = perfect))!!
        FunnelBook.finish(book, end)
        assertEquals(GoatTier.universe, GoatBook.record(book).sky)
        assertEquals(GoatChooser.score, GoatBook.record(book).by)
        assertEquals(FunnelRecord.finished, FunnelBook.record(book))
        assertFalse("never an answer once it has ended", book.prefs.getString(FunnelBook.KEY, "")!!.contains("1"))
        assertEquals(FunnelStep.Apple, FunnelBook.step(book, boarded = true))
        assertEquals(GoatTier.universe, FunnelBook.sky(book))
        assertFalse(funnelOffered(book))
    }

    @Test fun aSkipKeepsTheCompassAndThePlace() {
        val at = FunnelRecord(intro = true, opening = true, sheets = 2, answers = listOf(perfect[0], perfect[1], perfect[2]))
        FunnelBook.finish(book, Funnel.skip(at)!!)
        assertEquals(GoatTier.compass, GoatBook.record(book).sky)
        assertEquals(at.copy(skipped = true), FunnelBook.record(book))
        assertEquals("a skipper's glass stands at the compass", GoatTier.compass, FunnelBook.sky(book))
        assertTrue("Settings offers the way back in", funnelOffered(book))
        assertEquals(FunnelStep.Sheet(FunnelSheet.sky), Funnel.inside(Funnel.resume(FunnelBook.settled(book))))
    }

    @Test fun theDeclarationsDeletes() {
        // an install from before the funnel: a sky and no place reads as finished
        GoatBook.keep(book, Funnel.finish(FunnelRecord(intro = true, opening = true, sheets = 6, answers = perfect))!!.result)
        assertNull(FunnelBook.record(book))
        assertEquals(FunnelRecord.finished, FunnelBook.settled(book))
        // the funnel's row deleted with a sky kept: finished still
        FunnelBook.keep(book, FunnelRecord.finished); FunnelBook.forget(book)
        assertFalse(book.prefs.contains(FunnelBook.KEY))
        assertEquals(FunnelRecord.finished, FunnelBook.settled(book))
        // the sky's row deleted after a finished funnel: the test comes back, the questions alone
        FunnelBook.keep(book, FunnelRecord.finished); GoatBook.forget(book)
        assertEquals(FunnelStep.Question(0), Funnel.inside(FunnelBook.settled(book)))
        // a funnel left partway and deleted starts over
        FunnelBook.keep(book, FunnelRecord(intro = true, opening = true, sheets = 3, answers = listOf(1, 2, 0))); FunnelBook.forget(book)
        assertEquals(FunnelRecord(), FunnelBook.settled(book))
    }

    @Test fun anUnreadableRecordCountsAsNothing() {
        book.prefs.edit().putString(FunnelBook.KEY, "not a record").commit()
        assertNull(FunnelBook.record(book))
        book.prefs.edit().putInt(FunnelBook.KEY, 7).commit()
        assertNull(FunnelBook.record(book))
        assertEquals(FunnelRecord(), FunnelBook.settled(book))
    }

    // ---------------------------------------------------------------- the Debug flags

    @Test fun theFlagsStandTheRecordAtAnyStep() {
        assertEquals(FunnelRecord(), FunnelFlags.record("intro"))
        assertEquals(FunnelStep.Opening, Funnel.inside(FunnelFlags.record("opening")!!))
        for (n in 1..10) assertEquals(FunnelStep.Question(n - 1), Funnel.inside(FunnelFlags.record("q$n")!!))
        for (s in FunnelSheet.entries) assertEquals(FunnelStep.Sheet(s), Funnel.inside(FunnelFlags.record("p${s.number}")!!))
        assertEquals(GoatTier.universe, Funnel.result(FunnelFlags.record("p10")!!)?.sky)
        assertEquals(GoatTier.compass, Funnel.result(FunnelFlags.record("p10", "wrong")!!)?.sky)
        assertEquals(GoatChooser.pilot, Funnel.result(FunnelFlags.record("p10", "pilot")!!)?.by)
        assertEquals(FunnelRecord.finished, FunnelFlags.record("done"))
        for (bad in listOf("q0", "q11", "p6", "p", "nowhere")) assertNull(bad, FunnelFlags.record(bad))
    }

    @Test fun theFlagsDoNothingOutsideADebugBuild() {
        val i = Intent().putExtra(FunnelFlags.AT, "p3")
        assertFalse(FunnelFlags.apply(i, book, debug = false))
        assertTrue(book.prefs.all.isEmpty())
        assertFalse(FunnelFlags.apply(Intent(), book, debug = true))
        assertTrue(FunnelFlags.apply(i, book, debug = true))
        assertEquals(FunnelStep.Sheet(FunnelSheet.sky), FunnelBook.step(book, boarded = true))
        assertTrue(FunnelFlags.apply(Intent().putExtra(FunnelFlags.AT, "skipped"), book, debug = true))
        assertTrue(funnelOffered(book)); assertEquals(GoatTier.compass, GoatBook.record(book).sky)
        assertTrue(FunnelFlags.apply(Intent().putExtra(FunnelFlags.AT, "done"), book, debug = true))
        assertEquals(GoatTier.universe, GoatBook.record(book).sky)
    }
}
