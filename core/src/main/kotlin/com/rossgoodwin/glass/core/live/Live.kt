package com.rossgoodwin.glass.core.live

import com.rossgoodwin.glass.core.fares.Access
import kotlin.math.abs
import kotlin.math.floor

/*
 * The boarding pass in the phone's notifications: one ongoing notification, standing while a timed pass has eight
 * hours or less to run. It shows the pass's time left, which Android counts down itself with no update from the app,
 * and the Moon's phase by name. Untimed glass (forever) has no time left, so it gets none. Ported from Glass for iOS
 * (Live.swift), whose Live Activity it twins; the eight hours are iOS's limit, kept so both apps behave alike.
 *
 * Nothing leaves the phone: the app posts and clears the notification itself. What the app keeps is the end of a pass
 * whose notification the user swiped away, so the next open doesn't bring it back, and that the card was seen.
 * Every moment is milliseconds since 1970.
 */
object Live {
    /** How much of a pass's end the boarding pass covers: its last eight hours. */
    const val SPAN: Long = 8 * 60 * 60 * 1000L

    /** Whether a pass's notification stands now, and until when. */
    sealed interface Plan {
        data object None : Plan
        data class Show(val until: Long) : Plan
    }

    /**
     * The plan for what the user holds: timed glass with `SPAN` or less to run, unless they swiped away this very
     * pass's notification (`gone`, its end). A pass bought on top moves the end, so it shows again.
     */
    fun plan(access: Access, now: Long, gone: Long?): Plan {
        if (access !is Access.Timed || access.until <= now || access.until - now > SPAN) return Plan.None
        if (gone != null && abs(gone - access.until) < 1000) return Plan.None
        return Plan.Show(access.until)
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
        data class Card(val until: Long) : Start
        /** Start it. */
        data class Go(val until: Long) : Start
    }

    fun start(plan: Plan, standing: Boolean, enabled: Boolean, seen: Boolean): Start {
        if (plan !is Plan.Show || standing || !enabled) return Start.Nothing
        return if (seen) Start.Go(plan.until) else Start.Card(plan.until)
    }
}
