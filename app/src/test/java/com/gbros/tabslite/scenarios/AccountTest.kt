package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun aFreshInstallOffersSigningIn() = app.scenario {
        val state = newAccountScreen().state.shown()

        assertFalse(state.isSignedIn)
        assertFalse(state.isPlus)
        assertFalse(state.isBusy)
        assertFalse(state.needsEmailToFinishSignIn)
        assertFalse(state.hasUnlinkedPurchase)
        assertNull(state.errorMessage)
        assertEquals(AccountRepository.LinkState.Idle, state.linkState)
    }
}
