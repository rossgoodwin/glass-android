package com.rossgoodwin.glass.core.apple

import java.time.Instant
import java.time.ZoneId

/*
 * The apple at the middle of the glass, and when it gets bitten. Ported from Glass for iOS (GlassCore's Apple).
 *
 * The rule: the apple runs in real time. A bite each calendar day, in the user's own calendar, from the day Glass was
 * first opened, however often it is opened in between: open it once, come back eight days later, and the core is
 * there. Nothing bought brings the core sooner.
 *   - Seven days, six bites. The first day shows the apple whole; the second takes the first bite; the core comes on
 *     the seventh day.
 *   - A clock set back (or a flight west across the date line) never takes a bite back: the record keeps the latest
 *     day it has seen.
 *
 * What gets kept on the phone, for the declaration: two whole numbers, day numbers (days since 1 January 1970 in the
 * user's calendar): the day Glass was first opened and the latest day it was opened. No dates, no times.
 */
data class AppleRecord(
    /** The day Glass was first opened, as a day number; null before. */
    val firstDay: Int? = null,
    /** The latest day it has been opened; null before the first. */
    val lastDay: Int? = null,
) {
    /** The record as the store keeps it: the two numbers, and nothing for a number it doesn't have. */
    fun fields(): Map<String, Int> = buildMap { firstDay?.let { put(FIRST, it) }; lastDay?.let { put(LAST, it) } }

    companion object {
        const val FIRST = "firstDay"
        const val LAST = "lastDay"
        /** The record from what the store holds. A first day with no latest reads as opened that day only; anything
         *  else unreadable is a record of nothing. */
        fun of(first: Int?, last: Int?): AppleRecord = if (first == null) AppleRecord() else AppleRecord(first, last ?: first)
    }
}

sealed class AppleStage {
    data object Whole : AppleStage()
    /** 1 to bites - 1. */
    data class Bitten(val n: Int) : AppleStage()
    /** Every bite taken. */
    data object Core : AppleStage()
}

object Apple {
    /** How many bites from a whole apple to its core: seven days, six bites. */
    const val bites = 6

    /** The day number of a moment in a time zone: days since 1 January 1970 by the calendar there. */
    fun day(ms: Long, zone: ZoneId): Int {
        val d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        return civil(d.year, d.monthValue, d.dayOfMonth)
    }

    /** Days since 1970-01-01 for a Gregorian date (Howard Hinnant's days_from_civil), free of time zones and DST. */
    fun civil(y0: Int, m: Int, d: Int): Int {
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    /** The record after the app opens on `day`. A day already seen, or one before the latest, changes nothing. */
    fun opened(r: AppleRecord, day: Int): AppleRecord {
        val first = r.firstDay; val last = r.lastDay
        if (first == null || last == null) return AppleRecord(day, day)
        return if (day <= last) r else AppleRecord(first, day)
    }

    /** Bites taken so far: a calendar day each since the first, up to the core. */
    fun taken(r: AppleRecord): Int {
        val first = r.firstDay ?: return 0; val last = r.lastDay ?: return 0
        return minOf(bites, maxOf(0, last - first))
    }

    fun stage(r: AppleRecord): AppleStage {
        val n = taken(r)
        return if (n == 0) AppleStage.Whole else if (n < bites) AppleStage.Bitten(n) else AppleStage.Core
    }

    /** True once the core is reached: the rune engine's deeper parts wait here. */
    fun runesOpen(r: AppleRecord): Boolean = taken(r) >= bites
}
