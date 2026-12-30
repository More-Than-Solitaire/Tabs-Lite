package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestSharedPlaylistScreen
import com.gbros.tabslite.testing.songsIn
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.playlist.SongDetails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Sorting and filtering a playlist someone else shared, whose tabs are downloaded only once that needs them */
@RunWith(RobolectricTestRunner::class)
class SharedPlaylistFilterTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Wonderwall, Creep and Yesterday, which have different votes, lyrics and kinds */
    private fun TestApp.addSongs(): List<Tab> = listOf(
        backend.addTab("Wonderwall", "Oasis", content = "[Verse]\n[ch]G[/ch] Maybe you will save me", votes = 5),
        backend.addTab("Creep", "Radiohead", content = "[Verse]\n[ch]G[/ch] When you were here", votes = 50),
        backend.addTab("Yesterday", "The Beatles", content = "e|--0--|", votes = 20, type = "Tabs"),
    )

    /** Opens a playlist with [songs] from its link; the ones in [unnamed] were shared without their names */
    private fun TestApp.openShared(songs: List<Tab>, unnamed: Set<Tab> = emptySet()): TestSharedPlaylistScreen {
        val names = songs.associate { it.tabId to if (it in unnamed) "" to "" else it.songName to it.artistName }
        val screen = newSharedPlaylist(remotePlaylists.shareFromAnotherAccount("friend", "Gig set", names))
        settle()
        return screen
    }

    /** The names of the songs [screen] shows, in order */
    private fun TestApp.shownIn(screen: TestSharedPlaylistScreen): List<String> {
        settle()
        return screen.state.shown().list.songs.map { it.tab.songName }
    }

    @Test
    fun namesAreSortedAndFoundWithoutDownloadingTheSongs() = app.scenario {
        val screen = openShared(addSongs())
        assertEquals(listOf("Wonderwall", "Creep", "Yesterday"), shownIn(screen))
        assertEquals(SortBy.PlaylistOrder, screen.state.shown().list.sortBy)

        screen.sort(SortBy.Name)
        assertEquals(listOf("Creep", "Wonderwall", "Yesterday"), shownIn(screen))
        screen.sort(SortBy.DateAdded)
        assertEquals(listOf("Yesterday", "Creep", "Wonderwall"), shownIn(screen))
        screen.openFilter()
        screen.setFilterText("artist:radiohead")
        assertEquals(listOf("Creep"), shownIn(screen))
        screen.setFilterText("beat")
        assertEquals(listOf("Yesterday"), shownIn(screen))
        assertEquals(1 to 3, screen.state.shown().list.filter!!.let { it.shownCount to it.totalCount })

        screen.closeFilter()
        screen.sort(SortBy.PlaylistOrder)
        assertEquals(listOf("Wonderwall", "Creep", "Yesterday"), shownIn(screen))
        assertEquals(emptyList<String>(), backend.fetchedTabIds)
        assertEquals(SongDetails.NotDownloaded, screen.state.shown().songDetails)
    }

    @Test
    fun theFirstSearchForLyricsDownloadsTheSongsOnce() = app.scenario {
        val songs = addSongs()
        val screen = openShared(songs)
        screen.openFilter()
        screen.setFilterText("lyrics:")
        settle()
        assertEquals(emptyList<String>(), backend.fetchedTabIds)

        screen.setFilterText("lyrics:maybe")
        assertEquals(listOf("Wonderwall"), shownIn(screen))
        assertEquals(songs.map { it.tabId }, backend.fetchedTabIds)

        screen.setFilterText("lyrics:here")
        assertEquals(listOf("Creep"), shownIn(screen))
        screen.sort(SortBy.Popularity)
        screen.setFilterText("")
        assertEquals(listOf("Creep", "Yesterday", "Wonderwall"), shownIn(screen))
        assertEquals(3, backend.fetchedTabIds.size)
    }

    @Test
    fun sortingByPopularityDownloadsTheSongs() = app.scenario {
        val screen = openShared(addSongs())
        screen.sort(SortBy.Popularity)
        assertEquals(listOf("Creep", "Yesterday", "Wonderwall"), shownIn(screen))
        assertEquals(SongDetails.Downloaded, screen.state.shown().songDetails)
    }

    @Test
    fun moreFiltersDownloadsTheSongsAndOffersWhatTheyHave() = app.scenario {
        val songs = addSongs()
        // already downloaded, which alone would only offer its own kind
        newTabScreen(songs[0].tabId).state.shown()
        settle()
        backend.fetchedTabIds.clear()
        val screen = openShared(songs)
        screen.openFilter()
        settle()
        assertTrue(screen.state.shown().hasMoreFilters)
        assertNull(screen.state.shown().list.filter!!.options[FilterGroup.Kind])

        screen.downloadDetails()
        settle()
        assertFalse(screen.state.shown().hasMoreFilters)
        assertEquals(songs.drop(1).map { it.tabId }, backend.fetchedTabIds)
        screen.toggleFilter(FilterValue.OfKind(TabType.Tabs))
        assertEquals(listOf("Yesterday"), shownIn(screen))
    }

    @Test
    fun songsAlreadyOnTheDeviceNeedNoDownload() = app.scenario {
        val songs = addSongs()
        for (song in songs) newTabScreen(song.tabId).state.shown()
        settle()
        val screen = openShared(songs)
        screen.openFilter()
        settle()
        assertFalse(screen.state.shown().hasMoreFilters)
        assertTrue(FilterGroup.Kind in screen.state.shown().list.filter!!.options)
    }

    @Test
    fun offlineItSaysSoAndTriesAgainOnlyWhenAsked() = app.scenario {
        val screen = openShared(addSongs())
        backend.failure = FakeTabsBackend.Failure.Offline
        screen.openFilter()
        screen.setFilterText("lyrics:may")
        settle()
        assertEquals(SongDetails.Failed, screen.state.shown().songDetails)

        backend.failure = null
        screen.setFilterText("lyrics:maybe")
        assertEquals(emptyList<String>(), shownIn(screen))
        assertEquals(SongDetails.Failed, screen.state.shown().songDetails)
        screen.downloadDetails()
        assertEquals(listOf("Wonderwall"), shownIn(screen))
    }

    @Test
    fun closingTheFilterForgetsThatTheDownloadFailed() = app.scenario {
        val screen = openShared(addSongs())
        backend.failure = FakeTabsBackend.Failure.Offline
        screen.openFilter()
        screen.downloadDetails()
        settle()
        assertEquals(SongDetails.Failed, screen.state.shown().songDetails)
        screen.closeFilter()
        settle()
        assertEquals(SongDetails.NotDownloaded, screen.state.shown().songDetails)
    }

    @Test
    fun aSongTheServerDoesNotReturnIsAskedForOnce() = app.scenario {
        val songs = addSongs()
        backend.takeDown(songs[2].tabId)
        val screen = openShared(songs)
        screen.sort(SortBy.Popularity)
        assertEquals(listOf("Creep", "Wonderwall", "Yesterday"), shownIn(screen))
        screen.openFilter()
        screen.setFilterText("lyrics:you")
        assertEquals(listOf("Creep", "Wonderwall"), shownIn(screen))
        assertEquals(3, backend.fetchedTabIds.size)
    }

    @Test
    fun findingASongSharedWithoutItsNameDownloadsIt() = app.scenario {
        val songs = addSongs()
        val screen = openShared(songs, unnamed = setOf(songs[1]))
        assertEquals(listOf("Wonderwall", "", "Yesterday"), shownIn(screen))
        screen.openFilter()
        screen.setFilterText("creep")
        assertEquals(listOf("Creep"), shownIn(screen))
    }

    @Test
    fun aSavedCopyKeepsThePlaylistsOrder() = app.scenario {
        val screen = openShared(addSongs())
        screen.sort(SortBy.Popularity)
        settle()
        screen.saveCopy()
        settle()
        assertEquals(listOf("Wonderwall", "Creep", "Yesterday"), songsIn(screen.state.shown().savedCopyPlaylistId!!))
    }
}
