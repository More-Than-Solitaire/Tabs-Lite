package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestCreateTabScreen
import com.gbros.tabslite.ui.common.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Changes to the user's own tabs that reach the server late, or after the screen closed: Firestore can't take them
 * back, so the phone has to end up showing them too.
 */
@RunWith(RobolectricTestRunner::class)
class LateWriteTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** What the screens show while the server hasn't answered */
    private val queued = LoadingState.Error(Message.SharingQueued)

    /** Opens the create screen for a new version of Wonderwall, with everything filled in */
    private fun TestApp.writeTab(): TestCreateTabScreen {
        val wonderwall = backend.tabsOf("Wonderwall").firstOrNull() ?: backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent(CONTENT)
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.state.shown()
        return screen
    }

    /** Signs Alice in and saves a private tab of hers, returning it as it is online */
    private fun TestApp.alicesPrivateTab(): Tab {
        signIn("alice")
        val screen = writeTab()
        screen.submitTab()
        return backend.tab(screen.state.shown().createdTabId!!)!!
    }

    /** The titles of the tabs in Favorites */
    private fun TestApp.favorites(): List<String> = newHome().state.shown().favorites.songs.map { it.tab.songName }

    @Test
    fun aStatusChangeThatArrivesLateShowsOnThePhone() = app.scenario {
        val tab = alicesPrivateTab()
        val screen = newTabScreen(tab.tabId)
        screen.state.shown()

        backend.failure = FakeTabsBackend.Failure.Late
        screen.submitForReview()
        val waiting = screen.state.shown()
        assertEquals(Message.SharingQueued, waiting.userMessage?.message)
        assertFalse(waiting.userMessage!!.isError)
        assertFalse(waiting.isChangingStatus)
        assertEquals(Tab.STATUS_PRIVATE, waiting.tab?.status)

        // anyone with the link can read it now, so the phone mustn't call it private
        backend.failure = null
        assertEquals(Tab.STATUS_PENDING, screen.state.shown().tab?.status)
        assertEquals(Tab.STATUS_PENDING, backend.tab(tab.tabId)?.status)
    }

    @Test
    fun aStatusChangeStillShowsWhenTheScreenClosedMeanwhile() = app.scenario {
        val tab = alicesPrivateTab()
        val screen = newTabScreen(tab.tabId)
        screen.state.shown()

        backend.failure = FakeTabsBackend.Failure.Late
        screen.submitForReview()
        settleFor(1_000)
        close(screen)
        backend.failure = null
        settle()

        backend.failure = FakeTabsBackend.Failure.Offline  // so this is what the phone has stored
        assertEquals(Tab.STATUS_PENDING, newTabScreen(tab.tabId).state.shown().tab?.status)
    }

    @Test
    fun aDeleteThatArrivesLateRemovesTheTabAndClosesItsScreen() = app.scenario {
        val tab = alicesPrivateTab()
        val screen = newTabScreen(tab.tabId)
        screen.state.shown()

        backend.failure = FakeTabsBackend.Failure.Late
        screen.deleteTab()
        assertEquals(Message.SharingQueued, screen.state.shown().userMessage?.message)
        assertFalse(screen.state.shown().isTabDeleted)
        assertEquals(listOf("Wonderwall"), favorites())

        backend.failure = null
        assertTrue(screen.state.shown().isTabDeleted)
        assertNull(backend.tab(tab.tabId))
        assertEquals(emptyList<String>(), favorites())
    }

    @Test
    fun aNewTabThatArrivesLateIsSavedAndItsDraftDeleted() = app.scenario {
        signIn("alice")
        val screen = writeTab()
        screen.saveDraft()
        screen.state.shown()

        backend.failure = FakeTabsBackend.Failure.Late
        screen.submitTab()
        assertEquals(queued, screen.state.shown().submissionStatus)
        assertEquals(emptyList<String>(), favorites())

        backend.failure = null
        val arrived = screen.state.shown()
        assertEquals(LoadingState.Success, arrived.submissionStatus)
        assertEquals(CONTENT, backend.tab(arrived.createdTabId!!)?.content)
        assertEquals(listOf("Wonderwall"), favorites())
        assertEquals("", newCreateTab(backend.tab(arrived.createdTabId!!)!!.songId).state.shown().content)
    }

    @Test
    fun aNewTabIsSavedWhenTheScreenClosesWhileItsSent() = app.scenario {
        signIn("alice")
        val screen = writeTab()
        screen.saveDraft()
        screen.state.shown()

        backend.failure = FakeTabsBackend.Failure.Late
        screen.submitTab()
        settleFor(1_000)
        close(screen)
        backend.failure = null
        settle()

        assertEquals(listOf("Wonderwall"), favorites())
        assertEquals("", newCreateTab(backend.tabsOf("Wonderwall").first().songId).state.shown().content)
    }

    @Test
    fun whatWasWrittenSinceStaysWhenTheTabArrivesLate() = app.scenario {
        signIn("alice")
        val screen = writeTab()
        backend.failure = FakeTabsBackend.Failure.Late
        screen.submitTab()
        screen.state.shown()

        screen.typeContent("$CONTENT, and more")
        screen.saveDraft()
        screen.state.shown()
        backend.failure = null

        // not shown as done, since the server doesn't have the newer text
        assertEquals(queued, screen.state.shown().submissionStatus)
        assertEquals("$CONTENT, and more", newCreateTab(backend.tabsOf("Wonderwall").first().songId).state.shown().content)

        // submitting it changes the tab that arrived, rather than adding another
        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertEquals(listOf("$CONTENT, and more"), backend.tabsOf("Wonderwall").filter { it.contributorUserId == "alice" }.map { it.content })
    }

    @Test
    fun whatIsWrittenWhileANewTabIsSentIsKeptAndUpdatesIt() = app.scenario {
        signIn("alice")
        val screen = writeTab()
        backend.failure = FakeTabsBackend.Failure.Late
        screen.submitTab()
        settleFor(1_000)
        screen.typeContent("$CONTENT, and more")
        screen.keepPrivateUpdated(false)  // ignored, since updating a tab can't change it
        backend.failure = null

        val sent = screen.state.shown()
        assertEquals(LoadingState.NotStarted, sent.submissionStatus)
        assertEquals(Message.TabSentWithoutChanges, sent.userMessage?.message)
        assertEquals("$CONTENT, and more", sent.content)
        assertTrue(sent.hasUnsavedChanges)
        assertTrue(sent.canSubmit)
        assertTrue(sent.keepPrivate)
        assertFalse(sent.canChangePrivacy)
        assertFalse(sent.canChangeSong)
        assertEquals(listOf(CONTENT), backend.tabsOf("Wonderwall").filter { it.contributorUserId == "alice" }.map { it.content })

        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertEquals(listOf("$CONTENT, and more"), backend.tabsOf("Wonderwall").filter { it.contributorUserId == "alice" }.map { it.content })
        assertEquals(listOf("Wonderwall"), favorites())
    }

    @Test
    fun whatIsWrittenWhileChangesToTheUsersTabAreSentIsKept() = app.scenario {
        val tab = alicesPrivateTab()
        val editing = newEditOwnTab(tab.songId, tab.tabId)
        editing.typeContent("$CONTENT, changed")
        editing.state.shown()

        backend.failure = FakeTabsBackend.Failure.Late
        editing.submitTab()
        settleFor(1_000)
        editing.typeContent("$CONTENT, changed again")
        backend.failure = null

        // the screen stays open, since it only closes on success
        val sent = editing.state.shown()
        assertEquals(LoadingState.NotStarted, sent.submissionStatus)
        assertEquals("$CONTENT, changed again", sent.content)
        assertTrue(sent.hasUnsavedChanges)
        assertEquals("$CONTENT, changed", backend.tab(tab.tabId)?.content)

        editing.submitTab()
        assertEquals(LoadingState.Success, editing.state.shown().submissionStatus)
        assertEquals("$CONTENT, changed again", backend.tab(tab.tabId)?.content)
    }

    @Test
    fun changesToTheUsersTabShowOnceTheyArrive() = app.scenario {
        val tab = alicesPrivateTab()
        val editing = newEditOwnTab(tab.songId, tab.tabId)
        editing.typeContent("$CONTENT, changed")
        editing.state.shown()

        backend.failure = FakeTabsBackend.Failure.Late
        editing.submitTab()
        assertEquals(queued, editing.state.shown().submissionStatus)
        close(editing)
        backend.failure = null
        settle()

        backend.failure = FakeTabsBackend.Failure.Offline  // so this is what the phone has stored
        assertEquals("$CONTENT, changed", newTabScreen(tab.tabId).state.shown().tab?.content)
    }

    @Test
    fun offlineNothingIsSentSoItSaysSo() = app.scenario {
        signIn("alice")
        val screen = writeTab()

        disconnect()
        screen.submitTab()

        assertEquals(LoadingState.Error(Message.SharingNoInternet), screen.state.shown().submissionStatus)
        reconnect()
        assertTrue(backend.tabsOf("Wonderwall").none { it.contributorUserId == "alice" })
    }

    private companion object {
        /** The new tab's content */
        const val CONTENT = "[Verse]\n{ch:Em7}Today is gonna be the day"
    }
}
