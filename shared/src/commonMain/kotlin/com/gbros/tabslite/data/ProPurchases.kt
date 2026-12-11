package com.gbros.tabslite.data

import kotlinx.coroutines.flow.StateFlow

/**
 * Buying the Tabs Lite Pro subscription from the device's app store. On Android it's Google Play
 * Billing ([com.gbros.tabslite.platform.PlayBillingPurchases]).
 *
 * The store only says that this device bought the subscription. Whether an account has Pro is
 * decided by the backend once [AccountRepository] links the purchase to the signed in account, so
 * this never grants anything itself. Where the store isn't available (for example a build from
 * GitHub, or a device without Google Play), [product] stays null and Pro can't be bought here.
 */
interface ProPurchases {
    /**
     * The Pro subscription's store listing
     *
     * @property formattedPrice Its localized yearly price
     */
    data class Product(val formattedPrice: String?)

    /**
     * A completed Pro purchase
     *
     * @property purchaseToken What the backend verifies the purchase with: Play's purchase token, or the
     * App Store's signed transaction (JWS)
     * @property store Which store it was bought from, which decides the backend function that links it
     */
    data class Purchase(val purchaseToken: String, val store: Store = Store.GooglePlay)

    enum class Store {
        GooglePlay,
        AppStore,
    }

    /**
     * The Pro subscription's listing. Null until it loads, or if the store isn't available.
     */
    val product: StateFlow<Product?>

    /**
     * The completed Pro purchase on this device's store account, if any
     */
    val purchase: StateFlow<Purchase?>

    /**
     * Whether the last purchase failed (not cancelled). Cleared when the next one starts.
     */
    val purchaseFailed: StateFlow<Boolean>

    /**
     * Connect to the store and load the product and any existing purchase. Safe to call more than
     * once.
     */
    fun start()

    /**
     * Show the store's purchase sheet for Pro over [host]
     *
     * @param obfuscatedAccountId A one-way hash of the signed in account's ID, attached to the
     * purchase so the backend can check it's linked to the account that bought it
     * @return false if it couldn't be shown
     */
    fun launchPurchase(host: UiHost, obfuscatedAccountId: String): Boolean
}
