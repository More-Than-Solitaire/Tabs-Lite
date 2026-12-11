package com.gbros.tabslite.data

import kotlinx.coroutines.flow.MutableStateFlow
import org.kotlincrypto.hash.sha2.SHA256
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
         * The App Store `appAccountToken` for the account whose obfuscated ID (SHA-256 of the uid, as hex,
         * the same as Play's `obfuscatedAccountId`) is [obfuscatedAccountId]: its first 16 bytes as an
         * RFC 9562 UUIDv8 (version and variant bits set), lowercase. The backend's
         * `linkAppStorePurchase` computes the same from the caller's uid to check who bought the
         * transaction.
         */
        fun appAccountToken(obfuscatedAccountId: String): String {
            val bytes = obfuscatedAccountId.take(32).chunked(2).map { it.toInt(16) }.toMutableList()
            require(bytes.size == 16) { "Expected the hex of a SHA-256 hash" }
            bytes[6] = (bytes[6] and 0x0F) or 0x80
            bytes[8] = (bytes[8] and 0x3F) or 0x80
            val hex = bytes.joinToString("") { it.toString(16).padStart(2, '0') }
            return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20, 32)}"
        }

        /**
         * [appAccountToken] for the account [uid]
         */
        fun appAccountTokenForUid(uid: String): String = appAccountToken(SHA256().digest(uid.encodeToByteArray()).toHexString())
    }
}
