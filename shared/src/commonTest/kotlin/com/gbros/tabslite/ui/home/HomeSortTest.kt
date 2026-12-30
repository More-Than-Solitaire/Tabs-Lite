package com.gbros.tabslite.ui.home

import com.gbros.tabslite.data.history.SongPlays
import com.gbros.tabslite.data.history.TabPlays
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
    private fun notPlayedRecently(songs: List<PlaylistTab>, vararg plays: TabPlays): List<String> =
        HomeViewModel.sortSongs(songs, SortBy.NotPlayedRecently, SongPlays(plays.toSet())).map { it.tab.tabId }

    @Test
    fun theSongPlayedLongestAgoIsFirst() {
        val songs = listOf(favorite("new", 1), favorite("old", 3), favorite("middle", 2))
        assertEquals(listOf("old", "middle", "new"), notPlayedRecently(songs, TabPlays("new", null, 300), TabPlays("old", null, 100), TabPlays("middle", null, 200)))
    }

    @Test
    fun aSongWithNoRecordedPlayCountsFromWhenItWasAdded() {
        val songs = listOf(favorite("just added", 400), favorite("played", 1), favorite("added long ago", 50))
        assertEquals(listOf("added long ago", "played", "just added"), notPlayedRecently(songs, TabPlays("played", null, 100)))
    }

    @Test
    fun tiesGoToTheSongAddedFirst() {
        val songs = listOf(favorite("later", 60), favorite("no play", 100), favorite("earlier", 50))
        assertEquals(listOf("earlier", "later", "no play"), notPlayedRecently(songs, TabPlays("later", null, 100), TabPlays("earlier", null, 100)))
    }

    @Test
    fun playingAnyVersionOfASongCounts() {
        val songs = listOf(favorite("chords", 1, songId = "7"), favorite("other", 2, songId = "8"), favorite("unknown", 3))
        assertEquals(
            listOf("other", "unknown", "chords"),
            notPlayedRecently(songs, TabPlays("ukulele", "7", 500), TabPlays("chords", "7", 100), TabPlays("another unknown", "0", 600)),
        )
    }

    /** The IDs of [songs], sorted by how often they were played */
    private fun mostPlayed(songs: List<PlaylistTab>, vararg plays: TabPlays): List<String> =
        HomeViewModel.sortSongs(songs, SortBy.MostPlayed, SongPlays(plays.toSet())).map { it.tab.tabId }

    @Test
    fun theSongPlayedTheMostTimesIsFirst() {
        val songs = listOf(favorite("none", 900), favorite("once", 1), favorite("often", 2))
        assertEquals(listOf("often", "once", "none"), mostPlayed(songs, TabPlays("once", null, 800, count = 1), TabPlays("often", null, 100, count = 3)))
    }

    @Test
    fun songsPlayedAsOftenGoByTheLastPlayAndThoseNeverPlayedByTheNewest() {
        val songs = listOf(favorite("added first", 1), favorite("played before", 4), favorite("added last", 3), favorite("played last", 2))
        assertEquals(
            listOf("played last", "played before", "added last", "added first"),
            mostPlayed(songs, TabPlays("played before", null, 100, count = 2), TabPlays("played last", null, 200, count = 2)),
        )
    }

    @Test
    fun thePlaysOfEveryVersionOfASongAreCountedTogether() {
        val songs = listOf(favorite("other", 1, songId = "8"), favorite("chords", 2, songId = "7"))
        assertEquals(
            listOf("chords", "other"),
            mostPlayed(songs, TabPlays("other", "8", 300, count = 3), TabPlays("chords", "7", 100, count = 2), TabPlays("ukulele", "7", 200, count = 2)),
        )
    }

    @Test
    fun onlyFavoritesCanBeSortedByPlaysAndOnlyWithAHistory() {
        for (sortBy in listOf(SortBy.NotPlayedRecently, SortBy.MostPlayed)) {
            assertFalse(sortBy in SortBy.FOR_POPULAR)
            assertFalse(sortBy in SortBy.forFavorites(keepsPlayHistory = false))
        }
        assertEquals(SortBy.entries - SortBy.NewlyAdded, SortBy.forFavorites(keepsPlayHistory = true))
    }

    /** Popular's songs aren't added by the user, and the newly added ones aren't favorites */
    @Test
    fun dateAddedIsForFavoritesAndNewlyAddedForPopular() {
        assertFalse(SortBy.DateAdded in SortBy.FOR_POPULAR)
        assertFalse(SortBy.NewlyAdded in SortBy.forFavorites(keepsPlayHistory = false))
    }
}
