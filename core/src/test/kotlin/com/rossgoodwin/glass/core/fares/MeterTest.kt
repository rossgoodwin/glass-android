package com.rossgoodwin.glass.core.fares

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The usage clock (Meter and MeterRun): the bank of hours the six-hour and day passes buy, and how it is run down.
 * Ported from Glass for iOS (MeterTests.swift), the same moments and the same answers; Google Play's part is at the foot.
 */
class MeterTest {
    private val t0 = 1_800_000_000_000L
    private val hour = 3600.0
    private val day = 86_400_000L

    private fun six(id: Long, revoked: Boolean = false) = Purchase(Pass.HOURS, t0, revoked, id)
    private fun oneDay(id: Long, revoked: Boolean = false) = Purchase(Pass.DAY, t0, revoked, id)

    // ---------------------------------------------------------------- the bank
    @Test fun hoursBoughtStack() {
        val m = Meter()
        assertTrue(m.read(listOf(six(1)))); assertEquals(6 * hour, m.left)
        assertTrue(m.read(listOf(six(1), oneDay(2)))); assertEquals(30 * hour, m.left)
        assertTrue(m.read(listOf(six(1), oneDay(2), six(3)))); assertEquals(36 * hour, m.left)
        assertEquals(3, m.banked)
    }

    @Test fun aPassIsBankedOnce() {
        val m = Meter()
        m.read(listOf(six(1), oneDay(2)))
        m.spend(2 * hour)
        repeat(50) { assertFalse(m.read(listOf(six(1), oneDay(2))), "the same purchases change nothing") }
        assertEquals(28 * hour, m.left)
        // the same purchases in another order, or the list read twice over
        assertFalse(m.read(listOf(oneDay(2), six(1), six(1), oneDay(2))))
        assertEquals(28 * hour, m.left)
    }

    @Test fun passesOnTheCalendarAndForeverNeverReachTheBank() {
        val m = Meter()
        assertFalse(m.read(listOf(Purchase(Pass.WEEK, t0, id = 1), Purchase(Pass.MONTH, t0, id = 2), Purchase(Pass.YEAR, t0, id = 3), Purchase(Pass.FOREVER, t0, id = 4))))
        assertEquals(Meter(), m)
    }

    @Test fun aShortListTakesNothingOut() {
        val m = Meter()
        m.read(listOf(six(1), oneDay(2))); m.spend(hour)
        assertFalse(m.read(emptyList()), "the store not answering is not a refund")
        assertFalse(m.read(listOf(six(1))))
        assertEquals(29 * hour, m.left)
    }

    @Test fun bankedHoursStayHonoredIfAPassChangesLater() {
        // the record holds the hours themselves, not a count of passes to be multiplied again
        val m = Meter()
        m.read(listOf(six(1))); m.spend(hour)
        val kept = Meter.of(m.left, m.seen, m.back, m.gave, m.took, m.used)!!
        assertEquals(5 * hour, kept.left)
        assertEquals(listOf("1@1800000000000"), kept.seen)
        assertEquals(m, kept)
    }

    @Test fun aNewPhoneStartsEachPassAtFull() {
        // the old phone: 30 hours bought, 29 used
        val old = Meter()
        val history = listOf(six(1), oneDay(2))
        old.read(history); old.spend(29 * hour)
        assertEquals(hour, old.left)
        // the new phone has no record (the meter lives on the phone only): the purchases, read, bank each at full
        val new = Meter()
        new.read(history)
        assertEquals(30 * hour, new.left)
        // a record that can't be one counts as none
        assertNull(Meter.of(-5.0, emptyList(), emptyList()), "a bank below nothing isn't a record")
        assertNull(Meter.of(Double.NaN, emptyList(), emptyList()))
        assertNull(Meter.of(1.0, listOf("a"), emptyList(), gave = mapOf("a" to Double.POSITIVE_INFINITY)))
    }

    @Test fun spendingNeverRunsBackwardsOrBelowNothing() {
        val m = Meter()
        m.read(listOf(six(1)))
        assertEquals(0.0, m.spend(-100.0)); assertEquals(0.0, m.spend(0.0))
        assertEquals(0.0, m.spend(Double.NaN)); assertEquals(0.0, m.spend(Double.POSITIVE_INFINITY)); assertEquals(0.0, m.spend(Double.NEGATIVE_INFINITY))
        assertEquals(6 * hour, m.left, "nothing but time of use moves the bank, and only down")
        assertEquals(5 * hour, m.spend(5 * hour))
        assertEquals(hour, m.spend(2 * hour), "no more than is there")
        assertEquals(0.0, m.left)
        assertEquals(0.0, m.spend(hour))
        var last = 6 * hour; val n = Meter(); n.read(listOf(six(1)))
        for (i in 0 until 10_000) { n.spend((i % 7).toDouble()); assertTrue(n.left <= last); assertTrue(n.left >= 0); last = n.left }
    }

