package com.rossgoodwin.glass.fares

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.rossgoodwin.glass.core.fares.Pass

/*
 * Billing on Google Play Billing. All six passes are one-time products (Play's "in-app" type); none is a
 * subscription. Everything is read on the device through the Play Store app: no server of ours, no receipt sent
 * anywhere, and no account identifier of ours attached to a purchase.
 */
class PlayBilling(context: Context) : Billing {
    private val main = Handler(Looper.getMainLooper())
    private val details = HashMap<Pass, ProductDetails>()
    override var onPurchases: ((Answer, List<Bought>) -> Unit)? = null

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener { r, list -> main.post { onPurchases?.invoke(answer(r), list.orEmpty().flatMap(::bought)) } }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    override fun connect(done: (Answer) -> Unit) {
        if (client.isReady) { done(Answer.OK); return }
        var said = false
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(r: BillingResult) { main.post { if (!said) { said = true; done(answer(r)) } } }
                override fun onBillingServiceDisconnected() {}
            })
        } catch (e: Exception) { if (!said) { said = true; done(Answer.UNAVAILABLE) } }
    }

    override fun offers(done: (Answer, List<Offer>) -> Unit) {
        val params = QueryProductDetailsParams.newBuilder().setProductList(Pass.entries.map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it.productId).setProductType(BillingClient.ProductType.INAPP).build()
        }).build()
        client.queryProductDetailsAsync(params) { r, result ->
            val out = ArrayList<Offer>()
            val got = HashMap<Pass, ProductDetails>()
            for (d in result.productDetailsList) {
                val pass = Pass.ofProductId(d.productId) ?: continue
                val o = d.oneTimePurchaseOfferDetails ?: continue
                got[pass] = d
                out.add(Offer(pass, o.formattedPrice, o.priceAmountMicros, o.priceCurrencyCode))
            }
            main.post { details.putAll(got); done(answer(r), out) }
        }
    }

    override fun purchases(done: (Answer, List<Bought>) -> Unit) {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(params) { r, list -> main.post { done(answer(r), list.flatMap(::bought)) } }
    }

    override fun launch(activity: Activity?, pass: Pass): Answer {
        val d = details[pass] ?: return Answer.UNAVAILABLE
        if (activity == null) return Answer.FAILED
        val product = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d)
        d.oneTimePurchaseOfferDetails?.offerToken?.takeIf { it.isNotEmpty() }?.let { product.setOfferToken(it) }
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(product.build())).build()
        return answer(client.launchBillingFlow(activity, params))
    }

    override fun acknowledge(token: String, done: (Answer) -> Unit) {
        client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()) { r -> main.post { done(answer(r)) } }
    }

    override fun consume(token: String, done: (Answer) -> Unit) {
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build()) { r, _ -> main.post { done(answer(r)) } }
    }

    override fun end() { client.endConnection() }

    private fun bought(p: Purchase): List<Bought> = p.products.mapNotNull { Pass.ofProductId(it) }.map {
        Bought(it, p.purchaseTime, p.purchaseToken, pending = p.purchaseState != Purchase.PurchaseState.PURCHASED,
            acknowledged = p.isAcknowledged, quantity = p.quantity)
    }

    private fun answer(r: BillingResult): Answer = when (r.responseCode) {
        BillingResponseCode.OK -> Answer.OK
        BillingResponseCode.USER_CANCELED -> Answer.CANCELLED
        BillingResponseCode.ITEM_ALREADY_OWNED -> Answer.OWNED
        BillingResponseCode.BILLING_UNAVAILABLE, BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingResponseCode.SERVICE_DISCONNECTED, BillingResponseCode.NETWORK_ERROR -> Answer.UNAVAILABLE
        else -> Answer.FAILED
    }
}
