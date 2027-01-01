package com.gbros.tabslite.testing

import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.SponsorPlan
import com.gbros.tabslite.data.StoreRestoreResult
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * The device's app store, selling Tabs Lite Pro. The user completes every purchase sheet that's
 * shown, unless [userCancels] or [purchasesFail].
 */
class FakePlayStore(
    /** The store Pro is bought in, which decides how a purchase is linked to the account */
    private val store: ProPurchases.Store = ProPurchases.Store.GooglePlay,
    yearlyPrice: String = "$9.99",
    monthlyPrice: String = "$1.99",
) : ProPurchases {
    override var sellsPro = true
        private set

    override var isStoreInstalled = true
        private set

    private val _product = MutableStateFlow<ProPurchases.Product?>(ProPurchases.Product(yearlyPrice))
    override val product: StateFlow<ProPurchases.Product?> = _product.asStateFlow()

    private val _monthlyProduct = MutableStateFlow<ProPurchases.Product?>(ProPurchases.Product(monthlyPrice))
    override val monthlyProduct: StateFlow<ProPurchases.Product?> = _monthlyProduct.asStateFlow()

    private val _purchase = MutableStateFlow<ProPurchases.Purchase?>(null)
    override val purchase: StateFlow<ProPurchases.Purchase?> = _purchase.asStateFlow()

    private val _purchaseFailed = MutableStateFlow(false)
    override val purchaseFailed: StateFlow<Boolean> = _purchaseFailed.asStateFlow()

    private val _results = Channel<ProPurchases.Result>(Channel.UNLIMITED)
    override val results: Flow<ProPurchases.Result> = _results.receiveAsFlow()

    /** The Pro purchase waiting for [proPaymentArrives] */
    private var pendingPurchase: ProPurchases.Purchase? = null

    /** The payment for the pending Pro purchase was made while the app wasn't running, so the store only lists it */
    fun proPaymentArrives() {
        _purchase.value = pendingPurchase
    }

    /**
     * Whether the user closes the purchase sheet without buying
     */
    var userCancels = false

    /**
     * Whether the store fails to complete purchases
     */
    var purchasesFail = false

    /**
     * The account IDs attached to the purchases made, oldest first
     */
    val obfuscatedAccountIds = mutableListOf<String>()

    private var nextToken = 1

    /**
     * This device has no store (no Google Play), so Pro can't be bought in the app
     */
    fun uninstall() {
        isStoreInstalled = false
        stopSelling()
    }

    /** This build has no store to sell Pro in, as on Fire TV */
    fun neverSellsPro() {
        sellsPro = false
        uninstall()
    }

    /**
     * The store is on this device, but can't be reached or doesn't sell Pro now
     */
    fun stopSelling() {
        _product.value = null
        stopSellingMonthly()
    }

    /** The store only sells Pro yearly */
    fun stopSellingMonthly() {
        _monthlyProduct.value = null
    }

    /**
     * This device's store account already bought Pro, as [purchaseToken], from [store]
     */
    fun alreadyBought(purchaseToken: String, store: ProPurchases.Store = ProPurchases.Store.GooglePlay) {
        _purchase.value = ProPurchases.Purchase(purchaseToken, store)
    }

    /** A purchase [restore] finds, or null if the store has none */
    var earlierPurchase: ProPurchases.Purchase? = null

    /** How [restore] goes */
    var restoreResult = StoreRestoreResult.Done

    private val _sponsorProducts = MutableStateFlow<Map<SponsorPlan, ProPurchases.Product>>(emptyMap())
    override val sponsorProducts: StateFlow<Map<SponsorPlan, ProPurchases.Product>> = _sponsorProducts.asStateFlow()

    private val _sponsorPurchase = MutableStateFlow<ProPurchases.SponsorPurchase?>(null)
    override val sponsorPurchase: StateFlow<ProPurchases.SponsorPurchase?> = _sponsorPurchase.asStateFlow()

    private val _sponsorPurchaseStatus = MutableStateFlow(ProPurchases.SponsorPurchaseStatus.None)
    override val sponsorPurchaseStatus: StateFlow<ProPurchases.SponsorPurchaseStatus> = _sponsorPurchaseStatus.asStateFlow()

    /** Whether purchases are paid for in a shop, so they stay pending until [paymentArrives] or [proPaymentArrives] */
    var paysInAShop = false

    /** The sponsorship waiting for [paymentArrives] */
    private var pendingSponsorPurchase: ProPurchases.SponsorPurchase? = null

    /** The store sells sponsoring Pro for everyone, once and yearly */
    fun sellSponsorships() {
        _sponsorProducts.value = mapOf(SponsorPlan.Once to ProPurchases.Product("$500.00"), SponsorPlan.Yearly to ProPurchases.Product("$450.00"))
    }

    /** The payment for the pending sponsorship is made */
    fun paymentArrives() {
        _sponsorPurchaseStatus.value = ProPurchases.SponsorPurchaseStatus.None
        _sponsorPurchase.value = pendingSponsorPurchase
    }

    override fun launchSponsorPurchase(host: UiHost, plan: SponsorPlan, obfuscatedAccountId: String): Boolean {
        if (plan !in _sponsorProducts.value) return false
        _sponsorPurchaseStatus.value = ProPurchases.SponsorPurchaseStatus.None
        val purchase = ProPurchases.SponsorPurchase("sponsor-${nextToken++}", plan)
        when {
            userCancels -> {}
            purchasesFail -> _sponsorPurchaseStatus.value = ProPurchases.SponsorPurchaseStatus.Failed
            paysInAShop -> {
                pendingSponsorPurchase = purchase
                _sponsorPurchaseStatus.value = ProPurchases.SponsorPurchaseStatus.Pending
            }
            else -> _sponsorPurchase.value = purchase
        }
        return true
    }

    /** The backend uses up a one-time purchase when it's linked, which the app's next look at the store sees */
    override suspend fun refreshPurchases() {
        if (_sponsorPurchase.value?.plan == SponsorPlan.Once) _sponsorPurchase.value = null
    }

    override fun start() {}

    override suspend fun restore(): StoreRestoreResult {
        if (restoreResult == StoreRestoreResult.Done) earlierPurchase?.let { _purchase.value = it }
        return restoreResult
    }

    override fun launchPurchase(host: UiHost, obfuscatedAccountId: String, plan: ProPlan): Boolean {
        if ((if (plan == ProPlan.Monthly) _monthlyProduct else _product).value == null) return false
        _purchaseFailed.value = false
        val outcome = when {
            userCancels -> UsageMetrics.Outcome.CANCELLED
            purchasesFail -> {
                _purchaseFailed.value = true
                UsageMetrics.Outcome.ERROR
            }
            else -> {
                obfuscatedAccountIds += obfuscatedAccountId
                val purchase = ProPurchases.Purchase("purchase-${nextToken++}", store, plan)
                if (paysInAShop) pendingPurchase = purchase else _purchase.value = purchase
                if (paysInAShop) UsageMetrics.Outcome.PENDING else UsageMetrics.Outcome.SUCCESS
            }
        }
        _results.trySend(ProPurchases.Result(plan, outcome))
        return true
    }
}
