package com.gbros.tabslite.data.sync

import org.kotlincrypto.hash.sha2.SHA256
import kotlin.uuid.Uuid

/**
 * The account's Favorites has a random ID, stored in `users/{uid}.favoritesPlaylistId`; [Ids] maps it.
 * The web app has the same logic in `web/src/model/remotePlaylists.ts`, so keep them in step.
 */
object RemotePlaylists {
    /** The collection of synced playlist documents */
    const val COLLECTION = "playlists"
    /** The collection of user documents, which hold [FAVORITES_ID_FIELD] */
    const val USERS_COLLECTION = "users"
    /** The field of `users/{uid}` holding the document ID of the account's Favorites */
    const val FAVORITES_ID_FIELD = "favoritesPlaylistId"
    /** The field of a playlist document holding its owner's uid */
    const val OWNER_FIELD = "ownerUid"

    /**
     * As the website's `MAX_PLAYLISTS`. An account with this many live playlists stops syncing rather
     * than treat the ones past it as missing; tombstones aren't read, so they don't count.
     */
    const val MAX_PLAYLISTS = 1000

    /** The field saying who can open a playlist: [PRIVATE] or [LINK] */
    const val VISIBILITY_FIELD = "visibility"
    /** The field holding a playlist document's update time, which this app's merges set to the server's time */
    const val UPDATED_AT_FIELD = "updatedAt"
    /** The field that's true on the tombstone of a deleted playlist */
    const val DELETED_FIELD = "deleted"
    /** The field holding a playlist's title */
    private const val TITLE_FIELD = "title"
    /** The field holding a playlist's description */
    private const val DESCRIPTION_FIELD = "description"
    /** The field holding a playlist's entries */
    private const val ENTRIES_FIELD = "entries"

    /** A playlist without a visibility is private too. */
    const val PRIVATE = "private"

    /** Anyone with the link can open the playlist */
    const val LINK = "link"

    /** The shape of a playlist ID: 32 lowercase hex characters */
    private val ID_PATTERN = Regex("[0-9a-f]{32}")

    /** Whether a playlist document is the tombstone of a deleted playlist */
    fun isDeleted(fields: Map<String, Any?>): Boolean = fields[DELETED_FIELD] == true

    /** 32 lowercase hex characters, the only shape the rules accept */
    fun newId(): String = Uuid.random().toHexString()

    /** Whether [id] has the shape of a playlist ID */
    fun isId(id: String): Boolean = ID_PATTERN.matches(id)

    /**
     * Derived from the old ID, so every device upgrades the same playlist to the same ID. The web app
     * does the same in `upgradePlaylistId` (`web/src/model/playlists.ts`).
     */
    fun upgradeId(id: String): String {
        if (isId(id)) return id
        val stripped = id.replace("-", "").lowercase()
        if (isId(stripped)) return stripped
        return SHA256().digest(id.encodeToByteArray())
            .toHexString()
            .take(32)
    }

    /** Sync IDs on the device and document IDs in the account are the same except for Favorites. */
    data class Ids(val favoritesId: String) {
        /** The account's document ID for the device's sync ID [syncId] */
        fun toRemote(syncId: String): String = if (syncId == PlaylistSync.FAVORITES_SYNC_ID) favoritesId else syncId

        /** The device's sync ID for the account's document ID [documentId] */
        fun toLocal(documentId: String): String = if (documentId == favoritesId) PlaylistSync.FAVORITES_SYNC_ID else documentId
    }

    /**
     * Merged into the document so its visibility is kept; the caller adds `updatedAt` as a server timestamp.
     * [names] are copied in so people opening a shared link can see them without downloading every tab.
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

    /** It also stops being shared. */
    fun tombstone(ownerUid: String): Map<String, Any> = mapOf(
        OWNER_FIELD to ownerUid,
        TITLE_FIELD to "",
        DESCRIPTION_FIELD to "",
        ENTRIES_FIELD to emptyList<Any>(),
        DELETED_FIELD to true,
        VISIBILITY_FIELD to PRIVATE,
    )

    /** [syncId] is the one on this device, from [Ids.toLocal] */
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
     * Only members join or leave, and only the owner removes them, so [document] and [tombstone]
     * never write it, and merging them keeps it.
     */
    fun membersOf(fields: Map<String, Any?>): List<String> = SharingRules.uidsOf(fields[SharingRules.MEMBERS_FIELD])

    /** Null if it's deleted or no longer shared by link or with [viewerUid] */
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
                dateAdded = (item["dateAdded"] as? Number)?.toLong() ?: 0L,
            )
        }
        return SharedPlaylist.Snapshot(fields[TITLE_FIELD] as? String ?: "", fields[DESCRIPTION_FIELD] as? String ?: "", entries, isMember = isMember && fields[VISIBILITY_FIELD] != LINK)
    }

    /** Each entry's tab ID and its fields; items that aren't maps or have no text `tabId` are left out */
    private fun entriesOf(fields: Map<String, Any?>): List<Pair<String, Map<*, *>>> =
        (fields[ENTRIES_FIELD] as? List<*>).orEmpty().mapNotNull { item ->
            val entry = item as? Map<*, *> ?: return@mapNotNull null
            val tabId = entry["tabId"] as? String ?: return@mapNotNull null
            tabId to entry
        }
}
