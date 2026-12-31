package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestPlaylistScreen
import com.gbros.tabslite.testing.songsIn
import com.gbros.tabslite.ui.common.SortBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Sorting and filtering the songs on a playlist's screen, which leaves the playlist as it is */
@RunWith(RobolectricTestRunner::class)
class PlaylistFilterTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Makes a playlist titled [title] with a tab for each of [names], in order, and returns its ID */
    private fun TestApp.addPlaylist(title: String, vararg names: String): Int {
        val home = newHome()
        home.createPlaylist(title)
        settle()
        val playlistId = home.state.shown().playlists.single { it.title == title }.playlistId
        for (name in names) {
            val tab = backend.addTab(songName = name, artistName = "$name Band", type = if (name.startsWith("Tab")) "Tabs" else "Chords")
            newTabScreen(tab.tabId).state.shown()
            settle()
            storeInPlaylist(playlistId, tab.tabId)
        }
        settle()
        return playlistId
    }

    /** The names of the songs [screen] shows, in order */
    private fun TestApp.shownIn(screen: TestPlaylistScreen): List<String> {
        settle()
        return screen.state.shown().songs.map { it.tab.songName }
    }

    @Test
    fun sortingShowsAnotherOrderAndKeepsThePlaylistsOwn() = app.scenario {
        val id = addPlaylist("Setlist", "Wonderwall", "Creep", "Yesterday")
        val screen = newPlaylistScreen(id)
        assertEquals(listOf("Wonderwall", "Creep", "Yesterday"), shownIn(screen))
        assertEquals(SortBy.PlaylistOrder, screen.state.shown().list.sortBy)
        assertTrue(screen.state.shown().canReorder)

        screen.sort(SortBy.Name)
        assertEquals(listOf("Creep", "Wonderwall", "Yesterday"), shownIn(screen))
        assertFalse(screen.state.shown().canReorder)

        // opened again, it's in its own order
        assertEquals(listOf("Wonderwall", "Creep", "Yesterday"), songsIn(id))
        screen.sort(SortBy.PlaylistOrder)
        assertEquals(listOf("Wonderwall", "Creep", "Yesterday"), shownIn(screen))
        assertTrue(screen.state.shown().canReorder)
    }

    @Test
    fun theNextSongIsThePlaylistsWhateverTheScreenShows() = app.scenario {
        val id = addPlaylist("Setlist", "Wonderwall", "Creep", "Yesterday")
        val screen = newPlaylistScreen(id)
        shownIn(screen)
        screen.sort(SortBy.Name)
        screen.openFilter()
        screen.setFilterText("wonderwall")
        assertEquals(listOf("Wonderwall"), shownIn(screen))
        val entries = newPlaylistScreen(id).state.shown().songs.map { it.entry }

        val tab = newPlaylistEntryScreen(entries[0].entryId)
        assertEquals(entries[1].entryId, tab.state.shown().playlist?.nextEntryId)
        // the filter is still there on the way back
        assertEquals(listOf("Wonderwall"), shownIn(screen))
    }

    @Test
    fun filteringFindsSongsAndClosingShowsThemAllAgain() = app.scenario {
        val id = addPlaylist("Setlist", "Wonderwall", "Tabbed", "Creep")
        val screen = newPlaylistScreen(id)
        screen.openFilter()
        assertEquals(listOf("Wonderwall", "Tabbed", "Creep"), shownIn(screen))
        assertTrue(screen.state.shown().canReorder)

        screen.toggleFilter(FilterValue.OfKind(TabType.Chords))
        assertEquals(listOf("Wonderwall", "Creep"), shownIn(screen))
        assertFalse(screen.state.shown().canReorder)
        assertEquals(2 to 3, screen.state.shown().list.filter!!.let { it.shownCount to it.totalCount })

        screen.setFilterText("nothing")
        assertEquals(emptyList<String>(), shownIn(screen))
        assertFalse(screen.state.shown().isEmpty)
        assertTrue(screen.state.shown().canExport)

        screen.closeFilter()
        assertEquals(listOf("Wonderwall", "Tabbed", "Creep"), shownIn(screen))
        assertNull(screen.state.shown().list.filter)
    }

    @Test
    fun onlyOtherPlaylistsAreOffered() = app.scenario {
        val id = addPlaylist("Setlist", "Wonderwall", "Creep")
        val other = addPlaylist("Campfire", "Yesterday")
        val screen = newPlaylistScreen(id)
        storeInPlaylist(other, screen.state.shown().songs.first().tab.tabId)
        screen.openFilter()
        settle()
        val values = screen.state.shown().list.filter!!.options.getValue(FilterGroup.Playlists).map { it.value }
        assertEquals(listOf(FilterValue.InPlaylist(other)), values)

        screen.toggleFilter(values.single())
        assertEquals(listOf("Wonderwall"), shownIn(screen))
        // it would say how many of its songs aren't favorites
        assertNull(screen.state.shown().list.filter!!.moreInPlaylist)
    }

    @Test
    fun pickedSongsStayPickedWhileTheyAreFilteredOut() = app.scenario {
        val id = addPlaylist("Setlist", "Wonderwall", "Creep")
        val screen = newPlaylistScreen(id)
        shownIn(screen)
        screen.pickSong(1)
        screen.openFilter()
        screen.setFilterText("wonderwall")
        assertEquals(listOf("Wonderwall"), shownIn(screen))
        assertTrue(screen.state.shown().selection.canRemove)

        screen.removeSelectedSongs()
        settle()
        assertEquals(listOf("Wonderwall"), songsIn(id))
    }
}
