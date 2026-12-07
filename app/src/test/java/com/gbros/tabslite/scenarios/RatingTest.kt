package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RatingTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun signedOutUsersCantRate() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)

        val tabScreen = newTabScreen(wonderwall.tabId)
        assertEquals(false, tabScreen.canRate.shown())

        tabScreen.rate(5)
        assertNull(tabScreen.myRating.shown())
        assertEquals(3, tabScreen.votes.shown())
    }

    @Test
    fun aFreeUserCanRateATab() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)
        signIn("free-user")

        val tabScreen = newTabScreen(wonderwall.tabId)
        assertEquals(true, tabScreen.canRate.shown())
        assertNull(tabScreen.myRating.shown())

        tabScreen.rate(2)

        assertEquals(2, tabScreen.myRating.shown())
        assertEquals(4, tabScreen.votes.shown())
        assertEquals(3.5, tabScreen.rating.shown()!!, 0.0001)  // (4.0 * 3 + 2) / 4
    }

    @Test
    fun reratingChangesTheRatingWithoutAddingAVote() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.rate(2)
        settle()

        tabScreen.rate(5)

        assertEquals(5, tabScreen.myRating.shown())
        assertEquals(4, tabScreen.votes.shown())
        assertEquals(4.25, tabScreen.rating.shown()!!, 0.0001)  // (3.5 * 4 - 2 + 5) / 4
    }

    @Test
    fun theUsersRatingIsShownWhenTheyOpenTheTabAgain() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signIn("free-user")
        newTabScreen(wonderwall.tabId).rate(4)
        settle()

        assertEquals(4, newTabScreen(wonderwall.tabId).myRating.shown())

        // and not to someone else
        signIn("someone-else")
        assertNull(newTabScreen(wonderwall.tabId).myRating.shown())
    }

    @Test
    fun aFailedRatingIsUndoneAndReported() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId)

        backend.failure = FakeTabsBackend.Failure.Offline
        tabScreen.rate(1)

        assertNull(tabScreen.myRating.shown())
        assertEquals(3, tabScreen.votes.shown())
        assertNotNull(tabScreen.userMessage.shown())
    }
}
