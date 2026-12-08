package com.rossgoodwin.glass.fares

import android.app.Activity
import com.rossgoodwin.glass.core.fares.Pass

/*
 * What Store asks of Google Play, and nothing more: the six prices, the purchases the Google account holds, a
 * purchase, and the two calls Play requires after one (acknowledge, consume). PlayBilling answers with Play Billing;
 * tests answer with a fake. Every answer comes back on the main thread.
 */

/** A pass as Play offers it: the price is always Play's own, in the user's currency. */
data class Offer(val pass: Pass, val price: String, val micros: Long, val currency: String)

/** A purchase as Play reports it on the device. */
data class Bought(
    val pass: Pass,
    /** When it was bought, in milliseconds since 1970 (Play's purchaseTime). */
    val time: Long,
    /** Play's handle for it, used only to acknowledge or consume it. Never kept. */
    val token: String,
    /** Paid for, or still waiting on the payment (cash, a slow card, a parent's approval). */
    val pending: Boolean = false,
    val acknowledged: Boolean = false,
    /** How many were bought at once, where Play's sheet lets the user pick. */
    val quantity: Int = 1,
)

enum class Answer {
    OK,
    /** The user closed Play's sheet. */
    CANCELLED,
    /** Play can't be reached: no Play Store, no account, no connection. */
    UNAVAILABLE,
    /** Play says the account already holds this one. */
    OWNED,
    FAILED,
}

interface Billing {
    /** The outcome of Play's purchase sheet, and purchases that change while the app runs (a pending one paid). */
    var onPurchases: ((Answer, List<Bought>) -> Unit)?

    fun connect(done: (Answer) -> Unit)

    /** The passes Play has products for, with its prices. Fewer than six: the rest aren't set up, or didn't come. */
    fun offers(done: (Answer, List<Offer>) -> Unit)

    /** Every purchase the Google account holds now. A refunded one is simply no longer here. */
    fun purchases(done: (Answer, List<Bought>) -> Unit)

    /** Brings Play's own sheet for a pass. The outcome arrives at `onPurchases`, unless the answer here isn't OK. */
    fun launch(activity: Activity?, pass: Pass): Answer

    /** Tells Play the purchase was received. Play refunds any purchase not acknowledged within three days. */
    fun acknowledge(token: String, done: (Answer) -> Unit)

    /** Uses a purchase up, so the same pass can be bought again. Play forgets it from then on. */
    fun consume(token: String, done: (Answer) -> Unit)

    fun end()
}
