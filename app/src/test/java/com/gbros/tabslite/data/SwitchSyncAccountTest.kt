package com.gbros.tabslite.data

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.PlaylistSync.SavedState
import com.gbros.tabslite.data.sync.PlaylistSync.SyncedState
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.SearchSyncState
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.sync.TagSyncState
import com.gbros.tabslite.data.tag.SongTag
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What [DataAccess.switchSyncAccount], [DataAccess.switchTagSyncAccount] and [DataAccess.switchSearchSyncAccount] store. A mistake in any of
 * them duplicates or deletes what the user has in an account, so each case is checked for all three.
 */
@RunWith(RobolectricTestRunner::class)
class SwitchSyncAccountTest {
    /** An in-memory database for each test */
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    /** The DAO under test */
    private val dataAccess = database.dataAccess()

    /** Closes the database after each test */
    @After
    fun close() = database.close()

    /** One kind of what syncs, so the same test runs for each */
    private interface Kind {
        /** Where the uid of the account that synced last is stored */
        val accountPreference: String

        /** Stores one called [name] with [syncId] */
        suspend fun add(name: String, syncId: String)

        /** Deletes the one with [syncId], leaving its sync state */
        suspend fun delete(syncId: String)

        /** The sync ID of each one, by name */
        suspend fun ids(): Map<String, String>

        /** Remembers that [syncId] matched the account's at [content] */
        suspend fun markSynced(syncId: String, content: PlaylistSync.Content)

        /** Every sync state with the current account */
        suspend fun states(): Set<SyncedState>

        /** The states kept for when [uid] returns */
        suspend fun saved(uid: String): Set<SavedState>

        /** Switches from [fromUid] to [toUid] */
        suspend fun switch(fromUid: String?, toUid: String)
    }

    /** The user's playlists */
    private val playlists = object : Kind {
        override val accountPreference = Preference.SYNC_ACCOUNT_UID
        override suspend fun add(name: String, syncId: String) {
            dataAccess.insert(Playlist(userCreated = true, title = name, dateCreated = 1, dateModified = 1, description = "", syncId = syncId))
        }
        override suspend fun delete(syncId: String) = dataAccess.deletePlaylist(dataAccess.getPlaylistBySyncId(syncId)!!.playlistId)
        override suspend fun ids() = dataAccess.getSyncedUserPlaylists().associate { it.title to it.syncId }
        override suspend fun markSynced(syncId: String, content: PlaylistSync.Content) =
            dataAccess.upsert(SyncState(syncId, content.hash, PlaylistSync.encode(content)))
        override suspend fun states() =
            dataAccess.getSyncStates().map { SyncedState(it.syncId, it.lastSyncedHash, PlaylistSync.decode(it.lastSyncedContent)) }.toSet()
        override suspend fun saved(uid: String) =
            dataAccess.getSavedSyncStates(uid).map { SavedState(it.syncId, it.localSyncId, it.lastSyncedHash, PlaylistSync.decode(it.lastSyncedContent)) }.toSet()
        override suspend fun switch(fromUid: String?, toUid: String) = dataAccess.switchSyncAccount(fromUid, toUid)
    }

    /** The user's tags for songs */
    private val tags = object : Kind {
        override val accountPreference = Preference.TAG_SYNC_ACCOUNT_UID
        override suspend fun add(name: String, syncId: String) {
            dataAccess.insert(SongTag(name = name, syncId = syncId, dateCreated = 1))
        }
        override suspend fun delete(syncId: String) = dataAccess.deleteTag(dataAccess.getTagBySyncId(syncId)!!.tagId)
        override suspend fun ids() = dataAccess.getTags().associate { it.name to it.syncId }
        override suspend fun markSynced(syncId: String, content: PlaylistSync.Content) =
            dataAccess.upsert(TagSyncState(syncId, content.hash, PlaylistSync.encode(content)))
        override suspend fun states() =
            dataAccess.getTagSyncStates().map { SyncedState(it.syncId, it.lastSyncedHash, PlaylistSync.decode(it.lastSyncedContent)) }.toSet()
        override suspend fun saved(uid: String) =
            dataAccess.getSavedTagSyncStates(uid).map { SavedState(it.syncId, it.localSyncId, it.lastSyncedHash, PlaylistSync.decode(it.lastSyncedContent)) }.toSet()
        override suspend fun switch(fromUid: String?, toUid: String) = dataAccess.switchTagSyncAccount(fromUid, toUid)
    }

