package com.gbros.tabslite.data

import kotlinx.coroutines.flow.StateFlow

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

    /** Whether this device has the store at all, even if it can't be reached or doesn't sell Pro now; without it, Pro is bought on the website */
    val isStoreInstalled: Boolean

    /** Null until it loads, or if the store isn't available */
    val product: StateFlow<Product?>

    /** The completed Pro purchase on this device's store account, or null */
    val purchase: StateFlow<Purchase?>

    /** Not set for a cancelled purchase. Cleared when the next one starts. */
    val purchaseFailed: StateFlow<Boolean>

    /** Safe to call more than once */
    fun start()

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

/** How asking the store for earlier purchases went */
enum class StoreRestoreResult {
    /** The store answered; there may be no purchase */
    Done,

    /** The user closed the store's sign-in */
    Cancelled,

    /** The store couldn't be reached */
    Failed,
}
