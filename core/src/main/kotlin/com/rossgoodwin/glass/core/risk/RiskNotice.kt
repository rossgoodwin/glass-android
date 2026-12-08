package com.rossgoodwin.glass.core.risk

/*
 * The risk screen on first open. Logic only.
 *
 * The rules: the screen comes before anything else, the fares included, and nothing for sale shows until the user
 * accepts it. Accepting is kept on the phone, listed on the declaration, and the text stays rereadable from settings.
 * App updates alone never bring it back; a change of wording that matters does, once, by raising VERSION.
 *
 * What gets kept on the phone, for the declaration: the version accepted and the day number it was accepted on (days
 * since 1 January 1970 by the user's calendar). No times.
 */

/** The version of the wording the user accepted and the day number they accepted it on; both null before they have. */
data class RiskRecord(val version: Int? = null, val day: Int? = null)

object RiskNotice {
    /** Raise only when the wording changes in a way that matters. */
    const val VERSION = 1

    /** Whether the screen has to show before anything else. */
    fun mustShow(record: RiskRecord): Boolean {
        val accepted = record.version ?: return true
        return accepted < VERSION
    }

    /** The record after the user accepts the current wording on a given day. */
    fun accepted(day: Int): RiskRecord = RiskRecord(VERSION, day)

    /** Whether anything for sale may show. The fare screen asks this, never the risk screen's own state. */
    fun storeOpen(record: RiskRecord): Boolean = !mustShow(record)

    /**
     * The day number of a moment where the user is: days since 1 January 1970 by the calendar there. `offsetMillis`
     * is the time zone's offset from UTC at that moment (TimeZone.getOffset).
     */
    fun day(epochMillis: Long, offsetMillis: Int): Int = Math.floorDiv(epochMillis + offsetMillis, 86_400_000L).toInt()
}
