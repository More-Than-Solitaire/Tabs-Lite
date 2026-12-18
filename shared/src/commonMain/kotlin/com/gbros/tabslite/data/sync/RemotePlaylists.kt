package com.gbros.tabslite.data.sync

import kotlin.time.Duration.Companion.days
import org.kotlincrypto.hash.sha2.SHA256
import kotlin.uuid.Uuid

/**
 * The Firestore shape of synced and shared playlists. Every playlist an account syncs is one
 * document in `playlists/{id}`, owned by `ownerUid`; its `visibility` says whether anyone with the
 * link can open it (`https://tabslite.com/playlist/{id}`). The account's Favorites has a random ID
 * like any other playlist, stored in `users/{uid}.favoritesPlaylistId`; on the device it keeps the
 * sync ID [PlaylistSync.FAVORITES_SYNC_ID], and [Ids] maps between the two.
 *
 * Nothing here touches Android or Firestore, so it's unit tested directly; [PlaylistSyncer] and
 * [PlaylistSharing] do the reads and writes. The web app has the same logic in
 * `web/src/model/remotePlaylists.ts`, so keep them in step.
 */
object RemotePlaylists {
    const val COLLECTION = "playlists"
    const val USERS_COLLECTION = "users"
    const val FAVORITES_ID_FIELD = "favoritesPlaylistId"
    const val OWNER_FIELD = "ownerUid"

    /**
     * The most playlists an account's sync reads, as the website's `MAX_PLAYLISTS`. An account
     * with this many stops syncing rather than treat the ones past it as missing.
     */
    const val MAX_PLAYLISTS = 1000

    /**
     * How long the tombstone of a deleted playlist is kept, so the account's other devices learn
     * it was deleted. The backend's `purgePlaylistTombstones` deletes older ones (so they don't
     * count toward [MAX_PLAYLISTS] or cost reads forever), and a device that hasn't synced for
     * longer treats a playlist it synced, unchanged since, that's missing from the account as
     * deleted ([PlaylistSync.decide]).
     */
    val TOMBSTONE_LIFETIME = 90.days
    const val VISIBILITY_FIELD = "visibility"
    const val UPDATED_AT_FIELD = "updatedAt"
    private const val DELETED_FIELD = "deleted"
    private const val TITLE_FIELD = "title"
    private const val DESCRIPTION_FIELD = "description"
    private const val ENTRIES_FIELD = "entries"

    /**
     * Only the owner can open the playlist. A playlist without a visibility is private too.
     */
    const val PRIVATE = "private"

    /**
     * Anyone with the link can open the playlist
     */
    const val LINK = "link"

    private val ID_PATTERN = Regex("[0-9a-f]{32}")

    /**
     * Whether a playlist document is the tombstone of a deleted playlist
     */
    fun isDeleted(fields: Map<String, Any?>): Boolean = fields[DELETED_FIELD] == true

    /**
     * A new random playlist ID: 32 lowercase hex characters, the only shape the rules accept
     */
    fun newId(): String = Uuid.random().toHexString()

    /**
     * Whether [id] has the shape of a playlist ID
     */
    fun isId(id: String): Boolean = ID_PATTERN.matches(id)

    /**
     * The ID a playlist from an older version should have. Older versions used UUIDs with dashes,
     * which lose them; anything else that isn't an ID gets one derived from it (the start of its
     * SHA-256), so every device upgrades the same playlist to the same ID. The web app does the same
     * in `upgradePlaylistId` (`web/src/model/playlists.ts`).
     */
    fun upgradeId(id: String): String {
        if (isId(id)) return id
        val stripped = id.replace("-", "").lowercase()
        if (isId(stripped)) return stripped
        return SHA256().digest(id.encodeToByteArray())
            .toHexString()
            .take(32)
    }

    /**
     * Maps between sync IDs on the device and document IDs in the account. They're the same except
     * for Favorites.
     *
     * @property favoritesId The document ID of the account's Favorites
     */
    data class Ids(val favoritesId: String) {
        fun toRemote(syncId: String): String = if (syncId == PlaylistSync.FAVORITES_SYNC_ID) favoritesId else syncId

        fun toLocal(documentId: String): String = if (documentId == favoritesId) PlaylistSync.FAVORITES_SYNC_ID else documentId
    }

