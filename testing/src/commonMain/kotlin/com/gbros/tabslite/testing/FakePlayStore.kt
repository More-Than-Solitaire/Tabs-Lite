package com.gbros.tabslite.testing

import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.StoreRestoreResult
import com.gbros.tabslite.data.UiHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The device's app store, selling Tabs Lite Pro. The user completes every purchase sheet that's
 * shown, unless [userCancels] or [purchasesFail].
 */
class FakePlayStore : ProPurchases {
    override var isStoreInstalled = true
        private set

    private val _product = MutableStateFlow<ProPurchases.Product?>(ProPurchases.Product(formattedPrice = "$9.99"))
    override val product: StateFlow<ProPurchases.Product?> = _product.asStateFlow()

    private val _purchase = MutableStateFlow<ProPurchases.Purchase?>(null)
    override val purchase: StateFlow<ProPurchases.Purchase?> = _purchase.asStateFlow()

    private val _purchaseFailed = MutableStateFlow(false)
    override val purchaseFailed: StateFlow<Boolean> = _purchaseFailed.asStateFlow()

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
        _product.value = null
    }

    /**
     * The store is on this device, but can't be reached or doesn't sell Pro now
     */
    fun stopSelling() {
        _product.value = null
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

    override fun start() {}

    override suspend fun restore(): StoreRestoreResult {
        if (restoreResult == StoreRestoreResult.Done) earlierPurchase?.let { _purchase.value = it }
        return restoreResult
    }

    override fun launchPurchase(host: UiHost, obfuscatedAccountId: String): Boolean {
        if (_product.value == null) return false
        _purchaseFailed.value = false
        when {
            userCancels -> {}
            purchasesFail -> _purchaseFailed.value = true
            else -> {
                obfuscatedAccountIds += obfuscatedAccountId
                _purchase.value = ProPurchases.Purchase("purchase-${nextToken++}")
            }
        }
        return true
    }
}
