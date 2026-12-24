package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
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

/** Moderators, whose tabs and fixes are published without review */
@RunWith(RobolectricTestRunner::class)
class ModeratorTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Write a tab of [songId] for everyone, ready to be submitted */
    private fun TestApp.writePublicTab(songId: String): TestCreateTabScreen {
        val screen = newCreateTab(songId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.keepPrivateUpdated(false)
        return screen
    }

    @Test
    fun aModeratorsTabIsPublishedAtOnce() = app.scenario {
        signInAsModerator("mod")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = writePublicTab(wonderwall.songId)
        assertTrue(screen.state.shown().publishes)

        screen.submitTab()
        val submitted = screen.state.shown()
        assertEquals(LoadingState.Success, submitted.submissionStatus)
        assertTrue(submitted.wasPublished)
        assertEquals(Tab.STATUS_APPROVED, backend.tab(submitted.createdTabId!!)?.status)
        // search has it, so it needn't be kept in Favorites
        assertTrue(newHome().state.shown().favorites.songs.isEmpty())
        assertFalse(newTabScreen(submitted.createdTabId!!).state.shown().canEditOwn)
    }

    @Test
    fun aModeratorsFixIsInTheTabAtOnce() = app.scenario {
        signInAsModerator("mod")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today is gona be the day", difficulty = "novice", author = "alice")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.typeContent("{ch:Em7}Today is gonna be the day")
        assertTrue(screen.state.shown().publishes)
        screen.submitTab()

        assertTrue(screen.state.shown().wasPublished)
        assertEquals("{ch:Em7}Today is gonna be the day", backend.tab(wonderwall.tabId)?.content)
        val tab = newTabScreen(wonderwall.tabId).state.shown()
        assertEquals("{ch:Em7}Today is gonna be the day", tab.tab?.content)
        assertNull("it isn't shown as waiting for review", tab.ownFix)
    }

    @Test
    fun aFixToATabThatWaitsForReviewWaitsWithIt() = app.scenario {
        signInAsModerator("mod")
        val pending = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today is gona be the day", difficulty = "novice", status = "pending", author = "alice")
        val screen = newSuggestFix(pending.songId, pending.tabId)
        screen.typeContent("{ch:Em7}Today is gonna be the day")
        screen.submitTab()

        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertFalse(screen.state.shown().wasPublished)
        assertTrue("mod" in backend.editsOf(pending.tabId))
    }

    @Test
    fun aPrivateTabStaysPrivateUntilItsPublished() = app.scenario {
        signInAsModerator("mod")
        val mine = backend.addPrivateTab(songName = "Wonderwall", author = "mod")
        val editor = newEditOwnTab(mine.songId, mine.tabId)
        editor.typeContent("{ch:Em7}Today is gonna be the day")
        assertFalse(editor.state.shown().publishes)
        editor.submitTab()
        assertEquals(Tab.STATUS_PRIVATE, backend.tab(mine.tabId)?.status)

        val screen = newTabScreen(mine.tabId)
        assertTrue(screen.state.shown().isModerator)
        screen.publish()
        assertEquals(Tab.STATUS_APPROVED, screen.state.shown().tab?.status)
        assertEquals(Tab.STATUS_APPROVED, backend.tab(mine.tabId)?.status)
    }

    @Test
    fun changingADeclinedTabPublishesIt() = app.scenario {
        signInAsModerator("mod")
        val mine = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today", difficulty = "novice", status = "rejected", author = "mod")
        val editor = newEditOwnTab(mine.songId, mine.tabId)
        editor.typeContent("{ch:Em7}Today is gonna be the day")
        assertTrue(editor.state.shown().publishes)
        editor.submitTab()
        assertEquals(LoadingState.Success, editor.state.shown().submissionStatus)
        assertEquals(Tab.STATUS_APPROVED, backend.tab(mine.tabId)?.status)
    }

    @Test
    fun whatCantBePublishedWaitsForReview() = app.scenario {
        signInAsModerator("mod")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.moderators.clear()  // revoked, which the app hasn't heard yet

        val screen = writePublicTab(wonderwall.songId)
        screen.submitTab()
        val submitted = screen.state.shown()
        assertEquals(LoadingState.Success, submitted.submissionStatus)
        assertFalse(submitted.wasPublished)
        assertEquals(Tab.STATUS_PENDING, backend.tab(submitted.createdTabId!!)?.status)
        assertEquals(listOf(submitted.createdTabId), newHome().state.shown().favorites.songs.map { it.tab.tabId })

        val tab = newTabScreen(submitted.createdTabId!!)
        tab.publish()
        assertEquals(Message.TabNotPublished, tab.state.shown().userMessage?.message)
        assertEquals(Tab.STATUS_PENDING, tab.state.shown().tab?.status)

        // once it's granted again, trying again works
        backend.moderators += "mod"
        tab.publish()
        assertEquals(Tab.STATUS_APPROVED, tab.state.shown().tab?.status)
    }

    @Test
    fun onlyTheModeratorsOwnAccountPublishes() = app.scenario {
        signInAsModerator("mod")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = writePublicTab(wonderwall.songId)
        assertTrue(screen.state.shown().publishes)

        signIn("alice")
        assertFalse(screen.state.shown().publishes)
        screen.submitTab()
        assertEquals(Tab.STATUS_PENDING, backend.tab(screen.state.shown().createdTabId!!)?.status)
    }

    @Test
    fun aModeratorHasNoProUntilTheyGetSome() = app.scenario {
        signInAsModerator("mod")
        assertFalse(account.isPlus.value)
        accountServer.grantPro("mod")
        settle()
        assertTrue(account.isPlus.value)
        assertTrue(account.isModerator.value)
    }
}
