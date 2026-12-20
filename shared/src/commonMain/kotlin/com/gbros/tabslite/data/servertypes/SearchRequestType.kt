package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.tab.Tab

/**
 * A page of tabslite.com search results: [tabs] are each song's versions, song after song in the
 * server's order, with [Tab.versionsCount] set to how many versions of the song matched.
 */
class SearchRequestType(
    /** Without content; each song's versions are together, most voted first */
    private val tabs: List<Tab> = emptyList(),
    /** Whether there's another page after this one */
    val hasMore: Boolean = false,
    /** The query had no exact matches, so these came from a search that allows typos */
    val fuzzy: Boolean = false,
) {
    /** Every tab on this page, each once */
    fun getAllTabs(): List<Tab> = tabs.distinctBy { it.tabId }

    /** Every tab on this page, in the order the server listed them */
    fun getTabsInOrder(): List<Tab> = tabs

    /** The first (most voted) version of each song on this page */
    fun getSongs(): List<Tab> = tabs.distinctBy { it.songId }

    companion object {
        /**
         * A search answer (`{"songs": [...], "hasMore": …, "fuzzy": …}`) as plain JSON values; throws
         * [IllegalArgumentException] if it doesn't have that shape
         */
        fun fromFields(page: Map<String, Any?>): SearchRequestType {
            val songs = page["songs"] as? List<*> ?: throw IllegalArgumentException("Expected a list in 'songs' from tabslite.com")
            return SearchRequestType(
                tabs = songsFromFields(songs).flatten(),
                hasMore = page["hasMore"] as? Boolean ?: false,
                fuzzy = page["fuzzy"] as? Boolean ?: false,
            )
        }

        /**
         * Each song in [songs] (`{"song_id", "song_name", "artist_id", "artist_name", "versions": [...]}`)
         * as its versions; a song with none is left out. Throws [IllegalArgumentException] if one has the
         * wrong shape.
         */
        fun songsFromFields(songs: List<*>): List<List<Tab>> = songs.mapNotNull { item ->
            val song = item as? Map<*, *> ?: throw IllegalArgumentException("Expected objects in 'songs' from tabslite.com")
            val versions = song["versions"] as? List<*> ?: emptyList<Any?>()
            // the song's fields are only sent once, but each Tab carries them
            val songFields = SONG_FIELDS.associateWith { song[it] }
            versions.map { version ->
                val fields = version as? Map<*, *> ?: throw IllegalArgumentException("Expected objects in 'versions' from tabslite.com")
                val merged = fields.entries.associate { (name, value) -> name.toString() to value } + songFields
                TabRequestTypeFields.tab(merged).toTab().copy(versionsCount = versions.size)
            }.ifEmpty { null }
        }

        /** The fields a search answer has once per song rather than on each version */
        private val SONG_FIELDS = listOf("song_id", "song_name", "artist_id", "artist_name")
    }
}
