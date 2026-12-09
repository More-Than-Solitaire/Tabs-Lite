package com.gbros.tabslite.data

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
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Google Play Billing for the Tabs Lite Pro subscription.
 *
 * Play only tells us that this device bought the subscription. Whether an account has Pro is
 * decided by the backend once [AccountRepository] links the purchase token to the signed in account,
 * so this class never grants anything itself. If Play Billing isn't available (e.g. a GitHub
 * release APK, or a device without Google Play), [isAvailable] stays false and the app only offers
 * signing in to an account that already has Pro. Owned by [AccountRepository].
 */
class PlayBilling(private val context: Context, private val scope: CoroutineScope) : PurchasesUpdatedListener {
    private var billingClient: BillingClient? = null

    private val _isAvailable = MutableStateFlow(false)

    /**
     * Whether Play Billing is connected and the Pro subscription can be bought on this device
     */
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _plusProduct = MutableStateFlow<ProductDetails?>(null)

    /**
     * The Pro subscription's Play listing, including its localized price
     */
    val plusProduct: StateFlow<ProductDetails?> = _plusProduct.asStateFlow()

    private val _purchaseFailed = MutableStateFlow(false)

    /**
     * Whether the last Pro purchase Play started ended in an error (not a cancellation). Cleared when
     * the next purchase starts.
     */
    val purchaseFailed: StateFlow<Boolean> = _purchaseFailed.asStateFlow()

    private val _purchase = MutableStateFlow<Purchase?>(null)

    /**
     * The completed Pro purchase on this device's Play account, if any. [AccountRepository] links its
     * token to the signed in account.
     */
    val purchase: StateFlow<Purchase?> = _purchase.asStateFlow()

    /**
     * Connect to Play Billing and load the Pro product and any existing purchase. Safe to call
     * more than once.
     */
    fun start() {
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
                        _isAvailable.value = false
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
            _isAvailable.value = false
        }
    }

    /**
     * Start the Play purchase flow for Tabs Lite Pro
     *
     * @param obfuscatedAccountId A one-way hash of the signed in account's ID. Play attaches it to
     * the purchase so the backend can check the purchase is linked to the account that bought it.
     * @return false if the purchase flow couldn't be started
     */
    fun launchPurchase(activity: Activity, obfuscatedAccountId: String): Boolean {
        val client = billingClient ?: return false
        val product = _plusProduct.value ?: return false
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
        val result = client.launchBillingFlow(activity, params)
        return result.responseCode == BillingClient.BillingResponseCode.OK
    }

    /**
     * Reload this device's Pro purchase from Play
     */
    suspend fun refreshPurchases() {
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
            _plusProduct.value = product
            _isAvailable.value = product != null
            if (product == null) {
                Log.i(TAG, "Pro product not found: ${result.billingResult.responseCode} ${result.billingResult.debugMessage}")
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't load the Pro product", ex)
            _isAvailable.value = false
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

        _purchase.value = plusPurchase
    }
}
