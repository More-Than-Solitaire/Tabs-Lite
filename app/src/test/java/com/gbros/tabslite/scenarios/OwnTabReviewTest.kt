package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.tab.ReviewOutcome
import com.gbros.tabslite.ui.tab.ReviewCardUiState
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The user's own tab after moderators decide on it, or it changed on another device, as the phone's stored copy catches up. */
@RunWith(RobolectricTestRunner::class)
class OwnTabReviewTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Signs Alice in and opens a tab of hers with [status], so it's stored on the phone */
    private fun TestApp.alicesStoredTab(status: String): Tab {
        signIn("alice")
        // another version, stored when the tab first opens: without one, looking for versions would refresh the tab too
        backend.addTab("Wonderwall", version = 2)
        val tab = if (status == Tab.STATUS_PRIVATE) backend.addPrivateTab("Wonderwall", author = "alice") else backend.addTab("Wonderwall", status = status, author = "alice")
        assertEquals(status, newTabScreen(tab.tabId).state.shown().tab?.status)
        return tab
    }

    @Test
    fun anApprovedTabStopsWaitingForReview() = app.scenario {
        val tab = alicesStoredTab(Tab.STATUS_PENDING)

        backend.review(tab.tabId, Tab.STATUS_APPROVED)
        val reopened = newTabScreen(tab.tabId).state.shown()

        assertEquals(Tab.STATUS_APPROVED, reopened.tab?.status)
        assertFalse(reopened.canEditOwn)
        assertTrue(reopened.content.isNotEmpty())
    }

    @Test
    fun aTabDeclinedBeforeModeratorsGaveReasonsCanBeChanged() = app.scenario {
        val tab = alicesStoredTab(Tab.STATUS_PENDING)

        backend.review(tab.tabId, Tab.STATUS_REJECTED)
        val reopened = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Success, reopened.loadingState)
        assertEquals(Tab.STATUS_REJECTED, reopened.tab?.status)
        assertEquals(ReviewCardUiState(ReviewOutcome.TabDeclined, reason = ""), reopened.reviewCard)
        assertTrue(reopened.isOwnTab)
        assertTrue(reopened.canEditOwn)
        assertTrue(reopened.content.isNotEmpty())

        // moderators changed their mind
        backend.review(tab.tabId, Tab.STATUS_APPROVED)
        assertEquals(Tab.STATUS_APPROVED, newTabScreen(tab.tabId).state.shown().tab?.status)
    }

    @Test
    fun changesMadeOnAnotherDeviceShow() = app.scenario {
        val tab = alicesStoredTab(Tab.STATUS_PRIVATE)

        backend.replaceContent(tab.tabId, "[Verse]\nNew words")

        assertEquals("[Verse]\nNew words", newTabScreen(tab.tabId).state.shown().tab?.content)
    }

    @Test
    fun theStoredCopyShowsWhenTheServerCantBeAsked() = app.scenario {
        val tab = alicesStoredTab(Tab.STATUS_PENDING)

        for (failure in listOf(FakeTabsBackend.Failure.Offline, FakeTabsBackend.Failure.Timeout, FakeTabsBackend.Failure.Unexpected)) {
            backend.failure = failure
            val reopened = newTabScreen(tab.tabId).state.shown()
            assertEquals(failure.name, LoadingState.Success, reopened.loadingState)
            assertEquals(failure.name, Tab.STATUS_PENDING, reopened.tab?.status)
        }
    }

    @Test
    fun aPrivateTabTheServerDoesntReturnIsKept() = app.scenario {
        val tab = alicesStoredTab(Tab.STATUS_PRIVATE)

        backend.failure = FakeTabsBackend.Failure.NotFound
        val reopened = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Success, reopened.loadingState)
        assertTrue(reopened.content.isNotEmpty())
    }

    /** A tab submitted from version 4.2.0, which had no accounts, stored on this phone when the app was upgraded */
    private fun TestApp.tabFromOldVersion(): Tab {
        val tab = backend.addTab("Wonderwall", status = Tab.STATUS_PENDING, author = Tab.NO_AUTHOR)
        newTabScreen(tab.tabId).state.shown()  // stores it
        upgradeFromOldVersionWith(listOf(tab.tabId))
        return tab
    }

    @Test
    fun aTabFromAnOldVersionIsTheUsersOnceTheySignIn() = app.scenario {
        val tab = tabFromOldVersion()
        val screen = newTabScreen(tab.tabId)
        assertFalse(screen.state.shown().isOwnTab)

        signIn("alice")

        assertTrue(screen.state.shown().isOwnTab)
        assertTrue(newTabScreen(tab.tabId).state.shown().canEditOwn)
    }

    @Test
    fun whyATabFromAnOldVersionWasDeclinedShowsOnceTheySignIn() = app.scenario {
        val tab = tabFromOldVersion()
        backend.answerTab(tab.tabId, declinedFor = "Please add the chords.")

        signIn("alice")

        val opened = newTabScreen(tab.tabId).state.shown()
        assertEquals(ReviewCardUiState(ReviewOutcome.TabDeclined, reason = "Please add the chords."), opened.reviewCard)
        assertTrue(opened.canEditOwn)
    }

    @Test
    fun aTabFromAnOldVersionGoesOnlyToTheFirstAccount() = app.scenario {
        val tab = tabFromOldVersion()
        signIn("alice")
        signIn(null)

        signIn("bob")

        assertFalse(newTabScreen(tab.tabId).state.shown().isOwnTab)
    }

    @Test
    fun claimingTabsFromAnOldVersionIsTriedAgainAtTheNextSignIn() = app.scenario {
        val tab = tabFromOldVersion()
        backend.failure = FakeTabsBackend.Failure.Offline
        signIn("alice")
        backend.failure = null
        assertFalse(newTabScreen(tab.tabId).state.shown().isOwnTab)

        signIn(null)
        signIn("alice")

        assertTrue(newTabScreen(tab.tabId).state.shown().isOwnTab)
    }

    @Test
    fun aTabWithNoAuthorOpenedLaterIsntClaimed() = app.scenario {
        val tab = backend.addTab("Wonderwall", status = Tab.STATUS_PENDING, author = Tab.NO_AUTHOR)
        newTabScreen(tab.tabId).onFavoriteButtonClick()

        signIn("alice")

        assertFalse(newTabScreen(tab.tabId).state.shown().isOwnTab)
    }
}
