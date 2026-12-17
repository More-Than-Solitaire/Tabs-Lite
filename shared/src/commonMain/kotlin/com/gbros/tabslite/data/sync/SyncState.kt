package com.gbros.tabslite.data.sync

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The content a playlist had the last time this device and the signed-in account were in sync.
 * Kept separately from the playlist so that when a playlist is deleted here, sync can tell it was
 * deleted (and delete it from the account) rather than never downloaded.
 */
@Entity(tableName = "sync_state")
data class SyncState(
    /**
     * The playlist's sync ID ([com.gbros.tabslite.data.playlist.Playlist.syncId])
     */
    @PrimaryKey @ColumnInfo(name = "sync_id") val syncId: String,

    /**
     * [PlaylistSync.Content.hash] when this device and the account last matched
     */
    @ColumnInfo(name = "last_synced_hash") val lastSyncedHash: String,

    /**
     * The content they matched at, as [PlaylistSync.encode] stores it: the base a merge compares
     * both sides with. Null for sync states from older versions, which merge without one.
     */
    @ColumnInfo(name = "last_synced_content") val lastSyncedContent: String? = null,
) {
    companion object {
        /**
         * The sync state of a playlist that's in sync at [content]
         */
        fun of(syncId: String, content: PlaylistSync.Content) = SyncState(syncId, content.hash, PlaylistSync.encode(content))
    }
}

/**
 * A playlist's sync state with an account this device switched away from, kept until that account
 * syncs here again ([PlaylistSync.SavedState] has what each field means)
 */
@Entity(tableName = "saved_sync_state", primaryKeys = ["account_uid", "sync_id"])
data class SavedSyncState(
    @ColumnInfo(name = "account_uid") val accountUid: String,
    @ColumnInfo(name = "sync_id") val syncId: String,
    @ColumnInfo(name = "local_sync_id") val localSyncId: String?,
    @ColumnInfo(name = "last_synced_hash") val lastSyncedHash: String?,
    @ColumnInfo(name = "last_synced_content") val lastSyncedContent: String?,
)
