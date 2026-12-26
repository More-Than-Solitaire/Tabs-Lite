package com.gbros.tabslite.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.kotlincrypto.hash.sha2.SHA256
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What a [StoreBridge] reports to [BridgedProPurchases] */
interface StoreListener {
    /** The yearly subscription's price. Null if the store doesn't have it */
    fun onProduct(formattedPrice: String?)

    /** The monthly subscription's price. Null if the store doesn't have it */
    fun onMonthlyProduct(formattedPrice: String?)

    /** Null if this store account has none */
    fun onPurchase(signedTransaction: String?)

    /** Not called for a cancelled purchase */
    fun onPurchaseFailed()

    /** Answers [StoreBridge.restore], after [onPurchase] has reported what the store has */
    fun onRestoreFinished(result: StoreRestoreResult)
}

/** The platform's app store, as callbacks Swift implements */
interface StoreBridge {
    /** Keep reporting changes to [listener] (renewals, refunds, purchases made on other devices) */
    fun start(listener: StoreListener)

    /**
     * [appAccountToken] is attached to the transaction so the backend can check who bought it.
     * Returns false if the purchase sheet couldn't be shown.
     */
    fun purchase(appAccountToken: String, plan: ProPlan): Boolean

    /** Asks the store again for this store account's purchases, then calls [StoreListener.onRestoreFinished] */
    fun restore()
}

/**
 * Never grants Pro itself; [AccountRepository] links the purchase to the account through the
 * backend, whose entitlement is what unlocks Pro.
 */
class BridgedProPurchases(private val bridge: StoreBridge) : ProPurchases {
    /** Backs [product] */
    private val _product = MutableStateFlow<ProPurchases.Product?>(null)
    /** Backs [monthlyProduct] */
    private val _monthlyProduct = MutableStateFlow<ProPurchases.Product?>(null)
    /** Backs [purchase] */
    private val _purchase = MutableStateFlow<ProPurchases.Purchase?>(null)
    /** Backs [purchaseFailed] */
    private val _purchaseFailed = MutableStateFlow(false)
    /** Whether [start] has run */
    private var started = false
    /** Completed when the store answers the restore under way, or null if there's none */
    private var restoring: CompletableDeferred<StoreRestoreResult>? = null

    // every iPhone has the App Store
    override val isStoreInstalled: Boolean = true
    override val product: StateFlow<ProPurchases.Product?> = _product.asStateFlow()
    override val monthlyProduct: StateFlow<ProPurchases.Product?> = _monthlyProduct.asStateFlow()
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

                override fun onMonthlyProduct(formattedPrice: String?) {
                    _monthlyProduct.value = formattedPrice?.let { ProPurchases.Product(it) }
                }

                override fun onPurchase(signedTransaction: String?) {
                    _purchase.value = signedTransaction?.let { ProPurchases.Purchase(it, ProPurchases.Store.AppStore) }
                }

                override fun onPurchaseFailed() {
                    _purchaseFailed.value = true
                }

                override fun onRestoreFinished(result: StoreRestoreResult) {
                    restoring?.complete(result)
                    restoring = null
                }
            },
        )
    }

    override fun launchPurchase(host: UiHost, obfuscatedAccountId: String, plan: ProPlan): Boolean {
        _purchaseFailed.value = false
        return bridge.purchase(appAccountToken(obfuscatedAccountId), plan)
    }

    override suspend fun restore(): StoreRestoreResult {
        // a second request while the store's sign-in is open waits for the first one's answer
        restoring?.let { return it.await() }
        val answer = CompletableDeferred<StoreRestoreResult>()
        restoring = answer
        bridge.restore()
        return answer.await()
    }

    companion object {
        /**
         * The backend's `linkAppStorePurchase` computes the same from the caller's uid to check who
         * bought the transaction.
         */
        fun appAccountToken(obfuscatedAccountId: String): String {
            val bytes = obfuscatedAccountId.take(32).chunked(2).map { it.toInt(16) }.toMutableList()
            require(bytes.size == 16) { "Expected the hex of a SHA-256 hash" }
            bytes[6] = (bytes[6] and 0x0F) or 0x80
            bytes[8] = (bytes[8] and 0x3F) or 0x80
            val hex = bytes.joinToString("") { it.toString(16).padStart(2, '0') }
            return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20, 32)}"
        }

        /** [appAccountToken] for the account [uid] */
        fun appAccountTokenForUid(uid: String): String = appAccountToken(SHA256().digest(uid.encodeToByteArray()).toHexString())
    }
}
