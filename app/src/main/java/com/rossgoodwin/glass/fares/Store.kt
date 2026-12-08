package com.rossgoodwin.glass.fares

import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.core.fares.Access
import com.rossgoodwin.glass.core.fares.FareGate
import com.rossgoodwin.glass.core.fares.Fares
import com.rossgoodwin.glass.core.fares.Pass
import com.rossgoodwin.glass.core.fares.Purchase

/*
 * The fares on Google Play, read on the device: no server and no receipt check elsewhere. The Google account's
 * purchases come through the Play Store app, so a reinstall or a new phone keeps every pass Play still holds.
 * core's Fares turns that list into what the user holds; FareGate into what shows.
 *
 * Nothing reaches Play until `start`, which the app calls once the risk screen is accepted.
 *
 * How each pass is held in Play (all six are one-time products):
 * - Forever is bought once and acknowledged. Play holds it for good.
 * - The five timed passes can be bought again and again, so each is used up (consumed) in the end. But Play forgets
 *   a purchase the moment it is consumed, and Play keeps no purchase history an app can read, so a pass is only
 *   acknowledged when bought and stays in Play, as the one record of it, for as long as it matters. It is consumed
 *   only when the user buys the same pass again and taking the old one away changes nothing about what they hold
 *   (it ran out). That way the app keeps no record of its own.
 * - The cost: the same pass can't be bought twice while the first still counts (Play would say it's owned). A
 *   different pass stacks on top at any time.
 *
 * A refund: Play takes the purchase off the list, and the next read closes the gate.
 */
class Store(
    private val billing: Billing,
    /** The clock the passes are measured by (a test moves it). */
    private val now: () -> Long = System::currentTimeMillis,
    /** Runs something after a wait, in milliseconds, and hands back a way to call it off. */
    private val later: (Long, () -> Unit) -> (() -> Unit) = ::onMainLater,
) {
    var access: Access by mutableStateOf(Access.None); private set
    var offers: Map<Pass, Offer> by mutableStateOf(emptyMap()); private set
    /** Whether the purchases have been read once since launch: until then nothing shows, so a paying user never sees the fare screen flash by. */
    var loaded by mutableStateOf(false); private set
    /** How many paid passes Play reported last. Nothing of them is kept; they're read again each time. */
    var read by mutableStateOf(0); private set
    /** The last purchase's or restore's outcome worth a line on the fare screen. */
    var note: Note? by mutableStateOf(null)
    /** A purchase on its way through Play's sheet. */
    var buying: Pass? by mutableStateOf(null); private set
    /** Play's prices haven't all come: Play can't be reached, or the products aren't set up. The fare screen says so and offers to ask again. */
    var pricesMissing by mutableStateOf(false); private set
    /** A pass ran out while this run of the app watched, so the fare screen stays over the glass even if Play's list empties. */
    private var endedSeen by mutableStateOf(false)

    /** Every pass has Play's price. */
    val priced: Boolean get() = offers.size == Pass.entries.size

    enum class Note { PENDING, FAILED, RESTORE_NONE, HELD }

    val gate: FareGate get() = FareGate.of(access).let { if (it == FareGate.Unboarded && endedSeen) FareGate.Ended else it }

    private var held: List<Bought> = emptyList()
    private var started = false
    private var connected = false
    private var cancelEnding: (() -> Unit)? = null
    private var granted: Long? = null

    /** Connects to Play and reads the purchases: once, after the risk screen. */
    fun start() {
        if (started) return
        started = true
        billing.onPurchases = ::updated
        connect {}
    }

    private fun connect(done: () -> Unit) {
        billing.connect { a ->
            connected = a == Answer.OK
            if (connected) { load(); refresh(done) } else { pricesMissing = true; settle(); done() }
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

    /** The app coming back to the front: missing prices asked for again, and the purchases read again (a pending one paid, a refund). */
    fun resume() {
        if (!started) return
        if (connected) { if (!priced) load(); refresh() } else connect {}
    }

    /** Reads every purchase again, and tells Play of any it hasn't been told was received. */
    fun refresh(done: () -> Unit = {}) {
        if (!connected) { settle(); done(); return }
        billing.purchases { a, list ->
            if (a == Answer.OK) {
                held = list
                for (b in list) if (!b.pending && !b.acknowledged) billing.acknowledge(b.token) {}
                if (note == null && list.any { it.pending }) note = Note.PENDING
            }
            settle()
            done()
        }
    }

    private fun paid(list: List<Bought>): List<Purchase> =
        list.filter { !it.pending }.flatMap { b -> List(maxOf(1, b.quantity)) { Purchase(b.pass, b.time) } }

    /** What the user holds from what was read, and a wake-up for the moment the last pass ends. */
    private fun settle() {
        val bought = paid(held)
        var a = Fares.access(now(), bought)
        granted?.let { g ->
            if (g > now()) { if (a !is Access.Forever) a = Access.Timed(maxOf(g, (a as? Access.Timed)?.until ?: 0L)) }
            else if (a == Access.None) a = Access.Expired(g)
        }
        if (a is Access.Expired) endedSeen = true
        if (a != access) access = a
        read = bought.size
        loaded = true
        cancelEnding?.invoke(); cancelEnding = null
        if (a is Access.Timed) cancelEnding = later(maxOf(0L, a.until - now())) { refresh() }
    }

    /** Whether taking this purchase away would change nothing about what the user holds: it ran out, or never counted. */
    private fun spent(old: Bought): Boolean {
        val all = Fares.access(now(), paid(held))
        val rest = Fares.access(now(), paid(held - old))
        return all == rest || (!all.boarded && !rest.boarded)
    }

    /** Buys a pass through Play's own sheet. A pass bought while another runs starts when that one ends (Fares). */
    fun buy(activity: Activity?, pass: Pass) {
        if (offers[pass] == null || buying != null) return
        note = null
        val old = held.firstOrNull { it.pass == pass }
        if (old == null) { buying = pass; launch(activity, pass); return }
        if (old.pending) { note = Note.PENDING; return }
        if (!pass.timed) { refresh(); return }           // forever, held already
        if (!spent(old)) { note = Note.HELD; return }    // the same pass still counts: Play can't sell it twice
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
        refresh()
    }

    /** Restore Purchases: reads the Google account's purchases again, connecting first if Play wasn't reached. */
    fun restore() {
        if (!started) return
        note = null
        val said = { if (read == 0 && note == null) note = Note.RESTORE_NONE }
        if (connected) refresh(said) else connect(said)
    }

    /**
     * Debug builds only: a pass until `until` with no purchase, since an emulator has no products. Lives in memory,
     * for this run of the app. Does nothing unless the build is a debug one.
     */
    fun grant(until: Long, debug: Boolean = BuildConfig.DEBUG) {
        if (!debug) return
        granted = until
        settle()
    }

    fun end() { cancelEnding?.invoke(); cancelEnding = null; billing.end() }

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
