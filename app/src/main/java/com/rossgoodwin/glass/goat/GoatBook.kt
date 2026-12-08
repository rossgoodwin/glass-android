package com.rossgoodwin.glass.goat

import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.goat.GoatRecord
import com.rossgoodwin.glass.core.goat.GoatResult
import org.json.JSONObject
import java.time.ZoneId

/*
 * The sky test's record on the phone (core's GoatRecord): the sky shown, whether the score or the Pilot chose it, and
 * the day number it was chosen on. Three values under the book's `sky` key, and never the answers: nothing of a sitting
 * is kept until it ends, and then only these three. Deleting it brings the test back on the next open, and the glass
 * draws the card only until it is taken again.
 */
object GoatBook {
    const val KEY = Book.SKY

    fun record(book: Book): GoatRecord {
        val j = book.json(KEY) ?: return GoatRecord()
        fun s(k: String): String? = if (j.has(k) && !j.isNull(k)) j.opt(k) as? String else null
        val day = if (j.has(GoatRecord.DAY) && !j.isNull(GoatRecord.DAY)) (j.opt(GoatRecord.DAY) as? Number)?.toInt() else null
        return GoatRecord.read(s(GoatRecord.SKY), s(GoatRecord.BY), day)
    }

    /** A finished sitting, kept whole: a retake replaces the record. */
    fun keep(book: Book, r: GoatResult, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) {
        book.put(KEY, JSONObject(r.record(Apple.day(now, zone)).fields()))
    }

    /** The declaration's delete: the test comes back on the next open. */
    fun forget(book: Book) = book.delete(KEY)
}
