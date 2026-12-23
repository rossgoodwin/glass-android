package com.rossgoodwin.glass.funnel

import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.apple.AppleBook
import com.rossgoodwin.glass.core.funnel.FirstOpen
import com.rossgoodwin.glass.core.funnel.Funnel
import com.rossgoodwin.glass.core.funnel.FunnelEnd
import com.rossgoodwin.glass.core.funnel.FunnelRecord
import com.rossgoodwin.glass.core.funnel.FunnelStep
import com.rossgoodwin.glass.core.goat.Goat
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.goat.GoatBook
import com.rossgoodwin.glass.risk.RiskBook

/*
 * The funnel's record on the phone (core's FunnelRecord): the user's place in the first open's pages, one small piece
 * of JSON in the app's preferences, rewritten at every step so a phone that closes Glass partway opens on the page it
 * left. It holds the test's answers only until the funnel ends (Funnel.finish drops them), and its row on the
 * declaration (`funnel`) says so. Deleting it: a funnel left partway starts over; a finished one stays finished while
 * the sky's record is kept (Funnel.settled).
 */
object FunnelBook {
    /** The one key the record writes. */
    const val KEY = "glass.funnel"
    val keys: Set<String> = setOf(KEY)

    /** What is kept, or null if nothing is (anything unreadable counts as nothing). */
    fun record(book: Book): FunnelRecord? = FunnelRecord.read(try { book.prefs.getString(KEY, null) } catch (e: ClassCastException) { null })

    fun keep(book: Book, r: FunnelRecord) { book.prefs.edit().putString(KEY, r.json()).apply() }

    /** The record as it stands against the sky's (Funnel.settled): what every screen works from. */
    fun settled(book: Book): FunnelRecord = Funnel.settled(record(book), GoatBook.record(book))

    /** The funnel's end, or a skip: the sky first, then the place, so nothing ever reads a finished funnel with no sky. */
    fun finish(book: Book, end: FunnelEnd) {
        GoatBook.keep(book, end.result)
        keep(book, end.record)
    }

    /** The sky the glass may stand at: the sky's record once the funnel is finished or skipped (then it always holds
     *  one), null while the funnel still shows. Nothing of the glass starts on null. */
    fun sky(book: Book): GoatTier? {
        val goat = GoatBook.record(book)
        return if (Funnel.inside(Funnel.settled(record(book), goat)) == null) Goat.sky(goat) else null
    }

    /** The declaration's delete. */
    fun forget(book: Book) = book.delete(KEY)

    /** The first open's step as the phone's records stand (Funnel.step); `boarded` is the fares' answer. */
    fun step(book: Book, boarded: Boolean): FunnelStep =
        Funnel.step(FirstOpen(RiskBook(book).record(), record(book), boarded, GoatBook.record(book), AppleBook.record(book)))
}
