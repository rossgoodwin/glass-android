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
    private val H = 3600.0   // an hour of use, in seconds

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
        val m = Meter(); m.read(bought)
        // hours of use, not hours on the calendar: a month later the six are still there
        assertEquals(Access.Hours(6 * H), Fares.access(t0 + 30 * day, bought, m.left))
        m.spend(6 * H)
        assertEquals(Access.Expired(null), Fares.access(t0 + 30 * day, bought, m.left))
    }

    @Test fun passesOnTheCalendarStack() {
        val bought = listOf(Purchase(Pass.WEEK, t0), Purchase(Pass.WEEK, t0 + hour))
        assertEquals(Access.Timed(t0 + 14 * day), Fares.access(t0 + 2 * day, bought))
        val jan31 = utc(2027, 1, 31); val feb28 = utc(2027, 2, 28)
        val mixed = listOf(Purchase(Pass.MONTH, jan31), Purchase(Pass.WEEK, jan31 + day))
        assertEquals(Access.Timed(feb28 + 7 * day), Fares.access(jan31 + 2 * day, mixed), "a week on a month starts at the month's end")
    }

    @Test fun aPassAfterALapseStartsWhenBought() {
        val bought = listOf(Purchase(Pass.WEEK, t0), Purchase(Pass.WEEK, t0 + 20 * day))
        assertEquals(Access.Expired(t0 + 7 * day), Fares.access(t0 + 10 * day, bought))
        assertEquals(Access.Expired(t0 + 27 * day), Fares.access(t0 + 30 * day, bought))
        assertEquals(Access.Timed(t0 + 27 * day), Fares.access(t0 + 20 * day + hour, bought))
    }

    // ---------------------------------------------------------------- the bank and the calendar
    @Test fun aPassOnTheCalendarStartsTheMomentItsBoughtAndTheBankWaitsUnderIt() {
        val bought = listOf(Purchase(Pass.DAY, t0), Purchase(Pass.WEEK, t0 + hour))
        val m = Meter(); m.read(bought)
        m.spend(H)   // an hour of use before the week was bought
        // the week runs from its own purchase, never from "the day's end"
        assertEquals(Access.Timed(t0 + hour + 7 * day), Fares.access(t0 + 2 * hour, bought, m.left))
        assertEquals(Access.Timed(t0 + hour + 7 * day), Fares.access(t0 + 7 * day, bought, m.left))
        // when it ends the bank is still there, untouched
        assertEquals(Access.Hours(23 * H), Fares.access(t0 + hour + 7 * day, bought, m.left))
        assertEquals(Access.Hours(23 * H), Fares.access(t0 + 300 * day, bought, m.left))
        // and with the bank empty, the last pass's end is what ended
        assertEquals(Access.Expired(t0 + hour + 7 * day), Fares.access(t0 + 300 * day, bought, 0.0))
    }

    @Test fun hoursOfUseOpenTheGates() {
        assertTrue(Access.Hours(60.0).boarded)
        assertEquals(FareGate.Open(null), FareGate.of(Access.Hours(60.0)))
        assertEquals(FareGate.Ended, FareGate.of(Access.Expired(null)))
        assertEquals(6 * H, Pass.HOURS.useSeconds); assertEquals(24 * H, Pass.DAY.useSeconds)
        for (p in listOf(Pass.WEEK, Pass.MONTH, Pass.YEAR)) { assertNull(p.useSeconds); assertTrue(p.dated); assertFalse(p.metered) }
        assertFalse(Pass.FOREVER.dated); assertFalse(Pass.FOREVER.metered)
        assertTrue(Pass.HOURS.metered); assertFalse(Pass.DAY.dated)
    }

    @Test fun theClockInTheSphere() {
        assertEquals(PassClock.None, Fares.clock(t0, emptyList()))
        val hours = listOf(Purchase(Pass.HOURS, t0))
        assertEquals(PassClock.Down(5 * H), Fares.clock(t0 + day, hours, 5 * H))
        assertEquals(PassClock.None, Fares.clock(t0 + day, hours, 0.0))
        // a pass on the calendar counts up from when its stretch began, the end the last one stacked
        val two = listOf(Purchase(Pass.WEEK, t0), Purchase(Pass.WEEK, t0 + day))
        assertEquals(PassClock.Up(t0, t0 + 14 * day), Fares.clock(t0 + 9 * day, two, 5 * H))
        // after a lapse the count starts over
        val lapsed = listOf(Purchase(Pass.WEEK, t0), Purchase(Pass.WEEK, t0 + 20 * day))
        assertEquals(PassClock.Up(t0 + 20 * day, t0 + 27 * day), Fares.clock(t0 + 21 * day, lapsed))
        assertEquals(PassClock.Supporter, Fares.clock(t0, listOf(Purchase(Pass.FOREVER, t0)), H))
    }

    @Test fun theClocksFigures() {
        assertEquals("P-06:00", PassClock.Down(6 * H).figures(t0))
        assertEquals("P-05:42", PassClock.Down(5 * H + 41 * 60 + 1).figures(t0), "the minute it is in")
        assertEquals("P-00:01", PassClock.Down(1.0).figures(t0), "never empty while the gates are open")
        assertEquals("P-24:00", PassClock.Down(24 * H).figures(t0))
        assertEquals("P+04:15", PassClock.Up(t0, t0 + 7 * day).figures(t0 + 4 * hour + 15 * 60_000 + 59_000))
        assertEquals("P+41d 03:00", PassClock.Up(t0, t0 + 365 * day).figures(t0 + 41 * day + 3 * hour))
        assertEquals("P+00:00", PassClock.Up(t0, t0 + day).figures(t0 - hour), "a clock set back never counts below nothing")
        assertNull(PassClock.Supporter.figures(t0)); assertNull(PassClock.None.figures(t0))
        assertEquals(t0 + day, PassClock.Up(t0, t0 + day).until)
        assertNull(PassClock.Down(9.0).until)
    }

    @Test fun monthAndYearGoByTheCalendar() {
        assertEquals(utc(2027, 2, 28), Fares.end(Pass.MONTH, utc(2027, 1, 31)))
        assertEquals(utc(2029, 2, 28), Fares.end(Pass.YEAR, utc(2028, 2, 29)))
    }

    @Test fun refundsCountForNothing() {
        val bought = listOf(Purchase(Pass.FOREVER, t0, revoked = true), Purchase(Pass.WEEK, t0))
        assertEquals(Access.Timed(t0 + 7 * day), Fares.access(t0 + hour, bought))
        val m = Meter(); m.read(listOf(Purchase(Pass.DAY, t0, revoked = true)))
        assertEquals(0.0, m.left, "a refunded pass never reaches the bank")
        assertEquals(Access.None, Fares.access(t0, listOf(Purchase(Pass.DAY, t0, revoked = true)), m.left))
    }

    @Test fun foreverWins() {
        val bought = listOf(Purchase(Pass.DAY, t0), Purchase(Pass.FOREVER, t0 + 400 * day))
        assertEquals(Access.Forever, Fares.access(t0 + 9_000 * day, bought))
        assertTrue(Access.Forever.boarded)
    }

    @Test fun sixHoursThenADayStack() {
        val bought = listOf(Purchase(Pass.HOURS, t0), Purchase(Pass.DAY, t0 + hour))
        val m = Meter(); m.read(bought)
        assertEquals(Access.Hours(30 * H), Fares.access(t0 + 2 * hour, bought, m.left))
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
        val bought = listOf(Purchase(Pass.WEEK, t0), Purchase(Pass.WEEK, t0 + hour))
        val until = t0 + 14 * day
        assertEquals(FareGate.Open(until), FareGate.of(Fares.access(until - 1, bought)))
        assertEquals(FareGate.Ended, FareGate.of(Fares.access(until, bought)))
        // and the moment the bank's last second is spent
        val six = listOf(Purchase(Pass.HOURS, t0))
        val m = Meter(); m.read(six); m.spend(6 * H - 1)
        assertEquals(FareGate.Open(null), FareGate.of(Fares.access(t0, six, m.left)))
        m.spend(1.0)
        assertEquals(FareGate.Ended, FareGate.of(Fares.access(t0, six, m.left)))
        // a refund takes the pass with it
        val refunded = listOf(Purchase(Pass.HOURS, t0, revoked = true))
        assertEquals(FareGate.Unboarded, FareGate.of(Fares.access(t0 + hour, refunded)))
    }

    /** A Beta's testers go past the fares with the switch on; off, or with a pass held, the gate is what it was. */
    @Test fun theTesterPassOpensOnlyAGateThatIsShut() {
        val until = 2_000_000_000_000L
        assertEquals(FareGate.Open(null), FareGate.Unboarded.tester(true))
        assertEquals(FareGate.Open(null), FareGate.Ended.tester(true))
        assertEquals(FareGate.Open(until), FareGate.Open(until).tester(true))
        assertEquals(FareGate.Open(null), FareGate.Open(null).tester(true))
        assertEquals(FareGate.Unboarded, FareGate.Unboarded.tester(false))
        assertEquals(FareGate.Ended, FareGate.Ended.tester(false))
    }

    /** The tuning panel's "Act as" shows the fare screen again over a pass held, and never opens or changes a shut gate. */
    @Test fun actingShowsTheFaresAgainOnlyOverAPassHeld() {
        val open = FareGate.Open(2_000_000_000_000L)
        assertEquals(open, open.acting(0)); assertEquals(FareGate.Unboarded, open.acting(1)); assertEquals(FareGate.Ended, open.acting(2))
        assertEquals(open, open.acting(3)); assertEquals(open, open.acting(-1))
        for (shut in listOf(FareGate.Unboarded, FareGate.Ended)) for (a in 0..2) assertEquals(shut, shut.acting(a))
        assertEquals(FareGate.Unboarded, FareGate.Open(null).acting(1))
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