    // ---------------------------------------------------------------- refunds (as the fares treat them: for nothing)
    @Test fun aRefundedPassIsNeverBanked() {
        val m = Meter()
        assertFalse(m.read(listOf(six(1, revoked = true))))
        assertEquals(0.0, m.left); assertEquals(0, m.banked)
    }

    @Test fun aRefundAfterBankingTakesTheHoursOutOnce() {
        val m = Meter()
        m.read(listOf(six(1), six(2)))
        assertTrue(m.read(listOf(six(1, revoked = true), six(2))))
        assertEquals(6 * hour, m.left); assertEquals(1, m.banked)
        assertFalse(m.read(listOf(six(1, revoked = true), six(2))), "taken out once")
        assertEquals(6 * hour, m.left)
    }

    @Test fun aRefundStopsAtAnEmptyBankAndANewPassStillGoesInAtFull() {
        val m = Meter()
        m.read(listOf(oneDay(1))); m.spend(20 * hour)               // 4 left
        m.read(listOf(oneDay(1, revoked = true)))                    // the day refunded: 24 out, stopping at nothing
        assertEquals(0.0, m.left)
        m.read(listOf(oneDay(1, revoked = true), six(2)))            // hours used before never count against a later pass
        assertEquals(6 * hour, m.left)
    }

    @Test fun theRecordRoundTrips() {
        val m = Meter()
        m.read(listOf(six(1), oneDay(2), six(3))); m.spend(1234.5); m.read(listOf(six(1), oneDay(2), six(3, revoked = true)))
        assertEquals(m, Meter.of(m.left, m.seen, m.back, m.gave, m.took, m.used))
        assertEquals("hours6@1800000000000", Purchase(Pass.HOURS, t0).key, "with no number of the store's, the pass and its moment")
        assertEquals("77@1800000000000", six(77).key)
        assertEquals("day@1800000000000#1", Purchase(Pass.DAY, t0, copy = 1).key, "the second of two bought at once")
    }

    // ---------------------------------------------------------------- the run: counted on the steady clock
    @Test fun theMeterRunsOnlyWhileShowing() {
        val r = MeterRun(); var spent = 0.0
        spent += r.read(100.0, true)                 // the first reading of a run counts nothing
        for (t in 101..160) spent += r.read(t.toDouble(), true)
        assertEquals(60.0, spent)
        spent += r.read(161.0, false)                // hidden
        assertFalse(r.running)
        for (t in 162..1000) spent += r.read(t.toDouble(), false)
        spent += r.read(1001.0, true)                // shown again: time hidden is never counted
        assertEquals(60.0, spent)
        spent += r.read(1002.0, true)
        assertEquals(61.0, spent)
    }

    @Test fun nothingIsCountedTwice() {
        val r = MeterRun()
        r.read(10.0, true)
        assertEquals(1.0, r.read(11.0, true))
        assertEquals(0.0, r.read(11.0, true), "the same moment read again")
        assertEquals(0.0, r.read(11.0, true))
        assertEquals(0.5, r.read(11.5, true))
    }

    @Test fun clockChangesCantMoveIt() {
        // the run never sees a date, only the phone's steady clock. What can move is the steady clock itself:
        val r = MeterRun()
        r.read(5000.0, true)
        assertEquals(0.0, r.read(3.0, true), "the phone restarted (the steady clock started over): nothing counted, nothing given back")
        assertEquals(1.0, r.read(4.0, true), "and the run goes on from there")
        assertEquals(MeterRun.GAP, r.read(4.0 + 9 * 3600, true), "a stall or a frozen app costs one gap at most")
        assertEquals(0.0, r.read(Double.NaN, true))
        assertFalse(r.running)
        // and the dates on the purchases don't matter to the bank at all
        val m = Meter()
        m.read(listOf(Purchase(Pass.HOURS, Long.MAX_VALUE / 2, id = 1), Purchase(Pass.DAY, Long.MIN_VALUE / 2, id = 2)))
        assertEquals(30 * hour, m.left)
    }

