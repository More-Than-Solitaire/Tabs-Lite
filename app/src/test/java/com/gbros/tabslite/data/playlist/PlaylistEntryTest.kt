package com.gbros.tabslite.data.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class PlaylistEntryTest {
    private fun entry(id: Int, prev: Int?, next: Int?) =
        PlaylistEntry(entryId = id, playlistId = 1, tabId = "tab$id", nextEntryId = next, prevEntryId = prev, dateAdded = 0, transpose = 0)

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
}
