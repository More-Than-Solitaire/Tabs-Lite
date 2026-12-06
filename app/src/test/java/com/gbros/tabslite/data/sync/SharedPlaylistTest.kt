package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.sync.SharedPlaylist.Entry
import com.gbros.tabslite.data.sync.SharedPlaylist.Published
import com.gbros.tabslite.data.sync.SharedPlaylist.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedPlaylistTest {
    private fun entry(tabId: String, transpose: Int = 0, songName: String = "Song $tabId", artistName: String = "Artist") =
        Entry(tabId, transpose, songName, artistName)

    private fun snapshot(vararg tabIds: String, title: String = "Title", description: String = "") =
        Snapshot(title, description, tabIds.map { entry(it) })

    @Test
    fun linkUsesTheWebsitePlaylistPath() {
        assertEquals("https://tabslite.com/playlist/abc123", SharedPlaylist.link("abc123"))
        assertEquals("https://tabslite.com/playlist/{shareId}", SharedPlaylist.LINK_PATTERN)
    }

    @Test
    fun hashIsStableForEqualSnapshots() {
        assertEquals(snapshot("a", "b").hash, snapshot("a", "b").hash)
    }

    @Test
    fun hashChangesWithEveryPublishedField() {
        val base = snapshot("a", "b")
        assertNotEquals(base.hash, snapshot("a", "b", title = "Other").hash)
        assertNotEquals(base.hash, snapshot("a", "b", description = "Other").hash)
        assertNotEquals(base.hash, snapshot("b", "a").hash)
        assertNotEquals(base.hash, snapshot("a").hash)
        assertNotEquals(base.hash, Snapshot("Title", "", listOf(entry("a", transpose = 2), entry("b"))).hash)
        // a tab that finished downloading fills in its names, which should be republished
        assertNotEquals(base.hash, Snapshot("Title", "", listOf(entry("a", songName = ""), entry("b"))).hash)
    }

    @Test
    fun hashDoesNotMixUpFieldBoundaries() {
        assertNotEquals(snapshot(title = "ab", description = "c").hash, snapshot(title = "a", description = "bc").hash)
    }

    @Test
    fun republishesOnlyOutOfDateSnapshots() {
        val current = snapshot("a", "b")
        val edited = snapshot("a", "b", "c")
        val published = listOf(
            Published(shareId = "upToDate", syncId = "p1", hash = current.hash),
            Published(shareId = "stale", syncId = "p2", hash = current.hash),
        )
        val plan = SharedPlaylist.planRepublish(published, mapOf("p1" to current, "p2" to edited))
        assertEquals(listOf("stale" to edited), plan)
    }

    @Test
    fun leavesSnapshotsOfPlaylistsThatAreNotOnThisDevice() {
        // e.g. a new device that hasn't synced the playlist yet: don't publish an empty playlist
        val published = listOf(Published(shareId = "s1", syncId = "notHereYet", hash = "old"))
        assertTrue(SharedPlaylist.planRepublish(published, mapOf("p1" to snapshot("a"))).isEmpty())
    }

    @Test
    fun republishesEveryShareOfTheSamePlaylist() {
        val current = snapshot("a")
        val published = listOf(Published("s1", "p1", "old"), Published("s2", "p1", "old"))
        assertEquals(listOf("s1" to current, "s2" to current), SharedPlaylist.planRepublish(published, mapOf("p1" to current)))
    }
}
