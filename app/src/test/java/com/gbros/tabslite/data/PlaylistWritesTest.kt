package com.gbros.tabslite.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.tab.Tab
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Writes to playlists in [DataAccess] that must leave nothing behind or out: deleting a playlist,
 * adding to Favorites, and applying synced changes while the user edits the playlist
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistWritesTest {
    /** An in-memory database for each test */
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    /** The DAO under test */
    private val dataAccess = database.dataAccess()

    /** Closes the database after each test */
    @After
    fun close() = database.close()

    /** Inserts a user-created playlist and returns its ID */
    private suspend fun newPlaylist(title: String, syncId: String = Playlist.newSyncId(0)): Int =
        dataAccess.insert(Playlist(userCreated = true, title = title, dateCreated = 1L, dateModified = 1L, description = "", syncId = syncId)).toInt()

    /** The tab IDs of a playlist's entries, in order */
    private suspend fun tabIdsIn(playlistId: Int) = dataAccess.getOrderedEntriesInPlaylist(playlistId).map { it.tabId }

    /**
     * The stored links of a playlist's entries as tab -> (previous tab, next tab), read straight from
     * the table, since [DataAccess.getOrderedEntriesInPlaylist] repairs broken links
     */
    private suspend fun storedLinks(playlistId: Int): Map<String, Pair<String?, String?>> {
        val entries = dataAccess.getAllEntriesInPlaylist(playlistId)
        val tabOf = entries.associate { it.entryId to it.tabId }
        return entries.associate { it.tabId to (it.prevEntryId?.let(tabOf::getValue) to it.nextEntryId?.let(tabOf::getValue)) }
    }

    @Test
    fun appendingLinksEntriesBothWays() = runBlocking {
        val gig = newPlaylist("Gig")
        for (id in listOf("a", "b", "c")) dataAccess.appendToPlaylist(gig, id, transpose = 0)

        assertEquals(mapOf("a" to (null to "b"), "b" to ("a" to "c"), "c" to ("b" to null)), storedLinks(gig))
    }

    @Test
    fun movingAnEntryRelinksItsNeighboursBothWays() = runBlocking {
        val gig = newPlaylist("Gig")
        for (id in listOf("a", "b", "c")) dataAccess.appendToPlaylist(gig, id, transpose = 0)
        val ids = dataAccess.getAllEntriesInPlaylist(gig).associate { it.tabId to it.entryId }

        dataAccess.moveEntry(ids.getValue("a"), ids.getValue("c"), after = true)

        assertEquals(mapOf("b" to (null to "c"), "c" to ("b" to "a"), "a" to ("c" to null)), storedLinks(gig))
    }

    @Test
    fun removingAnEntryFromTheMiddleJoinsItsNeighboursBothWays() = runBlocking {
        val gig = newPlaylist("Gig")
        for (id in listOf("a", "b", "c")) dataAccess.appendToPlaylist(gig, id, transpose = 0)
        val middle = dataAccess.getAllEntriesInPlaylist(gig).first { it.tabId == "b" }

        dataAccess.removeEntryFromPlaylist(middle)

        assertEquals(mapOf("a" to (null to "c"), "c" to ("a" to null)), storedLinks(gig))
    }

    @Test
    fun aRestoredEntryIsBackWhereItWas() = runBlocking {
        for (removed in listOf("a", "b", "c")) {
            val gig = newPlaylist("Gig")
            for (id in listOf("a", "b", "c")) dataAccess.appendToPlaylist(gig, id, transpose = 2)
            val before = storedLinks(gig)

            val entry = dataAccess.removeEntryFromPlaylist(dataAccess.getAllEntriesInPlaylist(gig).first { it.tabId == removed })!!
            dataAccess.restoreEntry(entry)

            assertEquals(before, storedLinks(gig))
            val restored = dataAccess.getAllEntriesInPlaylist(gig).single { it.tabId == removed }
            assertEquals(entry.dateAdded to 2, restored.dateAdded to restored.transpose)
        }
    }

    @Test
    fun aRestoredEntryGoesBesideTheNeighbourThatIsLeft() = runBlocking {
        val gig = newPlaylist("Gig")
        for (id in listOf("a", "b", "c", "d")) dataAccess.appendToPlaylist(gig, id, transpose = 0)
        val entries = dataAccess.getAllEntriesInPlaylist(gig).associateBy { it.tabId }

        val removed = dataAccess.removeEntryFromPlaylist(entries.getValue("b"))!!
        dataAccess.removeEntryFromPlaylist(entries.getValue("a"))
        dataAccess.restoreEntry(removed)

        assertEquals(listOf("b", "c", "d"), tabIdsIn(gig))
    }

    @Test
    fun anEntryIsNotRestoredToADeletedPlaylist() = runBlocking {
        val gig = newPlaylist("Gig")
        dataAccess.appendToPlaylist(gig, "a", transpose = 0)
        val removed = dataAccess.removeEntryFromPlaylist(dataAccess.getAllEntriesInPlaylist(gig).single())!!
        dataAccess.deletePlaylist(gig)

        dataAccess.restoreEntry(removed)

        assertEquals(emptyList<String>(), tabIdsIn(gig))
    }

    @Test
    fun deletingAPlaylistDeletesItsEntries() = runBlocking {
        dataAccess.upsert(Tab(tabId = "1", songName = "Wonderwall", content = "[ch]Em7[/ch]"))
        val gig = newPlaylist("Gig")
        dataAccess.appendToPlaylist(gig, "1", transpose = 0)

        dataAccess.deletePlaylist(gig)

        assertEquals(emptyList<String>(), tabIdsIn(gig))
        assertFalse(dataAccess.getTabMembership("1").inPlaylist)
        // its tab is no longer kept for a playlist
        assertEquals(1, dataAccess.clearContentOfUnsavedTabs(emptyList()))
    }

    @Test
    fun aTabIsOnlyAddedToFavoritesOnce() = runBlocking {
        dataAccess.appendToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, "1", transpose = 0)
        dataAccess.appendToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, "1", transpose = 0)

        assertEquals(listOf("1"), tabIdsIn(Playlist.FAVORITES_PLAYLIST_ID))
    }

    @Test
    fun aPlaylistCanHaveATabMoreThanOnce() = runBlocking {
        val gig = newPlaylist("Gig")
        dataAccess.appendToPlaylist(gig, "1", transpose = 0)
        dataAccess.appendToPlaylist(gig, "1", transpose = 0)

        assertEquals(listOf("1", "1"), tabIdsIn(gig))
    }

    @Test
    fun syncedContentIsAppliedWhenThePlaylistHasntChangedSincePlanning() = runBlocking {
        val gig = newPlaylist("Gig", syncId = "gig")
        dataAccess.appendToPlaylist(gig, "1", transpose = 0)
        val planned = dataAccess.localSyncHash("gig")

        val remote = PlaylistSync.Content("Gig", "", listOf(PlaylistSync.Entry("1", 0, 0L), PlaylistSync.Entry("2", 0, 0L)))
        assertTrue(dataAccess.applySyncedPlaylist("gig", 1L, remote, expectedLocalHash = planned))

        assertEquals(listOf("1", "2"), tabIdsIn(gig))
    }

    @Test
    fun syncedContentDoesntOverwriteATabAddedSincePlanning() = runBlocking {
        val gig = newPlaylist("Gig", syncId = "gig")
        dataAccess.appendToPlaylist(gig, "1", transpose = 0)
        val planned = dataAccess.localSyncHash("gig")
        // the user adds a tab while the sync is planned
        dataAccess.appendToPlaylist(gig, "3", transpose = 0)

        val remote = PlaylistSync.Content("Gig", "", listOf(PlaylistSync.Entry("1", 0, 0L), PlaylistSync.Entry("2", 0, 0L)))
        assertFalse(dataAccess.applySyncedPlaylist("gig", 1L, remote, expectedLocalHash = planned))

        assertEquals(listOf("1", "3"), tabIdsIn(gig))
    }

    @Test
    fun aPlaylistDeletedElsewhereIsKeptIfItWasEditedSincePlanning() = runBlocking {
        val gig = newPlaylist("Gig", syncId = "gig")
        val planned = dataAccess.localSyncHash("gig")
        dataAccess.appendToPlaylist(gig, "1", transpose = 0)

        assertFalse(dataAccess.deleteSyncedPlaylist("gig", expectedLocalHash = planned))
        assertNotNull(dataAccess.getPlaylistBySyncId("gig"))

        assertTrue(dataAccess.deleteSyncedPlaylist("gig", expectedLocalHash = dataAccess.localSyncHash("gig")))
        assertEquals(null, dataAccess.getPlaylistBySyncId("gig"))
        assertEquals(emptyList<String>(), tabIdsIn(gig))
    }

    @Test
    fun aPlaylistDeletedHereSinceIsntCreatedAgain() = runBlocking {
        val gig = newPlaylist("Gig", syncId = "gig")
        val planned = dataAccess.localSyncHash("gig")
        dataAccess.deletePlaylist(gig)

        val remote = PlaylistSync.Content("Gig", "", listOf(PlaylistSync.Entry("2", 0, 0L)))
        assertFalse(dataAccess.applySyncedPlaylist("gig", 1L, remote, expectedLocalHash = planned))

        assertEquals(null, dataAccess.getPlaylistBySyncId("gig"))
    }

    @Test
    fun changingAPlaylistUpdatesWhenItWasModified() = runBlocking {
        suspend fun modifiedBy(change: suspend (playlistId: Int) -> Unit): Boolean {
            val id = newPlaylist("Gig")
            for (tab in listOf("a", "b")) dataAccess.appendToPlaylist(id, tab, transpose = 0)
            dataAccess.setModified(id, now = 1L)
            change(id)
            return dataAccess.getPlaylist(id).dateModified > 1L
        }
        suspend fun entry(id: Int, tab: String) = dataAccess.getAllEntriesInPlaylist(id).first { it.tabId == tab }

        assertTrue(modifiedBy { dataAccess.appendToPlaylist(it, "c", transpose = 0) })
        assertTrue(modifiedBy { dataAccess.removeEntryFromPlaylist(entry(it, "a")) })
        assertTrue(modifiedBy { dataAccess.moveEntry(entry(it, "a").entryId, entry(it, "b").entryId, after = true) })
        assertTrue(modifiedBy { dataAccess.updateTitle(it, "Wedding") })
        assertTrue(modifiedBy { dataAccess.updateDescription(it, "Saturday") })
        // leaving the title field as it was isn't a change
        assertFalse(modifiedBy { dataAccess.updateTitle(it, "Gig") })
    }
}
