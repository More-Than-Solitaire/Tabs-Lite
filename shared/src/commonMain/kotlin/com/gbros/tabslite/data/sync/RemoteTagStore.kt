package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.tag.TagColor
import kotlinx.coroutines.flow.Flow

/** The account's tags for songs on the server. Only [TagSyncer] reaches them, so each platform can supply its own. */
interface RemoteTagStore {
    /** The live tags of [uid], not tombstones, as [RemotePlaylistStore.observeOwned] does for playlists */
    fun observe(uid: String): Flow<RemotePlaylistStore.Snapshot>

    /** The fields of [uid]'s tag [id], which may be a tombstone, asking the server; null if there's no such document */
    suspend fun read(uid: String, id: String): Map<String, Any?>?

    /** As [RemotePlaylistStore.mergeIfUnchanged], for [uid]'s tag [id] */
    suspend fun mergeIfUnchanged(uid: String, id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean
}

/**
 * How a tag is stored in its `tags/{uid}/items/{syncId}` document. To sync, a tag is a playlist without transposes, whose title is
 * its name and whose description is its color, so a change of either is merged as a playlist's is. The website has the same logic in `web/src/model/remoteTags.ts`, so keep them in step.
 */
object RemoteTags {
    /** Most live tags read from an account; one with this many stops syncing, as with [RemotePlaylists.MAX_PLAYLISTS] */
    const val MAX_SYNCED = 1000

    /** The collection of [uid]'s tags */
    fun collection(uid: String): String = "tags/$uid/items"

    /** The field holding a tag's name */
    private const val NAME_FIELD = "name"
    /** The field holding a tag's color, as #RRGGBB in capitals, which is all the rules allow */
    private const val COLOR_FIELD = "color"
    /** The field holding the songs with the tag */
    private const val ENTRIES_FIELD = "entries"
    /** The field holding when the tag was made, in milliseconds */
    private const val DATE_CREATED_FIELD = "dateCreated"
    /** A tombstone's name, as the rules don't allow an empty one */
    private const val DELETED_NAME = "-"

    /** What's compared and synced of a tag called [name] with the color [color]. The songs are a set, so they're ordered by ID to be the same on every device. */
    fun contentOf(name: String, color: String, entries: List<PlaylistSync.Entry>): PlaylistSync.Content =
        PlaylistSync.Content(name, color, entries.distinctBy { it.tabId }.map { it.copy(transpose = 0) }.sortedBy { it.tabId })

    /** The color of the tag with [content], or the default if what's there can't be read */
    fun colorOf(content: PlaylistSync.Content): String = TagColor.parse(content.description) ?: TagColor.DEFAULT_HEX

    /** The fields to merge into the tag's document; the store adds when it was updated */
    fun document(dateCreated: Long, content: PlaylistSync.Content): Map<String, Any> = mapOf(
        NAME_FIELD to content.title,
        COLOR_FIELD to colorOf(content),
        DATE_CREATED_FIELD to dateCreated,
        RemotePlaylists.DELETED_FIELD to false,
        ENTRIES_FIELD to content.entries.map { mapOf("tabId" to it.tabId, "dateAdded" to it.dateAdded) },
    )

    /** What's left of a deleted tag */
    fun tombstone(): Map<String, Any> = mapOf(NAME_FIELD to DELETED_NAME, RemotePlaylists.DELETED_FIELD to true, ENTRIES_FIELD to emptyList<Any>())

    /** The tag [syncId] from its document's [fields]; songs without a tab ID are left out */
    fun parse(syncId: String, fields: Map<String, Any?>): PlaylistSync.RemotePlaylist {
        val entries = (fields[ENTRIES_FIELD] as? List<*>).orEmpty().mapNotNull { item ->
            val entry = item as? Map<*, *> ?: return@mapNotNull null
            PlaylistSync.Entry(entry["tabId"] as? String ?: return@mapNotNull null, transpose = 0, dateAdded = (entry["dateAdded"] as? Number)?.toLong() ?: 0L)
        }
        return PlaylistSync.RemotePlaylist(
            syncId = syncId,
            dateCreated = (fields[DATE_CREATED_FIELD] as? Number)?.toLong() ?: 0L,
            deleted = RemotePlaylists.isDeleted(fields),
            content = contentOf(fields[NAME_FIELD] as? String ?: "", TagColor.parse(fields[COLOR_FIELD] as? String) ?: TagColor.DEFAULT_HEX, entries),
        )
    }
}
