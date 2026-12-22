package com.gbros.tabslite.ui.home

import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SortBy
import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of the home screen's sorting */
class HomeSortTest {
    /** Names whose order by character code would be Blues, Zeppelin, acoustic */
    private val names = listOf("Zeppelin", "acoustic", "Blues")

    @Test
    fun playlistsSortByNameIgnoringCase() {
        val playlists = names.map { Playlist(userCreated = true, title = it, dateCreated = 0, dateModified = 0, description = "") }
        assertEquals(listOf("acoustic", "Blues", "Zeppelin"), HomeViewModel.sortPlaylists(playlists, PlaylistsSortBy.Name).map { it.title })
    }

    @Test
    fun songsSortByNameAndArtistIgnoringCase() {
        val songs = names.map {
            PlaylistTab(Tab(tabId = it, songName = it, artistName = it), PlaylistEntry(playlistId = 1, tabId = it, nextEntryId = null, prevEntryId = null, dateAdded = 0, transpose = 0))
        }
        for (sortBy in listOf(SortBy.Name, SortBy.ArtistName)) {
            assertEquals(listOf("acoustic", "Blues", "Zeppelin"), HomeViewModel.sortSongs(songs, sortBy).map { it.tab.songName })
        }
    }
}
