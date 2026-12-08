package com.rossgoodwin.glass.apple

import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.apple.AppleRecord
import org.json.JSONObject
import java.time.ZoneId

/*
 * The apple's record on the phone (core's Apple): the day the glass was first opened and the latest day it was opened,
 * as day numbers in the phone's own calendar. Two whole numbers under the book's `first` key, nothing else: no dates,
 * no times, nothing that leaves the phone. It has its row on the declaration; deleting it brings a new apple and its
 * introduction.
 *
 * A day counts when the glass comes on screen, and again at midnight if it is still open then. A clock set back never
 * bites (Apple.opened keeps the latest day it has seen).
 */
object AppleBook {
    const val KEY = Book.FIRST

    fun record(book: Book): AppleRecord {
        val j = book.json(KEY) ?: return AppleRecord()
        fun n(k: String): Int? = if (j.has(k) && !j.isNull(k)) (j.opt(k) as? Number)?.toInt() else null
        return AppleRecord.of(n(AppleRecord.FIRST), n(AppleRecord.LAST))
    }

    /** Bites taken as the record stands, without counting today. */
    fun taken(book: Book): Int = Apple.taken(record(book))

    /** Today, in the phone's calendar, counted if it's new: the bites taken after it. */
    fun opened(book: Book, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int {
        val r = record(book); val next = Apple.opened(r, Apple.day(now, zone))
        if (next != r) book.put(KEY, JSONObject(next.fields()))
        return Apple.taken(next)
    }

    /** The declaration's delete: a new apple, introduced again on the next open. */
    fun forget(book: Book) = book.delete(KEY)
}
