package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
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
    fun aDownloadedTabStillOpensWhenItsVersionsCantBeFetched() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        newTabScreen(tab.tabId).state.shown()  // downloads the tab

        backend.failure = FakeTabsBackend.Failure.Offline
        val state = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Success, state.loadingState)
        assertEquals(listOf(tab.tabId), state.songVersions.map { it.tabId })
    }
}
