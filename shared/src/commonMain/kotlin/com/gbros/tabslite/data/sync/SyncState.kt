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

    /**
     * Whether [lastSyncedHash] was sent to the account but the server hasn't been seen to accept it.
     * The answer can come after the app was closed, so this is stored: if the account turns out not
     * to have it, [beforeUnconfirmed] is what they last matched at.
     */
    @ColumnInfo(name = "is_unconfirmed", defaultValue = "0") val isUnconfirmed: Boolean = false,

    /** While [isUnconfirmed], the [lastSyncedHash] the account last accepted, or null if none */
    @ColumnInfo(name = "confirmed_hash") val confirmedHash: String? = null,

    /** The content of [confirmedHash], if it's known */
    @ColumnInfo(name = "confirmed_content") val confirmedContent: String? = null,
) {
    /** This state once the server has accepted it */
    fun confirmed() = SyncState(syncId, lastSyncedHash, lastSyncedContent)

    /**
     * The state the account last accepted, for when it doesn't have this one: null if it never had
     * the playlist
     */
    fun beforeUnconfirmed(): SyncState? = if (isUnconfirmed) confirmedHash?.let { SyncState(syncId, it, confirmedContent) } else this

    companion object {
        /**
         * The sync state of a playlist that's in sync at [content]
         */
        fun of(syncId: String, content: PlaylistSync.Content) = SyncState(syncId, content.hash, PlaylistSync.encode(content))

        /**
         * The sync state of a playlist whose [content] was just sent to the account, which had [previous]
         */
        fun sent(syncId: String, content: PlaylistSync.Content, previous: SyncState?): SyncState {
            val accepted = previous?.beforeUnconfirmed()
            return of(syncId, content).copy(isUnconfirmed = true, confirmedHash = accepted?.lastSyncedHash, confirmedContent = accepted?.lastSyncedContent)
        }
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
