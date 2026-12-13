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
 * A playlist on the device: one of the user's, or one of the two reserved ones, Favorites
 * ([FAVORITES_PLAYLIST_ID]) and Popular ([TOP_TABS_PLAYLIST_ID]). The reserved playlists' rows are
 * inserted on launch by [com.gbros.tabslite.data.DefaultData], so Favorites can have entries
 * before it has a row.
 */
@Serializable
@Entity(tableName = "playlist", indices = [Index(value = ["sync_id"], unique = true)])
data class Playlist(
    /**
     * The identifier for this playlist
     */
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val playlistId: Int = 0,

    /**
     * False for Popular. Not a way to tell the user's playlists apart, since Favorites is stored
     * with true and written to backups with false: use [isUserPlaylist].
     */
    @ColumnInfo(name = "user_created") val userCreated: Boolean,

    /**
     * The human-readable title of this playlist
     */
    @ColumnInfo(name = "title") val title: String,

    /**
     * The date/time this playlist was created in milliseconds ([kotlin.time.Clock.System])
     */
    @ColumnInfo(name = "date_created") val dateCreated: Long,

    /**
     * The date/time this playlist was last modified in milliseconds ([kotlin.time.Clock.System]). Can be used for sorting
     */
    @ColumnInfo(name = "date_modified") val dateModified: Long,

    /**
     * The human-readable description of this playlist
     */
    @ColumnInfo(name = "description") val description: String,

    /**
     * The ID that identifies this playlist on every device in a Tabs Lite Pro account
     * (the account's `playlists/{syncId}` document). Unlike [playlistId], it's the same on every device.
     */
    @ColumnInfo(name = "sync_id", defaultValue = "''") val syncId: String = newSyncId(playlistId)
) {
    override fun toString() = title

    companion object {
        /**
         * A sync ID for a new playlist. Favorites shares one fixed ID across devices so they merge.
         */
        fun newSyncId(playlistId: Int): String = when (playlistId) {
            FAVORITES_PLAYLIST_ID -> PlaylistSync.FAVORITES_SYNC_ID
            TOP_TABS_PLAYLIST_ID -> TOP_TABS_SYNC_ID
            else -> Uuid.random().toHexString()
        }

        /**
         * The sync ID of the Popular playlist, which is never synced
         */
        const val TOP_TABS_SYNC_ID = "top-tabs"

        /**
         * The reserved playlist ID for the Favorites system playlist
         */
        const val FAVORITES_PLAYLIST_ID = -1

        /**
         * The reserved playlist ID for the Popular/Top Tabs system playlist
         */
        const val TOP_TABS_PLAYLIST_ID = -2

        /**
         * The lowest ID a playlist of the user's can have: negative IDs are reserved
         */
        const val FIRST_USER_PLAYLIST_ID = 0

        /**
         * Whether [playlistId] is one of the user's playlists, not a reserved one (Favorites, Popular)
         */
        fun isUserPlaylist(playlistId: Int): Boolean = playlistId >= FIRST_USER_PLAYLIST_ID
    }
}