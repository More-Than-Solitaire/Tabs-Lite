package com.gbros.tabslite.data.playlist

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gbros.tabslite.data.playlist.Playlist.Companion.FAVORITES_PLAYLIST_ID
import com.gbros.tabslite.data.playlist.Playlist.Companion.TOP_TABS_PLAYLIST_ID
import com.gbros.tabslite.data.sync.PlaylistSync
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/**
 * The reserved playlists' rows are inserted on launch by [com.gbros.tabslite.data.DefaultData], so
 * Favorites can have entries before it has a row.
 */
@Serializable
@Entity(tableName = "playlist", indices = [Index(value = ["sync_id"], unique = true)])
data class Playlist(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val playlistId: Int = 0,

    /**
     * False for Popular. Not a way to tell the user's playlists apart, since Favorites is stored
     * with true and written to backups with false: use [isUserPlaylist].
     */
    @ColumnInfo(name = "user_created") val userCreated: Boolean,

    @ColumnInfo(name = "title") val title: String,

    /** In milliseconds ([kotlin.time.Clock.System]) */
    @ColumnInfo(name = "date_created") val dateCreated: Long,

    /** In milliseconds ([kotlin.time.Clock.System]) */
    @ColumnInfo(name = "date_modified") val dateModified: Long,

    @ColumnInfo(name = "description") val description: String,

    /** The account's `playlists/{syncId}` document. Unlike [playlistId], it's the same on every device. */
    @ColumnInfo(name = "sync_id", defaultValue = "''") val syncId: String = newSyncId(playlistId)
) {
    override fun toString() = title

    companion object {
        /** Favorites shares one fixed ID across devices so they merge. */
        fun newSyncId(playlistId: Int): String = when (playlistId) {
            FAVORITES_PLAYLIST_ID -> PlaylistSync.FAVORITES_SYNC_ID
            TOP_TABS_PLAYLIST_ID -> TOP_TABS_SYNC_ID
            else -> Uuid.random().toHexString()
        }

        /** Popular is never synced */
        const val TOP_TABS_SYNC_ID = "top-tabs"

        const val FAVORITES_PLAYLIST_ID = -1

        const val TOP_TABS_PLAYLIST_ID = -2

        /** Negative IDs are reserved */
        const val FIRST_USER_PLAYLIST_ID = 0

        fun isUserPlaylist(playlistId: Int): Boolean = playlistId >= FIRST_USER_PLAYLIST_ID
    }
}