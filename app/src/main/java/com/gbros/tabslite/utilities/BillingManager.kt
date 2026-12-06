package com.gbros.tabslite.utilities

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Google Play Billing for the Tabs Lite Plus subscription.
 *
 * Play only tells us that this device bought the subscription. Whether an account has Plus is
 * decided by the backend once [AccountManager] links the purchase token to the signed in account,
 * so this class never grants anything itself. If Play Billing isn't available (e.g. a GitHub
 * release APK, or a device without Google Play), [isAvailable] stays false and the app only offers
 * signing in to an account that already has Plus.
 */
object BillingManager : PurchasesUpdatedListener {
    /**
     * The Play Console product ID of the yearly Tabs Lite Plus subscription
     */
    const val PLUS_PRODUCT_ID = "tabslite_plus_yearly"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var billingClient: BillingClient? = null

    private val _isAvailable = MutableStateFlow(false)

    /**
     * Whether Play Billing is connected and the Plus subscription can be bought on this device
     */
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _plusProduct = MutableStateFlow<ProductDetails?>(null)

    /**
     * The Plus subscription's Play listing, including its localized price
     */
    val plusProduct: StateFlow<ProductDetails?> = _plusProduct.asStateFlow()

    private val _purchase = MutableStateFlow<Purchase?>(null)

    /**
     * The completed Plus purchase on this device's Play account, if any. [AccountManager] links its
     * token to the signed in account.
     */
    val purchase: StateFlow<Purchase?> = _purchase.asStateFlow()

    /**
     * Connect to Play Billing and load the Plus product and any existing purchase. Safe to call
     * more than once.
     */
    fun init(context: Context) {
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
     * Start the Play purchase flow for Tabs Lite Plus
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
        val result = client.launchBillingFlow(activity, params)
        return result.responseCode == BillingClient.BillingResponseCode.OK
    }

    /**
     * Reload this device's Plus purchase from Play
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
            BillingClient.BillingResponseCode.OK -> scope.launch { handlePurchases(purchases.orEmpty()) }
            BillingClient.BillingResponseCode.USER_CANCELED -> Log.i(TAG, "Plus purchase cancelled")
            else -> Log.w(TAG, "Plus purchase failed: ${billingResult.responseCode} ${billingResult.debugMessage}")
        }
    }

    private suspend fun loadPlusProduct(client: BillingClient) {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PLUS_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                )
            )
            .build()
        try {
            val result = client.queryProductDetails(params)
            val product = result.productDetailsList?.firstOrNull { it.productId == PLUS_PRODUCT_ID }
            _plusProduct.value = product
            _isAvailable.value = product != null
            if (product == null) {
                Log.i(TAG, "Plus product not found: ${result.billingResult.responseCode} ${result.billingResult.debugMessage}")
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't load the Plus product", ex)
            _isAvailable.value = false
        }
    }

    private suspend fun handlePurchases(purchases: List<Purchase>) {
        val plusPurchase = purchases.firstOrNull { purchase ->
            purchase.products.contains(PLUS_PRODUCT_ID) && purchase.purchaseState == Purchase.PurchaseState.PURCHASED
        }

        if (plusPurchase != null && !plusPurchase.isAcknowledged) {
            // acknowledge right away so Play doesn't refund the purchase after 3 days if the user
            // hasn't finished signing in yet. Access is still granted by the backend, not by this.
            try {
                val ackResult = billingClient?.acknowledgePurchase(
                    AcknowledgePurchaseParams.newBuilder().setPurchaseToken(plusPurchase.purchaseToken).build()
                )
                Log.i(TAG, "Plus purchase acknowledged: ${ackResult?.responseCode}")
            } catch (ex: Exception) {
                Log.w(TAG, "Couldn't acknowledge the Plus purchase", ex)
            }
        }

        _purchase.value = plusPurchase
    }
}
