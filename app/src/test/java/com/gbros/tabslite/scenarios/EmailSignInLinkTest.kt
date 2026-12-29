package com.gbros.tabslite.scenarios

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * An email sign-in link opened on a device that didn't request it, so the account screen opens to
 * ask for the address it was sent to
 */
@RunWith(RobolectricTestRunner::class)
class EmailSignInLinkTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun theLinkOpensTheAccountScreenToAskForTheAddress() = app.scenario {
        assertEquals(AccountRepository.EmailLinkResult.NeedsEmail, openEmailSignInLink("player@example.com"))

        assertTrue(startActivity())
        val state = newAccountScreen().state.shown()
        assertTrue(state.needsEmailToFinishSignIn)
    }

    @Test
    fun enteringTheAddressSignsIn() = app.scenario {
        openEmailSignInLink("player@example.com")
        startActivity()
        val screen = newAccountScreen()

        screen.finishEmailSignIn("player@example.com")

        val state = screen.state.shown()
        assertTrue(state.isSignedIn)
        assertFalse(state.needsEmailToFinishSignIn)
        assertNull(state.error)
    }

    @Test
    fun rotatingTheAccountScreenStillAsksForTheAddress() = app.scenario {
        openEmailSignInLink("player@example.com")
        startActivity()
        val screen = newAccountScreen()

        // the activity is recreated with the account screen (and its ViewModel) still open
        assertFalse(startActivity(accountScreenOpen = true))
        leaveAndReturn(screen)

        assertTrue(screen.state.shown().needsEmailToFinishSignIn)
    }

    @Test
    fun backingOutOfTheAccountScreenDoesntOpenItAgain() = app.scenario {
        openEmailSignInLink("player@example.com")
        assertTrue(startActivity())
        close(newAccountScreen())

        // rotating or changing the theme recreates the activity
        assertFalse(startActivity())
        assertFalse(startActivity())

        // opening the account screen later doesn't ask for the dismissed link's address
        assertFalse(newAccountScreen().state.shown().needsEmailToFinishSignIn)
    }

    @Test
    fun signingInWithGoogleInsteadDismissesTheLink() = app.scenario {
        googleAccounts.account = "player@example.com"
        openEmailSignInLink("player@example.com")
        startActivity()
        val screen = newAccountScreen()

        screen.signInWithGoogle()

        val state = screen.state.shown()
        assertTrue(state.isSignedIn)
        assertFalse(state.needsEmailToFinishSignIn)
        assertFalse(startActivity())
    }

    @Test
    fun signingInElsewhereBeforeTheScreenOpensDismissesTheLink() = app.scenario {
        openEmailSignInLink("player@example.com")

        signIn("someone")

        assertFalse(startActivity())
    }

    @Test
    fun aSecondLinkOpensTheAccountScreenAgain() = app.scenario {
        openEmailSignInLink("player@example.com")
        startActivity()
        close(newAccountScreen())

        openEmailSignInLink("player@example.com")

        assertTrue(startActivity())
        assertTrue(newAccountScreen().state.shown().needsEmailToFinishSignIn)
    }

    @Test
    fun aLinkForAnotherAddressThanTheRememberedOneAsksForIt() = app.scenario {
        val first = newAccountScreen()
        first.sendEmailLink("mistyped@example.com")  // and never used
        settle()
        close(first)

        assertEquals(AccountRepository.EmailLinkResult.NeedsEmail, openEmailSignInLink("player@example.com"))

        startActivity()
        val screen = newAccountScreen()
        screen.finishEmailSignIn("player@example.com")
        assertTrue(screen.state.shown().isSignedIn)
    }

    @Test
    fun anExpiredLinkSaysSoInsteadOfAskingForTheAddress() = app.scenario {
        newAccountScreen().sendEmailLink("player@example.com")
        settle()
        accountServer.linksExpired = true

        assertEquals(AccountRepository.EmailLinkResult.Failed(Message.SignInLinkExpired), openEmailSignInLink("player@example.com"))
    }

    @Test
    fun finishingWithAnotherAddressSaysTheLinkWasSentElsewhere() = app.scenario {
        openEmailSignInLink("player@example.com")
        val screen = newAccountScreen()

        screen.finishEmailSignIn("someone-else@example.com")

        assertEquals(Message.SignInLinkOtherAddress, screen.state.shown().error)
    }

    @Test
    fun aLinkThatCouldntBeEmailedSaysWhy() = app.scenario {
        val screen = newAccountScreen()
        val failures = mapOf(
            AccountAuth.InvalidEmailException() to Message.EmailInvalid,
            AccountAuth.TooManyAttemptsException() to Message.TooManyAttempts,
            NoInternetException() to Message.SharingNoInternet,
            IllegalStateException("An internal error has occurred") to Message.SignInEmailFailed,
        )
        for ((failure, message) in failures) {
            accountServer.emailFailure = failure
            screen.sendEmailLink("player@example.com")
            assertEquals(message, screen.state.shown().error)
        }
    }
}
