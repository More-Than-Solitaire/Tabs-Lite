package com.gbros.tabslite.ui.account

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The account screen's layout */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port")
class AccountScreenTest {
    /** Shows the screen */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun signingInComesBeforePro() {
        compose.setContent {
            AppTheme {
                AccountScreen(
                    state = AccountUiState(),
                    isGoogleSignInAvailable = true,
                    onNavigateBack = {}, onSubscribe = {}, onSignInWithGoogle = {}, onSendEmailLink = {}, onFinishEmailSignIn = {},
                    onRetryLink = {}, onSignOut = {}, onDeleteAccount = {}, onDismissError = {},
                )
            }
        }

        compose.onNodeWithText("Account").assertIsDisplayed()
        compose.onNodeWithText("Email me a sign-in link").assertIsDisplayed()
        val signIn = compose.onNodeWithText("Sign in with Google").getUnclippedBoundsInRoot()
        val pro = compose.onNodeWithText("Tabs Lite Pro").getUnclippedBoundsInRoot()
        assertTrue(signIn.bottom <= pro.top)
    }
}
