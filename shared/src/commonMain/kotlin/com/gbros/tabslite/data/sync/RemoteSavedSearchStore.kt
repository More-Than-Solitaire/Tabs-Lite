package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.search.SavedSearch
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The account's saved searches on the server. Only [SavedSearchSyncer] reaches them, so each platform can supply its own. */
interface RemoteSavedSearchStore {
    /** The live saved searches of [uid], not tombstones, as [RemotePlaylistStore.observeOwned] does for playlists */
    fun observe(uid: String): Flow<RemotePlaylistStore.Snapshot>

    /** The fields of [uid]'s saved search [id], which may be a tombstone, asking the server; null if there's no such document */
    suspend fun read(uid: String, id: String): Map<String, Any?>?

    /** As [RemotePlaylistStore.mergeIfUnchanged], for [uid]'s saved search [id] */
    suspend fun mergeIfUnchanged(uid: String, id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean
}

/**
 * How a saved search is stored in its `savedSearches/{uid}/items/{syncId}` document. To sync, it's a playlist without songs, whose
 * title is its name and whose description is all it looks for. The website has the same logic in `web/src/model/remoteSavedSearches.ts`,
 * so keep them in step.
 */
object RemoteSavedSearches {
    /** Most live saved searches read from an account; one with this many stops syncing. More than a device can have, as several may add some while offline. */
    const val MAX_SYNCED = 1000

    /** The collection of [uid]'s saved searches */
    fun collection(uid: String): String = "savedSearches/$uid/items"

    /** The field holding the name; empty for "Recently played" until it's renamed */
    private const val NAME_FIELD = "name"
    /** The field holding what was typed */
    private const val QUERY_FIELD = "query"
    /** The field holding the names of the kinds of tab */
    private const val KINDS_FIELD = "kinds"
    /** The field holding the sync IDs of the tags */
    private const val TAGS_FIELD = "tags"
    /** The field holding `opened`, `played`, or an empty text */
    private const val RECENT_FIELD = "recent"
    /** The field holding when the search was saved, in milliseconds */
    private const val DATE_CREATED_FIELD = "dateCreated"

    /** What a saved search looks for, as its content's description */
    @Serializable
    private data class Filters(val query: String = "", val kinds: List<String> = emptyList(), val tags: List<String> = emptyList(), val recent: String = "")

    /** Reads and writes [Filters], ignoring fields it doesn't know */
    private val json = Json { ignoreUnknownKeys = true }

    /** What's compared and synced of [search] */
    fun contentOf(search: SavedSearch): PlaylistSync.Content =
        contentOf(search.name.orEmpty(), Filters(search.query, search.kinds, search.tags, search.recent?.name?.lowercase().orEmpty()))

    /** The kinds and tags are sets, so they're ordered to be the same on every device */
    private fun contentOf(name: String, filters: Filters): PlaylistSync.Content {
        val ordered = filters.copy(kinds = filters.kinds.distinct().sorted(), tags = filters.tags.distinct().sorted())
        return PlaylistSync.Content(name, json.encodeToString(Filters.serializer(), ordered), emptyList())
    }

    /** What [content]'s search looks for */
    private fun filtersOf(content: PlaylistSync.Content): Filters = json.decodeFromString(Filters.serializer(), content.description)

    /** [search] with its name and what it looks for replaced by [content]'s */
    fun apply(content: PlaylistSync.Content, search: SavedSearch): SavedSearch {
        val filters = filtersOf(content)
        return search.copy(
            name = content.title.ifEmpty { null },
            query = filters.query,
            kinds = filters.kinds,
            tags = filters.tags,
            recent = Recent.entries.firstOrNull { it.name.equals(filters.recent, ignoreCase = true) },
        )
    }

    /** The fields to merge into the search's document; the store adds when it was updated */
    fun document(dateCreated: Long, content: PlaylistSync.Content): Map<String, Any> {
        val filters = filtersOf(content)
        return mapOf(
            NAME_FIELD to content.title,
            DATE_CREATED_FIELD to dateCreated,
            RemotePlaylists.DELETED_FIELD to false,
            QUERY_FIELD to filters.query,
            KINDS_FIELD to filters.kinds,
            TAGS_FIELD to filters.tags,
            RECENT_FIELD to filters.recent,
        )
    }

    /** What's left of a deleted saved search */
    fun tombstone(): Map<String, Any> = mapOf(
        NAME_FIELD to "", RemotePlaylists.DELETED_FIELD to true, QUERY_FIELD to "", KINDS_FIELD to emptyList<Any>(), TAGS_FIELD to emptyList<Any>(), RECENT_FIELD to "",
    )

    /** The saved search [syncId] from its document's [fields] */
    fun parse(syncId: String, fields: Map<String, Any?>): PlaylistSync.RemotePlaylist {
        fun texts(field: String) = (fields[field] as? List<*>).orEmpty().filterIsInstance<String>()
        return PlaylistSync.RemotePlaylist(
            syncId = syncId,
            dateCreated = (fields[DATE_CREATED_FIELD] as? Number)?.toLong() ?: 0L,
            deleted = RemotePlaylists.isDeleted(fields),
            content = contentOf(
                fields[NAME_FIELD] as? String ?: "",
                Filters(fields[QUERY_FIELD] as? String ?: "", texts(KINDS_FIELD), texts(TAGS_FIELD), fields[RECENT_FIELD] as? String ?: ""),
            ),
        )
    }
}
