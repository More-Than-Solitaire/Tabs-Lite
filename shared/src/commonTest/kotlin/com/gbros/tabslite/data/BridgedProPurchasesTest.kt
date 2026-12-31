package com.gbros.tabslite.data

import com.gbros.tabslite.data.firebase.NoUiHost
import com.gbros.tabslite.utilities.UsageMetrics.Outcome
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [BridgedProPurchases] */
class BridgedProPurchasesTest {
    /** A [StoreBridge] that keeps the listener it was started with and the last account token and plan a purchase was made with */
    private val store = object : StoreBridge {
        var listener: StoreListener? = null
        var accountToken: String? = null
        var plan: ProPlan? = null

        override fun start(listener: StoreListener) {
            this.listener = listener
        }

        override fun purchase(appAccountToken: String, plan: ProPlan): Boolean {
            this.plan = plan
            accountToken = appAccountToken
            return true
        }

        /** How many times the store was asked for earlier purchases */
        var restores = 0

        override fun restore() {
            restores++
        }
    }
    /** The [BridgedProPurchases] under test, over [store] */
    private val purchases = BridgedProPurchases(store)

    @Test
    fun theStoresReportsBecomeTheProductAndPurchase() {
        purchases.start()
        store.listener!!.onProduct("$8.99")
        store.listener!!.onMonthlyProduct("$0.99")
        store.listener!!.onPurchase("jws")

        assertEquals(ProPurchases.Product("$8.99"), purchases.product.value)
        assertEquals(ProPurchases.Product("$0.99"), purchases.monthlyProduct.value)
        assertEquals(ProPurchases.Purchase("jws", ProPurchases.Store.AppStore), purchases.purchase.value)

        store.listener!!.onPurchase(null)
        assertNull(purchases.purchase.value)
    }

    @Test
    fun aNewPurchaseClearsTheLastFailure() {
        purchases.start()
        store.listener!!.onPurchaseFailed()
        assertTrue(purchases.purchaseFailed.value)

        purchases.launchPurchase(NoUiHost, "ab".repeat(32), ProPlan.Monthly)

        assertFalse(purchases.purchaseFailed.value)
        assertEquals("abababab-abab-8bab-abab-abababababab", store.accountToken)
        assertEquals(ProPlan.Monthly, store.plan)
    }

    @Test
    fun everyPurchasesResultIsReportedWithItsPlan() = runTest {
        purchases.start()
        purchases.launchPurchase(NoUiHost, "ab".repeat(32), ProPlan.Monthly)
        store.listener!!.onPurchaseFinished(Outcome.CANCELLED)
        purchases.launchPurchase(NoUiHost, "ab".repeat(32), ProPlan.Yearly)
        store.listener!!.onPurchaseFailed()

        assertEquals(
            listOf(ProPurchases.Result(ProPlan.Monthly, Outcome.CANCELLED), ProPurchases.Result(ProPlan.Yearly, Outcome.ERROR)),
            purchases.results.take(2).toList(),
        )
    }

    @Test
    fun restoringWaitsForTheStoresAnswer() = runTest {
        purchases.start()
        val first = async { purchases.restore() }
        val second = async { purchases.restore() }
        testScheduler.runCurrent()
        assertEquals(1, store.restores)

        store.listener!!.onPurchase("jws")
        store.listener!!.onRestoreFinished(StoreRestoreResult.Done)

        assertEquals(StoreRestoreResult.Done, first.await())
        assertEquals(StoreRestoreResult.Done, second.await())
        assertEquals("jws", purchases.purchase.value?.purchaseToken)
    }

    @Test
    fun appAccountTokenIsAUuidV8OfTheUidsHash() {
        assertEquals("a856e8d8-d0ec-8e0a-b4c0-35b01f6f5595", BridgedProPurchases.appAccountTokenForUid("test-uid"))
        assertEquals("bb82030d-bc2b-8aba-b2a9-0bf2e207a84a", BridgedProPurchases.appAccountTokenForUid("u1"))
    }
}
