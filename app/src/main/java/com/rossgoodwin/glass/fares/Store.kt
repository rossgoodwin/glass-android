package com.rossgoodwin.glass.fares

import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.core.fares.Access
import com.rossgoodwin.glass.core.fares.FareGate
import com.rossgoodwin.glass.core.fares.Fares
import com.rossgoodwin.glass.core.fares.Meter
import com.rossgoodwin.glass.core.fares.MeterRun
import com.rossgoodwin.glass.core.fares.Pass
import com.rossgoodwin.glass.core.fares.PassClock
import com.rossgoodwin.glass.core.fares.Purchase
import com.rossgoodwin.glass.core.fares.ReviewCode
import com.rossgoodwin.glass.core.tuning.Tuning

/*
 * The fares on Google Play, read on the device: no server and no receipt check elsewhere. The Google account's
 * purchases come through the Play Store app, so a reinstall or a new phone keeps every pass Play still holds.
 * core's Fares turns that list into what the user holds; FareGate into what shows.
 *
 * Nothing reaches Play until `start`, which the app calls once the risk screen is accepted.
 *
 * Two kinds of pass (core's Fares): six hours and a day buy hours of use, which go into a bank the app runs down only
 * while it is in front (the usage clock: core's Meter, kept on the phone by MeterBook, run by `tick`); a week, a month
 * and a year run on the calendar from the moment they are bought.
 *
 * How each pass is held in Play (all six are one-time products):
 * - Forever is bought once and acknowledged. Play holds it for good.
 * - The five timed passes can be bought again and again, so each is used up (consumed) in the end. But Play forgets
 *   a purchase the moment it is consumed, and Play keeps no purchase history an app can read, so a pass is only
 *   acknowledged when bought and stays in Play, as Play's one record of it, for as long as it matters.
 * - A week, a month or a year is consumed only when the user buys the same pass again and taking the old one away
 *   changes nothing about what they hold (it ran out). The cost: the same one can't be bought twice while the first
 *   still counts (Play would say it's owned). A different pass stacks on top at any time.
 * - Six hours or a day is in the bank from the first read after it is bought, so it can always be bought again: the
 *   old one is consumed then, the meter noting that the app used it up, and its hours stay in the bank.
 *
 * A refund: Play takes the purchase off the list. For a pass on the calendar the next read closes the gate; for hours
 * of use the meter takes that pass's hours out of the bank (Meter.listed).
 *
 * Google Play's reviewers open Glass with a code of its own, checked on the device (`review`, core's ReviewCode): as
 * Forever, with no purchase, on that device until the declaration's delete or a build with another code.
 *
 * A new phone or a reinstall: Play's list banks each six-hour or day pass still on it at full, and every pass on the
 * calendar counts as before. Hours from a pass already consumed (one bought again since) are on the old phone only.
 */
