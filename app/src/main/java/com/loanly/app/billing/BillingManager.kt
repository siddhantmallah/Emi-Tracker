package com.loanly.app.billing

import android.app.Activity
import android.content.Context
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
import com.loanly.app.BuildConfig
import com.loanly.app.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProState(
    val isPro: Boolean = false,
    /** Localised price from Play, e.g. "₹199.00"; null until Play answers. */
    val price: String? = null,
    val purchasing: Boolean = false,
    val message: String? = null,
)

/**
 * The one-time "EMI Track Pro" purchase ([BuildConfig.PRO_PRODUCT_ID]) that removes ads.
 * Play Billing is the source of truth; the last answer is cached in [SettingsStore] so ads
 * don't flash on start before Play replies.
 */
class BillingManager(context: Context, private val settings: SettingsStore, private val scope: CoroutineScope) :
    PurchasesUpdatedListener {

    private val _state = MutableStateFlow(ProState())
    val state: StateFlow<ProState> = _state.asStateFlow()

    private var product: ProductDetails? = null

    private val client = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    fun start() {
        scope.launch { _state.update { it.copy(isPro = settings.settings.first().isPro) } }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) scope.launch { refresh() }
            }

            override fun onBillingServiceDisconnected() = Unit
        })
    }

    /** Reads owned purchases and the price; also what "Restore purchase" does. */
    suspend fun refresh() {
        if (!client.isReady) return
        val owned = client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
        ).purchasesList
        handle(owned)
        val details = client.queryProductDetails(
            QueryProductDetailsParams.newBuilder().setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(BuildConfig.PRO_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build(),
                ),
            ).build(),
        ).productDetailsList?.firstOrNull()
        product = details
        _state.update { it.copy(price = details?.oneTimePurchaseOfferDetails?.formattedPrice) }
    }

    fun buy(activity: Activity) {
        val details = product
        if (details == null) {
            _state.update { it.copy(message = "Pro isn't available right now. Check your connection and try again.") }
            scope.launch { refresh() }
            return
        }
        _state.update { it.copy(purchasing = true, message = null) }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()))
            .build()
        client.launchBillingFlow(activity, params)
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        val message = when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> null
            BillingClient.BillingResponseCode.USER_CANCELED -> null
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> "You already own Pro. Restoring it now."
            else -> "The purchase didn't go through (${result.debugMessage.ifBlank { "code ${result.responseCode}" }})"
        }
        _state.update { it.copy(purchasing = false, message = message) }
        if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            scope.launch { refresh() }
        } else if (purchases != null) {
            scope.launch { handle(purchases) }
        }
    }

    private suspend fun handle(purchases: List<Purchase>) {
        val pro = purchases.filter { BuildConfig.PRO_PRODUCT_ID in it.products }
        val owned = pro.any { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        pro.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && !it.isAcknowledged }.forEach {
            // Unacknowledged purchases are refunded by Play after three days.
            client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(it.purchaseToken).build())
        }
        if (pro.any { it.purchaseState == Purchase.PurchaseState.PENDING }) {
            _state.update { it.copy(message = "Your payment is pending. Pro turns on when it completes.") }
        }
        _state.update { it.copy(isPro = owned) }
        settings.setPro(owned)
    }
}
