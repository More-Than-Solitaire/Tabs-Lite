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
import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.SponsorPlan
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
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
     * The Pro subscriptions' Play listings, which the purchase flow needs
     */
    @Volatile
    private var plusProductDetails: Map<ProPlan, ProductDetails> = emptyMap()

    /** The yearly Pro subscription's price, or null until it's loaded */
    private val _product = MutableStateFlow<ProPurchases.Product?>(null)
    override val product: StateFlow<ProPurchases.Product?> = _product.asStateFlow()

    /** The monthly Pro subscription's price, or null until it's loaded or if Play doesn't sell it */
    private val _monthlyProduct = MutableStateFlow<ProPurchases.Product?>(null)
    override val monthlyProduct: StateFlow<ProPurchases.Product?> = _monthlyProduct.asStateFlow()

    /** Whether the last purchase failed with an error */
    private val _purchaseFailed = MutableStateFlow(false)
    override val purchaseFailed: StateFlow<Boolean> = _purchaseFailed.asStateFlow()

    /** The completed Pro purchase Play last reported, or null */
    private val _purchase = MutableStateFlow<ProPurchases.Purchase?>(null)
    override val purchase: StateFlow<ProPurchases.Purchase?> = _purchase.asStateFlow()

    /** How each Pro purchase went, kept until it's collected */
    private val _results = Channel<ProPurchases.Result>(Channel.UNLIMITED)
    override val results: Flow<ProPurchases.Result> = _results.receiveAsFlow()

    /** The sponsorships' Play listings, which the purchase flow needs */
    @Volatile
    private var sponsorProductDetails: Map<SponsorPlan, ProductDetails> = emptyMap()

    /** The sponsorships Play sells, with their prices */
    private val _sponsorProducts = MutableStateFlow<Map<SponsorPlan, ProPurchases.Product>>(emptyMap())
    override val sponsorProducts: StateFlow<Map<SponsorPlan, ProPurchases.Product>> = _sponsorProducts.asStateFlow()

    /** The completed sponsorship purchase Play last reported, or null */
    private val _sponsorPurchase = MutableStateFlow<ProPurchases.SponsorPurchase?>(null)
    override val sponsorPurchase: StateFlow<ProPurchases.SponsorPurchase?> = _sponsorPurchase.asStateFlow()

    /** How the last sponsorship purchase went */
    private val _sponsorPurchaseStatus = MutableStateFlow(ProPurchases.SponsorPurchaseStatus.None)
    override val sponsorPurchaseStatus: StateFlow<ProPurchases.SponsorPurchaseStatus> = _sponsorPurchaseStatus.asStateFlow()

    /** The sponsorship whose purchase sheet was opened last, since Play doesn't say what a failed or cancelled purchase was of; null for Pro's */
    @Volatile
    private var sponsorPlanLaunched: SponsorPlan? = null

    /** The Pro plan whose purchase sheet was opened last, for the same reason */
    @Volatile
    private var proPlanLaunched = ProPlan.Yearly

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
                            loadPlusProducts(client)
                            loadSponsorProducts(client)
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
                if (plusProductDetails.isEmpty()) loadPlusProducts(client)
                if (sponsorProductDetails.isEmpty()) loadSponsorProducts(client)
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

    override fun launchPurchase(host: UiHost, obfuscatedAccountId: String, plan: ProPlan): Boolean {
        val client = billingClient ?: return false
        val product = plusProductDetails[plan] ?: return false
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
        sponsorPlanLaunched = null
        proPlanLaunched = plan
        val result = client.launchBillingFlow(host.activity, params)
        return result.responseCode == BillingClient.BillingResponseCode.OK
    }

    override fun launchSponsorPurchase(host: UiHost, plan: SponsorPlan, obfuscatedAccountId: String): Boolean {
        val client = billingClient ?: return false
        val details = sponsorProductDetails[plan] ?: return false
        val product = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
        // only a subscription's offer has to be named
        if (plan == SponsorPlan.Yearly) product.setOfferToken(details.subscriptionOfferDetails?.firstOrNull()?.offerToken ?: return false)

        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(product.build()))
            .setObfuscatedAccountId(obfuscatedAccountId)
            .build()
        _sponsorPurchaseStatus.value = ProPurchases.SponsorPurchaseStatus.None
        sponsorPlanLaunched = plan
        return client.launchBillingFlow(host.activity, params).responseCode == BillingClient.BillingResponseCode.OK
    }

    override suspend fun refreshPurchases() {
        val client = billingClient ?: return
        try {
            val result = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
            )
            if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchases(result.purchasesList)
            }
            val oneTime = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
            )
            // both lists are needed to tell that there's no sponsorship any more
            if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK && oneTime.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                handleSponsorPurchases(result.purchasesList + oneTime.purchasesList)
            }
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't query Play purchases", ex)
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        val sponsorship = purchases.orEmpty().firstOrNull { sponsorPlan(it) != null }
        if (sponsorship != null || (purchases.isNullOrEmpty() && sponsorPlanLaunched != null)) {
            onSponsorPurchaseUpdated(billingResult, sponsorship)
            return
        }
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                // also called when a pending purchase completes, so only a purchase that's done
                // counts as a success, and a pending one as pending
                val plusPurchase = purchases.orEmpty().firstOrNull { proPlan(it) != null }
                val plan = plusPurchase?.let(::proPlan) ?: proPlanLaunched
                when (plusPurchase?.purchaseState) {
                    Purchase.PurchaseState.PURCHASED -> _results.trySend(ProPurchases.Result(plan, UsageMetrics.Outcome.SUCCESS))
                    Purchase.PurchaseState.PENDING -> _results.trySend(ProPurchases.Result(plan, UsageMetrics.Outcome.PENDING))
                    else -> AppLog.i(TAG, "Purchases updated without a Pro purchase: ${plusPurchase?.purchaseState}")
                }
                scope.launch { handlePurchases(purchases.orEmpty()) }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                AppLog.i(TAG, "Pro purchase cancelled")
                _results.trySend(ProPurchases.Result(proPlanLaunched, UsageMetrics.Outcome.CANCELLED))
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
                _results.trySend(ProPurchases.Result(proPlanLaunched, UsageMetrics.Outcome.ERROR))
                _purchaseFailed.value = true
            }
        }
    }

    /** The Pro plan [purchase] is for, or null if it's a sponsorship */
    private fun proPlan(purchase: Purchase): ProPlan? = purchase.products.firstNotNullOfOrNull(ProPlan::fromPlayProductId)

    /** The sponsorship [purchase] is for, or null if it's Pro */
    private fun sponsorPlan(purchase: Purchase): SponsorPlan? = purchase.products.firstNotNullOfOrNull(SponsorPlan::fromProductId)

    /** [onPurchasesUpdated] for a sponsorship; [purchase] is null if it failed or was cancelled */
    private fun onSponsorPurchaseUpdated(billingResult: BillingResult, purchase: Purchase?) {
        val plan = (purchase?.let(::sponsorPlan) ?: sponsorPlanLaunched)?.name?.lowercase().orEmpty()
        val (status, outcome) = when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> when (purchase?.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> ProPurchases.SponsorPurchaseStatus.None to UsageMetrics.Outcome.SUCCESS
                Purchase.PurchaseState.PENDING -> ProPurchases.SponsorPurchaseStatus.Pending to UsageMetrics.Outcome.PENDING
                else -> return
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> ProPurchases.SponsorPurchaseStatus.None to UsageMetrics.Outcome.CANCELLED
            // one that hasn't been linked yet: loading it links it
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                scope.launch { refreshPurchases() }
                return
            }
            else -> {
                ErrorReports.problem(
                    TAG,
                    "Sponsorship purchase failed: ${billingResult.responseCode} ${billingResult.debugMessage}",
                    "sponsorship.purchase",
                    ErrorReports.tags("response_code" to billingResult.responseCode),
                )
                ProPurchases.SponsorPurchaseStatus.Failed to UsageMetrics.Outcome.ERROR
            }
        }
        _sponsorPurchaseStatus.value = status
        UsageMetrics.sponsorPurchaseFinished(plan, outcome)
        if (purchase != null) handleSponsorPurchases(listOf(purchase))
    }

    /**
     * Shows the completed sponsorship among [purchases] in [sponsorPurchase]. The backend acknowledges it, or uses it
     * up if it's one-time, once it's recorded: if that never works, Play refunds it after 3 days, as nobody got anything.
     */
    private fun handleSponsorPurchases(purchases: List<Purchase>) {
        val bought = purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && sponsorPlan(it) != null }
        // a new one first, as a yearly one stays in the list while it renews
        val purchase = bought.firstOrNull { !it.isAcknowledged } ?: bought.firstOrNull()
        _sponsorPurchase.value = purchase?.let { ProPurchases.SponsorPurchase(it.purchaseToken, sponsorPlan(it)!!) }
        if (purchase != null) _sponsorPurchaseStatus.value = ProPurchases.SponsorPurchaseStatus.None
    }

    /** Loads the sponsorships' Play listings; those Play doesn't sell (yet) stay out of [sponsorProducts] */
    private suspend fun loadSponsorProducts(client: BillingClient) {
        val found = SponsorPlan.entries.mapNotNull { plan ->
            // Play answers only one type of product per query
            val type = if (plan == SponsorPlan.Yearly) BillingClient.ProductType.SUBS else BillingClient.ProductType.INAPP
            val product = QueryProductDetailsParams.Product.newBuilder().setProductId(plan.productId).setProductType(type).build()
            try {
                val result = client.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build())
                result.productDetailsList?.firstOrNull { it.productId == plan.productId }?.let { plan to it }
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't load the product ${plan.productId}", ex)
                null
            }
        }.toMap()
        sponsorProductDetails = found
        _sponsorProducts.value = found.mapValues { (_, details) ->
            ProPurchases.Product(
                details.oneTimePurchaseOfferDetails?.formattedPrice
                    ?: details.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
            )
        }
    }

    /** Loads the Pro subscriptions' Play listings into [plusProductDetails] and their prices into [product] and [monthlyProduct] */
    private suspend fun loadPlusProducts(client: BillingClient) {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                ProPlan.entries.map { plan ->
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(plan.playProductId)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                }
            )
            .build()
        try {
            val result = client.queryProductDetails(params)
            val found = result.productDetailsList.orEmpty().mapNotNull { details -> ProPlan.fromPlayProductId(details.productId)?.let { it to details } }.toMap()
            plusProductDetails = found
            _product.value = found[ProPlan.Yearly]?.let(::subscriptionProduct)
            _monthlyProduct.value = found[ProPlan.Monthly]?.let(::subscriptionProduct)
            if (found.isEmpty()) {
                AppLog.i(TAG, "Pro product not found: ${result.billingResult.responseCode} ${result.billingResult.debugMessage}")
            }
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't load the Pro product", ex)
        }
    }

    /** [details]' price once any introductory offer is over */
    private fun subscriptionProduct(details: ProductDetails) =
        ProPurchases.Product(formattedPrice = details.subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice)

    /** Shows the completed Pro purchase among [purchases] in [purchase], acknowledging it if it isn't yet */
    private suspend fun handlePurchases(purchases: List<Purchase>) {
        // the newest, as someone changing plans can still have the old one until it runs out
        val plusPurchase = purchases
            .filter { proPlan(it) != null && it.purchaseState == Purchase.PurchaseState.PURCHASED }
            .maxByOrNull { it.purchaseTime }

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

        _purchase.value = plusPurchase?.let { ProPurchases.Purchase(it.purchaseToken, plan = proPlan(it)!!) }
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
