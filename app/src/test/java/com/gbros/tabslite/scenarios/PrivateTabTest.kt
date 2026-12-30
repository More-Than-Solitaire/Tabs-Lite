package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestCreateTabScreen
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.create.CreateTabMode
import com.gbros.tabslite.ui.create.SubmitProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Private tabs, which only their author and readers can open: writing, changing, deleting and sharing them. */
@RunWith(RobolectricTestRunner::class)
class PrivateTabTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /**
     * Write a tab of [songId] with everything it needs to be saved
     */
    private fun TestApp.writeTab(songId: String, content: String = "[Verse]\n{ch:Em7}Today is gonna be the day"): TestCreateTabScreen {
        val screen = newCreateTab(songId)
        screen.typeContent(content)
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        return screen
    }

    @Test
    fun aNewTabIsPrivateUnlessTheUserSubmitsItForReview() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = writeTab(wonderwall.songId)
        assertTrue(screen.state.shown().keepPrivate)

        screen.submitTab()
        val created = screen.state.shown()
        assertEquals(LoadingState.Success, created.submissionStatus)

        // it's in Favorites, since search won't find it
        assertEquals(listOf(created.createdTabId), newHome().state.shown().favorites.songs.map { it.tab.tabId })
        val tabScreen = newTabScreen(created.createdTabId!!).state.shown()
        assertEquals(Tab.STATUS_PRIVATE, tabScreen.tab?.status)
        assertTrue(tabScreen.isOwnTab)
        assertTrue(tabScreen.canEditOwn)
        assertFalse(tabScreen.canRate)  // private tabs aren't rated
        assertTrue(tabScreen.content.isNotEmpty())
    }

    @Test
    fun aTabCanStillBeSubmittedForReviewStraightAway() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = writeTab(wonderwall.songId)

        screen.keepPrivateUpdated(false)
        screen.submitTab()

        val tabScreen = newTabScreen(screen.state.shown().createdTabId!!).state.shown()
        assertEquals(Tab.STATUS_PENDING, tabScreen.tab?.status)
        assertTrue(tabScreen.canEditOwn)  // still the author's to change until it's approved
    }

    @Test
    fun signedOutUsersCantSaveATab() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = writeTab(wonderwall.songId)
        assertFalse(screen.state.shown().isSignedIn)

        screen.submitTab()

        assertEquals(Message.TabCreationFailed, (screen.state.shown().submissionStatus as LoadingState.Error).message)
        assertEquals(1, backend.tabsOf("Wonderwall").size)
    }

    @Test
    fun theAuthorEditsTheirPrivateTabInPlace() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.submitTab()
        val tabId = writing.state.shown().createdTabId!!

        val editing = newEditOwnTab(wonderwall.songId, tabId)
        assertEquals(CreateTabMode.EditOwn, editing.state.shown().mode)
        assertEquals("[Verse]\n{ch:Em7}Today is gonna be the day", editing.content)
        assertEquals(listOf(SubmitProblem.NothingChanged), editing.state.shown().problems)

        editing.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day\n{ch:G}That they're gonna throw it back to you")
        editing.capoUpdated(2)
        editing.submitTab()
        assertEquals(LoadingState.Success, editing.state.shown().submissionStatus)

        val tab = newTabScreen(tabId).state.shown().tab!!
        assertTrue(tab.content, tab.content.contains("throw it back to you"))
        assertEquals(2, tab.capo)
        assertEquals(Tab.STATUS_PRIVATE, tab.status)  // still private: no review needed
        assertEquals(1, backend.tabsOf("Wonderwall").count { it.contributorUserId == "alice" })
    }

    @Test
    fun aPrivateTabIsSubmittedForReviewAndTheReviewCancelled() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.submitTab()
        val tabScreen = newTabScreen(writing.state.shown().createdTabId!!)

        tabScreen.onSubmitForReview()
        assertEquals(Tab.STATUS_PENDING, tabScreen.state.shown().tab?.status)
        assertFalse(tabScreen.state.shown().isChangingStatus)

        tabScreen.onCancelReview()
        assertEquals(Tab.STATUS_PRIVATE, tabScreen.state.shown().tab?.status)
        assertEquals(listOf("alice"), tabScreen.state.shown().tab?.readers)
    }

    @Test
    fun aFailedStatusChangeSaysSo() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.submitTab()
        val tabScreen = newTabScreen(writing.state.shown().createdTabId!!)
        tabScreen.state.shown()

        blockNetwork()
        tabScreen.onSubmitForReview()

        assertEquals(Message.TabStatusChangeFailed, tabScreen.state.shown().userMessage?.message)
        assertEquals(Tab.STATUS_PRIVATE, tabScreen.state.shown().tab?.status)
    }

    @Test
    fun theAuthorDeletesTheirPrivateTabEverywhere() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.submitTab()
        val tabId = writing.state.shown().createdTabId!!
        assertEquals(listOf(tabId), newHome().state.shown().favorites.songs.map { it.tab.tabId })
        val tabScreen = newTabScreen(tabId)
        assertFalse(tabScreen.state.shown().isTabDeleted)

        tabScreen.onDeleteTab()

        assertTrue(tabScreen.state.shown().isTabDeleted)
        assertNull(backend.tab(tabId))  // gone from the server, not just from here
        assertTrue(newHome().state.shown().favorites.songs.isEmpty())
        assertEquals(1, backend.tabsOf("Wonderwall").size)  // the song's other tab is untouched
    }

    @Test
    fun deletingTheAccountKeepsThePrivateTabsOnThisDevice() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.submitTab()
        val tabId = writing.state.shown().createdTabId!!
        val sharedByBob = backend.addPrivateTab(songName = "Bob's Song", author = "bob", readers = listOf("alice"))
        assertTrue(newTabScreen(sharedByBob.tabId).state.shown().content.isNotEmpty())

        newAccountScreen().deleteAccount()
        settle()
        assertFalse(newAccountScreen().state.shown().isSignedIn)

        // the server has deleted it, or at least won't say what's in it any more
        val kept = newTabScreen(tabId).state.shown()
        assertTrue(kept.content.isNotEmpty())
        assertEquals(Tab.STATUS_GONE, kept.tab?.status)
        assertEquals(emptyList<String>(), kept.tab?.readers)
        // somebody else's tab isn't the user's to keep
        assertTrue(newTabScreen(sharedByBob.tabId).state.shown().content.isEmpty())
    }

    @Test
    fun aFailedDeleteKeepsTheTabAndSaysSo() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.submitTab()
        val tabId = writing.state.shown().createdTabId!!
        val tabScreen = newTabScreen(tabId)
        tabScreen.state.shown()

        blockNetwork()
        tabScreen.onDeleteTab()

        assertEquals(Message.TabDeleteFailed, tabScreen.state.shown().userMessage?.message)
        assertFalse(tabScreen.state.shown().isTabDeleted)
        assertEquals(Tab.STATUS_PRIVATE, backend.tab(tabId)?.status)
    }

    @Test
    fun aTabWaitingForReviewCantBeDeleted() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.keepPrivateUpdated(false)
        writing.submitTab()
        val tabId = writing.state.shown().createdTabId!!
        val tabScreen = newTabScreen(tabId)
        tabScreen.state.shown()

        tabScreen.onDeleteTab()

        assertFalse(tabScreen.state.shown().isTabDeleted)
        assertEquals(Tab.STATUS_PENDING, backend.tab(tabId)?.status)
    }

    @Test
    fun onlyTheAuthorCanChangeTheirTab() = app.scenario {
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice", readers = listOf("bob"))
        signIn("bob")

        val tabScreen = newTabScreen(tab.tabId).state.shown()

        assertTrue(tabScreen.content.isNotEmpty())
        assertFalse(tabScreen.isOwnTab)
        assertFalse(tabScreen.canEditOwn)
    }

    @Test
    fun anotherAccountCantOpenAPrivateTab() = app.scenario {
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        signIn("mallory")

        val tabScreen = newTabScreen(tab.tabId).state.shown()

        assertTrue(tabScreen.loadingState is LoadingState.Error)
        assertTrue(tabScreen.content.isEmpty())
    }

    @Test
    fun aReaderLosesAPrivateTabOnceItsNoLongerSharedWithThem() = app.scenario {
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice", readers = listOf("bob"))
        signIn("bob")
        newTabScreen(tab.tabId).state.shown().also { assertTrue(it.content.isNotEmpty()) }

        backend.removeReader(tab.tabId, "bob")
        val reopened = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Error(Message.TabAccessLost), reopened.loadingState)
        assertTrue(reopened.content.isEmpty())
    }

    @Test
    fun aReaderOfflineStillSeesTheirCopy() = app.scenario {
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice", readers = listOf("bob"))
        signIn("bob")
        newTabScreen(tab.tabId).state.shown()

        blockNetwork()
        val reopened = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Success, reopened.loadingState)
        assertTrue(reopened.content.isNotEmpty())
    }

    @Test
    fun privateTabsStayOutOfPlaylistsSharedWithALink() = app.scenario {
        signInWithPro("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.submitTab()
        val privateTabId = writing.state.shown().createdTabId!!
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        val playlistScreen = newPlaylistScreen(playlist.playlistId)
        playlistScreen.state.shown()
        playlistScreen.share()
        assertTrue(playlistScreen.state.shown().shareLink != null)

        val tabScreen = newTabScreen(privateTabId)
        tabScreen.addToPlaylist(playlist)

        assertEquals(Message.PrivateTabInSharedPlaylist, tabScreen.state.shown().userMessage?.message)
        assertTrue(newPlaylistScreen(playlist.playlistId).state.shown().songs.isEmpty())
    }

    @Test
    fun aPlaylistWithAPrivateTabIsntSharedWithALink() = app.scenario {
        signInWithPro("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.submitTab()
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        newTabScreen(writing.state.shown().createdTabId!!).addToPlaylist(playlist)

        val playlistScreen = newPlaylistScreen(playlist.playlistId)
        assertEquals(1, playlistScreen.state.shown().songs.size)
        playlistScreen.share()

        assertNull(playlistScreen.state.shown().shareLink)
        assertEquals(Message.PrivateTabInSharedPlaylist, playlistScreen.state.shown().userMessage?.message)
    }

    @Test
    fun pickingAPrivateSongForAPlaylistSharedWithALinkSaysItWasLeftOut() = app.scenario {
        signInWithPro("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val writing = writeTab(wonderwall.songId)
        writing.submitTab()
        assertTrue(newTabScreen(writing.state.shown().createdTabId!!).state.shown().isFavorite)  // as new tabs are
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        newPlaylistScreen(playlist.playlistId).apply { state.shown(); share() }
        settle()

        val home = newHome()
        home.state.shown()
        home.pickSong("Wonderwall")
        home.addPickedSongsTo(playlist)
        settle()

        assertEquals(Message.PrivateTabInSharedPlaylist, home.state.shown().userMessage?.message)
        assertTrue(newPlaylistScreen(playlist.playlistId).state.shown().songs.isEmpty())
    }
}
