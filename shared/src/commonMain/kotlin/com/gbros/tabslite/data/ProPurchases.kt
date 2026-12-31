package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow

/** How often Tabs Lite Pro is paid for; [playProductId] is its Google Play subscription, which the backend has to accept */
enum class ProPlan(val playProductId: String) {
    /** Renews every year */
    Yearly("tabslite_plus_yearly"),

    /** Renews every month. A product of its own, as versions that only know the yearly one would show its price as "a year". */
    Monthly("tabslite_plus_monthly"),
    ;

    companion object {
        /** Null for another product's ID */
        fun fromPlayProductId(productId: String): ProPlan? = entries.firstOrNull { it.playProductId == productId }
    }
}

/**
 * Never grants anything itself: whether an account has Pro is decided by the backend once
 * [AccountRepository] links the purchase to the signed in account.
 */
interface ProPurchases {
    /** The Pro subscription's store listing; [formattedPrice] is its localized price */
    data class Product(val formattedPrice: String?)

    /** [purchaseToken] is Play's purchase token, or the App Store's signed transaction (JWS), whose [plan] only the transaction says */
    data class Purchase(val purchaseToken: String, val store: Store = Store.GooglePlay, val plan: ProPlan = ProPlan.Yearly)

    /** Which store a purchase was made in, which decides the backend function that links it */
    enum class Store {
        GooglePlay,
        AppStore,
    }

    /** Whether this build has a store to sell Pro in; one that doesn't may not point to other ways to pay (Amazon's and Apple's rules) */
    val sellsPro: Boolean get() = true

    /** Whether this device has the store at all, even if it can't be reached or doesn't sell Pro now; without it, Pro is bought on the website if [sellsPro] */
    val isStoreInstalled: Boolean

    /** Pro paid yearly; null until it loads, or if the store isn't available */
    val product: StateFlow<Product?>

    /** Pro paid monthly; null until it loads, or if the store doesn't sell it */
    val monthlyProduct: StateFlow<Product?> get() = NO_MONTHLY_PRODUCT

    /** The completed Pro purchase on this device's store account, or null */
    val purchase: StateFlow<Purchase?>

    /** Not set for a cancelled purchase. Cleared when the next one starts. */
    val purchaseFailed: StateFlow<Boolean>

    /** How a Pro purchase went, as the store said when its sheet closed, or later for a pending one */
    data class Result(val plan: ProPlan, val outcome: UsageMetrics.Outcome)

    /** Each Pro purchase's [Result] once, for the usage metrics; collect it only once */
    val results: Flow<Result> get() = emptyFlow()

    /** Ways to sponsor Pro for everyone in this store, with their prices; empty until they load, or if it doesn't sell any */
    val sponsorProducts: StateFlow<Map<SponsorPlan, Product>> get() = NO_SPONSOR_PRODUCTS

    /** A completed sponsorship purchase the store still lists, or null: a one-time one until the backend has it, a yearly one while it renews */
    val sponsorPurchase: StateFlow<SponsorPurchase?> get() = NO_SPONSOR_PURCHASE

    /** How the last sponsorship purchase went */
    val sponsorPurchaseStatus: StateFlow<SponsorPurchaseStatus> get() = NO_SPONSOR_PURCHASE_STATUS

    /** A completed purchase of [plan]; [purchaseToken] is Play's */
    data class SponsorPurchase(val purchaseToken: String, val plan: SponsorPlan)

    /** How a sponsorship purchase went; nothing for a cancelled one */
    enum class SponsorPurchaseStatus {
        /** None was made, or it completed or was cancelled */
        None,

        /** The store waits for the payment, such as cash paid in a shop */
        Pending,

        /** It failed. Cleared when the next one starts. */
        Failed,
    }

    /** Safe to call more than once */
    fun start()

    /** As [launchPurchase], for sponsoring Pro for everyone with [plan] */
    fun launchSponsorPurchase(host: UiHost, plan: SponsorPlan, obfuscatedAccountId: String): Boolean = false

    /** Loads [sponsorPurchase] again, after the backend has used up a one-time purchase */
    suspend fun refreshPurchases() = Unit

    /**
     * [obfuscatedAccountId] is attached to the purchase so the backend can check it's linked to the
     * account that bought it. Returns false if the purchase sheet couldn't be shown, or the store doesn't sell [plan].
     */
    fun launchPurchase(host: UiHost, obfuscatedAccountId: String, plan: ProPlan): Boolean

    /**
     * Asks the store again for this store account's purchases, which [purchase] then has. Google Play keeps
     * [purchase] current by itself, so only the App Store does anything here.
     */
    suspend fun restore(): StoreRestoreResult = StoreRestoreResult.Done
}

/** [ProPurchases.monthlyProduct] of a store that only sells Pro yearly */
private val NO_MONTHLY_PRODUCT = MutableStateFlow<ProPurchases.Product?>(null).asStateFlow()

/** [ProPurchases.sponsorProducts] of a store that doesn't sell sponsorships */
private val NO_SPONSOR_PRODUCTS = MutableStateFlow<Map<SponsorPlan, ProPurchases.Product>>(emptyMap()).asStateFlow()

/** [ProPurchases.sponsorPurchase] of a store that doesn't sell sponsorships */
private val NO_SPONSOR_PURCHASE = MutableStateFlow<ProPurchases.SponsorPurchase?>(null).asStateFlow()

/** [ProPurchases.sponsorPurchaseStatus] of a store that doesn't sell sponsorships */
private val NO_SPONSOR_PURCHASE_STATUS = MutableStateFlow(ProPurchases.SponsorPurchaseStatus.None).asStateFlow()

/** How asking the store for earlier purchases went */
enum class StoreRestoreResult {
    /** The store answered; there may be no purchase */
    Done,

    /** The user closed the store's sign-in */
    Cancelled,

    /** The store couldn't be reached */
    Failed,
}
