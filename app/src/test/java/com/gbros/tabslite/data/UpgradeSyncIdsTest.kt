package com.gbros.tabslite.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.SyncState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Playlists from before sync used `playlists/{id}` have sync IDs the account can't save (UUIDs with
 * dashes); [DataAccess.upgradeSyncIds] gives them IDs it can, before they're synced.
 */
@RunWith(RobolectricTestRunner::class)
class UpgradeSyncIdsTest {
    /** An in-memory database for each test */
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    /** The DAO under test */
    private val dataAccess = database.dataAccess()

    /** Closes the database after each test */
    @After
    fun close() = database.close()

    /** A user-created playlist with ID [id] and sync ID [syncId] */
    private fun playlist(id: Int, syncId: String) =
        Playlist(playlistId = id, userCreated = true, title = "Playlist $id", dateCreated = 1L, dateModified = 1L, description = "", syncId = syncId)

    /** The stored sync ID of the playlist with ID [id] */
    private suspend fun syncIdOf(id: Int) = dataAccess.getPlaylist(id).syncId

    @Test
    fun dashedSyncIdsLoseTheirDashesAndKeepTheirSyncState() = runBlocking {
        dataAccess.insert(playlist(1, "ce7a899a-2195-4574-803b-3033bd130daa"))
        dataAccess.upsert(SyncState("ce7a899a-2195-4574-803b-3033bd130daa", "hash"))

        dataAccess.upgradeSyncIds()

        assertEquals("ce7a899a21954574803b3033bd130daa", syncIdOf(1))
        assertEquals(listOf(SyncState("ce7a899a21954574803b3033bd130daa", "hash")), dataAccess.getSyncStates())
    }

    @Test
    fun validAndFixedSyncIdsAreKept() = runBlocking {
        val valid = RemotePlaylists.newId()
        dataAccess.insert(playlist(1, valid))
        dataAccess.insert(playlist(Playlist.FAVORITES_PLAYLIST_ID, PlaylistSync.FAVORITES_SYNC_ID))
        dataAccess.insert(playlist(Playlist.TOP_TABS_PLAYLIST_ID, Playlist.TOP_TABS_SYNC_ID))

        dataAccess.upgradeSyncIds()

        assertEquals(valid, syncIdOf(1))
        assertEquals(PlaylistSync.FAVORITES_SYNC_ID, syncIdOf(Playlist.FAVORITES_PLAYLIST_ID))
        assertEquals(Playlist.TOP_TABS_SYNC_ID, syncIdOf(Playlist.TOP_TABS_PLAYLIST_ID))
    }

    @Test
    fun anUpgradedIdThatIsTakenGetsANewOne() = runBlocking {
        dataAccess.insert(playlist(1, "ce7a899a21954574803b3033bd130daa"))
        dataAccess.insert(playlist(2, "ce7a899a-2195-4574-803b-3033bd130daa"))

        dataAccess.upgradeSyncIds()

        assertEquals("ce7a899a21954574803b3033bd130daa", syncIdOf(1))
        assertTrue(RemotePlaylists.isId(syncIdOf(2)))
        assertTrue(syncIdOf(2) != syncIdOf(1))
    }
}
