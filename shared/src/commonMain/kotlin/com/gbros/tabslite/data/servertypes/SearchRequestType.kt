package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.tab.Tab
import kotlinx.serialization.Serializable

/**
 * A page of ultimate-guitar.com search results, or, when [didYouMean] is set, only the search it
 * suggests in place of one with no results
 */
@Serializable
class SearchRequestType(private val tabs: List<SearchResultTab> = emptyList()) {
    @Serializable
    class SearchResultTab(
        val id: Int = 0, val song_id: Int = 0, val song_name: String = "", val artist_id: Int = 0, val artist_name: String = "",
        val type: String = "", val part: String = "", val version: Int = 0, val votes: Int = 0,
        val difficulty: String = "", val rating: Double = 0.0, val date: String? = "", val status: String = "",
        val preset_id: Int = 0, val tab_access_type: String = "", val tp_version: Int = 0, val tonality_name: String = "",
        val version_description: String? = "", val verified: Int = 0,
    ) {
        fun toTab(): Tab = Tab(
            tabId = Tab.ugId(id),
            songId = Tab.ugId(song_id),
            songName = song_name,
            artistName = artist_name,
            artistId = Tab.ugId(artist_id),
            type = type,
            part = part,
            version = version,
            votes = votes,
            rating = rating,
            date = if (date.isNullOrEmpty()) 0 else date.toLong(),
            status = status,
            tabAccessType = tab_access_type,
            tonalityName = tonality_name,
            versionDescription = version_description.orEmpty(),
            isVerified = verified == 1,
        )
    }

    var didYouMean: String? = null
        private set

    constructor(didYouMean: String) : this() {
        this.didYouMean = didYouMean
    }

    /**
     * Each tab on this page by its ID, with how many versions of its song are on the page
     */
    private val tabsById: Map<String, Tab> by lazy {
        val versionsOfSong = tabs.groupingBy { it.song_id }.eachCount()
        tabs.associate { result -> Tab.ugId(result.id) to result.toTab().copy(versionsCount = versionsOfSong.getValue(result.song_id)) }
    }

    /**
     * Every tab on this page, each once
     */
    fun getAllTabs(): List<Tab> = tabsById.values.toList()

    /**
     * Every tab on this page, in the order the server ranked them
     */
    fun getTabsInOrder(): List<Tab> = tabs.map { tabsById.getValue(Tab.ugId(it.id)) }

    /**
     * The first tab the server ranked of each song on this page
     */
    fun getSongs(): List<Tab> = getTabsInOrder().distinctBy { it.songId }
}