    /** The searches the user saved */
    private val searches = object : Kind {
        override val accountPreference = Preference.SEARCH_SYNC_ACCOUNT_UID
        override suspend fun add(name: String, syncId: String) {
            dataAccess.insert(SavedSearch(name = name, syncId = syncId, dateCreated = 1))
        }
        override suspend fun delete(syncId: String) = dataAccess.deleteSavedSearch(dataAccess.getSavedSearchBySyncId(syncId)!!.id)
        override suspend fun ids() = dataAccess.getSavedSearches().associate { it.name.orEmpty() to it.syncId }
        override suspend fun markSynced(syncId: String, content: PlaylistSync.Content) =
            dataAccess.upsert(SearchSyncState(syncId, content.hash, PlaylistSync.encode(content)))
        override suspend fun states() =
            dataAccess.getSearchSyncStates().map { SyncedState(it.syncId, it.lastSyncedHash, PlaylistSync.decode(it.lastSyncedContent)) }.toSet()
        override suspend fun saved(uid: String) =
            dataAccess.getSavedSearchSyncStates(uid).map { SavedState(it.syncId, it.localSyncId, it.lastSyncedHash, PlaylistSync.decode(it.lastSyncedContent)) }.toSet()
        override suspend fun switch(fromUid: String?, toUid: String) = dataAccess.switchSearchSyncAccount(fromUid, toUid)
    }

    /** Runs [test] for each kind in the same database, so one kind's switch would also be caught changing another's */
    private fun forEachKind(test: suspend Kind.() -> Unit) = runBlocking {
        for (kind in listOf(playlists, tags, searches)) kind.test()
    }

    /** Content with the title [title] and one song */
    private fun content(title: String) = PlaylistSync.Content(title, "", listOf(PlaylistSync.Entry("tab", transpose = 2, dateAdded = 5)))

    /** The state [syncId] has once synced at [content] */
    private fun synced(syncId: String, content: PlaylistSync.Content) = SyncedState(syncId, content.hash, content)

    /** The state kept for [syncId], which was synced at [content] and is [localSyncId] here now */
    private fun kept(syncId: String, localSyncId: String?, content: PlaylistSync.Content) = SavedState(syncId, localSyncId, content.hash, content)

    /** The state kept for [syncId], which hadn't synced yet and is [localSyncId] here now */
    private fun keptUnsynced(syncId: String, localSyncId: String?) = SavedState(syncId, localSyncId, null, null)

    @Test
    fun anAccountGetsItsIdsAndStatesBackAfterSwitchingThroughOthers() = forEachKind {
        val inFirst = content("In first")
        val inSecond = content("In second")
        add("Road trip", "a1")
        add("Not synced", "a2")
        add("Deleted", "a3")
        markSynced("a1", inFirst)
        markSynced("a3", inFirst)
        delete("a3") // while the first account hadn't got the deletion yet

        switch("first", "second")
        val second = ids()
        assertEquals(setOf("Road trip", "Not synced"), second.keys)
        assertTrue(second.values.all(RemotePlaylists::isId))
        assertEquals(emptySet<SyncedState>(), states())
        assertEquals(
            setOf(kept("a1", second["Road trip"], inFirst), keptUnsynced("a2", second["Not synced"]), kept("a3", null, inFirst)),
            saved("first"),
        )
        assertEquals("second", dataAccess.getPreferenceValue(accountPreference))

        markSynced(second.getValue("Road trip"), inSecond)
        switch("second", "third")
        val third = ids()
        assertEquals(4, (second.values + third.values).toSet().size)
        // the first account's states follow what they're about to its newest IDs
        assertEquals(
            setOf(kept("a1", third["Road trip"], inFirst), keptUnsynced("a2", third["Not synced"]), kept("a3", null, inFirst)),
            saved("first"),
        )
        assertEquals(
            setOf(kept(second.getValue("Road trip"), third["Road trip"], inSecond), keptUnsynced(second.getValue("Not synced"), third["Not synced"])),
            saved("second"),
        )

        switch("third", "first")
        assertEquals(mapOf("Road trip" to "a1", "Not synced" to "a2"), ids())
        assertEquals(setOf(synced("a1", inFirst), synced("a3", inFirst)), states())
        assertEquals(emptySet<SavedState>(), saved("first"))
        assertEquals("first", dataAccess.getPreferenceValue(accountPreference))

        switch("first", "second")
        assertEquals(second, ids())
        assertEquals(setOf(synced(second.getValue("Road trip"), inSecond)), states())
    }

    @Test
    fun theFirstAccountOnADeviceGivesNewIdsAndKeepsNothing() = forEachKind {
        add("Road trip", "old")
        markSynced("old", content("Left over"))

        switch(null, "first")

        assertNotEquals("old", ids().getValue("Road trip"))
        assertEquals(emptySet<SyncedState>(), states())
        assertEquals(emptySet<SavedState>(), saved("first"))
        assertEquals("first", dataAccess.getPreferenceValue(accountPreference))
    }

