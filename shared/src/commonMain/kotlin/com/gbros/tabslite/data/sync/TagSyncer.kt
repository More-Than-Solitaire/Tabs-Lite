package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

/** Syncs the user's tags for songs with their account, as [PlaylistSyncer] does playlists */
class TagSyncer(
    /** The local database */
    private val dataAccess: DataAccess,
    account: AccountRepository,
    /** The account's tag documents */
    private val store: RemoteTagStore,
    scope: CoroutineScope,
) : DocumentSyncer<String>("tag", account, scope) {
    override suspend fun prepareLocal(uid: String) {
        val previousUid = dataAccess.getPreferenceValue(Preference.TAG_SYNC_ACCOUNT_UID)
        if (previousUid != uid) dataAccess.switchTagSyncAccount(previousUid, uid)
    }

    override suspend fun open(uid: String): String = uid

    override fun observeRemote(account: String): Flow<RemotePlaylistStore.Snapshot> = store.observe(account)

    override fun observeLocalChanges(): Flow<Int> = dataAccess.observeTagChanges()

    override suspend fun loadLocal(): List<PlaylistSync.LocalPlaylist> = dataAccess.getLocalTags()

    override suspend fun readRemote(account: String, syncId: String): Map<String, Any?>? = store.read(account, syncId)

    override suspend fun writeRemote(account: String, syncId: String, fields: Map<String, Any>, unchanged: (Map<String, Any?>?) -> Boolean): Boolean =
        store.mergeIfUnchanged(account, syncId, fields, unchanged)

    override fun parse(syncId: String, fields: Map<String, Any?>): PlaylistSync.RemotePlaylist = RemoteTags.parse(syncId, fields)

    override suspend fun documentOf(account: String, dateCreated: Long, content: PlaylistSync.Content): Map<String, Any> = RemoteTags.document(dateCreated, content)

    override fun tombstoneOf(account: String): Map<String, Any> = RemoteTags.tombstone()

    // merging keeps an order, but a tag's songs have none
    override fun normalized(content: PlaylistSync.Content): PlaylistSync.Content = RemoteTags.contentOf(content.title, RemoteTags.colorOf(content), content.entries)

    override suspend fun loadStates(): List<PlaylistSync.SyncedState> =
        dataAccess.getTagSyncStates().map { PlaylistSync.SyncedState(it.syncId, it.lastSyncedHash, PlaylistSync.decode(it.lastSyncedContent)) }

    override suspend fun saveState(syncId: String, content: PlaylistSync.Content) =
        dataAccess.upsert(TagSyncState(syncId, content.hash, PlaylistSync.encode(content)))

    override suspend fun forgetState(syncId: String) = dataAccess.deleteTagSyncState(syncId)

    override suspend fun applyRemote(syncId: String, dateCreated: Long, content: PlaylistSync.Content, localHash: String?): Boolean =
        dataAccess.applySyncedTag(syncId, dateCreated, content, localHash)

    override suspend fun deleteLocal(syncId: String, localHash: String?): Boolean = dataAccess.deleteSyncedTag(syncId, localHash)

    override fun reportFinished(outcome: UsageMetrics.Outcome) = UsageMetrics.tagSyncFinished(outcome)
}
