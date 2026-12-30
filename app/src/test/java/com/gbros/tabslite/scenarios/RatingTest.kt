package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Rating tabs: who can, and how a rating changes the tab's votes and average. */
@RunWith(RobolectricTestRunner::class)
class RatingTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun aSignedOutRatingIsntSentWithoutAnAccount() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)

        val tabScreen = newTabScreen(wonderwall.tabId)
        assertEquals(false, tabScreen.state.shown().canRate)

        tabScreen.onRate(5)
        newSignInPrompt().dismiss()
        tabScreen.signInPromptClosed()
        assertNull(tabScreen.state.shown().myRating)
        assertEquals(3, tabScreen.state.shown().tab?.votes)
    }

    @Test
    fun aFreeUserCanRateATab() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)
        signIn("free-user")

        val tabScreen = newTabScreen(wonderwall.tabId)
        assertEquals(true, tabScreen.state.shown().canRate)
        assertNull(tabScreen.state.shown().myRating)

        tabScreen.onRate(2)

        assertEquals(2, tabScreen.state.shown().myRating)
        assertEquals(4, tabScreen.state.shown().tab?.votes)
        assertEquals(3.5, tabScreen.state.shown().tab!!.rating, 0.0001)  // (4.0 * 3 + 2) / 4
    }

    @Test
    fun reratingChangesTheRatingWithoutAddingAVote() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onRate(2)
        settle()

        tabScreen.onRate(5)

        assertEquals(5, tabScreen.state.shown().myRating)
        assertEquals(4, tabScreen.state.shown().tab?.votes)
        assertEquals(4.25, tabScreen.state.shown().tab!!.rating, 0.0001)  // (3.5 * 4 - 2 + 5) / 4
    }

    @Test
    fun theFirstFiveStarRatingAsksForAPlayReviewOncePerAccount() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId)

        tabScreen.onRate(4)
        settle()
        assertEquals(false, tabScreen.state.shown().askForReview)

        tabScreen.onRate(5)
        settle()
        assertEquals(true, tabScreen.state.shown().askForReview)
        tabScreen.showReviewSheet()
        assertEquals(false, tabScreen.state.shown().askForReview)

        val creepScreen = newTabScreen(creep.tabId)
        creepScreen.onRate(5)
        settle()
        assertEquals(false, creepScreen.state.shown().askForReview)

        // another account gets its own
        signIn("someone-else")
        val theirScreen = newTabScreen(creep.tabId)
        theirScreen.onRate(5)
        settle()
        assertEquals(true, theirScreen.state.shown().askForReview)
    }

    @Test
    fun theUsersRatingIsShownWhenTheyOpenTheTabAgain() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signIn("free-user")
        newTabScreen(wonderwall.tabId).onRate(4)
        settle()

        assertEquals(4, newTabScreen(wonderwall.tabId).state.shown().myRating)

        // and not to someone else
        signIn("someone-else")
        assertNull(newTabScreen(wonderwall.tabId).state.shown().myRating)
    }

    @Test
    fun aFailedRatingIsUndoneAndReported() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId)

        backend.failure = FakeTabsBackend.Failure.Offline
        tabScreen.onRate(1)

        assertNull(tabScreen.state.shown().myRating)
        assertEquals(3, tabScreen.state.shown().tab?.votes)
        assertEquals(Message.RatingFailed, tabScreen.state.shown().userMessage?.message)
    }
}
