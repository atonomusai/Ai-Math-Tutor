package com.autonoumus.ai.aitutormathhelpertimeline.data.billing

import com.autonoumus.ai.aitutormathhelpertimeline.di.ApplicationScope
import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.BackendApi
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.PurchaseRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Google Play subscription for PRO.
 *
 * Play Console setup (Monetize > Subscriptions):
 *  - subscription [PRODUCT_ID] ("pro_weekly") with a weekly auto-renewing base plan,
 *  - an offer on that base plan with a 3-day free trial (any offer id, e.g. "free-trial").
 * Prices on the PRO screen come from Google Play in the user's currency.
 *
 * Every purchase is sent to the backend (/v1/purchase), which checks it with Google Play and
 * gives the user PRO limits until the subscription ends.
 */
@Singleton
class Billing @Inject constructor(
    @ApplicationContext context: Context,
    private val api: BackendApi,
    /** Purchase results are handled even if the PRO screen closes meanwhile. */
    @ApplicationScope private val scope: CoroutineScope,
) : PurchasesUpdatedListener {

    /** What the PRO screen shows: weekly price, and whether a free trial can be offered. */
    data class Plan(
        val details: ProductDetails,
        val weeklyOfferToken: String,
        val trialOfferToken: String?,
        val weeklyPrice: String,
    ) {
        val hasTrial get() = trialOfferToken != null
    }

    sealed interface Result {
        /** Subscribed: PRO is on. */
        data object Pro : Result
        /** Paid but the backend couldn't confirm yet; PRO turns on with Restore or the next purchase check. */
        data object Saved : Result
        /** Payment is pending (e.g. cash at a store). */
        data object Pending : Result
        data object Cancelled : Result
        /** No active subscription on this Google account. */
        data object NotFound : Result
        data object Unavailable : Result
        data class Failed(val message: String) : Result
    }

    private val connectLock = Mutex()

    private val client = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    private val _plan = MutableStateFlow<Plan?>(null)
    val plan: StateFlow<Plan?> = _plan

    private val _results = MutableSharedFlow<Result>(extraBufferCapacity = 4)
    /** Outcome of each purchase started with [buy]. */
    val results: SharedFlow<Result> = _results

    private suspend fun connect(): Boolean = connectLock.withLock {
        if (client.isReady) return true
        suspendCancellableCoroutine { cont ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (cont.isActive) cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() {
                    if (cont.isActive) cont.resume(false)
                }
            })
        }
    }

    /** Loads the subscription and its prices from Google Play (null if Play is unavailable). */
    suspend fun loadPlan(): Plan? {
        _plan.value?.let { return it }
        if (!connect()) return null
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build(),
                ),
            )
            .build()
        val details = client.queryProductDetails(params).productDetailsList?.firstOrNull() ?: return null
        val offers = details.subscriptionOfferDetails.orEmpty()
        val base = offers.firstOrNull { it.offerId == null } ?: offers.firstOrNull() ?: return null
        // Google Play only returns the trial offer to people who can still get it.
        val trial = offers.firstOrNull { offer ->
            offer.pricingPhases.pricingPhaseList.firstOrNull()?.priceAmountMicros == 0L
        }
        val price = base.pricingPhases.pricingPhaseList.lastOrNull()?.formattedPrice ?: return null
        return Plan(details, base.offerToken, trial?.offerToken, price).also { _plan.value = it }
    }

    /** Opens Google Play's payment sheet. The outcome arrives on [results]. */
    suspend fun buy(activity: Activity, withTrial: Boolean): Boolean {
        val plan = loadPlan() ?: return false
        val token = if (withTrial) plan.trialOfferToken ?: plan.weeklyOfferToken else plan.weeklyOfferToken
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(plan.details)
                        .setOfferToken(token)
                        .build(),
                ),
            )
            .build()
        val code = kotlinx.coroutines.withContext(Dispatchers.Main) { client.launchBillingFlow(activity, params).responseCode }
        return code == BillingClient.BillingResponseCode.OK
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        scope.launch {
            val outcome = when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> purchases.orEmpty().map { handle(it) }.let { all ->
                    all.firstOrNull { it == Result.Pro } ?: all.firstOrNull() ?: Result.Cancelled
                }
                BillingClient.BillingResponseCode.USER_CANCELED -> Result.Cancelled
                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> restore()
                else -> Result.Failed(result.debugMessage)
            }
            _results.emit(outcome)
        }
    }

    /** Restore Purchases: re-checks every active subscription on this Google account. */
    suspend fun restore(): Result {
        if (!connect()) return Result.Unavailable
        val owned = client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(),
        ).purchasesList.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        if (owned.isEmpty()) return Result.NotFound
        val results = owned.map { handle(it) }
        return results.firstOrNull { it == Result.Pro } ?: results.first()
    }

    /** Confirms the purchase with Google Play (within 3 days or it is refunded) and the backend. */
    private suspend fun handle(purchase: Purchase): Result {
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) return Result.Pending
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return Result.Cancelled
        if (!purchase.isAcknowledged) {
            val ack = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
            val code = client.acknowledgePurchase(ack).responseCode
            if (code != BillingClient.BillingResponseCode.OK) Log.w(TAG, "acknowledge failed: $code")
        }
        return runCatching { api.purchase(PurchaseRequest(purchase.purchaseToken)) }.fold(
            onSuccess = { if (it.pro) Result.Pro else Result.NotFound },
            onFailure = { e ->
                Log.w(TAG, "backend purchase check failed", e)
                if ((e as? HttpException)?.code() == 400) Result.NotFound else Result.Saved
            },
        )
    }

    companion object {
        const val PRODUCT_ID = "pro_weekly"
        private const val TAG = "Billing"
    }
}
