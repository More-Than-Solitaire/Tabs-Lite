package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.sync.SharedPlaylist.Entry
import com.gbros.tabslite.data.sync.SharedPlaylist.Published
import com.gbros.tabslite.data.sync.SharedPlaylist.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedPlaylistTest {
    private fun entry(tabId: String, transpose: Int = 0, songName: String = "Song $tabId", artistName: String = "Artist") =
        Entry(tabId, transpose, songName, artistName)

    private fun snapshot(vararg tabIds: String, title: String = "Title", description: String = "") =
        Snapshot(title, description, tabIds.map { entry(it) })

    /** A share of playlist [syncId] whose published content is [snapshot] */
    private fun published(snapshot: Snapshot, shareId: String = "share", syncId: String = "p1") =
        Published(shareId = shareId, syncId = syncId, hash = snapshot.hash)

    /** Whether a share that was published as [before] gets updated when the playlist now looks like [now] */
    private fun isRepublished(before: Snapshot, now: Snapshot) =
        SharedPlaylist.planRepublish(listOf(published(before)), mapOf("p1" to now)) == listOf("share" to now)

    @Test
    fun sharedLinkOpensTheWebsitePlaylistPage() {
        assertEquals("https://tabslite.com/playlist/abc123", SharedPlaylist.link("abc123"))
    }

    @Test
    fun sharedLinkIsOneTheAppOpens() {
        assertEquals(SharedPlaylist.link("abc123"), SharedPlaylist.LINK_PATTERN.replace("{shareId}", "abc123"))
    }

    @Test
    fun anUnchangedPlaylistIsNotRepublished() {
        assertTrue(SharedPlaylist.planRepublish(listOf(published(snapshot("a", "b"))), mapOf("p1" to snapshot("a", "b"))).isEmpty())
    }

    @Test
    fun everyChangeARecipientCouldSeeIsRepublished() {
        val before = snapshot("a", "b")
        assertTrue("title", isRepublished(before, snapshot("a", "b", title = "Other")))
        assertTrue("description", isRepublished(before, snapshot("a", "b", description = "Other")))
        assertTrue("order", isRepublished(before, snapshot("b", "a")))
        assertTrue("song removed", isRepublished(before, snapshot("a")))
        assertTrue("song added", isRepublished(before, snapshot("a", "b", "c")))
        assertTrue("transposition", isRepublished(before, Snapshot("Title", "", listOf(entry("a", transpose = 2), entry("b")))))
        assertTrue("artist name", isRepublished(before, Snapshot("Title", "", listOf(entry("a", artistName = "Other"), entry("b")))))
    }

    @Test
    fun aSongNameFilledInAfterTheTabDownloadsIsRepublished() {
        val beforeDownload = Snapshot("Title", "", listOf(entry("a", songName = ""), entry("b")))
        assertTrue(isRepublished(beforeDownload, snapshot("a", "b")))
    }

    @Test
    fun movingTextBetweenTitleAndDescriptionIsRepublished() {
        assertTrue(isRepublished(snapshot(title = "ab", description = "c"), snapshot(title = "a", description = "bc")))
    }

    @Test
    fun leavesSnapshotsOfPlaylistsThatAreNotOnThisDevice() {
        // e.g. a new device that hasn't synced the playlist yet: don't publish an empty playlist
        val shares = listOf(published(snapshot("a"), shareId = "s1", syncId = "notHereYet"))
        assertTrue(SharedPlaylist.planRepublish(shares, mapOf("p1" to snapshot("a", "b"))).isEmpty())
    }

    @Test
    fun republishesOnlyTheSharesThatAreOutOfDate() {
        val current = snapshot("a", "b")
        val edited = snapshot("a", "b", "c")
        val shares = listOf(
            published(current, shareId = "upToDate", syncId = "p1"),
            published(current, shareId = "stale", syncId = "p2"),
        )
        assertEquals(listOf("stale" to edited), SharedPlaylist.planRepublish(shares, mapOf("p1" to current, "p2" to edited)))
    }

    @Test
    fun republishesEveryShareOfTheSamePlaylist() {
        val old = snapshot("a")
        val current = snapshot("a", "b")
        val shares = listOf(published(old, shareId = "s1"), published(old, shareId = "s2"))
        assertEquals(listOf("s1" to current, "s2" to current), SharedPlaylist.planRepublish(shares, mapOf("p1" to current)))
    }
}
