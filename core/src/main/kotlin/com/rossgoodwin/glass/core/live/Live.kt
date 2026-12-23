package com.rossgoodwin.glass.core.live

import com.rossgoodwin.glass.core.fares.Access
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/*
 * The boarding pass in the phone's notifications: one ongoing notification. For a pass on the calendar it stands while
 * the pass has eight hours or less to run and shows its time left, which Android counts down itself with no update
 * from the app. For hours of use (the six-hour and day passes) it stands whenever the bank holds the gates open and
 * shows the hours of use left as they stood when Glass last showed: only the app's own meter moves them. Either way
 * it names the Moon's phase. Untimed glass (forever) has no time left, so it gets none. Ported from Glass for iOS
 * (Live.swift), whose Live Activity it twins; the eight hours are iOS's limit, kept so both apps behave alike.
 *
 * Nothing leaves the phone: the app posts and clears the notification itself. What the app keeps is the end of a pass
 * whose notification the user swiped away (or, for hours of use, how many passes stood banked then), so the next open
 * doesn't bring it back, and that the card was seen. Every moment is milliseconds since 1970; hours of use are seconds.
 */
object Live {
    /** How much of a pass's end the boarding pass covers: its last eight hours. */
    const val SPAN: Long = 8 * 60 * 60 * 1000L

    /** Whether a pass's notification stands now, and what it shows. */
    sealed interface Plan {
        data object None : Plan
        /** A pass on the calendar: its end, which Android counts down to. */
        data class Show(val until: Long) : Plan
        /** Hours of use: the seconds left, which stand still while Glass is hidden. */
        data class Use(val left: Double) : Plan
    }

    /**
     * The plan for what the user holds: a pass on the calendar with `SPAN` or less to run, unless they swiped away
     * this very pass's notification (`gone`, its end; a pass bought on top moves the end, so it shows again); hours of
     * use whenever the bank holds the gates open, unless they swiped it away since the last hours were bought
     * (`goneBank`, the count of purchases banked then, against `banked` now).
     */
    fun plan(access: Access, now: Long, gone: Long?, banked: Int = 0, goneBank: Int? = null): Plan {
        if (access is Access.Hours && access.left > 0) return if (goneBank == banked) Plan.None else Plan.Use(access.left)
        if (access !is Access.Timed || access.until <= now || access.until - now > SPAN) return Plan.None
        if (gone != null && abs(gone - access.until) < 1000) return Plan.None
        return Plan.Show(access.until)
    }

    /**
     * The swipe's record, as the app keeps it under one key: a pass's end in milliseconds since 1970, or, for hours of
     * use, the count of purchases banked (a small whole number, which no date since 1973 can be taken for).
     */
    fun goneValue(until: Long): Long = until
    fun goneValueBanked(banked: Int): Long = banked.toLong()
    private const val DATES_FROM = 100_000_000_000L
    fun gone(v: Long?): Long? = v?.takeIf { it >= DATES_FROM }
    fun goneBank(v: Long?): Int? = v?.takeIf { it in 0 until DATES_FROM }?.toInt()

    /** Hours of use left as the boarding pass prints them: hours and minutes, "5:42", the last minute held as 0:01. */
    fun leftFigures(left: Double): String {
        val m = ceil(max(0.0, left) / 60).toLong()
        return "${m / 60}:" + (if (m % 60 < 10) "0" else "") + "${m % 60}"
    }

    /** How far through its last `SPAN` a pass is, 0 to 1000, for a progress bar. */
    fun progress(until: Long, now: Long): Int = ((SPAN - (until - now)).coerceIn(0, SPAN) * 1000 / SPAN).toInt()

    /** The phase's name, as a words' key: eight, each centered on its moment (new within 22.5 degrees of 0, and so on round). */
    val moonNames = listOf("new", "waxingCrescent", "firstQuarter", "waxingGibbous", "full", "waningGibbous", "lastQuarter", "waningCrescent")
    fun moonKey(phase: Double): String {
        val i = floor((phase + 22.5) / 45).toInt() % 8
        return "live.moon." + moonNames[(i + 8) % 8]
    }

    /**
     * The card before the first notification: it comes the first time one would start, once, unless it has been seen
     * or notifications are off for Glass.
     */
    sealed interface Start {
        /** Nothing to start, or it stands already. */
        data object Nothing : Start
        /** The card first; the notification only on Continue. */
        data class Card(val plan: Plan) : Start
        /** Start it. */
        data class Go(val plan: Plan) : Start
    }

    fun start(plan: Plan, standing: Boolean, enabled: Boolean, seen: Boolean): Start {
        if (plan == Plan.None || standing || !enabled) return Start.Nothing
        return if (seen) Start.Go(plan) else Start.Card(plan)
    }
}
