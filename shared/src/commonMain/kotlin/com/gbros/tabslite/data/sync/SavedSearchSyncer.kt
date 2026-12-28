package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.utilities.UsageMetrics
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

/** Syncs the searches the user saved with their account, as [PlaylistSyncer] does playlists. Which songs were opened and played stays on each device. */
class SavedSearchSyncer(
    /** The local database */
    private val dataAccess: DataAccess,
    account: AccountRepository,
    /** The account's saved search documents */
    private val store: RemoteSavedSearchStore,
    scope: CoroutineScope,
) : DocumentSyncer<String>("saved search", account, scope) {
    override suspend fun prepareLocal(uid: String) {
        val previousUid = dataAccess.getPreferenceValue(Preference.SEARCH_SYNC_ACCOUNT_UID)
        if (previousUid != uid) dataAccess.switchSearchSyncAccount(previousUid, uid)
    }

    override suspend fun open(uid: String): String = uid

    override fun observeRemote(account: String): Flow<RemotePlaylistStore.Snapshot> = store.observe(account)

    override fun observeLocalChanges(): Flow<Int> = dataAccess.observeSavedSearchChanges()

    override suspend fun loadLocal(): List<PlaylistSync.LocalPlaylist> =
        dataAccess.getSavedSearches().map { PlaylistSync.LocalPlaylist(it.syncId, it.dateCreated, RemoteSavedSearches.contentOf(it)) }

    override suspend fun readRemote(account: String, syncId: String): Map<String, Any?>? = store.read(account, syncId)

    override suspend fun writeRemote(account: String, syncId: String, fields: Map<String, Any>, unchanged: (Map<String, Any?>?) -> Boolean): Boolean =
        store.mergeIfUnchanged(account, syncId, fields, unchanged)

    override fun parse(syncId: String, fields: Map<String, Any?>): PlaylistSync.RemotePlaylist = RemoteSavedSearches.parse(syncId, fields)

    override suspend fun documentOf(account: String, dateCreated: Long, content: PlaylistSync.Content): Map<String, Any> = RemoteSavedSearches.document(dateCreated, content)

    override fun tombstoneOf(account: String): Map<String, Any> = RemoteSavedSearches.tombstone()

    /**
     * "Recently played" counts as in sync from the start, as it was added: every device has the same one, so one that was only renamed or
     * deleted on another device isn't a conflict, and one deleted here before signing in is deleted from the account.
     */
    override suspend fun loadStates(): List<PlaylistSync.SyncedState> {
        val states = dataAccess.getSearchSyncStates().map { PlaylistSync.SyncedState(it.syncId, it.lastSyncedHash, PlaylistSync.decode(it.lastSyncedContent)) }
        val wasAdded = dataAccess.getPreferenceValue(Preference.RECENTLY_PLAYED_ADDED) != null
        if (!wasAdded || states.any { it.syncId == SavedSearch.RECENTLY_PLAYED_SYNC_ID }) return states
        val content = RemoteSavedSearches.contentOf(SavedSearch.recentlyPlayed(now = 0))
        return states + PlaylistSync.SyncedState(SavedSearch.RECENTLY_PLAYED_SYNC_ID, content.hash, content)
    }

    override suspend fun saveState(syncId: String, content: PlaylistSync.Content) =
        dataAccess.upsert(SearchSyncState(syncId, content.hash, PlaylistSync.encode(content)))

    override suspend fun forgetState(syncId: String) = dataAccess.deleteSearchSyncState(syncId)

    override suspend fun applyRemote(syncId: String, dateCreated: Long, content: PlaylistSync.Content, localHash: String?): Boolean =
        dataAccess.applySyncedSearch(syncId, dateCreated, content, localHash, now = Clock.System.now().toEpochMilliseconds())

    override suspend fun deleteLocal(syncId: String, localHash: String?): Boolean = dataAccess.deleteSyncedSearch(syncId, localHash)

    override fun reportFinished(outcome: UsageMetrics.Outcome) = UsageMetrics.savedSearchSyncFinished(outcome)
}
