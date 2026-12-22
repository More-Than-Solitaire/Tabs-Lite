package com.gbros.tabslite.scenarios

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
    fun aDeclinedTabKeepsTheAuthorsCopy() = app.scenario {
        val tab = alicesStoredTab(Tab.STATUS_PENDING)

        backend.review(tab.tabId, Tab.STATUS_REJECTED)  // which nobody can read, not even its author
        val reopened = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Success, reopened.loadingState)
        assertEquals(Tab.STATUS_REJECTED, reopened.tab?.status)
        assertTrue(reopened.isOwnTab)
        assertFalse(reopened.canEditOwn)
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
}
