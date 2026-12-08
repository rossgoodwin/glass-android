package com.rossgoodwin.glass.core.risk

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RiskNoticeTest {
    @Test fun showsBeforeAnything() {
        assertTrue(RiskNotice.mustShow(RiskRecord()))
        assertFalse(RiskNotice.storeOpen(RiskRecord()))
    }

    @Test fun acceptingOpensTheStore() {
        val r = RiskNotice.accepted(20_790)
        assertEquals(RiskRecord(RiskNotice.VERSION, 20_790), r)
        assertFalse(RiskNotice.mustShow(r))
        assertTrue(RiskNotice.storeOpen(r))
    }

    @Test fun olderWordingShowsAgain() {
        val old = RiskRecord(RiskNotice.VERSION - 1, 1)
        assertTrue(RiskNotice.mustShow(old))
        assertFalse(RiskNotice.storeOpen(old))
    }

    @Test fun theDayIsTheCalendarsWhereTheUserIs() {
        val hour = 3_600_000
        // 2026-12-07 00:00 UTC is day 20,794
        val midnight = 20_794L * 86_400_000L
        assertEquals(20_794, RiskNotice.day(midnight, 0))
        assertEquals(20_793, RiskNotice.day(midnight, -5 * hour), "still the evening before in New York")
        assertEquals(20_794, RiskNotice.day(midnight + 23 * hour, 0))
        assertEquals(20_795, RiskNotice.day(midnight + 23 * hour, 2 * hour))
        assertEquals(-1, RiskNotice.day(-1, 0), "before 1970 counts down, never toward zero")
    }
}
