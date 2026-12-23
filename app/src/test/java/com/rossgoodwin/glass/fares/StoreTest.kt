package com.rossgoodwin.glass.fares

import android.app.Activity
import com.rossgoodwin.glass.core.fares.Access
import com.rossgoodwin.glass.core.fares.FareGate
import com.rossgoodwin.glass.core.fares.Fares
import com.rossgoodwin.glass.core.fares.Meter
import com.rossgoodwin.glass.core.fares.Pass
import com.rossgoodwin.glass.core.fares.PassClock
import com.rossgoodwin.glass.core.fares.Purchase
import com.rossgoodwin.glass.core.fares.ReviewCode
import com.rossgoodwin.glass.core.tuning.Tuning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Play, as a test tells it to answer. Holds what a Google account would: the purchases not yet used up. */
class FakeBilling(private val now: () -> Long) : Billing {
    enum class Sheet { BUYS, PENDS, CANCELS, FAILS }

    override var onPurchases: ((Answer, List<Bought>) -> Unit)? = null
    var connectAnswer = Answer.OK
    var products: List<Offer> = Pass.entries.map { Offer(it, "€${it.ordinal + 1},00", (it.ordinal + 1) * 1_000_000L, "EUR") }
    val owned = ArrayList<Bought>()
    var sheet = Sheet.BUYS
    var launchAnswer = Answer.OK
    var connects = 0
    var launches = 0
    val acknowledged = ArrayList<String>()
    val consumed = ArrayList<String>()
    private var n = 0

    override fun connect(done: (Answer) -> Unit) { connects++; done(connectAnswer) }
    override fun offers(done: (Answer, List<Offer>) -> Unit) = done(Answer.OK, products)
    /** Play's list read before it holds the purchase just made: the next read leaves the newest one out, once. */
    var lags = false
    override fun purchases(done: (Answer, List<Bought>) -> Unit) {
        val list = if (lags && owned.isNotEmpty()) owned.dropLast(1) else owned.toList()
        lags = false
        done(Answer.OK, list)
    }

    override fun launch(activity: Activity?, pass: Pass): Answer {
        if (launchAnswer != Answer.OK) return launchAnswer
        launches++
        if (owned.any { it.pass == pass }) { onPurchases?.invoke(Answer.OWNED, emptyList()); return Answer.OK }
        when (sheet) {
            Sheet.BUYS, Sheet.PENDS -> {
                val b = Bought(pass, now(), "token-${++n}", pending = sheet == Sheet.PENDS)
                owned.add(b)
                onPurchases?.invoke(Answer.OK, listOf(b))
            }
            Sheet.CANCELS -> onPurchases?.invoke(Answer.CANCELLED, emptyList())
            Sheet.FAILS -> onPurchases?.invoke(Answer.FAILED, emptyList())
        }
        return Answer.OK
    }

    override fun acknowledge(token: String, done: (Answer) -> Unit) {
        acknowledged.add(token)
        owned.replaceAll { if (it.token == token) it.copy(acknowledged = true) else it }
        done(Answer.OK)
    }

    override fun consume(token: String, done: (Answer) -> Unit) {
        consumed.add(token)
        owned.removeAll { it.token == token }
        done(Answer.OK)
    }

    override fun end() {}

    /** The payment for a pending purchase comes through. */
    fun pays(pass: Pass) {
        owned.replaceAll { if (it.pass == pass) it.copy(pending = false) else it }
        onPurchases?.invoke(Answer.OK, owned.filter { it.pass == pass })
    }

    /** Google refunds a purchase: it's off the account's list. */
    fun refunds(pass: Pass) { owned.removeAll { it.pass == pass } }
}

