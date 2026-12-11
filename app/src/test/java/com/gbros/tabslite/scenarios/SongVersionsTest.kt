package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SongVersionsTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun aSongShowsEveryVersionMostVotedFirst() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1, votes = 10)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, votes = 50)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 3, votes = 20)
        backend.addTab(songName = "Wonderwall", artistName = "Ryan Adams", version = 1, votes = 99)

        val state = newSongVersions(first.songId).state.shown()

        assertEquals("Wonderwall", state.songName)
        assertEquals(listOf(2, 3, 1), state.versions.map { it.version })
    }

    @Test
    fun theSearchBarShowsTheSongName() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")

        assertEquals("Creep", newSongVersions(tab.songId).searchBar.query)
    }

    @Test
    fun theSearchFieldTakesTheSongNameOnceItsKnown() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")

        val screen = newSongVersions(tab.songId)

        // the field seeds itself from the search bar when it's first drawn, before the name is
        // known, and takes its text again only when the revision goes up
        assertTrue(screen.state.shown().searchQueryRevision > 0)
        assertEquals("Creep", screen.searchBar.query)
    }

    @Test
    fun theSongNameDoesntReplaceWhatTheUserTyped() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        // offline, so the song's versions (and its name) aren't known yet
        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newSongVersions(tab.songId)
        screen.searchBar.type("hallelujah")

        // the song's name becomes known once one of its tabs is opened
        backend.failure = null
        newTabScreen(tab.tabId).state.shown()

        assertEquals("hallelujah", screen.searchBar.query)
        assertEquals(0, screen.state.shown().searchQueryRevision)
    }

    @Test
    fun aTabOpenedWithoutSearchingListsItsSongsOtherVersions() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Bass Tabs", version = 1)

        // opened straight from a link, so no search has stored the other versions
        val state = newTabScreen(first.tabId).state.shown()

        assertEquals(listOf(1, 2), state.songVersions.map { it.version }.sorted())
    }

    @Test
    fun refreshingATabAddsVersionsCreatedSinceItWasOpened() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2)
        val tabScreen = newTabScreen(first.tabId)
        assertEquals(2, tabScreen.state.shown().songVersions.size)

        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 3)
        tabScreen.reload()

        assertEquals(listOf(1, 2, 3), tabScreen.state.shown().songVersions.map { it.version }.sorted())
    }

    @Test
    fun aPendingTabOpensFromItsLinkButIsntListedWithItsSong() = app.scenario {
        val approved = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val pending = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, status = "pending")

        // opened from its link, so it's stored, and its own version picker lists it
        val pendingState = newTabScreen(pending.tabId).state.shown()
        assertEquals(LoadingState.Success, pendingState.loadingState)
        assertEquals(listOf(1, 2), pendingState.songVersions.map { it.version }.sorted())

        // but other versions' pickers and the song's version list don't
        assertEquals(listOf(approved.tabId), newTabScreen(approved.tabId).state.shown().songVersions.map { it.tabId })
        assertEquals(listOf(approved.tabId), newSongVersions(approved.songId).state.shown().versions.map { it.tabId })
    }

    @Test
    fun aPendingTabSavedInAPlaylistIsListedWithItsSong() = app.scenario {
        val approved = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val pending = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, status = "pending")
        newTabScreen(pending.tabId).tapFavorite()

        assertEquals(listOf(1, 2), newTabScreen(approved.tabId).state.shown().songVersions.map { it.version }.sorted())
        assertEquals(listOf(1, 2), newSongVersions(approved.songId).state.shown().versions.map { it.version }.sorted())
    }

    @Test
    fun theUsersOwnPendingTabIsListedWithItsSong() = app.scenario {
        val approved = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val pending = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, status = "pending", author = "alice")
        newTabScreen(pending.tabId).state.shown()  // stores it

        assertEquals(listOf(approved.tabId), newSongVersions(approved.songId).state.shown().versions.map { it.tabId })

        signIn("alice")
        assertEquals(listOf(1, 2), newTabScreen(approved.tabId).state.shown().songVersions.map { it.version }.sorted())
        assertEquals(listOf(1, 2), newSongVersions(approved.songId).state.shown().versions.map { it.version }.sorted())
    }

    @Test
    fun onlyTheUsersOwnPrivateTabsAreListedWithTheirSong() = app.scenario {
        val approved = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val own = backend.addPrivateTab(songName = "Wonderwall", artistName = "Oasis", author = "alice")
        val sharedWithAlice = backend.addPrivateTab(songName = "Wonderwall", artistName = "Oasis", author = "bob", readers = listOf("alice"))
        signIn("alice")
        newTabScreen(own.tabId).state.shown()  // stores them
        newTabScreen(sharedWithAlice.tabId).state.shown()

        assertEquals(setOf(approved.tabId, own.tabId), newSongVersions(approved.songId).state.shown().versions.map { it.tabId }.toSet())
        assertEquals(setOf(approved.tabId, own.tabId), newTabScreen(approved.tabId).state.shown().songVersions.map { it.tabId }.toSet())
    }

    @Test
    fun aDownloadedTabStillOpensWhenItsVersionsCantBeFetched() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        newTabScreen(tab.tabId).state.shown()  // downloads the tab

        backend.failure = FakeTabsBackend.Failure.Offline
        val state = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Success, state.loadingState)
        assertEquals(listOf(tab.tabId), state.songVersions.map { it.tabId })
    }
}
