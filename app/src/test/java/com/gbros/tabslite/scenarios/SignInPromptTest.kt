package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.tab.SignInReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The popup that asks a signed out user to sign in for what they just tapped, which is done once they have. */
@RunWith(RobolectricTestRunner::class)
class SignInPromptTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun autoscrollWaitsWhileAskedToSignIn() = app.scenario {
        val tabScreen = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)

        // paused already, so closing the popup doesn't start it
        tabScreen.onRate(5)
        tabScreen.signInPromptClosed()
        assertEquals(true, tabScreen.state.shown().autoscroll.paused)

        tabScreen.onAutoscrollButtonClick()
        tabScreen.onRate(5)
        assertEquals(true, tabScreen.state.shown().autoscroll.paused)
        tabScreen.signInPromptClosed()
        assertEquals(false, tabScreen.state.shown().autoscroll.paused)
    }

    @Test
    fun autoscrollStaysPausedIfTheAppWasLeftWhileAskedToSignIn() = app.scenario {
        val tabScreen = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        tabScreen.onAutoscrollButtonClick()
        tabScreen.onRate(5)
        tabScreen.leaveApp()
        tabScreen.signInPromptClosed()
        assertEquals(true, tabScreen.state.shown().autoscroll.paused)
    }

    @Test
    fun aRatingGivenSignedOutIsSentOnceSignedIn() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)
        val tabScreen = newTabScreen(wonderwall.tabId)

        tabScreen.onRate(5)
        assertEquals(SignInReason.Rate, tabScreen.state.shown().signInFor)
        assertEquals(5, tabScreen.state.shown().myRating)
        assertEquals(3, tabScreen.state.shown().tab?.votes)

        val prompt = newSignInPrompt()
        prompt.signInWithGoogle()
        assertEquals(true, prompt.state.shown().isSignedIn)
        prompt.dismiss()
        tabScreen.signInPromptClosed()

        val state = tabScreen.state.shown()
        assertNull(state.signInFor)
        assertEquals(5, state.myRating)
        assertEquals(4, state.tab?.votes)
        assertEquals(4.25, state.tab!!.rating, 0.0001)
        assertEquals(false, state.askForReview)
    }

    @Test
    fun aFailedSignInWithAppleSaysSoInThePopup() = app.scenario {
        val prompt = newSignInPrompt()

        prompt.failAppleSignIn(code = null)
        assertNull(prompt.state.shown().error)

        prompt.failAppleSignIn(code = "APPLE_1000")
        assertEquals(Message.SignInFailed, prompt.state.shown().error)
    }

    @Test
    fun aRatingSurvivesTheProcessThatAskedToSignIn() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)
        newTabScreen(wonderwall.tabId).onRate(5)
        val prompt = newSignInPrompt()
        prompt.sendEmailLink("player@example.com")
        assertEquals("player@example.com", prompt.state.shown().emailLinkSentTo)
        // closing it to go and read the email isn't changing their mind
        prompt.dismiss()

        restart()
        openEmailSignInLink("player@example.com")

        val tabScreen = newTabScreen(wonderwall.tabId)
        assertEquals(5, tabScreen.state.shown().myRating)
        assertEquals(4, tabScreen.state.shown().tab?.votes)
    }

    @Test
    fun aRatingWaitingForAnEmailedLinkIsntShownAsGiven() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3)
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onRate(5)
        val prompt = newSignInPrompt()
        prompt.sendEmailLink("player@example.com")
        settle()
        prompt.dismiss()
        tabScreen.signInPromptClosed()

        assertNull(tabScreen.state.shown().myRating)
    }

    @Test
    fun closingThePopupDropsTheRating() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3)
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onRate(1)
        newSignInPrompt().dismiss()
        tabScreen.signInPromptClosed()
        assertNull(tabScreen.state.shown().myRating)

        // signing in later, for something else
        signIn("player")
        assertNull(tabScreen.state.shown().myRating)
        assertEquals(3, tabScreen.state.shown().tab?.votes)
    }

    @Test
    fun aRatingIsForgottenIfTheLinkIsntOpenedInTime() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3)
        newTabScreen(wonderwall.tabId).onRate(5)
        val prompt = newSignInPrompt()
        prompt.sendEmailLink("player@example.com")
        settle()
        prompt.dismiss()

        passHours(7)
        signIn("player")

        assertNull(newTabScreen(wonderwall.tabId).state.shown().myRating)
    }

    @Test
    fun aRatingThatCantBeSentAfterSigningInIsReported() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3)
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onRate(5)
        settle()

        backend.failure = FakeTabsBackend.Failure.Offline
        signIn("player")
        tabScreen.signInPromptClosed()

        assertNull(tabScreen.state.shown().myRating)
        assertEquals(Message.RatingFailed, tabScreen.state.shown().userMessage?.message)
    }

    @Test
    fun smartScrollTurnsOnOnceSignedIn() = app.scenario {
        val advanced = newAdvancedSettings()
        advanced.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        assertEquals(true, advanced.state.shown().asksToSignIn)
        assertEquals(AutoscrollMode.Timed, advanced.state.shown().autoscrollMode)

        newSignInPrompt().signInWithGoogle()
        settle()
        advanced.signInPromptClosed()

        assertEquals(false, advanced.state.shown().asksToSignIn)
        assertEquals(AutoscrollMode.FollowChords, advanced.state.shown().autoscrollMode)
    }

    @Test
    fun smartScrollStaysOffIfThePopupIsClosed() = app.scenario {
        val advanced = newAdvancedSettings()
        advanced.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        newSignInPrompt().dismiss()
        advanced.signInPromptClosed()

        signIn("player")

        assertEquals(AutoscrollMode.Timed, advanced.state.shown().autoscrollMode)
    }

    @Test
    fun signingInForAProFeatureBuysNothing() = app.scenario {
        val prompt = newSignInPrompt()
        prompt.signInWithGoogle()

        assertEquals(true, prompt.state.shown().isSignedIn)
        assertEquals(false, prompt.state.shown().isPlus)
        assertEquals(false, prompt.state.shown().isCheckingPro)
        assertEquals(emptyList<String>(), playStore.obfuscatedAccountIds)
    }

    @Test
    fun signingInToAnAccountWithProUnlocksTheFeature() = app.scenario {
        val prompt = newSignInPrompt()
        assertEquals(false, prompt.state.shown().isPlus)

        signInWithPro("subscriber")

        assertEquals(true, prompt.state.shown().isPlus)
    }

    @Test
    fun aFailedSignInSaysSoAndKeepsTheRating() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3)
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onRate(4)
        val prompt = newSignInPrompt()
        // the device has no passkey for Tabs Lite
        prompt.signInWithPasskey()
        assertNotNull(prompt.state.shown().error)
        assertEquals(false, prompt.state.shown().isBusy)

        prompt.signInWithGoogle()
        settle()
        assertEquals(4, tabScreen.state.shown().myRating)
        assertEquals(4, tabScreen.state.shown().tab?.votes)
    }
}

/** Rating and Smart Scroll in the foss edition, which has no accounts to ask for. */
@RunWith(RobolectricTestRunner::class)
class FossSignInPromptTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp(Edition.FOSS)

    @Test
    fun nothingAsksToSignIn() = app.scenario {
        val tabScreen = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        tabScreen.onRate(5)
        assertNull(tabScreen.state.shown().signInFor)
        assertNull(tabScreen.state.shown().myRating)
    }
}
