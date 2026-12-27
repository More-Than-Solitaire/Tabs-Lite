package com.gbros.tabslite.ui.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gbros.tabslite.data.Passkey
import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.data.TvSignInState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import kotlin.time.Instant

/** The account screen's layout */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port")
class AccountScreenTest {
    /** Shows the screen */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun signingInComesBeforePro() {
        show(AccountUiState())

        compose.onNodeWithText("Account").assertIsDisplayed()
        compose.onNodeWithText("Email me a sign-in link").assertIsDisplayed()
        val free = compose.onNodeWithText("Accounts are free").getUnclippedBoundsInRoot()
        val signIn = compose.onNodeWithText("Sign in with Google").getUnclippedBoundsInRoot()
        val pro = compose.onNodeWithText("Tabs Lite Pro").getUnclippedBoundsInRoot()
        assertTrue(free.bottom <= signIn.top)
        assertTrue(signIn.bottom <= pro.top)
    }

    @Test
    fun passkeysAreOnlyOfferedWhereTheDeviceHasThem() {
        var state by mutableStateOf(AccountUiState())
        show { state }
        compose.onNodeWithText("Sign in with a passkey").assertDoesNotExist()

        state = AccountUiState(arePasskeysAvailable = true)
        compose.onNodeWithText("Sign in with a passkey").assertIsDisplayed()

        state = AccountUiState(isSignedIn = true)
        compose.onNodeWithText("Passkeys").assertDoesNotExist()
    }

    @Test
    fun removingAPasskeyAsksFirst() {
        val removed = mutableListOf<String>()
        val laptop = Passkey("laptop", "Laptop", createdAt = Instant.fromEpochMilliseconds(0), lastUsedAt = null)
        compose.setContent {
            AppTheme { PasskeysCard(listOf(laptop), failed = false, enabled = true, onAdd = {}, onRemove = { removed += it }) }
        }

        compose.onNodeWithContentDescription("Remove Laptop").performClick()
        compose.runOnIdle { assertEquals(emptyList<String>(), removed) }
        compose.onNodeWithText("Delete").performClick()
        compose.runOnIdle { assertEquals(listOf("laptop"), removed) }
    }

    @Test
    fun signingInLinksToTheTerms() {
        var state by mutableStateOf(AccountUiState())
        show { state }
        compose.onNodeWithText("Terms of use").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("https://tabslite.com/terms", openedPage()) }

        // finishing with an emailed link is signing in too
        state = AccountUiState(needsEmailToFinishSignIn = true)
        compose.onNodeWithText("Terms of use").assertExists()

        state = AccountUiState(isSignedIn = true)
        compose.onNodeWithText("Terms of use").assertDoesNotExist()
    }

    @Test
    fun aTvSaysWhereTheTermsAre() {
        compose.setContent { AppTheme { TvSignInCard(state = TvSignInState.ShowCode("BCDFGHJK"), onNewCode = {}) } }

        compose.onNodeWithText("tabslite.com/terms", substring = true).assertIsDisplayed()
    }

    @Test
    fun signedInWithoutProSaysTheAccountIsFree() {
        show(AccountUiState(isSignedIn = true, plusPrice = "$7.00"))

        compose.onNodeWithText("You have a free account. Tabs Lite Pro is optional.").assertIsDisplayed()
    }

    @Test
    fun proCanBePaidYearlyOrMonthly() {
        val chosen = mutableListOf<ProPlan>()
        show(onSubscribe = { chosen += it }) { AccountUiState(isSignedIn = true, plusPrice = "$7.00", plusMonthlyPrice = "$1.00") }

        compose.onNodeWithText("Subscribe for $7.00 / year").performScrollTo().performClick()
        compose.onNodeWithText("Subscribe for $1.00 / month").performScrollTo().performClick()

        assertEquals(listOf(ProPlan.Yearly, ProPlan.Monthly), chosen)
    }

    @Test
    fun aPurchaseWaitingForAnAccountAsksToSignInForIt() {
        show(AccountUiState(hasUnlinkedPurchase = true))

        compose.onNodeWithText("This device has a Pro subscription", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Accounts are free").assertDoesNotExist()
    }

    @Test
    fun withoutGooglePlayProIsBoughtOnTheWebsite() {
        show(AccountUiState(isSignedIn = true, offersWebPurchase = true))

        compose.onNodeWithText(WEBSITE_BUTTON).assertExists()
    }

    @Test
    fun anAppThatCantSellProDoesntSayWhereElseToBuyIt() {
        show(AccountUiState(isSignedIn = true, proNotSoldHere = true))

        compose.onNodeWithText("Tabs Lite Pro can't be bought in this app", substring = true).assertExists()
        compose.onNodeWithText("tabslite.com", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Google Play", substring = true).assertDoesNotExist()
    }

    @Test
    fun aMissingPriceDoesntPointToTheWebsite() {
        show(AccountUiState(isSignedIn = true))

        compose.onNodeWithText("Tabs Lite Pro isn't available from Google Play right now", substring = true).assertExists()
        compose.onNodeWithText("tabslite.com", substring = true).assertDoesNotExist()
    }

    @Test
    fun aFailedPurchaseCanBeTriedAgainWithoutPointingToTheWebsite() {
        show(AccountUiState(isSignedIn = true, plusPrice = "$7.00", purchaseFailed = true))

        compose.onNodeWithText("$7.00", substring = true).assertExists()
        compose.onNodeWithText("Couldn't buy Pro through Google Play", substring = true).assertExists()
        compose.onNodeWithText("tabslite.com", substring = true).assertDoesNotExist()
    }

    @Test
    fun signingInGoesBackOnceItsDone() {
        var state by mutableStateOf(AccountUiState())
        var returns = 0
        compose.setContent { CloseWhenSignedIn(state, onSignedIn = { returns++ }) }

        compose.runOnIdle { assertEquals("signed out", 0, returns) }
        state = AccountUiState(isSignedIn = true, isBusy = true)
        compose.runOnIdle { assertEquals("still signing in", 0, returns) }
        state = AccountUiState(isSignedIn = true, signedInHere = true)
        compose.runOnIdle { assertEquals("Signed in", ShadowToast.getTextOfLatestToast()) }
        state = AccountUiState(isSignedIn = true, signedInHere = true, isPlus = true)
        compose.runOnIdle { assertEquals("signed in", 1, returns) }
    }

    @Test
    fun anEmailedLinkGoesBackWithoutASecondMessage() {
        var returns = 0
        compose.setContent { CloseWhenSignedIn(AccountUiState(isSignedIn = true), onSignedIn = { returns++ }) }

        compose.runOnIdle { assertEquals(1, returns) }
        assertNull(ShadowToast.getLatestToast())
    }

    /** The address of the web page opened last, or null */
    private fun openedPage() = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.dataString

    /** Shows the screen with [state] */
    private fun show(state: AccountUiState) = show { state }

    /** Shows the screen with the state [state] returns, as it changes */
    private fun show(onSubscribe: (ProPlan) -> Unit = {}, state: () -> AccountUiState) = compose.setContent {
        AppTheme {
            AccountScreen(
                state = state(),
                isGoogleSignInAvailable = true,
                onNavigateBack = {}, onSubscribe = onSubscribe, onSignInWithGoogle = {}, onSendEmailLink = {}, onFinishEmailSignIn = {},
                onRetryLink = {}, onSignOut = {}, onDeleteAccount = {}, onDismissError = {},
            )
        }
    }

    private companion object {
        /** The button that opens the website to buy Pro */
        const val WEBSITE_BUTTON = "Buy Pro on tabslite.com"
    }
}
