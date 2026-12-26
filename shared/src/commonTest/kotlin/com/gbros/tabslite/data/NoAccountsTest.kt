package com.gbros.tabslite.data

import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.firebase.NoUiHost
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of the services of an edition without accounts ([NoAccountAuth], [NoProPurchases] and the like) and of [Edition]'s flags */
class NoAccountsTest {
    @Test
    fun nobodyIsEverSignedInOrPro() = runTest {
        assertNull(NoAccountAuth.currentUser.value)
        assertFalse(NoAccountAuth.isSignInWithEmailLink("https://tabslite.com/sign-in/?oobCode=abc"))
        assertFalse(NoGoogleSignIn.isAvailable)
        assertEquals(EntitlementSource.Update.Loaded(null), NoEntitlements.observe("alice").first())
    }

    @Test
    fun proCantBeBought() {
        NoProPurchases.start()
        assertFalse(NoProPurchases.sellsPro)
        assertNull(NoProPurchases.product.value)
        assertNull(NoProPurchases.purchase.value)
        assertFalse(NoProPurchases.purchaseFailed.value)
        assertFalse(NoProPurchases.launchPurchase(NoUiHost, "account", ProPlan.Yearly))
    }

    @Test
    fun callsThatNeedAnAccountSayAccountsArentAvailable() = runTest {
        assertFailsWith<AccountsUnavailableException> { NoAccountAuth.signInWithGoogleIdToken("token") }
        assertFailsWith<AccountsUnavailableException> { NoAccountAuth.sendSignInLinkToEmail("someone@example.com", "https://tabslite.com") }
        assertFailsWith<AccountsUnavailableException> { NoGoogleSignIn.requestIdToken(NoUiHost) }
        assertFailsWith<AccountsUnavailableException> { NoAccountFunctions.linkPlayPurchase("token", "product") }
        assertFailsWith<AccountsUnavailableException> { NoAccountFunctions.deleteAccount() }
    }

    @Test
    fun eachEditionHasItsOwnFeatures() {
        assertTrue(Edition.FULL.accountsAvailable)
        assertTrue(Edition.FULL.proAvailable)
        assertTrue(Edition.FULL.errorReporting)
        assertTrue(Edition.FREE.accountsAvailable)
        assertFalse(Edition.FREE.proAvailable)
        assertTrue(Edition.FREE.errorReporting)
        assertFalse(Edition.FOSS.accountsAvailable)
        assertFalse(Edition.FOSS.proAvailable)
        assertFalse(Edition.FOSS.errorReporting)
    }
}
