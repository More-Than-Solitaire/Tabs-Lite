package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/** Syncs Favorites and the user's playlists with their account */
class PlaylistSyncer(
    /** The local database */
    private val dataAccess: DataAccess,
    account: AccountRepository,
    /** The account's playlist documents */
    private val store: RemotePlaylistStore,
    scope: CoroutineScope,
) : DocumentSyncer<PlaylistSyncer.Account>("playlist", account, scope) {
    /** The account being synced: its [uid], and how its document IDs map to sync IDs */
    class Account(val uid: String, val ids: RemotePlaylists.Ids)

    /**
     * Playlists from older versions get valid IDs, since the account can't save their old ones. If a different
     * account synced last, the playlists get this account's sync IDs, since it can't write the previous account's documents.
     */
    override suspend fun prepareLocal(uid: String) {
        dataAccess.upgradeSyncIds()
        val previousUid = dataAccess.getPreferenceValue(Preference.SYNC_ACCOUNT_UID)
        if (previousUid != uid) dataAccess.switchSyncAccount(previousUid, uid)
    }

    override suspend fun open(uid: String): Account = Account(uid, RemotePlaylists.Ids(favoritesId = resolveFavoritesId(uid)))

    /**
     * A transaction, so two devices syncing for the first time agree on one. Needs the server, so it
     * retries until it's reached.
     */
    private suspend fun resolveFavoritesId(uid: String): String {
        var retryDelay = RESTART_MIN_MS
        while (true) {
            try {
                return store.getOrCreateFavoritesId(uid, RemotePlaylists::newId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't load the account's Favorites ID", ex)
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(RESTART_MAX_MS)
            }
        }
    }

    override fun observeRemote(account: Account): Flow<RemotePlaylistStore.Snapshot> = store.observeOwned(account.uid)

    override fun observeLocalChanges(): Flow<Int> = dataAccess.observePlaylistChanges()

    /** This device's synced user playlists, plus Favorites */
    override suspend fun loadLocal(): List<PlaylistSync.LocalPlaylist> {
        val userPlaylists = dataAccess.getSyncedUserPlaylists()
            .map { playlist ->
                PlaylistSync.LocalPlaylist(
                    syncId = playlist.syncId,
                    dateCreated = playlist.dateCreated,
                    content = PlaylistSync.contentOf(playlist.syncId, playlist.title, playlist.description, loadEntries(playlist.playlistId)),
                )
            }

        // Favorites always exists, even before its playlist row is created on first launch, so it's
        // never mistaken for deleted
        val favorites = PlaylistSync.LocalPlaylist(
            syncId = PlaylistSync.FAVORITES_SYNC_ID,
            dateCreated = 0L,
            content = PlaylistSync.contentOf(PlaylistSync.FAVORITES_SYNC_ID, "", "", loadEntries(Playlist.FAVORITES_PLAYLIST_ID)),
        )
        return userPlaylists + favorites
    }

    /** The synced entries of [playlistId], in playlist order */
    private suspend fun loadEntries(playlistId: Int): List<PlaylistSync.Entry> =
        dataAccess.getOrderedEntriesInPlaylist(playlistId).map { it.toSyncEntry() }

    override fun syncIdOf(account: Account, documentId: String): String = account.ids.toLocal(documentId)

    override suspend fun readRemote(account: Account, syncId: String): Map<String, Any?>? = store.read(account.ids.toRemote(syncId))

    override suspend fun writeRemote(account: Account, syncId: String, fields: Map<String, Any>, unchanged: (Map<String, Any?>?) -> Boolean): Boolean =
        store.mergeIfUnchanged(account.ids.toRemote(syncId), fields, unchanged)

    override fun parse(syncId: String, fields: Map<String, Any?>): PlaylistSync.RemotePlaylist = RemotePlaylists.parseRemote(syncId, fields)

    /** With the tabs' song and artist names */
    override suspend fun documentOf(account: Account, dateCreated: Long, content: PlaylistSync.Content): Map<String, Any> =
        RemotePlaylists.document(account.uid, dateCreated, content, dataAccess.loadTabNames(content.entries.map { it.tabId }))

    override fun tombstoneOf(account: Account): Map<String, Any> = RemotePlaylists.tombstone(account.uid)

    override fun canDelete(syncId: String): Boolean = syncId != PlaylistSync.FAVORITES_SYNC_ID

    override suspend fun loadStates(): List<PlaylistSync.SyncedState> =
        dataAccess.getSyncStates().map { PlaylistSync.SyncedState(it.syncId, it.lastSyncedHash, PlaylistSync.decode(it.lastSyncedContent)) }

    override suspend fun saveState(syncId: String, content: PlaylistSync.Content) = dataAccess.upsert(SyncState.of(syncId, content))

    override suspend fun forgetState(syncId: String) = dataAccess.deleteSyncState(syncId)

    override suspend fun applyRemote(syncId: String, dateCreated: Long, content: PlaylistSync.Content, localHash: String?): Boolean =
        dataAccess.applySyncedPlaylist(syncId, dateCreated, content, localHash)

    override suspend fun deleteLocal(syncId: String, localHash: String?): Boolean = dataAccess.deleteSyncedPlaylist(syncId, localHash)

    override fun reportFinished(outcome: UsageMetrics.Outcome) = UsageMetrics.playlistSyncFinished(outcome)
}
