package com.gbros.tabslite.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Never grants anything itself: whether an account has Pro is decided by the backend once
 * [AccountRepository] links the purchase to the signed in account.
 */
interface ProPurchases {
    /** The Pro subscription's store listing; [formattedPrice] is its localized price */
    data class Product(val formattedPrice: String?)

    /** [purchaseToken] is Play's purchase token, or the App Store's signed transaction (JWS) */
    data class Purchase(val purchaseToken: String, val store: Store = Store.GooglePlay)

    /** Which store a purchase was made in, which decides the backend function that links it */
    enum class Store {
        GooglePlay,
        AppStore,
    }

    /** Whether this build has a store to sell Pro in; one that doesn't may not point to other ways to pay (Amazon's and Apple's rules) */
    val sellsPro: Boolean get() = true

    /** Whether this device has the store at all, even if it can't be reached or doesn't sell Pro now; without it, Pro is bought on the website if [sellsPro] */
    val isStoreInstalled: Boolean

    /** Null until it loads, or if the store isn't available */
    val product: StateFlow<Product?>

    /** The completed Pro purchase on this device's store account, or null */
    val purchase: StateFlow<Purchase?>

    /** Not set for a cancelled purchase. Cleared when the next one starts. */
    val purchaseFailed: StateFlow<Boolean>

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
     * account that bought it. Returns false if the purchase sheet couldn't be shown.
     */
    fun launchPurchase(host: UiHost, obfuscatedAccountId: String): Boolean

    /**
     * Asks the store again for this store account's purchases, which [purchase] then has. Google Play keeps
     * [purchase] current by itself, so only the App Store does anything here.
     */
    suspend fun restore(): StoreRestoreResult = StoreRestoreResult.Done
}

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
