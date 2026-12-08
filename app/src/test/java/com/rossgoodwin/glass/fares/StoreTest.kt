package com.rossgoodwin.glass.fares

import android.app.Activity
import com.rossgoodwin.glass.core.fares.Access
import com.rossgoodwin.glass.core.fares.FareGate
import com.rossgoodwin.glass.core.fares.Pass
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
    override fun purchases(done: (Answer, List<Bought>) -> Unit) = done(Answer.OK, owned.toList())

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
    private val store = Store(play, now = { clock }, later = { ms, run -> wake = ms to run; { wake = null } })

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
        assertEquals(Access.Timed(t0 + day), store.access)
        assertEquals(FareGate.Open(t0 + day), store.gate)
        assertNull(store.buying); assertNull(store.note)
        assertEquals("told Play it was received", listOf("token-1"), play.acknowledged)
        assertTrue("a timed pass stays in Play while it counts: it is the only record", play.consumed.isEmpty())
        assertEquals(1, store.read)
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
        store.buy(null, Pass.HOURS)
        assertEquals(6 * hour, wake?.first)
        pass(6 * hour)
        assertEquals(Access.Expired(t0 + 6 * hour), store.access)
        assertEquals(FareGate.Ended, store.gate)
        assertTrue("the ended pass stays in Play until the same one is bought again", play.consumed.isEmpty())
        pass(hour)
        store.buy(null, Pass.HOURS)
        assertEquals(listOf("token-1"), play.consumed)
        assertEquals(Access.Timed(clock + 6 * hour), store.access)
        assertEquals(listOf("token-1", "token-2"), play.acknowledged)
    }

    @Test fun cancellingAfterAnEndedPassWasUsedUpLeavesTheEndedScreen() {
        store.start()
        store.buy(null, Pass.HOURS)
        pass(7 * hour)
        play.sheet = FakeBilling.Sheet.CANCELS
        store.buy(null, Pass.HOURS)
        assertEquals(listOf("token-1"), play.consumed)
        assertEquals(Access.None, store.access)
        assertEquals(FareGate.Ended, store.gate)
    }

    @Test fun theSamePassCantBeBoughtWhileItCountsButAnotherStacks() {
        store.start()
        store.buy(null, Pass.DAY)
        pass(hour)
        store.buy(null, Pass.DAY)
        assertEquals(Store.Note.HELD, store.note)
        assertTrue(play.consumed.isEmpty()); assertEquals(1, play.launches)
        store.buy(null, Pass.WEEK)
        assertNull(store.note)
        assertEquals("a pass bought while another runs starts when that one ends", Access.Timed(t0 + 8 * day), store.access)
        // the day ran out, but it still holds the week's start in place: it isn't used up
        pass(2 * day)
        store.buy(null, Pass.DAY)
        assertEquals(Store.Note.HELD, store.note); assertTrue(play.consumed.isEmpty())
        assertEquals(Access.Timed(t0 + 8 * day), store.access)
    }

    @Test fun moreThanOneBoughtAtOnceStack() {
        play.owned.add(Bought(Pass.DAY, t0, "two", acknowledged = true, quantity = 2))
        store.start()
        assertEquals(Access.Timed(t0 + 2 * day), store.access)
        assertEquals(2, store.read)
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
        pass(5 * 60_000)
        assertEquals(FareGate.Ended, store.gate)
    }

    @Test fun theDebugGrantIsAbsentOutsideADebugBuild() {
        store.start()
        store.grant(clock + 5 * 60_000, debug = false)
        assertEquals(Access.None, store.access)
        assertFalse(store.gate.boarded)
    }
}
