package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import kotlinx.serialization.Serializable

/**
 * A page of ultimate-guitar.com search results, or, when [didYouMean] is set, only the search it
 * suggests in place of one with no results
 */
@Serializable
class SearchRequestType(private val tabs: List<SearchResultTab> = emptyList()) {
    /** One tab in a page of search results or top tabs, with UG's field names; [toTab] converts it */
    @Serializable
    class SearchResultTab(
        /** UG's tab ID, which [toTab] prefixes with [Tab.ugId] */
        val id: Int = 0,
        /** UG's song ID, which [toTab] prefixes with [Tab.ugId] */
        val song_id: Int = 0,
        /** Becomes [Tab.songName] */
        val song_name: String = "",
        /** UG's artist ID, which [toTab] prefixes with [Tab.ugId] */
        val artist_id: Int = 0,
        /** Becomes [Tab.artistName] */
        val artist_name: String = "",
        /** UG's combined name ("Ukulele Chords"), which [toTab] splits into [Tab.type] and [Tab.instrument] */
        val type: String = "",
        /** Becomes [Tab.part] */
        val part: String = "",
        /** Becomes [Tab.version] */
        val version: Int = 0,
        /** Becomes [Tab.votes] */
        val votes: Int = 0,
        /** Not copied by [toTab], so the tab keeps [Tab]'s default difficulty */
        val difficulty: String = "",
        /** Becomes [Tab.rating] */
        val rating: Double = 0.0,
        /** A whole number as text, which becomes [Tab.date]; null or empty means 0 */
        val date: String? = "",
        /** Becomes [Tab.status] */
        val status: String = "",
        /** Not used by the app */
        val preset_id: Int = 0,
        /** Becomes [Tab.tabAccessType] */
        val tab_access_type: String = "",
        /** Not used by the app */
        val tp_version: Int = 0,
        /** Becomes [Tab.tonalityName] */
        val tonality_name: String = "",
        /** Becomes [Tab.versionDescription]; null means empty */
        val version_description: String? = "",
        /** 1 if verified, which becomes [Tab.isVerified] */
        val verified: Int = 0,
    ) {
        /** This result as a [Tab] without content; [Tab.versionsCount] is left at its default */
        fun toTab(): Tab = Tab(
            tabId = Tab.ugId(id),
            songId = Tab.ugId(song_id),
            songName = song_name,
            artistName = artist_name,
            artistId = Tab.ugId(artist_id),
            type = TabType.split(type).first,
            instrument = TabType.split(type).second.orEmpty(),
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

    /** The search UG suggests instead, set only when it sent one in place of results */
    var didYouMean: String? = null
        private set

    constructor(didYouMean: String) : this() {
        this.didYouMean = didYouMean
    }

    /** Each tab on this page by its ID, with [Tab.versionsCount] set to how many versions of its song are on the page */
    private val tabsById: Map<String, Tab> by lazy {
        val versionsOfSong = tabs.groupingBy { it.song_id }.eachCount()
        tabs.associate { result -> Tab.ugId(result.id) to result.toTab().copy(versionsCount = versionsOfSong.getValue(result.song_id)) }
    }

    /** Every tab on this page, each once */
    fun getAllTabs(): List<Tab> = tabsById.values.toList()

    /** Every tab on this page, in the order the server listed them */
    fun getTabsInOrder(): List<Tab> = tabs.map { tabsById.getValue(Tab.ugId(it.id)) }

    /** The first tab listed of each song on this page */
    fun getSongs(): List<Tab> = getTabsInOrder().distinctBy { it.songId }
}
