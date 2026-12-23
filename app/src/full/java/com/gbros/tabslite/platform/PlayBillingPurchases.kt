package com.gbros.tabslite.platform

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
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
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [ProPurchases] with Google Play Billing; [product] stays null where it's unavailable. Purchases are reloaded each
 * time the app comes to the foreground, so a pending one that completed meanwhile is picked up.
 */
class PlayBillingPurchases(context: Context, private val scope: CoroutineScope) : ProPurchases, PurchasesUpdatedListener {
    /** The application context, for the billing client and watching the activities */
    private val context = context.applicationContext

    // Play services that are only disabled or out of date still count, as the user can fix those
    override val isStoreInstalled: Boolean by lazy {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this.context) !in NO_PLAY_SERVICES
    }

    /** The Play Billing client, once [start] has made it */
    @Volatile
    private var billingClient: BillingClient? = null

    /** Whether a connection attempt is waiting for its result (or for its retry) */
    private val connecting = AtomicBoolean(false)

    /** Connection attempts since the last success or the last time the app came to the foreground */
    @Volatile
    private var connectionAttempts = 0

    /**
     * The Pro subscription's Play listing, which the purchase flow needs
     */
    @Volatile
    private var plusProductDetails: ProductDetails? = null

    /** The Pro subscription's price, or null until it's loaded */
    private val _product = MutableStateFlow<ProPurchases.Product?>(null)
    override val product: StateFlow<ProPurchases.Product?> = _product.asStateFlow()

    /** Whether the last purchase failed with an error */
    private val _purchaseFailed = MutableStateFlow(false)
    override val purchaseFailed: StateFlow<Boolean> = _purchaseFailed.asStateFlow()

    /** The completed Pro purchase Play last reported, or null */
    private val _purchase = MutableStateFlow<ProPurchases.Purchase?>(null)
    override val purchase: StateFlow<ProPurchases.Purchase?> = _purchase.asStateFlow()

    override fun start() {
        if (billingClient != null) return

        val client = BillingClient.newBuilder(context)
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
        billingClient = client
        (context as? Application)?.registerActivityLifecycleCallbacks(ForegroundWatcher())

        connect(client)
    }

    /**
     * Connect [client] to Play, then load the product and this device's purchases. A failure that
     * may be temporary is retried, waiting longer each time, up to [MAX_CONNECTION_ATTEMPTS] times.
     */
    private fun connect(client: BillingClient) {
        if (!connecting.compareAndSet(false, true)) return
        connectionAttempts++
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        connecting.set(false)
                        connectionAttempts = 0
                        scope.launch {
                            loadPlusProduct(client)
                            refreshPurchases()
                        }
                    } else {
                        AppLog.i(TAG, "Play Billing unavailable: ${billingResult.responseCode} ${billingResult.debugMessage}")
                        retryConnection(client, billingResult.responseCode)
                    }
                }

                override fun onBillingServiceDisconnected() {
                    // automatic service reconnection is enabled, so the next call reconnects
                    AppLog.i(TAG, "Play Billing service disconnected")
                }
            })
        } catch (ex: Exception) {
            // devices without the Play Store can throw here instead of returning an error code
            AppLog.i(TAG, "Couldn't connect to Play Billing", ex)
            connecting.set(false)
        }
    }

    /** Tries [client]'s connection again after a delay that doubles each time, if [responseCode] may be temporary and attempts are left */
    private fun retryConnection(client: BillingClient, responseCode: Int) {
        if (responseCode !in RETRYABLE_RESPONSE_CODES || connectionAttempts >= MAX_CONNECTION_ATTEMPTS) {
            // the next time the app comes to the foreground tries again
            connecting.set(false)
            return
        }
        scope.launch {
            delay(FIRST_RETRY_DELAY_MS shl (connectionAttempts - 1))
            connecting.set(false)
            connect(client)
        }
    }

    /**
     * The app came back to the foreground: reconnects if Play Billing isn't connected, otherwise reloads the purchases
     * (and the product, if it hasn't loaded), which may have changed while it was away
     */
    private fun onForeground() {
        val client = billingClient ?: return
        if (client.isReady) {
            scope.launch {
                if (plusProductDetails == null) loadPlusProduct(client)
                refreshPurchases()
            }
        } else {
            connectionAttempts = 0
            connect(client)
        }
    }

    /**
     * Calls [onForeground] each time the app's first activity starts after none were started
     */
    private inner class ForegroundWatcher : Application.ActivityLifecycleCallbacks {
        /** How many of the app's activities are started */
        private var started = 0

        override fun onActivityStarted(activity: Activity) {
            // at launch the connection start() made is usually still in progress, so this does nothing
            if (started++ == 0) onForeground()
        }

        override fun onActivityStopped(activity: Activity) {
            started = (started - 1).coerceAtLeast(0)
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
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
            AppLog.w(TAG, "Couldn't query Play purchases", ex)
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                // also called when a pending purchase completes, so only a purchase that's done
                // counts as a success, and a pending one as pending
                val plusPurchase = purchases.orEmpty().firstOrNull { it.products.contains(AccountRepository.PLUS_PRODUCT_ID) }
                when (plusPurchase?.purchaseState) {
                    Purchase.PurchaseState.PURCHASED -> UsageMetrics.proPurchaseFinished(UsageMetrics.Outcome.SUCCESS)
                    Purchase.PurchaseState.PENDING -> UsageMetrics.proPurchaseFinished(UsageMetrics.Outcome.PENDING)
                    else -> AppLog.i(TAG, "Purchases updated without a Pro purchase: ${plusPurchase?.purchaseState}")
                }
                scope.launch { handlePurchases(purchases.orEmpty()) }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                AppLog.i(TAG, "Pro purchase cancelled")
                UsageMetrics.proPurchaseFinished(UsageMetrics.Outcome.CANCELLED)
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                // this Play account already has Pro (e.g. bought on another device, or a pending
                // purchase that has since completed): load it so it's linked to the signed in account
                AppLog.i(TAG, "Pro is already owned; reloading purchases")
                scope.launch { refreshPurchases() }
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

    /** Loads the Pro subscription's Play listing into [plusProductDetails] and its price into [product] */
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
                AppLog.i(TAG, "Pro product not found: ${result.billingResult.responseCode} ${result.billingResult.debugMessage}")
            }
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't load the Pro product", ex)
        }
    }

    /** Shows the completed Pro purchase among [purchases] in [purchase], acknowledging it if it isn't yet */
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
                AppLog.i(TAG, "Pro purchase acknowledged: ${ackResult?.responseCode}")
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't acknowledge the Pro purchase", ex, "pro.acknowledge")
            }
        }

        _purchase.value = plusPurchase?.let { ProPurchases.Purchase(it.purchaseToken) }
    }

    private companion object {
        /** What Google reports on a device without genuine Play services */
        val NO_PLAY_SERVICES = setOf(ConnectionResult.SERVICE_MISSING, ConnectionResult.SERVICE_INVALID)

        /** Connection attempts before waiting for the app to come to the foreground again */
        const val MAX_CONNECTION_ATTEMPTS = 4
        /** The wait before the first retry, doubled for each one after it */
        const val FIRST_RETRY_DELAY_MS = 2_000L

        /** Failures that may be temporary; others (e.g. BILLING_UNAVAILABLE without Google Play) won't change by retrying */
        val RETRYABLE_RESPONSE_CODES = setOf(
            BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
            BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
            BillingClient.BillingResponseCode.NETWORK_ERROR,
            BillingClient.BillingResponseCode.ERROR,
        )
    }
}
