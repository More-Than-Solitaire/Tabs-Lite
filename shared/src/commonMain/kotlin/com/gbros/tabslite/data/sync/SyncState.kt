package com.gbros.tabslite.data.sync

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** A row of any kind's sync states. Each kind has a table of its own, as sync takes a state without its playlist for a deleted playlist. */
interface StoredSyncState {
    /** Its sync ID in the current account */
    val syncId: String
    /** [PlaylistSync.Content.hash] when this device and the account last matched */
    val lastSyncedHash: String
    /** The content then, as [PlaylistSync.encode] stores it; null if it isn't known */
    val lastSyncedContent: String?

    /** The state as [PlaylistSync] uses it, without the content if it can't be read */
    fun toSyncedState() = PlaylistSync.SyncedState(syncId, lastSyncedHash, PlaylistSync.decode(lastSyncedContent))
}

/** A row of any kind's states with accounts this device switched away from */
interface StoredSavedSyncState {
    /** Its sync ID in that account */
    val syncId: String
    /** As [PlaylistSync.SavedState.localSyncId] */
    val localSyncId: String?
    /** As [PlaylistSync.SavedState.hash] */
    val lastSyncedHash: String?
    /** [PlaylistSync.SavedState.content] as [PlaylistSync.encode] stores it */
    val lastSyncedContent: String?

    /** The state as [PlaylistSync] uses it, without the content if it can't be read */
    fun toSavedState() = PlaylistSync.SavedState(syncId, localSyncId, lastSyncedHash, PlaylistSync.decode(lastSyncedContent))
}

/**
 * Kept separately from the playlist so that when a playlist is deleted here, sync can tell it was
 * deleted (and delete it from the account) rather than never downloaded.
 */
@Entity(tableName = "sync_state")
data class SyncState(
    /** The playlist's sync ID ([com.gbros.tabslite.data.playlist.Playlist.syncId]) */
    @PrimaryKey @ColumnInfo(name = "sync_id") override val syncId: String,

    /** [PlaylistSync.Content.hash] when this device and the account last matched */
    @ColumnInfo(name = "last_synced_hash") override val lastSyncedHash: String,

    /**
     * The base a merge compares both sides with ([PlaylistSync.encode]). Null for sync states from older
     * versions, which merge without one.
     */
    @ColumnInfo(name = "last_synced_content") override val lastSyncedContent: String? = null,
) : StoredSyncState {
    companion object {
        /** The sync state of a playlist that's in sync at [content] */
        fun of(syncId: String, content: PlaylistSync.Content) = SyncState(syncId, content.hash, PlaylistSync.encode(content))
    }
}

/** With an account this device switched away from, kept until that account syncs here again */
@Entity(tableName = "saved_sync_state", primaryKeys = ["account_uid", "sync_id"])
data class SavedSyncState(
    /** The uid of the account this state was with */
    @ColumnInfo(name = "account_uid") val accountUid: String,
    /** The playlist's sync ID in that account */
    @ColumnInfo(name = "sync_id") override val syncId: String,
    /** As [PlaylistSync.SavedState.localSyncId] */
    @ColumnInfo(name = "local_sync_id") override val localSyncId: String?,
    /** As [PlaylistSync.SavedState.hash] */
    @ColumnInfo(name = "last_synced_hash") override val lastSyncedHash: String?,
    /** [PlaylistSync.SavedState.content] as [PlaylistSync.encode] stores it */
    @ColumnInfo(name = "last_synced_content") override val lastSyncedContent: String?,
) : StoredSavedSyncState

/** A tag's [SyncState], apart from the playlists' as sync takes a state without its playlist for a deleted playlist */
@Entity(tableName = "tag_sync_state")
data class TagSyncState(
    /** The tag's sync ID ([com.gbros.tabslite.data.tag.SongTag.syncId]) */
    @PrimaryKey @ColumnInfo(name = "sync_id") override val syncId: String,
    /** As [SyncState.lastSyncedHash] */
    @ColumnInfo(name = "last_synced_hash") override val lastSyncedHash: String,
    /** As [SyncState.lastSyncedContent] */
    @ColumnInfo(name = "last_synced_content") override val lastSyncedContent: String? = null,
) : StoredSyncState

/** A tag's [SavedSyncState] */
@Entity(tableName = "saved_tag_sync_state", primaryKeys = ["account_uid", "sync_id"])
data class SavedTagSyncState(
    /** The uid of the account this state was with */
    @ColumnInfo(name = "account_uid") val accountUid: String,
    /** The tag's sync ID in that account */
    @ColumnInfo(name = "sync_id") override val syncId: String,
    /** As [PlaylistSync.SavedState.localSyncId] */
    @ColumnInfo(name = "local_sync_id") override val localSyncId: String?,
    /** As [PlaylistSync.SavedState.hash] */
    @ColumnInfo(name = "last_synced_hash") override val lastSyncedHash: String?,
    /** [PlaylistSync.SavedState.content] as [PlaylistSync.encode] stores it */
    @ColumnInfo(name = "last_synced_content") override val lastSyncedContent: String?,
) : StoredSavedSyncState

/** A saved search's [SyncState], in a table of its own for the same reason as [TagSyncState] */
@Entity(tableName = "search_sync_state")
data class SearchSyncState(
    /** The search's sync ID ([com.gbros.tabslite.data.search.SavedSearch.syncId]) */
    @PrimaryKey @ColumnInfo(name = "sync_id") override val syncId: String,
    /** As [SyncState.lastSyncedHash] */
    @ColumnInfo(name = "last_synced_hash") override val lastSyncedHash: String,
    /** As [SyncState.lastSyncedContent] */
    @ColumnInfo(name = "last_synced_content") override val lastSyncedContent: String? = null,
) : StoredSyncState

/** The [SavedSyncState] of a saved search */
@Entity(tableName = "saved_search_sync_state", primaryKeys = ["account_uid", "sync_id"])
data class SavedSearchSyncState(
    /** The uid of the account this state was with */
    @ColumnInfo(name = "account_uid") val accountUid: String,
    /** The search's sync ID in that account */
    @ColumnInfo(name = "sync_id") override val syncId: String,
    /** As [PlaylistSync.SavedState.localSyncId] */
    @ColumnInfo(name = "local_sync_id") override val localSyncId: String?,
    /** As [PlaylistSync.SavedState.hash] */
    @ColumnInfo(name = "last_synced_hash") override val lastSyncedHash: String?,
    /** [PlaylistSync.SavedState.content] as [PlaylistSync.encode] stores it */
    @ColumnInfo(name = "last_synced_content") override val lastSyncedContent: String?,
) : StoredSavedSyncState
