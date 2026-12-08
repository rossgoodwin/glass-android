package com.rossgoodwin.glass.risk

import android.content.Context
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.risk.RiskNotice
import com.rossgoodwin.glass.core.risk.RiskRecord
import org.json.JSONObject
import java.util.TimeZone

/*
 * The risk screen's record on the phone (core's RiskNotice): the version of the wording accepted and the day number,
 * as one small JSON under Book.RISK. No times. It lives on the phone only and has a row on the declaration, whose
 * delete brings the screen back on the next open.
 */
class RiskBook(private val book: Book) {
    /** What's kept now; an empty record before the user has accepted, or if what's kept can't be read. */
    fun record(): RiskRecord {
        val j = book.json(Book.RISK) ?: return RiskRecord()
        val version = if (j.has(VERSION)) j.optInt(VERSION, 0) else 0
        if (version <= 0) return RiskRecord()
        return RiskRecord(version, if (j.has(DAY)) j.optInt(DAY) else null)
    }

    /** Whether the screen has to show before anything else. */
    fun mustShow(): Boolean = RiskNotice.mustShow(record())

    /** Whether anything for sale may show: the fare screen asks this. */
    fun storeOpen(): Boolean = RiskNotice.storeOpen(record())

    /** The user accepted the current wording: keep its version and today's day number where they are. */
    fun accept(now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): RiskRecord {
        val r = RiskNotice.accepted(RiskNotice.day(now, zone.getOffset(now)))
        book.put(Book.RISK, JSONObject().put(VERSION, r.version).put(DAY, r.day))
        return r
    }

    companion object {
        const val VERSION = "version"
        const val DAY = "day"
        fun of(c: Context): RiskBook = RiskBook(Book.of(c))
    }
}