    @Test
    fun oneDeletedWhileAnotherAccountWasSignedInHasNoStateOnReturning() = forEachKind {
        add("Road trip", "a1")
        markSynced("a1", content("Road trip"))

        switch("first", "second")
        delete(ids().getValue("Road trip"))
        switch("second", "first")

        // with a state but nothing here, sync would delete it from the first account
        assertEquals(emptySet<SyncedState>(), states())
    }

    @Test
    fun oneAddedWithAnotherAccountGetsANewIdOnReturning() = forEachKind {
        add("Road trip", "a1")
        switch("first", "second")
        add("Gig", "b2")

        switch("second", "first")

        assertEquals("a1", ids()["Road trip"])
        assertTrue(ids().getValue("Gig") !in setOf("a1", "b2"))
    }

    @Test
    fun aSwitchThatFailsChangesNothing() = forEachKind {
        add("Road trip", "a1")
        markSynced("a1", content("Road trip"))
        // the preference is written last, so everything before it has to be undone
        val sqlite = database.openHelper.writableDatabase
        sqlite.execSQL("CREATE TRIGGER refuse BEFORE INSERT ON preferences BEGIN SELECT RAISE(ABORT, 'refused'); END")

        assertThrows(SQLiteException::class.java) { runBlocking { switch("first", "second") } }
        sqlite.execSQL("DROP TRIGGER refuse")

        assertEquals(mapOf("Road trip" to "a1"), ids())
        assertEquals(setOf(synced("a1", content("Road trip"))), states())
        assertEquals(emptySet<SavedState>(), saved("first"))
    }

    @Test
    fun switchingOneKindLeavesTheOthersAlone() = runBlocking {
        val kinds = listOf(playlists, tags, searches)
        for (kind in kinds) {
            kind.add("Road trip", "a1")
            kind.markSynced("a1", content("Road trip"))
        }

        kinds.forEachIndexed { index, kind ->
            kind.switch("first", "second")
            assertNotEquals("a1", kind.ids()["Road trip"])
            for (other in kinds.drop(index + 1)) {
                assertEquals(mapOf("Road trip" to "a1"), other.ids())
                assertEquals(setOf(synced("a1", content("Road trip"))), other.states())
                assertEquals(emptySet<SavedState>(), other.saved("first"))
                assertEquals(null, dataAccess.getPreferenceValue(other.accountPreference))
            }
        }
    }

    @Test
    fun favoritesKeepsItsIdAndGetsItsStateBack() = runBlocking {
        val favorites = PlaylistSync.FAVORITES_SYNC_ID
        dataAccess.insert(Playlist(playlistId = Playlist.FAVORITES_PLAYLIST_ID, userCreated = false, title = "Favorites", dateCreated = 1, dateModified = 1, description = "", syncId = favorites))
        playlists.markSynced(favorites, content(""))

        playlists.switch("first", "second")
        assertEquals(favorites, dataAccess.getPlaylist(Playlist.FAVORITES_PLAYLIST_ID).syncId)
        assertEquals(emptySet<SyncedState>(), playlists.states())
        assertEquals(setOf(kept(favorites, favorites, content(""))), playlists.saved("first"))

        playlists.switch("second", "first")
        assertEquals(setOf(synced(favorites, content(""))), playlists.states())
    }

    @Test
    fun recentlyPlayedKeepsItsIdAndGetsItsStateBack() = runBlocking {
        val recentlyPlayed = SavedSearch.RECENTLY_PLAYED_SYNC_ID
        dataAccess.insert(SavedSearch.recentlyPlayed(now = 1))
        searches.add("Campfire", "a1")
        searches.markSynced(recentlyPlayed, content("Recent"))

        searches.switch("first", "second")
        assertEquals(recentlyPlayed, searches.ids()[""])
        assertNotEquals("a1", searches.ids()["Campfire"])
        assertEquals(emptySet<SyncedState>(), searches.states())

        searches.switch("second", "first")
        assertEquals(mapOf("" to recentlyPlayed, "Campfire" to "a1"), searches.ids())
        assertEquals(setOf(synced(recentlyPlayed, content("Recent"))), searches.states())
    }

    @Test
    fun savedSearchesFollowTheirTagsToEachAccountsIds() = runBlocking {
        tags.add("Campfire", "a1")
        tags.add("Slow", "a2")
        dataAccess.insert(SavedSearch(name = "Slow campfire songs", tags = listOf("a2", "a1", "deleted"), dateCreated = 1))

        tags.switch("first", "second")
        val second = tags.ids()
        assertEquals(listOf(second["Slow"], second["Campfire"], "deleted"), dataAccess.getSavedSearches().single().tags)

        tags.switch("second", "first")
        assertEquals(listOf("a2", "a1", "deleted"), dataAccess.getSavedSearches().single().tags)
    }
}
