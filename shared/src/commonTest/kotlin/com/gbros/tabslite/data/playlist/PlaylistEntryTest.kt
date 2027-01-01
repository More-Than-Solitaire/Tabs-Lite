package com.gbros.tabslite.data.playlist

import com.gbros.tabslite.data.tab.Tab
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.test.Test

/** Tests of [PlaylistEntry.sortLinkedList] and [TabSuggestion] */
class PlaylistEntryTest {
    /** Entry [id] of playlist 1, for tab `tab<id>`, linked to [prev] and [next] */
    private fun entry(id: Int, prev: Int?, next: Int?) =
        PlaylistEntry(entryId = id, playlistId = 1, tabId = "tab$id", nextEntryId = next, prevEntryId = prev, dateAdded = 0, transpose = 0)

    /** The entry IDs in the [BrokenLinkedListException] sorting [entries] throws; fails the test if it doesn't throw */
    private fun brokenOrder(entries: List<PlaylistEntry>): List<Int> {
        try {
            PlaylistEntry.sortLinkedList(entries)
        } catch (ex: BrokenLinkedListException) {
            return ex.orderedEntryIds
        }
        fail("expected a BrokenLinkedListException")
        return emptyList()
    }

    @Test
    fun onlySongsInAPlaylistTheUserMadeOpenInTheirPlaylist() {
        fun isInUserPlaylist(entryId: Int?, playlistId: Int?) = TabSuggestion(Tab("1"), entryId, playlistId).isInUserPlaylist
        assertTrue(isInUserPlaylist(entryId = 5, playlistId = 1))
        assertFalse(isInUserPlaylist(entryId = 5, playlistId = Playlist.FAVORITES_PLAYLIST_ID))
        assertFalse(isInUserPlaylist(entryId = 5, playlistId = Playlist.TOP_TABS_PLAYLIST_ID))
        assertFalse(isInUserPlaylist(entryId = null, playlistId = null))
    }

    @Test
    fun entriesAreOrderedByTheirLinks() {
        val shuffled = listOf(entry(3, prev = 1, next = 2), entry(2, prev = 3, next = null), entry(1, prev = null, next = 3))
        assertEquals(listOf(1, 3, 2), PlaylistEntry.sortLinkedList(shuffled).map { it.entryId })
    }

    @Test
    fun anEmptyPlaylistIsFine() {
        assertEquals(emptyList<PlaylistEntry>(), PlaylistEntry.sortLinkedList(emptyList()))
    }

    @Test
    fun anythingCanBeOrderedByItsEntry() {
        val tabs = listOf("second" to entry(2, prev = 1, next = null), "first" to entry(1, prev = null, next = 2))
        assertEquals(listOf("first", "second"), PlaylistEntry.sortLinkedList(tabs) { it.second }.map { it.first })
    }

    @Test
    fun unreachableEntriesGoAtTheEnd() {
        // 3 points back at 1 but nothing points to it
        val entries = listOf(entry(3, prev = 1, next = null), entry(1, prev = null, next = 2), entry(2, prev = 1, next = null))
        assertEquals(listOf(1, 2, 3), brokenOrder(entries))
    }

    @Test
    fun aCircularListIsReported() {
        val entries = listOf(entry(1, prev = null, next = 2), entry(2, prev = 1, next = 1))
        assertEquals(listOf(1, 2), brokenOrder(entries).sorted())
    }

    @Test
    fun aCircularListKeepsTheOrderUpToWhereItGoesBack() {
        val entries = listOf(entry(1, prev = 3, next = 2), entry(2, prev = 1, next = 3), entry(3, prev = null, next = 1), entry(4, prev = 2, next = null))
        assertEquals(listOf(3, 1, 2, 4), brokenOrder(entries))
    }

    @Test
    fun aWrongPreviousLinkIsReportedInTheRightOrder() {
        val entries = listOf(entry(1, prev = null, next = 3), entry(2, prev = 1, next = null), entry(3, prev = 1, next = 2))
        assertEquals(listOf(1, 3, 2), brokenOrder(entries))
    }
}
