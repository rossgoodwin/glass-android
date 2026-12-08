package com.rossgoodwin.glass.declaration

import android.content.Context
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.declaration.Declaration
import com.rossgoodwin.glass.core.declaration.Found
import com.rossgoodwin.glass.core.declaration.StoredValue
import com.rossgoodwin.glass.core.risk.RiskNotice
import com.rossgoodwin.glass.core.risk.RiskRecord
import com.rossgoodwin.glass.risk.RiskBook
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
import java.util.TimeZone

/* The declaration's reading of the phone, and the risk screen's record, on a made-up phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeclarationBookTest {
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private val book get() = Book.of(c)

    @Before fun empty() { book.prefs.edit().clear().commit() }

    // ---------------------------------------------------------------- the words
    @Test fun everyRowHasItsWords() {
        val missing = ArrayList<String>()
        fun need(name: String?) { if (name != null && DeclarationBook.word(c, name) == name) missing.add(name) }
        for (r in Declaration.rows) for (f in listOf(Found(), Found.all)) { need(r.titleKey(f)); need(r.drivesKey(f)); need(r.afterKey(f)) }
        assertTrue("strings missing from strings_declaration.xml: ${missing.distinct()}", missing.isEmpty())
        assertEquals("a missing word shows as its own name", "declaration_no_such_row", DeclarationBook.word(c, "declaration_no_such_row"))
    }

    @Test fun theWordsNameNoOtherMakersPhone() {
        val words = Declaration.rows.flatMap { r -> listOfNotNull(r.title, r.drives, r.after) }.map { DeclarationBook.word(c, it) }
        for (w in words) for (no in listOf("iPhone", "Apple", "iOS", "Siri", "VoiceOver", "StoreKit"))
            assertFalse("\"$w\" names $no", w.contains(no))
    }

    // ---------------------------------------------------------------- sizes
    @Test fun valuesAreReadAsThePreferencesHoldThem() {
        assertTrue(DeclarationBook.values(book).isEmpty())
        book.put(Book.PLACE, JSONObject().put("lat", 40.71))
        book.seed()
        book.prefs.edit().putBoolean(Book.MODE, true).commit()
        val v = DeclarationBook.values(book)
        assertEquals(StoredValue.Text("{\"lat\":40.71}"), v[Book.PLACE])
        assertEquals(StoredValue.Number, v[Book.SEED])
        assertEquals(StoredValue.Number, v[Book.MODE])
        assertNull(v[Book.RISK])
        assertEquals(13, Declaration.size(Declaration.row("place")!!, v))
        assertEquals(8, Declaration.size(Declaration.row("runeSeed")!!, v))
        assertFalse(Declaration.holds(Declaration.row("risk")!!, v))
        assertEquals(StoredValue.Data(5), DeclarationBook.value(book.prefs.also { it.edit().putStringSet("s", setOf("ab", "cde")).commit() }, "s"))
    }

    @Test fun aKeyWithNoRowIsNotRead() {
        book.prefs.edit().putString("stray", "x").commit()
        assertTrue(DeclarationBook.values(book).isEmpty())
    }

    // ---------------------------------------------------------------- the delete
    @Test fun forgetTakesTheRowsKeysAndNoOthers() {
        book.place(40.7128, -74.006, 1L)
        book.seed()
        RiskBook(book).accept()
        DeclarationBook.forget(book, listOf(Declaration.row("place")!!, Declaration.row("risk")!!))
        assertFalse(book.prefs.contains(Book.PLACE))
        assertFalse(book.prefs.contains(Book.RISK))
        assertTrue(book.prefs.contains(Book.SEED))
        assertTrue(RiskBook(book).mustShow())
    }

    @Test fun whatTheAppDoesNotKeepCannotBeForgotten() {
        book.seed()
        DeclarationBook.forget(book, Declaration.rows.filter { !it.deletable })
        assertTrue(book.prefs.contains(Book.SEED))
    }

    // ---------------------------------------------------------------- the risk screen's record
    @Test fun theRiskScreenShowsUntilAccepted() {
        val risk = RiskBook(book)
        assertEquals(RiskRecord(), risk.record())
        assertTrue(risk.mustShow())
        assertFalse(risk.storeOpen())

        // 2026-12-07 03:00 UTC: still the 6th in New York
        val now = 20_794L * 86_400_000L + 3 * 3_600_000L
        val r = risk.accept(now, TimeZone.getTimeZone("America/New_York"))
        assertEquals(RiskRecord(RiskNotice.VERSION, 20_793), r)
        assertEquals("the record comes back as it was kept", r, risk.record())
        assertEquals("the same record through another reader", r, RiskBook.of(c).record())
        assertFalse(risk.mustShow())
        assertTrue(risk.storeOpen())
    }

    @Test fun theRecordIsTheVersionAndTheDayAndNothingElse() {
        RiskBook(book).accept(0L, TimeZone.getTimeZone("UTC"))
        val kept = book.json(Book.RISK)!!
        assertEquals(setOf("version", "day"), kept.keys().asSequence().toSet())
        assertEquals(setOf(Book.RISK), book.prefs.all.keys)
        assertEquals(0, kept.getInt("day"))
    }

    @Test fun anOlderWordingOrABrokenRecordShowsTheScreenAgain() {
        val risk = RiskBook(book)
        book.put(Book.RISK, JSONObject().put("version", RiskNotice.VERSION - 1).put("day", 5))
        assertTrue(risk.mustShow())
        book.prefs.edit().putString(Book.RISK, "not json").commit()
        assertTrue(risk.mustShow())
        book.put(Book.RISK, JSONObject().put("day", 5))
        assertTrue(risk.mustShow())
        book.put(Book.RISK, JSONObject().put("version", RiskNotice.VERSION + 1).put("day", 5))
        assertFalse("a newer wording accepted (a backup from a later build) stays accepted", risk.mustShow())
    }
}
