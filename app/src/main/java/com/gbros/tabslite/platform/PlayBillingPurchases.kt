package com.gbros.tabslite.platform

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
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * [ProPurchases] with Google Play Billing. If Play Billing isn't available (e.g. a GitHub release
 * APK, or a device without Google Play), [product] stays null and the app only offers signing in
 * to an account that already has Pro.
 */
class PlayBillingPurchases(private val context: Context, private val scope: CoroutineScope) : ProPurchases, PurchasesUpdatedListener {
    private var billingClient: BillingClient? = null

    /**
     * The Pro subscription's Play listing, which the purchase flow needs
     */
    private var plusProductDetails: ProductDetails? = null

    private val _product = MutableStateFlow<ProPurchases.Product?>(null)
    override val product: StateFlow<ProPurchases.Product?> = _product.asStateFlow()

    private val _purchaseFailed = MutableStateFlow(false)
    override val purchaseFailed: StateFlow<Boolean> = _purchaseFailed.asStateFlow()

    private val _purchase = MutableStateFlow<ProPurchases.Purchase?>(null)
    override val purchase: StateFlow<ProPurchases.Purchase?> = _purchase.asStateFlow()

    override fun start() {
        if (billingClient != null) return

        val client = BillingClient.newBuilder(context.applicationContext)
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
        billingClient = client

        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        scope.launch {
                            loadPlusProduct(client)
                            refreshPurchases()
                        }
                    } else {
                        Log.i(TAG, "Play Billing unavailable: ${billingResult.responseCode} ${billingResult.debugMessage}")
                    }
                }

                override fun onBillingServiceDisconnected() {
                    // automatic service reconnection is enabled, so the next call reconnects
                    Log.i(TAG, "Play Billing service disconnected")
                }
            })
        } catch (ex: Exception) {
            // devices without the Play Store can throw here instead of returning an error code
            Log.i(TAG, "Couldn't connect to Play Billing", ex)
        }
    }

    override fun launchPurchase(host: UiHost, obfuscatedAccountId: String): Boolean {
        val client = billingClient ?: return false
        val product = plusProductDetails ?: return false
        val offerToken = product.subscriptionOfferDetails?.firstOrNull()?.offerToken ?: return false

        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(product)
                        .setOfferToken(offerToken)
                        .build()
                )
            )
            .setObfuscatedAccountId(obfuscatedAccountId)
            .build()
        _purchaseFailed.value = false
        val result = client.launchBillingFlow(host.activity, params)
        return result.responseCode == BillingClient.BillingResponseCode.OK
    }

    /**
     * Reload this device's Pro purchase from Play
     */
    private suspend fun refreshPurchases() {
        val client = billingClient ?: return
        try {
            val result = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
            )
            if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchases(result.purchasesList)
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't query Play purchases", ex)
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                UsageMetrics.proPurchaseFinished(UsageMetrics.Outcome.SUCCESS)
                scope.launch { handlePurchases(purchases.orEmpty()) }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                Log.i(TAG, "Pro purchase cancelled")
                UsageMetrics.proPurchaseFinished(UsageMetrics.Outcome.CANCELLED)
            }
            else -> {
                ErrorReports.problem(
                    TAG,
                    "Pro purchase failed: ${billingResult.responseCode} ${billingResult.debugMessage}",
                    "pro.purchase",
                    ErrorReports.tags("response_code" to billingResult.responseCode),
                )
                UsageMetrics.proPurchaseFinished(UsageMetrics.Outcome.ERROR)
                _purchaseFailed.value = true
            }
        }
    }

    private suspend fun loadPlusProduct(client: BillingClient) {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(AccountRepository.PLUS_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                )
            )
            .build()
        try {
            val result = client.queryProductDetails(params)
            val product = result.productDetailsList?.firstOrNull { it.productId == AccountRepository.PLUS_PRODUCT_ID }
            plusProductDetails = product
            _product.value = product?.let { details ->
                ProPurchases.Product(formattedPrice = details.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice)
            }
            if (product == null) {
                Log.i(TAG, "Pro product not found: ${result.billingResult.responseCode} ${result.billingResult.debugMessage}")
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't load the Pro product", ex)
        }
    }

    private suspend fun handlePurchases(purchases: List<Purchase>) {
        val plusPurchase = purchases.firstOrNull { purchase ->
            purchase.products.contains(AccountRepository.PLUS_PRODUCT_ID) && purchase.purchaseState == Purchase.PurchaseState.PURCHASED
        }

        if (plusPurchase != null && !plusPurchase.isAcknowledged) {
            // acknowledge right away so Play doesn't refund the purchase after 3 days if the user
            // hasn't finished signing in yet. Access is still granted by the backend, not by this.
            try {
                val ackResult = billingClient?.acknowledgePurchase(
                    AcknowledgePurchaseParams.newBuilder().setPurchaseToken(plusPurchase.purchaseToken).build()
                )
                Log.i(TAG, "Pro purchase acknowledged: ${ackResult?.responseCode}")
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't acknowledge the Pro purchase", ex, "pro.acknowledge")
            }
        }

        _purchase.value = plusPurchase?.let { ProPurchases.Purchase(it.purchaseToken) }
    }
}