    @Test fun killedAndOpenedAgain() {
        // an app that keeps the bank every KEEP seconds of use and is killed without a word between two keepings
        val history = listOf(six(1))
        var kept: Meter? = null
        fun session(seconds: Int, from: Double, keepAtEnd: Boolean) {
            val m = kept?.copy() ?: Meter(); m.read(history)
            val r = MeterRun(); var unkept = 0.0
            r.read(from, true)
            for (i in 1..seconds) {
                unkept += m.spend(r.read(from + i, true))
                if (unkept >= MeterRun.KEEP) { kept = m.copy(); unkept = 0.0 }
            }
            if (keepAtEnd) kept = m.copy()
        }
        session(3600 + 3, 700.0, keepAtEnd = false)            // killed 3 s after the last keeping
        var m = kept!!.copy()
        assertEquals(5 * hour, m.left, "the 3 s used since the last keeping are the user's: never more than KEEP")
        assertFalse(m.read(history), "opened again: the pass isn't banked a second time")
        session(1800, 12.0, keepAtEnd = true)                   // after a restart, hidden properly at the end
        m = kept!!.copy()
        assertEquals(5 * hour - 1800, m.left)
        // killed over and over: the bank only ever goes down, and never by more than was used
        var last = m.left; var used = 0
        for (k in 0 until 40) {
            session(7 + k % 5, k * 1000.0, keepAtEnd = false); used += 7 + k % 5
            val now = kept!!.left
            assertTrue(now <= last); last = now
        }
        assertTrue(last >= m.left - used)
    }

    @Test fun aWholePassSpentOverManyDays() {
        // six hours, ten minutes a day, the date moving on between: 36 days of it
        val m = Meter(); m.read(listOf(six(1)))
        val r = MeterRun(); var up = 50.0; var days = 0
        while (m.left > 0) {
            r.read(up, true)
            repeat(600) { up += 1; m.spend(r.read(up, true)) }
            r.read(up, false)
            up += 5000; days += 1
        }
        assertEquals(36, days)
    }

    @Test fun theBankIsntTouchedUnderAPassOnTheCalendar() {
        // the app's rule (Store.tick): the meter runs only while the bank alone holds the gates open
        val bought = listOf(six(1), Purchase(Pass.WEEK, t0 + day, id = 2))
        val m = Meter(); m.read(bought)
        val r = MeterRun(); var up = 0.0
        fun use(seconds: Int, now: Long) {
            repeat(seconds) {
                up += 1
                m.spend(r.read(up, Fares.access(now, bought, m.left) is Access.Hours))
            }
        }
        use(3601, t0)                         // before the week: an hour of use (the first reading counts nothing)
        assertEquals(5 * hour, m.left)
        use(50_000, t0 + 3 * day)             // under the week: used all it likes
        assertEquals(5 * hour, m.left, "the bank waits")
        use(601, t0 + 9 * day)                // the week over: the bank again
        assertEquals(5 * hour - 600, m.left)
    }

    // ---------------------------------------------------------------- Google Play's list (Android's own)
    private val a = Purchase(Pass.HOURS, t0)
    private val b = Purchase(Pass.DAY, t0 + 5)

    @Test fun aBankedPassGoneFromPlaysListIsARefund() {
        val m = Meter()
        assertTrue(m.listed(listOf(a, b))); assertEquals(30 * hour, m.left)
        assertFalse(m.listed(listOf(a, b)), "the same list changes nothing")
        m.spend(hour)
        assertTrue(m.listed(listOf(b)), "the six hours are off Play's list")
        assertEquals(23 * hour, m.left); assertEquals(1, m.banked)
        assertFalse(m.listed(listOf(b)), "taken out once")
        // stopping at an empty bank
        val n = Meter(); n.listed(listOf(b)); n.spend(20 * hour); n.listed(emptyList())
        assertEquals(0.0, n.left)
    }

    @Test fun aPassTheAppUsedUpItselfIsNoRefund() {
        val m = Meter()
        m.listed(listOf(a)); m.spend(hour)
        assertTrue(m.use(a.key)); assertFalse(m.use(a.key)); assertFalse(m.use("never banked"))
        assertFalse(m.listed(emptyList()), "used up so it can be bought again: its hours stay")
        assertEquals(5 * hour, m.left)
        val again = Purchase(Pass.HOURS, t0 + 99)
        assertTrue(m.listed(listOf(again)))
        assertEquals(11 * hour, m.left, "hours bought on top add up")
        assertEquals(2, m.banked)
    }

    @Test fun aPassBackOnPlaysListGetsBackWhatWasTakenAndNoMore() {
        val m = Meter()
        m.listed(listOf(a, b)); m.spend(28 * hour)      // 2 left
        m.listed(emptyList())                            // Play answers short: both taken for refunds
        assertEquals(0.0, m.left); assertEquals(0, m.banked)
        assertTrue(m.listed(listOf(a, b)))               // and they are back
        assertEquals(2 * hour, m.left, "what was taken, never the passes at full again")
        assertEquals(2, m.banked)
        assertNotNull(Meter.of(m.left, m.seen, m.back, m.gave, m.took, m.used))
    }
}
