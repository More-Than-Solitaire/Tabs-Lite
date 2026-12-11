package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.playlist.SharedPlaylistUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Syncing playlists with a Tabs Lite Pro account, and sharing them with a link
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistSyncTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun aPlaylistCreatedHereReachesTheAccountsOtherDevices() = app.scenario {
        signInWithPro("pro-user")

        newHome().createPlaylist("Road trip")
        settle()

        assertEquals(setOf("Road trip"), remotePlaylists.playlistTitles("pro-user"))
    }

    @Test
    fun aPlaylistCreatedOnAnotherDeviceShowsUpHere() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signInWithPro("pro-user")

        remotePlaylists.createOnAnotherDevice("pro-user", "Campfire", listOf(tab.tabId))

        assertEquals(listOf("Campfire"), newHome().state.shown().playlists.map { it.title })
    }

    @Test
    fun playlistsMadeBeforeSigningInAreSyncedOnceProStarts() = app.scenario {
        newHome().createPlaylist("Practice")
        settle()

        signInWithPro("pro-user")

        assertEquals(setOf("Practice"), remotePlaylists.playlistTitles("pro-user"))
    }

    @Test
    fun aFreeAccountDoesntSyncPlaylists() = app.scenario {
        signIn("free-user")

        newHome().createPlaylist("Road trip")
        settle()

        assertEquals(emptySet<String>(), remotePlaylists.playlistTitles("free-user"))
    }

    @Test
    fun aSharedPlaylistOpensFromItsLink() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val shareId = remotePlaylists.shareFromAnotherAccount("friend", "Gig set", mapOf(tab.tabId to ("Creep" to "Radiohead")))

        val status = newSharedPlaylist(shareId).state.shown().status

        val playlist = (status as SharedPlaylistUiState.Status.Loaded).playlist
        assertEquals("Gig set", playlist.title)
        assertEquals(listOf("Creep"), playlist.entries.map { it.songName })
    }

    @Test
    fun aPlaylistThatsNoLongerSharedIsNotFound() = app.scenario {
        val shareId = remotePlaylists.shareFromAnotherAccount("friend", "Gig set", emptyMap())
        remotePlaylists.stopSharingFromAnotherAccount(shareId)

        assertEquals(SharedPlaylistUiState.Status.NotFound, newSharedPlaylist(shareId).state.shown().status)
    }

    @Test
    fun savingACopyOfASharedPlaylistAddsItToMyPlaylists() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val shareId = remotePlaylists.shareFromAnotherAccount("friend", "Gig set", mapOf(tab.tabId to ("Creep" to "Radiohead")))

        val screen = newSharedPlaylist(shareId).apply {
            state.shown()
            saveCopy()
        }
        settle()

        val saved = newHome().state.shown().playlists.single()
        assertEquals("Gig set", saved.title)
        // the screen opens the copy once
        assertEquals(saved.playlistId, screen.state.shown().savedCopyPlaylistId)
        screen.openedSavedCopy()
        assertEquals(null, screen.state.shown().savedCopyPlaylistId)
    }

    @Test
    fun returningToASharedPlaylistDoesNotLoadItAgain() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val shareId = remotePlaylists.shareFromAnotherAccount("friend", "Gig set", mapOf(tab.tabId to ("Creep" to "Radiohead")))
        val screen = newSharedPlaylist(shareId)
        assertTrue(screen.state.shown().status is SharedPlaylistUiState.Status.Loaded)

        // what the user opened stays, even if it changed meanwhile (or the phone went offline)
        remotePlaylists.stopSharingFromAnotherAccount(shareId)
        leaveAndReturn(screen)

        assertTrue(screen.state.shown().status is SharedPlaylistUiState.Status.Loaded)
    }

    @Test
    fun sharingAPlaylistGivesALinkOthersCanOpen() = app.scenario {
        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }

        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.share()
        val link = screen.state.shown().shareLink
        assertEquals(SharedPlaylist.link(playlist.syncId), link)
        assertTrue(playlist.syncId in newHome().state.shown().sharedPlaylistSyncIds)

        signIn("someone-else")
        val opened = newSharedPlaylist(playlist.syncId).state.shown().status
        assertEquals("Road trip", (opened as SharedPlaylistUiState.Status.Loaded).playlist.title)
    }

    @Test
    fun aPlaylistStopsBeingSharedWhenAsked() = app.scenario {
        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.share()
        settle()

        screen.stopSharing()

        assertNull(screen.state.shown().shareLink)
        signIn("someone-else")
        assertEquals(SharedPlaylistUiState.Status.NotFound, newSharedPlaylist(playlist.syncId).state.shown().status)
    }
}
