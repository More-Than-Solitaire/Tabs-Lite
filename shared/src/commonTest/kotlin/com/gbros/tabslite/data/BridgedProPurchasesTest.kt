package com.gbros.tabslite.data

import com.gbros.tabslite.data.firebase.NoUiHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [BridgedProPurchases] */
class BridgedProPurchasesTest {
    /** A [StoreBridge] that keeps the listener it was started with and the last account token a purchase was made with */
    private val store = object : StoreBridge {
        var listener: StoreListener? = null
        var accountToken: String? = null

        override fun start(listener: StoreListener) {
            this.listener = listener
        }

        override fun purchase(appAccountToken: String): Boolean {
            accountToken = appAccountToken
            return true
        }
    }
    /** The [BridgedProPurchases] under test, over [store] */
    private val purchases = BridgedProPurchases(store)

    @Test
    fun theStoresReportsBecomeTheProductAndPurchase() {
        purchases.start()
        store.listener!!.onProduct("$8.99")
        store.listener!!.onPurchase("jws")

        assertEquals(ProPurchases.Product("$8.99"), purchases.product.value)
        assertEquals(ProPurchases.Purchase("jws", ProPurchases.Store.AppStore), purchases.purchase.value)

        store.listener!!.onPurchase(null)
        assertNull(purchases.purchase.value)
    }

    @Test
    fun aNewPurchaseClearsTheLastFailure() {
        purchases.start()
        store.listener!!.onPurchaseFailed()
        assertTrue(purchases.purchaseFailed.value)

        purchases.launchPurchase(NoUiHost, "ab".repeat(32))

        assertFalse(purchases.purchaseFailed.value)
        assertEquals("abababab-abab-8bab-abab-abababababab", store.accountToken)
    }

    @Test
    fun appAccountTokenIsAUuidV8OfTheUidsHash() {
        assertEquals("a856e8d8-d0ec-8e0a-b4c0-35b01f6f5595", BridgedProPurchases.appAccountTokenForUid("test-uid"))
        assertEquals("bb82030d-bc2b-8aba-b2a9-0bf2e207a84a", BridgedProPurchases.appAccountTokenForUid("u1"))
    }
}
