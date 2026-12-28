package com.gbros.tabslite.ui.home

import com.gbros.tabslite.data.history.LastPlay
import com.gbros.tabslite.data.history.LastPlays
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SortBy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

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

    /** A favorite added at [added]; [songId] is its song, or null if that isn't known */
    private fun favorite(tabId: String, added: Long, songId: String? = null) = PlaylistTab(
        Tab(tabId = tabId, songId = songId ?: "0", songName = tabId, artistName = ""),
        PlaylistEntry(playlistId = -1, tabId = tabId, nextEntryId = null, prevEntryId = null, dateAdded = added, transpose = 0),
    )

    /** The IDs of [songs], sorted by [plays] */
    private fun notPlayedRecently(songs: List<PlaylistTab>, vararg plays: LastPlay): List<String> =
        HomeViewModel.sortSongs(songs, SortBy.NotPlayedRecently, LastPlays(plays.toSet())).map { it.tab.tabId }

    @Test
    fun theSongPlayedLongestAgoIsFirst() {
        val songs = listOf(favorite("new", 1), favorite("old", 3), favorite("middle", 2))
        assertEquals(listOf("old", "middle", "new"), notPlayedRecently(songs, LastPlay("new", null, 300), LastPlay("old", null, 100), LastPlay("middle", null, 200)))
    }

    @Test
    fun aSongWithNoRecordedPlayCountsFromWhenItWasAdded() {
        val songs = listOf(favorite("just added", 400), favorite("played", 1), favorite("added long ago", 50))
        assertEquals(listOf("added long ago", "played", "just added"), notPlayedRecently(songs, LastPlay("played", null, 100)))
    }

    @Test
    fun tiesGoToTheSongAddedFirst() {
        val songs = listOf(favorite("later", 60), favorite("no play", 100), favorite("earlier", 50))
        assertEquals(listOf("earlier", "later", "no play"), notPlayedRecently(songs, LastPlay("later", null, 100), LastPlay("earlier", null, 100)))
    }

    @Test
    fun playingAnyVersionOfASongCounts() {
        val songs = listOf(favorite("chords", 1, songId = "7"), favorite("other", 2, songId = "8"), favorite("unknown", 3))
        assertEquals(
            listOf("other", "unknown", "chords"),
            notPlayedRecently(songs, LastPlay("ukulele", "7", 500), LastPlay("chords", "7", 100), LastPlay("another unknown", "0", 600)),
        )
    }

    @Test
    fun onlyFavoritesCanBeSortedByPlaysAndOnlyWithAHistory() {
        assertFalse(SortBy.NotPlayedRecently in SortBy.FOR_POPULAR)
        assertFalse(SortBy.NotPlayedRecently in SortBy.forFavorites(keepsPlayHistory = false))
        assertEquals(SortBy.entries, SortBy.forFavorites(keepsPlayHistory = true))
    }
}