    /**
     * The fields to write for a playlist, merged into its document so its visibility is kept.
     * `updatedAt` is left for the caller to add as a server timestamp.
     *
     * @param names The song and artist name of each tab, by tab ID, copied in so people opening a
     * shared link can see them without downloading every tab; blank for tabs that aren't here
     */
    fun document(ownerUid: String, dateCreated: Long, content: PlaylistSync.Content, names: Map<String, Pair<String, String>>): Map<String, Any> = mapOf(
        OWNER_FIELD to ownerUid,
        TITLE_FIELD to content.title,
        DESCRIPTION_FIELD to content.description,
        "dateCreated" to dateCreated,
        DELETED_FIELD to false,
        ENTRIES_FIELD to content.entries.map { entry ->
            val (songName, artistName) = names[entry.tabId] ?: ("" to "")
            mapOf(
                "tabId" to entry.tabId,
                "transpose" to entry.transpose,
                "dateAdded" to entry.dateAdded,
                "songName" to songName,
                "artistName" to artistName,
            )
        },
    )

    /**
     * The fields that mark a playlist as deleted. It also stops being shared.
     */
    fun tombstone(ownerUid: String): Map<String, Any> = mapOf(
        OWNER_FIELD to ownerUid,
        TITLE_FIELD to "",
        DESCRIPTION_FIELD to "",
        ENTRIES_FIELD to emptyList<Any>(),
        DELETED_FIELD to true,
        VISIBILITY_FIELD to PRIVATE,
    )

    /**
     * Read one of the account's playlist documents for syncing
     *
     * @param syncId The sync ID on this device, from [Ids.toLocal]
     */
    fun parseRemote(syncId: String, fields: Map<String, Any?>): PlaylistSync.RemotePlaylist {
        val entries = entriesOf(fields).map { (tabId, item) ->
            PlaylistSync.Entry(
                tabId = tabId,
                transpose = (item["transpose"] as? Number)?.toInt() ?: 0,
                dateAdded = (item["dateAdded"] as? Number)?.toLong() ?: 0L,
            )
        }
        return PlaylistSync.RemotePlaylist(
            syncId = syncId,
            dateCreated = (fields["dateCreated"] as? Number)?.toLong() ?: 0L,
            deleted = isDeleted(fields),
            content = PlaylistSync.contentOf(syncId, fields[TITLE_FIELD] as? String ?: "", fields[DESCRIPTION_FIELD] as? String ?: "", entries),
        )
    }

    /**
     * The people a playlist is shared with ([SharingRules.MEMBERS_FIELD]). Only members join or
     * leave, and only the owner removes them, so [document] and [tombstone] never write it, and
     * merging them keeps it.
     */
    fun membersOf(fields: Map<String, Any?>): List<String> = SharingRules.uidsOf(fields[SharingRules.MEMBERS_FIELD])

    /**
     * Read a playlist someone shared, with a link or with [viewerUid] as one of its members
     *
     * @return The playlist, or null if it's deleted or no longer shared (with them)
     */
    fun parseShared(fields: Map<String, Any?>, viewerUid: String? = null): SharedPlaylist.Snapshot? {
        if (isDeleted(fields)) return null
        val isMember = fields[OWNER_FIELD] != viewerUid && SharingRules.isMember(fields, viewerUid)
        if (fields[VISIBILITY_FIELD] != LINK && !isMember) return null
        val entries = entriesOf(fields).map { (tabId, item) ->
            SharedPlaylist.Entry(
                tabId = tabId,
                transpose = (item["transpose"] as? Number)?.toInt() ?: 0,
                songName = item["songName"] as? String ?: "",
                artistName = item["artistName"] as? String ?: "",
            )
        }
        return SharedPlaylist.Snapshot(fields[TITLE_FIELD] as? String ?: "", fields[DESCRIPTION_FIELD] as? String ?: "", entries, isMember = isMember && fields[VISIBILITY_FIELD] != LINK)
    }

    private fun entriesOf(fields: Map<String, Any?>): List<Pair<String, Map<*, *>>> =
        (fields[ENTRIES_FIELD] as? List<*>).orEmpty().mapNotNull { item ->
            val entry = item as? Map<*, *> ?: return@mapNotNull null
            val tabId = entry["tabId"] as? String ?: return@mapNotNull null
            tabId to entry
        }
}
