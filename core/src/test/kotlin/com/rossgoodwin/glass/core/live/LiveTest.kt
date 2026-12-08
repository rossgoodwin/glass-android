package com.rossgoodwin.glass.core.live

import com.rossgoodwin.glass.core.fares.Access
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ported from Glass for iOS (LiveTests.swift): when the boarding pass stands, the swipe's record, the Moon's name, the card. */
class LiveTest {
    private val now = 1_796_000_000_000L
    private fun h(x: Double) = now + (x * 3_600_000).toLong()

    @Test fun onlyTimedGlassWithEightHoursOrLessShows() {
        assertEquals(Live.Plan.Show(h(6.0)), Live.plan(Access.Timed(h(6.0)), now, null), "a six-hour pass shows from its start")
        assertEquals(Live.Plan.Show(h(8.0)), Live.plan(Access.Timed(h(8.0)), now, null))
        assertEquals(Live.Plan.None, Live.plan(Access.Timed(h(8.01)), now, null))
        assertEquals(Live.Plan.None, Live.plan(Access.Forever, now, null), "untimed glass has no time left")
        assertEquals(Live.Plan.None, Live.plan(Access.None, now, null))
        assertEquals(Live.Plan.None, Live.plan(Access.Expired(h(-1.0)), now, null))
        assertEquals(Live.Plan.None, Live.plan(Access.Timed(now), now, null), "nothing at the very end")
    }

    @Test fun aDayPassShowsInItsLastEightHours() {
        val until = h(24.0)
        assertEquals(Live.Plan.None, Live.plan(Access.Timed(until), h(0.0), null))
        assertEquals(Live.Plan.Show(until), Live.plan(Access.Timed(until), h(16.0), null))
    }

    @Test fun aSwipeHoldsForThatPassOnly() {
        val gone = h(5.0)
        assertEquals(Live.Plan.None, Live.plan(Access.Timed(h(5.0)), now, gone), "swiped away: not brought back")
        assertEquals(Live.Plan.Show(h(7.0)), Live.plan(Access.Timed(h(7.0)), now, gone), "a pass bought on top moves the end and shows again")
    }

    @Test fun theMoonsName() {
        assertEquals("live.moon.new", Live.moonKey(0.0))
        assertEquals("live.moon.new", Live.moonKey(359.0))
        assertEquals("live.moon.firstQuarter", Live.moonKey(90.0))
        assertEquals("live.moon.full", Live.moonKey(180.0))
        assertEquals("live.moon.waningGibbous", Live.moonKey(215.0))
        assertEquals("live.moon.lastQuarter", Live.moonKey(270.0))
        assertEquals("live.moon.waningCrescent", Live.moonKey(330.0))
        for (d in 0 until 360) assertTrue(Live.moonKey(d.toDouble()).startsWith("live.moon."))
    }

    @Test fun theCardComesBeforeTheFirstNotificationOnly() {
        val show = Live.Plan.Show(h(5.0))
        assertEquals(Live.Start.Card(h(5.0)), Live.start(show, standing = false, enabled = true, seen = false))
        assertEquals(Live.Start.Go(h(5.0)), Live.start(show, standing = false, enabled = true, seen = true))
        assertEquals(Live.Start.Nothing, Live.start(show, standing = true, enabled = true, seen = false), "one standing: no card")
        assertEquals(Live.Start.Nothing, Live.start(show, standing = false, enabled = false, seen = false), "off in the phone's settings: no card")
        assertEquals(Live.Start.Nothing, Live.start(Live.Plan.None, standing = false, enabled = true, seen = false))
    }

    @Test fun theProgressRunsOverTheLastEightHours() {
        assertEquals(0, Live.progress(h(8.0), now))
        assertEquals(250, Live.progress(h(6.0), now))
        assertEquals(1000, Live.progress(now, now))
        assertEquals(1000, Live.progress(h(-1.0), now))
    }
}