/** Store against the fake, for every path: bought, pending, refunded, cancelled, unavailable, and a pass's end. */
class StoreTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val t0 = 1_800_000_000_000L
    private var clock = t0
    private var wake: Pair<Long, () -> Unit>? = null
    private val play = FakeBilling { clock }
    private var up = 500.0
    private var record: Meter? = null
    private val keep = object : MeterKeep {
        override fun record(): Meter? = record?.copy()
        override fun keep(m: Meter) { record = m.copy() }
    }
    private fun store(beta: Boolean = false) = Store(play, now = { clock }, later = { ms, run -> wake = ms to run; { wake = null } }, kept = keep, uptime = { up }, beta = beta)
    private val store = store()
    private val H = 3600.0

    /** Seconds of Glass in front: a reading a second, on the steady clock. */
    private fun use(seconds: Int, s: Store = store) { s.tick(true); repeat(seconds) { up += 1; clock += 1000; s.tick(true) } }

    /** Time passes: the clock moves, and the wake-up set for a pass's end runs if its moment came. */
    private fun pass(ms: Long) {
        clock += ms
        wake?.let { (at, run) -> if (at <= ms) { wake = null; run() } else wake = (at - ms) to run }
    }

    @Test fun nothingReachesPlayBeforeStart() {
        assertEquals(0, play.connects)
        assertFalse(store.loaded)
        store.buy(null, Pass.DAY); store.restore(); store.reload(); store.resume()
        assertEquals(0, play.connects); assertEquals(0, play.launches)
    }

    @Test fun noPassShowsTheFaresWithPlaysPrices() {
        store.start()
        assertTrue(store.loaded)
        assertEquals(FareGate.Unboarded, store.gate)
        assertTrue(store.priced); assertFalse(store.pricesMissing)
        assertEquals("€2,00", store.offers[Pass.DAY]?.price)
        assertEquals(0, store.read)
    }

    @Test fun bought() {
        store.start()
        store.buy(null, Pass.DAY)
        assertEquals("a day is 24 hours of use, with no end on the calendar", Access.Hours(24 * H), store.access)
        assertEquals(FareGate.Open(null), store.gate)
        assertEquals(PassClock.Down(24 * H), store.passClock)
        assertNull(store.buying); assertNull(store.note); assertNull(wake)
        assertEquals("told Play it was received", listOf("token-1"), play.acknowledged)
        assertTrue("a timed pass stays in Play: it is Play's only record of it", play.consumed.isEmpty())
        assertEquals(1, store.read); assertEquals(1, store.banked)
        store.buy(null, Pass.WEEK)
        assertEquals(Access.Timed(t0 + 7 * day), store.access)
        assertEquals(PassClock.Up(t0, t0 + 7 * day), store.passClock)
    }

    @Test fun aPassHeldOnTheAccountOpensTheGateOnANewPhone() {
        play.owned.add(Bought(Pass.WEEK, t0 - day, "old", acknowledged = true))
        store.start()
        assertEquals(Access.Timed(t0 + 6 * day), store.access)
        assertTrue(play.acknowledged.isEmpty())
    }

    @Test fun foreverIsBoughtOnceAndNeverUsedUp() {
        store.start()
        store.buy(null, Pass.FOREVER)
        assertEquals(Access.Forever, store.access)
        assertEquals(FareGate.Open(null), store.gate)
        assertEquals(listOf("token-1"), play.acknowledged)
        store.buy(null, Pass.FOREVER)
        assertTrue(play.consumed.isEmpty()); assertEquals(1, play.launches)
        assertNull(wake)
    }

    @Test fun pending() {
        store.start()
        play.sheet = FakeBilling.Sheet.PENDS
        store.buy(null, Pass.DAY)
        assertEquals(Store.Note.PENDING, store.note)
        assertFalse("a pass not yet paid for opens nothing", store.gate.boarded)
        assertTrue(play.acknowledged.isEmpty())
        assertEquals(0, store.read)
        store.buy(null, Pass.DAY)
        assertEquals("the same pass isn't sold twice while it waits", 1, play.launches)
        pass(hour)
        play.pays(Pass.DAY)
        assertTrue(store.gate.boarded)
        assertEquals(listOf("token-1"), play.acknowledged)
    }

    @Test fun refunded() {
        store.start()
        store.buy(null, Pass.DAY)
        assertTrue(store.gate.boarded)
        play.refunds(Pass.DAY)
        store.resume()
        assertEquals(Access.None, store.access)
        assertEquals("a refund takes the pass with it", FareGate.Unboarded, store.gate)
        assertNull(wake)
    }

    @Test fun cancelled() {
        store.start()
        play.sheet = FakeBilling.Sheet.CANCELS
        store.buy(null, Pass.DAY)
        assertEquals(FareGate.Unboarded, store.gate)
        assertNull("closing Play's sheet is no failure", store.note)
        assertNull(store.buying)
    }

    @Test fun failed() {
        store.start()
        play.sheet = FakeBilling.Sheet.FAILS
        store.buy(null, Pass.DAY)
        assertEquals(Store.Note.FAILED, store.note)
        assertNull(store.buying); assertFalse(store.gate.boarded)
        play.sheet = FakeBilling.Sheet.BUYS
        play.launchAnswer = Answer.UNAVAILABLE
        store.buy(null, Pass.DAY)
        assertEquals(Store.Note.FAILED, store.note); assertNull(store.buying)
        play.launchAnswer = Answer.OK
        store.buy(null, Pass.DAY)
        assertNull(store.note); assertTrue(store.gate.boarded)
    }

    @Test fun unavailable() {
        play.connectAnswer = Answer.UNAVAILABLE
        store.start()
        assertTrue("the fare screen shows, and says the prices didn't come", store.loaded)
        assertTrue(store.pricesMissing); assertFalse(store.priced)
        assertEquals(FareGate.Unboarded, store.gate)
        store.buy(null, Pass.DAY)
        assertEquals("nothing is sold without Play's price", 0, play.launches)
        // Try Again, with Play back
        play.connectAnswer = Answer.OK
        store.reload()
        assertTrue(store.priced); assertFalse(store.pricesMissing)
        store.buy(null, Pass.DAY)
        assertTrue(store.gate.boarded)
    }

    @Test fun noProductsSetUp() {
        play.products = emptyList()
        store.start()
        assertTrue(store.pricesMissing)
        store.buy(null, Pass.DAY)
        assertEquals(0, play.launches)
        // some but not all: still missing, and only the priced ones sell
        play.products = listOf(Offer(Pass.DAY, "$2.00", 2_000_000, "USD"))
        store.reload()
        assertTrue(store.pricesMissing)
        store.buy(null, Pass.WEEK); assertEquals(0, play.launches)
        store.buy(null, Pass.DAY); assertTrue(store.gate.boarded)
    }

    @Test fun theGateClosesWhenThePassEndsAndTheSamePassSellsAgain() {
        store.start()
        store.buy(null, Pass.WEEK)
        assertEquals(7 * day, wake?.first)
        pass(7 * day)
        assertEquals(Access.Expired(t0 + 7 * day), store.access)
        assertEquals(FareGate.Ended, store.gate)
        assertTrue("the ended pass stays in Play until the same one is bought again", play.consumed.isEmpty())
        pass(hour)
        store.buy(null, Pass.WEEK)
        assertEquals(listOf("token-1"), play.consumed)
        assertEquals(Access.Timed(clock + 7 * day), store.access)
        assertEquals(listOf("token-1", "token-2"), play.acknowledged)
    }

    @Test fun cancellingAfterAnEndedPassWasUsedUpLeavesTheEndedScreen() {
        store.start()
        store.buy(null, Pass.WEEK)
        pass(8 * day)
        play.sheet = FakeBilling.Sheet.CANCELS
        store.buy(null, Pass.WEEK)
        assertEquals(listOf("token-1"), play.consumed)
        assertEquals(Access.None, store.access)
        assertEquals(FareGate.Ended, store.gate)
    }

    @Test fun theSamePassOnTheCalendarCantBeBoughtWhileItCountsButAnotherStacks() {
        store.start()
        store.buy(null, Pass.WEEK)
        pass(hour)
        store.buy(null, Pass.WEEK)
        assertEquals(Store.Note.HELD, store.note)
        assertTrue(play.consumed.isEmpty()); assertEquals(1, play.launches)
        store.buy(null, Pass.MONTH)
        assertNull(store.note)
        val until = Fares.end(Pass.MONTH, t0 + 7 * day)
        assertEquals("a pass bought while another runs starts when that one ends", Access.Timed(until), store.access)
        assertEquals("one stretch, counted from the week's start", PassClock.Up(t0, until), store.passClock)
        // the week ran out, but it still holds the month's start in place: it isn't used up
        pass(9 * day)
        store.buy(null, Pass.WEEK)
        assertEquals(Store.Note.HELD, store.note); assertTrue(play.consumed.isEmpty())
        assertEquals(Access.Timed(until), store.access)
    }

    @Test fun moreThanOneBoughtAtOnceStack() {
        play.owned.add(Bought(Pass.DAY, t0, "two", acknowledged = true, quantity = 2))
        store.start()
        assertEquals(Access.Hours(48 * H), store.access)
        assertEquals(2, store.read); assertEquals(2, store.banked)
    }

    @Test fun aPassJustBoughtCountsAtOnceEvenIfPlaysListIsReadBeforeItHoldsIt() {
        store.start()
        play.lags = true
        store.buy(null, Pass.WEEK)
        assertEquals(Access.Timed(t0 + 7 * day), store.access)
        assertEquals(listOf("token-1"), play.acknowledged)
    }

    // ---------------------------------------------------------------- the usage clock
    @Test fun hoursRunDownOnlyWhileGlassIsInFront() {
        store.start()
        store.buy(null, Pass.HOURS)
        assertEquals(Access.Hours(6 * H), store.access)
        use(3600)
        assertEquals(5 * H, store.meter.left, 1e-6)
        assertEquals(Access.Hours(5 * H), store.access); assertEquals(PassClock.Down(5 * H), store.passClock)
        // hidden for a month: the date moves, the steady clock moves, nothing is counted
        store.tick(false)
        assertEquals("kept the moment it stops showing", 5 * H, record!!.left, 1e-6)
        clock += 30 * day; up += 90_000
        store.tick(false); store.resume()
        use(60)
        assertEquals(5 * H - 60, store.meter.left, 1e-6)
        assertEquals("to the minute, so nothing is woken each second", Access.Hours(5 * H - 60), store.access)
        use(30)
        assertEquals("the minute it is in, rounded up", Access.Hours(5 * H - 60), store.access)
    }

    @Test fun theBankIsKeptAsItIsSpentAndAPassIsNeverBankedTwice() {
        store.start()
        store.buy(null, Pass.HOURS)
        assertEquals("kept when banked", 6 * H, record!!.left, 0.0)
        use(3603)
        assertEquals("kept every few seconds of use: at most KEEP behind", 6 * H - 3600, record!!.left, 0.0)
        // killed without a word, opened again: the kept bank, and the same purchase isn't banked again
        val again = store(); again.start()
        assertEquals(Access.Hours(5 * H), again.access)
        assertEquals(1, again.banked)
        again.resume(); again.restore()
        assertEquals(5 * H, again.meter.left, 0.0)
    }

    @Test fun theGateClosesWhenTheHoursRunOutAndStaysClosed() {
        store.start()
        store.buy(null, Pass.HOURS)
        use(6 * 3600 - 1)
        assertTrue("open through its last second", store.gate.boarded)
        use(1)
        assertEquals(Access.Expired(null), store.access); assertEquals(FareGate.Ended, store.gate)
        assertEquals(PassClock.None, store.passClock)
        assertEquals("kept at once when it runs out", 0.0, record!!.left, 0.0)
        use(100)
        assertEquals(0.0, store.meter.left, 0.0)
        // bought again and cancelled: Play has forgotten the old one, the meter hasn't
        play.sheet = FakeBilling.Sheet.CANCELS
        store.buy(null, Pass.HOURS)
        assertEquals(listOf("token-1"), play.consumed)
        assertEquals(FareGate.Ended, store.gate)
        val again = store(); again.start()
        assertEquals("on the next open too: a pass ended, not a first visit", FareGate.Ended, again.gate)
    }

    @Test fun theSameHoursCanAlwaysBeBoughtAgainAndAddUp() {
        store.start()
        store.buy(null, Pass.HOURS)
        use(3600)
        store.buy(null, Pass.HOURS)
        assertNull(store.note)
        assertEquals("the first is used up in Play so the second can be sold", listOf("token-1"), play.consumed)
        assertEquals("its hours stay in the bank: that was no refund", 11 * H, store.meter.left, 1e-6)
        assertEquals(2, store.banked)
        store.resume()
        assertEquals(11 * H, store.meter.left, 1e-6)
        store.buy(null, Pass.DAY)
        assertEquals(35 * H, store.meter.left, 1e-6); assertEquals(3, store.banked)
    }

    @Test fun aRefundTakesItsHoursOutOfTheBank() {
        store.start()
        store.buy(null, Pass.HOURS); store.buy(null, Pass.DAY)
        use(3600)
        play.refunds(Pass.HOURS)
        store.resume()
        assertEquals(23 * H, store.meter.left, 1e-6); assertEquals(1, store.banked)
        store.resume()
        assertEquals("once", 23 * H, store.meter.left, 1e-6)
        play.refunds(Pass.DAY)
        store.resume()
        assertEquals(0.0, store.meter.left, 0.0)
        assertFalse(store.gate.boarded)
    }

    @Test fun playNotAnsweringTakesNothingOut() {
        store.start()
        store.buy(null, Pass.DAY)
        use(3600)
        store.tick(false)
        play.connectAnswer = Answer.UNAVAILABLE
        val offline = store(); offline.start()
        assertEquals("the bank is on the phone: it opens the gates with no word from Play", Access.Hours(23 * H), offline.access)
        assertEquals(23 * H, record!!.left, 1e-6)
    }

    @Test fun theBankWaitsUnderAPassOnTheCalendar() {
        store.start()
        store.buy(null, Pass.HOURS)
        use(3600)
        store.buy(null, Pass.WEEK)
        assertTrue(store.access is Access.Timed)
        use(5000)
        assertEquals("the bank waits", 5 * H, store.meter.left, 1e-6)
        pass(7 * day)
        assertEquals("and is still there when the week ends", Access.Hours(5 * H), store.access)
        assertEquals(PassClock.Down(5 * H), store.passClock)
        use(600)
        assertEquals(5 * H - 600, store.meter.left, 1e-6)
    }

    @Test fun foreverNeverTouchesTheBank() {
        store.start()
        store.buy(null, Pass.HOURS); store.buy(null, Pass.FOREVER)
        use(5000)
        assertEquals(6 * H, store.meter.left, 0.0)
        assertEquals(PassClock.Supporter, store.passClock)
    }

    @Test fun theDeclarationsDeleteStartsTheBankOverFromPlaysList() {
        store.start()
        store.buy(null, Pass.DAY)
        use(7200)
        record = null   // the declaration took the record
        store.meterForgot()
        assertEquals("every such pass Play lists, at full, as on a new phone", 24 * H, store.meter.left, 0.0)
        assertEquals(24 * H, record!!.left, 0.0)
    }

    // ---------------------------------------------------------------- a Beta build's tester pass
    /** Google Play's reviewers: a code of the app's own, held here to a made-up one. */
    @Test fun aReviewersCodeOpensEverythingAndStaysOpen() {
        var kept: String? = null
        val book = object : ReviewKeep { override fun digest() = kept; override fun keep(digest: String) { kept = digest } }
        fun make(code: String = "TEST-CODE") = Store(play, now = { clock }, later = { _, _ -> {} }, kept = keep, uptime = { up }, beta = false,
            tuning = false, reviewKept = book, reviewDigest = ReviewCode.digest(code))
        val s = make()
        assertFalse("nothing before the risk screen", s.review("TEST-CODE")); assertNull(kept)
        s.start()
        assertFalse(s.review("")); assertFalse(s.review("TEST-CODF")); assertNull(kept)
        assertEquals(FareGate.Unboarded, s.gate)
        assertTrue("spaces, dashes and small letters don't matter", s.review(" test code "))
        assertEquals(Access.Forever, s.access); assertEquals(FareGate.Open(null), s.gate)
        assertEquals("the digest is kept, never the code", ReviewCode.digest("TEST-CODE"), kept)
        assertEquals("nothing bought", 0, play.launches)
        s.resume(); s.restore()
        assertEquals("reading Play again shuts nothing", FareGate.Open(null), s.gate)

        play.connectAnswer = Answer.UNAVAILABLE
        val again = make(); again.start()
        assertTrue("the next open, with Play out of reach", again.reviewer && again.gate.boarded)
        play.connectAnswer = Answer.OK
        val changed = make("ANOTHER"); changed.start()
        assertEquals("a build with another code shuts it", FareGate.Unboarded, changed.gate)

        again.reviewForgot()
        assertEquals(Access.None, again.access); assertEquals(FareGate.Unboarded, again.gate)
    }

    @Test fun aReviewersCodeRunsNoHoursDown() {
        val s = Store(play, now = { clock }, later = { _, _ -> {} }, kept = keep, uptime = { up }, beta = false, reviewDigest = ReviewCode.digest("X"))
        s.start(); s.buy(null, Pass.HOURS); assertTrue(s.review("x"))
        use(60, s)
        s.reviewForgot()
        assertEquals("the bank is where it was", Access.Hours(6 * H), s.access)
    }

    @Test fun aBetaBuildOpensWithoutAPass() {
        val beta = store(beta = true); beta.start()
        assertEquals(FareGate.Open(null), beta.gate)
        assertEquals("what is held doesn't change: no pass clock, no boarding pass", Access.None, beta.access)
        assertEquals(PassClock.None, beta.passClock); assertNull(record)
        beta.testerPass = false
        assertEquals("off: the fare screen as a buyer sees it", FareGate.Unboarded, beta.gate)
        beta.testerPass = true
        // no other build has the switch
        val plain = Store(FakeBilling { clock }, now = { clock }, later = { _, _ -> {} }, uptime = { up }, beta = false); plain.start()
        assertEquals(FareGate.Unboarded, plain.gate)
        assertFalse("this build's own flag: a test runs the debug build", Beta.build)
        beta.buy(null, Pass.WEEK)
        assertEquals("a pass truly held shows as itself", FareGate.Open(t0 + 7 * day), beta.gate)
    }

    /** The tuning panel's two switches for the fares (core's Tuning), as the store hears them. */
    @Test fun theTuningPanelsSwitchesMoveTheGateAndNothingHeld() {
        val was = Tuning.now
        try {
            val beta = store(beta = true); beta.start()
            Tuning.now = Tuning().with("fares.testerPass", 0.0)
            assertEquals("Tester pass off: the fare screen as a buyer sees it", FareGate.Unboarded, beta.gate)
            Tuning.now = Tuning().with("fares.act", 2.0)
            assertEquals("Act as never shuts a tester's gate: it acts only over a pass held", FareGate.Open(null), beta.gate)
            beta.buy(null, Pass.WEEK)
            assertEquals(FareGate.Ended, beta.gate)
            Tuning.now = Tuning().with("fares.act", 1.0)
            assertEquals(FareGate.Unboarded, beta.gate)
            assertEquals("what is held is untouched", Access.Timed(t0 + 7 * day), beta.access)
            Tuning.now = Tuning()
            assertEquals(FareGate.Open(t0 + 7 * day), beta.gate)
            // a build with no panel hears neither switch
            val plain = Store(FakeBilling { clock }, now = { clock }, later = { _, _ -> {} }, uptime = { up }, beta = false, tuning = false); plain.start()
            Tuning.now = Tuning().with("fares.act", 2.0).with("fares.testerPass", 1.0)
            assertEquals(FareGate.Unboarded, plain.gate)
            plain.buy(null, Pass.WEEK)
            assertEquals(FareGate.Open(t0 + 7 * day), plain.gate)
        } finally { Tuning.now = was }
    }

    @Test fun restore() {
        store.start()
        store.restore()
        assertEquals(Store.Note.RESTORE_NONE, store.note)
        play.owned.add(Bought(Pass.FOREVER, t0 - day, "f", acknowledged = true))
        store.restore()
        assertNull(store.note)
        assertEquals(Access.Forever, store.access)
    }

    @Test fun restoreConnectsIfPlayWasntReached() {
        play.connectAnswer = Answer.UNAVAILABLE
        store.start()
        play.connectAnswer = Answer.OK
        play.owned.add(Bought(Pass.YEAR, t0 - day, "y", acknowledged = true))
        store.restore()
        assertTrue(store.gate.boarded); assertTrue(store.priced)
    }

    // ---------------------------------------------------------------- the debug grant
    @Test fun theDebugGrantOpensTheGateWithNoPurchaseAndEnds() {
        play.connectAnswer = Answer.UNAVAILABLE
        store.start()
        store.grant(clock + 5 * 60_000, debug = true)
        assertEquals(Access.Timed(t0 + 5 * 60_000), store.access)
        assertEquals(PassClock.Up(t0, t0 + 5 * 60_000), store.passClock)
        pass(5 * 60_000)
        assertEquals(FareGate.Ended, store.gate)
    }

    @Test fun theDebugGrantIsAbsentOutsideADebugBuild() {
        store.start()
        store.grant(clock + 5 * 60_000, debug = false)
        assertEquals(Access.None, store.access)
        assertFalse(store.gate.boarded)
    }

    // ---------------------------------------------------------------- the debug launch's pretend pass (PassFlags)
    @Test fun aPretendPassAsksPlayNothingAndKeepsNothing() {
        val six = Meter(); val bought = listOf(Purchase(Pass.HOURS, t0 - day, id = 1)); six.read(bought); six.spend(0.3 * H)
        store.pretend(bought, six, debug = true)
        store.start(); store.resume(); store.restore(); store.buy(null, Pass.DAY)
        assertEquals(0, play.connects); assertEquals(0, play.launches)
        assertEquals("P-05:42", store.passClock.figures(clock))
        use(120)
        assertEquals("P-05:40", store.passClock.figures(clock))
        store.tick(false)
        assertNull("nothing kept", record)
    }

    @Test fun aPretendPassIsAbsentOutsideADebugBuild() {
        val m = Meter(); val bought = listOf(Purchase(Pass.FOREVER, t0, id = 1))
        store.pretend(bought, m, debug = false)
        store.start()
        assertEquals(Access.None, store.access); assertEquals(1, play.connects)
    }
}