class Store(
    private val billing: Billing,
    /** The clock the passes are measured by (a test moves it). */
    private val now: () -> Long = System::currentTimeMillis,
    /** Runs something after a wait, in milliseconds, and hands back a way to call it off. */
    private val later: (Long, () -> Unit) -> (() -> Unit) = ::onMainLater,
    /** Where the meter is kept. */
    private val kept: MeterKeep = MeterKeep.None,
    /** The phone's steady clock in seconds, which a change to the date can't move and which stops while the phone sleeps (a test moves it). */
    private val uptime: () -> Double = { SystemClock.uptimeMillis() / 1000.0 },
    /** A Beta build: its testers go past the fare screen without buying (FareGate.tester). */
    private val beta: Boolean = Beta.build,
    /** A build with the tuning panel (Debug and Beta): its "Act as" is heard. */
    private val tuning: Boolean = BuildConfig.TUNING,
    /** Where it is kept that a reviewer's code opened Glass here. */
    private val reviewKept: ReviewKeep = ReviewKeep.None,
    /** The digest of the code that opens Glass for a reviewer (a test gives its own). */
    private val reviewDigest: String = ReviewCode.DIGEST,
) {
    var access: Access by mutableStateOf(Access.None); private set
    /** What the clock in the middle of the sphere shows of the pass (Fares.clock): hours of use to the minute, so it moves once a minute and not each second. */
    var passClock: PassClock by mutableStateOf(PassClock.None); private set
    var offers: Map<Pass, Offer> by mutableStateOf(emptyMap()); private set
    /** Whether the purchases have been read once since launch: until then nothing shows, so a paying user never sees the fare screen flash by. */
    var loaded by mutableStateOf(false); private set
    /** How many paid passes Play reported last. Nothing of them is kept but the meter's record; they're read again each time. */
    var read by mutableStateOf(0); private set
    /** The last purchase's or restore's outcome worth a line on the fare screen. */
    var note: Note? by mutableStateOf(null)
    /** A purchase on its way through Play's sheet. */
    var buying: Pass? by mutableStateOf(null); private set
    /** Play's prices haven't all come: Play can't be reached, or the products aren't set up. The fare screen says so and offers to ask again. */
    var pricesMissing by mutableStateOf(false); private set
    /** A pass ran out while this run of the app watched, so the fare screen stays over the glass even if Play's list empties. */
    private var endedSeen by mutableStateOf(false)
    /** A Beta build's tester pass: on, Glass opens without a pass; off, the fare screen shows as it would to a buyer. Does nothing in any other build. */
    var testerPass by mutableStateOf(true)

    /** A Google Play reviewer's code opened Glass on this device: everything Forever opens, with nothing bought. */
    var reviewer by mutableStateOf(false); private set

    /** Every pass has Play's price. */
    val priced: Boolean get() = offers.size == Pass.entries.size

    enum class Note { PENDING, FAILED, RESTORE_NONE, HELD }

    /**
     * What shows. In a Beta build a gate that isn't open opens for its testers, unless the tuning panel's Tester pass
     * or `testerPass` is off. In a build with the panel, its "Act as" shows the fare screen again over a pass truly
     * held. In the production build neither switch can be set, and this is the truth.
     */
    val gate: FareGate get() {
        val g = FareGate.of(access).let { if (it == FareGate.Unboarded && endedSeen) FareGate.Ended else it }
        val t = Tuning.now
        return if (g.boarded) g.acting(if (tuning) t["fares.act"].toInt() else 0) else g.tester(beta && testerPass && t["fares.testerPass"] >= 0.5)
    }

    /** The bank of hours the six-hour and day passes buy. In memory it is the truth; the kept copy trails it by MeterRun.KEEP seconds of use at most. */
    var meter = Meter(); private set
    /** How many six-hour and day passes stand banked: the boarding pass comes back by it. */
    val banked: Int get() = meter.banked
    private var metered = false
    private var run = MeterRun()
    private var unkept = 0.0
    private var pretending = false

    private var held: List<Bought> = emptyList()
    private var bought: List<Purchase> = emptyList()
    private var started = false
    private var connected = false
    private var cancelEnding: (() -> Unit)? = null
    private var granted: Long? = null
    private var grantedAt = 0L

    /** Connects to Play and reads the purchases: once, after the risk screen. */
    fun start() {
        if (started) return
        started = true
        reviewer = reviewKept.digest() == reviewDigest
        if (reviewer) hold()   // open at once: a reviewer waits on no answer from Play
        billing.onPurchases = ::updated
        connect {}
    }

    private fun connect(done: () -> Unit) {
        if (pretending) { done(); return }
        billing.connect { a ->
            connected = a == Answer.OK
            if (connected) { load(); refresh(done = done) } else { pricesMissing = true; settle(); done() }
        }
    }

    /** Asks Play for the six prices. Missing any, the fare screen says so. */
    private fun load() {
        billing.offers { _, list ->
            val got = list.associateBy { it.pass }
            if (got.size >= offers.size) offers = got
            pricesMissing = !priced
        }
    }

    /** Try Again on the fare screen: asks for the prices again if any are missing. */
    fun reload() {
        if (!started || priced) return
        pricesMissing = false
        if (connected) load() else connect {}
    }

    /** The app coming back to the front: missing prices asked for again, and the purchases read again (a pending one paid, a refund, a code redeemed in the Play Store). */
    fun resume() {
        if (!started) return
        if (connected) { if (!priced) load(); refresh() } else connect {}
    }

    /**
     * Reads every purchase again, and tells Play of any it hasn't been told was received.
     * `just`: purchases Play has this moment handed over. Its list can be read before it holds the new one, so the
     * pass bought counts at once.
     */
    fun refresh(just: List<Bought> = emptyList(), done: () -> Unit = {}) {
        if (pretending) { loaded = true; done(); return }
        if (!connected) { settle(); done(); return }
        billing.purchases { a, list ->
            if (a == Answer.OK) {
                held = list + just.filter { j -> list.none { it.token == j.token } }
                for (b in held) if (!b.pending && !b.acknowledged) billing.acknowledge(b.token) {}
                if (note == null && held.any { it.pending }) note = Note.PENDING
                // Play's whole list, as it stands: a banked pass gone from it, and not used up by the app, was refunded
                recall()
                if (meter.listed(paid(held))) keep()
            }
            settle()
            done()
        }
    }

    private fun purchases(b: Bought): List<Purchase> = List(maxOf(1, b.quantity)) { Purchase(b.pass, b.time, copy = it) }
    private fun paid(list: List<Bought>): List<Purchase> = list.filter { !it.pending }.flatMap(::purchases)

    /** The meter's record, read from the phone once. */
    private fun recall() { if (!metered) { meter = kept.record() ?: Meter(); metered = true } }

    private fun keep() {
        unkept = 0.0
        if (!pretending) kept.keep(meter)
    }

    /** What the user holds from what was read. The six-hour and day passes read go into the bank, each once (Meter.read). */
    private fun settle() {
        bought = paid(held)
        recall()
        if (meter.read(bought)) keep()
        read = bought.size
        loaded = true
        hold()
    }

    /**
     * What is held now, from the purchases last read and the bank as it stands, and a wake-up for the moment the last
     * pass on the calendar ends. The bank shows to the minute (rounded up, so the gates stay open through its last
     * one), so nothing that watches `access` is woken each second.
     */
    private fun hold() {
        val t = now(); val bank = kotlin.math.ceil(meter.left / 60) * 60
        var a = Fares.access(t, bought, bank)
        var c = Fares.clock(t, bought, bank)
        // a six-hour or day pass used up in Play and spent to nothing leaves no purchase behind: the meter remembers it was held
        if (a == Access.None && meter.banked > 0) a = Access.Expired(null)
        granted?.let { g ->
            if (g > t) {
                if (a !is Access.Forever) {
                    val until = maxOf(g, (a as? Access.Timed)?.until ?: 0L)
                    a = Access.Timed(until); c = PassClock.Up((c as? PassClock.Up)?.since ?: grantedAt, until)
                }
            } else if (a == Access.None) a = Access.Expired(g)
        }
        if (reviewer && !pretending) { a = Access.Forever; c = PassClock.Supporter }
        if (a is Access.Expired) endedSeen = true
        if (a != access) access = a
        if (c != passClock) passClock = c
        cancelEnding?.invoke(); cancelEnding = null
        if (a is Access.Timed) cancelEnding = later(maxOf(0L, a.until - now())) { if (pretending) hold() else refresh() }
    }

    /**
     * The meter's reading, about once a second while the app is in front and at every change of that: `showing`, the
     * app is in front and on screen. The bank runs down only then, and only while it alone holds the gates open (no
     * week, month or year running, no forever). Counted on the phone's steady clock (MeterRun); kept every
     * MeterRun.KEEP seconds of use, when it runs out, and whenever the app stops showing.
     */
    fun tick(showing: Boolean) {
        val runs = access is Access.Hours && showing && loaded
        val d = run.read(uptime(), runs)
        if (d > 0) {
            unkept += meter.spend(d)
            if (unkept >= MeterRun.KEEP || meter.left <= 0) keep()
            hold()
        }
        if (!showing && unkept > 0) keep()
    }

    /** The declaration's delete took the meter's record: the bank starts over from Play's list, every six-hour and day pass on it at full, as on a new phone. */
    fun meterForgot() {
        meter = Meter(); metered = true; unkept = 0.0; run.stop()
        if (meter.read(bought)) keep()
        hold()
    }

    /** A reviewer's code, typed on the fare screen: the right one opens Glass on this device. False for any other. Asks nothing of anyone. */
    fun review(typed: String): Boolean {
        if (!started || !ReviewCode.opens(typed, reviewDigest)) return false
        reviewKept.keep(reviewDigest)
        reviewer = true; note = null
        hold()
        return true
    }

    /** The declaration's delete took the reviewer's record: what Play's list holds is what is held again. */
    fun reviewForgot() {
        if (!reviewer) return
        reviewer = false
        hold()
    }

    /** Whether taking this purchase away would change nothing about what the user holds: it ran out, or never counted. */
    private fun spent(old: Bought): Boolean {
        val all = Fares.access(now(), paid(held), meter.left)
        val rest = Fares.access(now(), paid(held - old), meter.left)
        return all == rest || (!all.boarded && !rest.boarded)
    }

    /**
     * Buys a pass through Play's own sheet. A week, a month or a year bought while another runs starts when that one
     * ends; six hours and a day go into the bank of hours (Fares).
     */
    fun buy(activity: Activity?, pass: Pass) {
        if (offers[pass] == null || buying != null || pretending) return
        note = null
        val old = held.firstOrNull { it.pass == pass }
        if (old == null) { buying = pass; launch(activity, pass); return }
        if (old.pending) { note = Note.PENDING; return }
        if (!pass.timed) { refresh(); return }           // forever, held already
        if (pass.metered) {
            // its hours are in the bank already; the meter notes that the app used it up, so Play forgetting it is no refund
            recall()
            if (meter.read(paid(held))) keep()
            var noted = false
            for (p in purchases(old)) if (meter.use(p.key)) noted = true
            if (noted) keep()
        } else if (!spent(old)) { note = Note.HELD; return }    // the same pass still counts: Play can't sell it twice
        buying = pass
        billing.consume(old.token) { a ->
            if (a == Answer.OK) { held = held - old; launch(activity, pass) } else { buying = null; note = Note.FAILED; refresh() }
        }
    }

    private fun launch(activity: Activity?, pass: Pass) {
        val a = billing.launch(activity, pass)
        if (a != Answer.OK) updated(a, emptyList())
    }

    /** The outcome of Play's sheet, or a purchase that changed while the app runs. */
    private fun updated(a: Answer, list: List<Bought>) {
        buying = null
        when (a) {
            Answer.OK -> if (list.any { it.pending }) note = Note.PENDING
            Answer.CANCELLED, Answer.OWNED -> {}
            Answer.UNAVAILABLE, Answer.FAILED -> note = Note.FAILED
        }
        refresh(just = if (a == Answer.OK) list else emptyList())
    }

    /** Restore Purchases: reads the Google account's purchases again, connecting first if Play wasn't reached. */
    fun restore() {
        if (!started) return
        note = null
        val said = { if (read == 0 && note == null) note = Note.RESTORE_NONE }
        if (connected) refresh(done = said) else connect(said)
    }

    /**
     * Debug builds only: a pass until `until` with no purchase, since an emulator has no products. Lives in memory,
     * for this run of the app. Does nothing unless the build is a debug one.
     */
    fun grant(until: Long, debug: Boolean = BuildConfig.DEBUG) {
        if (!debug) return
        granted = until; grantedAt = now()
        settle()
    }

    /**
     * Debug builds only (PassFlags): purchases that were never made, held in memory, for a look at each pass's clock.
     * Nothing is asked of Play and nothing is kept. Does nothing unless the build is a debug one.
     */
    fun pretend(bought: List<Purchase>, meter: Meter, debug: Boolean = BuildConfig.DEBUG) {
        if (!debug) return
        pretending = true; this.meter = meter; metered = true
        this.bought = bought; read = bought.size; loaded = true
        hold()
    }

    fun end() { tick(false); cancelEnding?.invoke(); cancelEnding = null; billing.end() }

    companion object {
        /** The debug grant's intent extra: whole minutes of pass. `adb shell am start -n <package>/.MainActivity --ei fare.minutes 5` */
        const val DEBUG_MINUTES = "fare.minutes"

        /** The minutes a debug launch asks for, or null: always null unless the build is a debug one. */
        fun debugMinutes(intent: Intent?, debug: Boolean = BuildConfig.DEBUG): Int? {
            if (!debug || intent == null || !intent.hasExtra(DEBUG_MINUTES)) return null
            val m = intent.getIntExtra(DEBUG_MINUTES, 0).takeIf { it != 0 } ?: intent.getStringExtra(DEBUG_MINUTES)?.toIntOrNull() ?: return null
            return m.takeIf { it > 0 }
        }

        private fun onMainLater(ms: Long, run: () -> Unit): () -> Unit {
            val h = Handler(Looper.getMainLooper())
            val r = Runnable { run() }
            h.postDelayed(r, ms)
            return { h.removeCallbacks(r) }
        }
    }
}

/** Whether this is a Beta build: the build's own `BETA` flag. */
object Beta {
    val build: Boolean = BuildConfig.BETA
}
