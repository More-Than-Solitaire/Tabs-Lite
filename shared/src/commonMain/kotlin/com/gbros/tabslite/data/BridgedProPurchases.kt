package com.gbros.tabslite.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What a [StoreBridge] reports, whenever it changes
 */
interface StoreListener {
    /**
     * @param formattedPrice The Pro subscription's localized price, or null if the store doesn't
     * have it
     */
    fun onProduct(formattedPrice: String?)

    /**
     * @param signedTransaction The current Pro subscription's transaction as the store signed it, or
     * null if this store account has none
     */
    fun onPurchase(signedTransaction: String?)

    /**
     * The purchase the user started failed (not cancelled)
     */
    fun onPurchaseFailed()
}

/**
 * The platform's app store (StoreKit 2 on iOS), as callbacks Swift can implement
 */
interface StoreBridge {
    /**
     * Load the product and the current subscription, and keep reporting changes to [listener]
     * (renewals, refunds, purchases made on other devices)
     */
    fun start(listener: StoreListener)

    /**
     * Show the store's purchase sheet for Pro
     *
     * @param appAccountToken the account's ID for the store (a UUID), attached to the transaction so
     * the backend can check who bought it
     * @return false if it couldn't be shown
     */
    fun purchase(appAccountToken: String): Boolean
}

/**
 * [ProPurchases] over [StoreBridge]: the iOS app's App Store subscription. Like Play Billing on
 * Android, it never grants Pro itself; [AccountRepository] links the purchase to the account
 * through the backend (`linkAppStorePurchase`), whose entitlement is what unlocks Pro.
 */
class BridgedProPurchases(private val bridge: StoreBridge) : ProPurchases {
    private val _product = MutableStateFlow<ProPurchases.Product?>(null)
    private val _purchase = MutableStateFlow<ProPurchases.Purchase?>(null)
    private val _purchaseFailed = MutableStateFlow(false)
    private var started = false

    override val product: StateFlow<ProPurchases.Product?> = _product.asStateFlow()
    override val purchase: StateFlow<ProPurchases.Purchase?> = _purchase.asStateFlow()
    override val purchaseFailed: StateFlow<Boolean> = _purchaseFailed.asStateFlow()

    override fun start() {
        if (started) return
        started = true
        bridge.start(
            object : StoreListener {
                override fun onProduct(formattedPrice: String?) {
                    _product.value = formattedPrice?.let { ProPurchases.Product(it) }
                }

                override fun onPurchase(signedTransaction: String?) {
                    _purchase.value = signedTransaction?.let { ProPurchases.Purchase(it, ProPurchases.Store.AppStore) }
                }

                override fun onPurchaseFailed() {
                    _purchaseFailed.value = true
                }
            },
        )
    }

    override fun launchPurchase(host: UiHost, obfuscatedAccountId: String): Boolean {
        _purchaseFailed.value = false
        return bridge.purchase(appAccountToken(obfuscatedAccountId))
    }

    companion object {
        /**
         * The App Store's `appAccountToken` for an account: the first 16 bytes of its obfuscated ID
         * (SHA-256 of the uid, as hex) as a UUID. The backend computes the same to check a
         * transaction belongs to the account linking it.
         */
        fun appAccountToken(obfuscatedAccountId: String): String {
            val hex = obfuscatedAccountId.lowercase().take(32).padEnd(32, '0')
            return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20, 32)}"
        }
    }
}
