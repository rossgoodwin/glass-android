package com.rossgoodwin.glass.core.fares

import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ported from Glass for iOS (FaresTests.swift): the same moments, the same answers. */
class FaresTest {
    private val t0 = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val day = 86_400_000L

    private fun utc(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test fun productIDsRoundTrip() {
        for (pass in Pass.entries) assertEquals(pass, Pass.ofProductId(pass.productId))
        assertNull(Pass.ofProductId("other.day"))
        assertNull(Pass.ofProductId("glass.decade"))
    }

    @Test fun theSixProductIDsAreTheOnesOnIOS() {
        assertEquals(listOf("glass.hours6", "glass.day", "glass.week", "glass.month", "glass.year", "glass.forever"), Pass.entries.map { it.productId })
    }

    @Test fun nothingBought() {
        assertEquals(Access.None, Fares.access(t0, emptyList()))
        assertFalse(Access.None.boarded)
    }

    @Test fun sixHoursIsTheCheapestWayIn() {
        assertEquals(Pass.HOURS, Pass.ofProductId("glass.hours6"))
        val bought = listOf(Purchase(Pass.HOURS, t0))
        assertEquals(Access.Timed(t0 + 6 * hour), Fares.access(t0 + 5 * hour, bought))
        assertEquals(Access.Expired(t0 + 6 * hour), Fares.access(t0 + 6 * hour, bought))
    }

    @Test fun passesStack() {
        val bought = listOf(Purchase(Pass.DAY, t0), Purchase(Pass.WEEK, t0 + hour))
        assertEquals(Access.Timed(t0 + 8 * day), Fares.access(t0 + 2 * day, bought))
    }

    @Test fun aPassAfterALapseStartsWhenBought() {
        val bought = listOf(Purchase(Pass.DAY, t0), Purchase(Pass.DAY, t0 + 10 * day))
        assertEquals(Access.Expired(t0 + day), Fares.access(t0 + 5 * day, bought))
        assertEquals(Access.Expired(t0 + 11 * day), Fares.access(t0 + 12 * day, bought))
        assertEquals(Access.Timed(t0 + 11 * day), Fares.access(t0 + 10 * day + hour, bought))
    }

    @Test fun monthAndYearGoByTheCalendar() {
        assertEquals(utc(2027, 2, 28), Fares.end(Pass.MONTH, utc(2027, 1, 31)))
        assertEquals(utc(2029, 2, 28), Fares.end(Pass.YEAR, utc(2028, 2, 29)))
    }

    @Test fun refundsCountForNothing() {
        val bought = listOf(Purchase(Pass.FOREVER, t0, revoked = true), Purchase(Pass.DAY, t0))
        assertEquals(Access.Timed(t0 + day), Fares.access(t0 + hour, bought))
    }

    @Test fun foreverWins() {
        val bought = listOf(Purchase(Pass.DAY, t0), Purchase(Pass.FOREVER, t0 + 400 * day))
        assertEquals(Access.Forever, Fares.access(t0 + 9_000 * day, bought))
        assertTrue(Access.Forever.boarded)
    }

    @Test fun sixHoursThenADayStack() {
        val bought = listOf(Purchase(Pass.HOURS, t0), Purchase(Pass.DAY, t0 + hour))
        assertEquals(Access.Timed(t0 + 6 * hour + day), Fares.access(t0 + 2 * hour, bought))
    }

    // ---------------------------------------------------------------- the gate
    @Test fun theGateFollowsWhatTheUserHolds() {
        assertEquals(FareGate.Unboarded, FareGate.of(Access.None))
        assertEquals(FareGate.Ended, FareGate.of(Access.Expired(t0)))
        assertEquals(FareGate.Open(t0), FareGate.of(Access.Timed(t0)))
        assertEquals(FareGate.Open(null), FareGate.of(Access.Forever))
        assertFalse(FareGate.Unboarded.boarded); assertFalse(FareGate.Ended.boarded)
        assertTrue(FareGate.Open(null).boarded)
    }

    @Test fun theGateClosesTheMomentTheLastPassEnds() {
        val bought = listOf(Purchase(Pass.HOURS, t0), Purchase(Pass.DAY, t0 + hour))
        val until = t0 + 30 * hour
        assertEquals(FareGate.Open(until), FareGate.of(Fares.access(until - 1, bought)))
        assertEquals(FareGate.Ended, FareGate.of(Fares.access(until, bought)))
        // a refund takes the pass with it
        val refunded = listOf(Purchase(Pass.HOURS, t0, revoked = true))
        assertEquals(FareGate.Unboarded, FareGate.of(Fares.access(t0 + hour, refunded)))
    }

    @Test fun perDayMatchesTheTable() {
        val prices = mapOf(Pass.HOURS to 1, Pass.DAY to 2, Pass.WEEK to 7, Pass.MONTH to 11, Pass.YEAR to 50, Pass.FOREVER to 100)
        val table = mapOf(Pass.HOURS to "4.00", Pass.DAY to "2.00", Pass.WEEK to "1.00", Pass.MONTH to "0.37", Pass.YEAR to "0.14", Pass.FOREVER to null)
        for (p in Pass.entries) assertEquals(table[p]?.let { BigDecimal(it) }, Fares.perDay(p, BigDecimal(prices.getValue(p))), "$p")
    }

    @Test fun timedThenUntimed() {
        assertEquals(listOf(Pass.HOURS, Pass.DAY, Pass.WEEK, Pass.MONTH, Pass.YEAR), Fares.timed)
        assertEquals(listOf(Pass.FOREVER), Fares.untimed)
        assertEquals("fares.pass.week", Pass.WEEK.nameKey)
    }

    // ---------------------------------------------------------------- the order
    @Test fun theRiskScreenThenTheFaresThenTheRest() {
        assertEquals(Step.RISK, Step.now(riskAccepted = false, gate = FareGate.Open(null)), "nothing is for sale before the risk screen")
        assertEquals(Step.RISK, Step.now(false, FareGate.Unboarded))
        assertEquals(Step.FARES, Step.now(true, FareGate.Unboarded))
        assertEquals(Step.FARES, Step.now(true, FareGate.Ended))
        assertEquals(Step.REST, Step.now(true, FareGate.Open(t0)))
        assertEquals(listOf(Step.RISK, Step.FARES, Step.REST), Step.entries.toList())
    }
}
