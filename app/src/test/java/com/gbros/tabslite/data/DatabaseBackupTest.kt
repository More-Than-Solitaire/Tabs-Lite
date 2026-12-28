package com.gbros.tabslite.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.sync.TagSyncState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The copy of the user's data the Apple TV app restores when the system has emptied its database */
@RunWith(RobolectricTestRunner::class)
class DatabaseBackupTest {
    /** Every database a test opened */
    private val databases = mutableListOf<AppDatabase>()

    /** What the device kept */
    private val storage = object : BackupStorage {
        var text: String? = null
        override fun read() = text
        override fun write(text: String) {
            this.text = text
        }
    }

    /** The DAO of a new, empty database, as after the system deleted it */
    private fun emptyDatabase(): DataAccess = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
        .also(databases::add)
        .dataAccess()

    /** Closes the databases after each test */
    @After
    fun close() = databases.forEach { it.close() }

    /** Starts the app on [dataAccess] as the Apple TV app does; returns the backup and whether it restored anything */
    private suspend fun start(dataAccess: DataAccess, maxLength: Int = DatabaseBackup.MAX_LENGTH): Pair<DatabaseBackup, Boolean> {
        val backup = DatabaseBackup(dataAccess, storage, maxLength)
        val restored = backup.restoreIfEmptied()
        DefaultData.insert(dataAccess)
        return backup to restored
    }

    /** Adds a playlist named [title] with [tabIds] and returns its ID */
    private suspend fun DataAccess.addPlaylist(title: String, vararg tabIds: String): Int {
        val playlist = Playlist(userCreated = true, title = title, dateCreated = 5, dateModified = 6, description = "For $title")
        return insertPlaylistWithTabs(playlist, tabIds.map { it to 2 })
    }

    @Test
    fun everythingTheUserSavedComesBack() = runBlocking {
        val before = emptyDatabase()
        val (backup, restored) = start(before)
        assertFalse("nothing to restore on the first start", restored)
        before.appendToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, "a", 0)
        before.appendToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, "b", -3)
        before.addPlaylist("Gig", "c", "a", "c")
        before.changeTags(listOf("a", "z"), emptySet(), emptySet(), listOf(TagRepository.NewTag("Campfire", "#123ABC")), now = 7)
        before.upsert(Preference(Preference.USE_FLATS, "true"))
        before.upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, "someone@example.com"))
        val saved = before.getSavedData()
        backup.update()

        val after = emptyDatabase()
        assertTrue(start(after).second)

        assertEquals(saved, after.getSavedData())
        assertEquals(listOf("a" to 0, "b" to -3), after.getOrderedEntriesInPlaylist(Playlist.FAVORITES_PLAYLIST_ID).map { it.tabId to it.transpose })
        val gig = after.getPlaylists().single()
        assertEquals(before.getPlaylists().single().copy(playlistId = gig.playlistId), gig)
        assertEquals(listOf("c", "a", "c"), after.getOrderedEntriesInPlaylist(gig.playlistId).map { it.tabId })
        assertEquals(before.getTags().map { it.name to it.syncId }, after.getTags().map { it.name to it.syncId })
        assertEquals(setOf("a", "z"), after.getTaggedTabs().map { it.tabId }.toSet())
        assertEquals("true", after.getPreferenceValue(Preference.USE_FLATS))
        assertNull(after.getPreferenceValue(Preference.PENDING_SIGN_IN_EMAIL))
    }

    @Test
    fun aDatabaseThatIsStillThereIsLeftAlone() = runBlocking {
        val dataAccess = emptyDatabase()
        val (backup) = start(dataAccess)
        val gig = dataAccess.addPlaylist("Gig", "a")
        backup.update()
        dataAccess.deletePlaylist(gig)

        assertFalse(start(dataAccess).second)

        assertEquals(emptyList<Playlist>(), dataAccess.getPlaylists())
    }

    @Test
    fun aSyncedPlaylistIsStillKnownToMatchTheAccount() = runBlocking {
        val before = emptyDatabase()
        val (backup) = start(before)
        before.addPlaylist("Gig", "a", "b")
        val syncId = before.getPlaylists().single().syncId
        before.upsert(SyncState(syncId, before.localSyncHash(syncId)!!))
        before.upsert(Preference(Preference.SYNC_ACCOUNT_UID, "uid"))
        backup.update()

        val after = emptyDatabase()
        start(after)

        // the same hash means it hasn't changed here, so what changed in the account wins
        assertEquals(mapOf(syncId to after.localSyncHash(syncId)), after.getSyncStates().associate { it.syncId to it.lastSyncedHash })
        assertEquals("uid", after.getPreferenceValue(Preference.SYNC_ACCOUNT_UID))
    }

    @Test
    fun aSyncedTagIsStillKnownToMatchTheAccount() = runBlocking {
        val before = emptyDatabase()
        val (backup) = start(before)
        before.changeTags(listOf("a"), emptySet(), emptySet(), listOf(TagRepository.NewTag("Campfire", "#123ABC")), now = 0)
        val syncId = before.getTags().single().syncId
        before.upsert(TagSyncState(syncId, before.tagSyncHash(syncId)!!))
        backup.update()

        val after = emptyDatabase()
        start(after)

        assertEquals(mapOf(syncId to after.tagSyncHash(syncId)), after.getTagSyncStates().associate { it.syncId to it.lastSyncedHash })
    }

    @Test
    fun aCopyThatWouldBeTooLongLeavesOutTheLastPlaylists() = runBlocking {
        val before = emptyDatabase()
        val (backup) = start(before, maxLength = 1_000)
        before.appendToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, "favorite", 0)
        before.addPlaylist("Short", "a")
        before.addPlaylist("Long", *Array(100) { "tab-$it" })
        backup.update()
        assertTrue(storage.text!!.length <= 1_000)

        val after = emptyDatabase()
        start(after)

        assertEquals(listOf("Short"), after.getPlaylists().map { it.title })
        assertTrue(after.tabExistsInFavorites("favorite"))
    }

    @Test
    fun aCopyThatCantBeReadIsKept() = runBlocking {
        storage.text = "not a copy"
        val dataAccess = emptyDatabase()
        val (backup, restored) = start(dataAccess)
        assertFalse(restored)

        backup.update()

        assertEquals("not a copy", storage.text)
    }
}
