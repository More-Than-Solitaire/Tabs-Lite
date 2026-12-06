package com.gbros.tabslite.data.sync

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The content hash a playlist had the last time this device and the account were in sync. Kept
 * separately from the playlist so that when a playlist is deleted here, sync can tell it was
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
)
