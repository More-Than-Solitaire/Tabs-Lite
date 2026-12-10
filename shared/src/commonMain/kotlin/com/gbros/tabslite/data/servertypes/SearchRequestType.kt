package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.tab.Tab
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
class SearchRequestType(private var tabs: List<SearchResultTab> = emptyList(), private var artists: List<String> = emptyList()) {
    @Serializable
    class SearchResultTab(var id: Int = 0, var song_id: Int = 0, var song_name: String = "", val artist_id: Int = 0, var artist_name: String = "",
                          var type: String = "", var part: String = "", var version: Int = 0, var votes: Int = 0,
                          var difficulty: String = "",var rating: Double = 0.0, var date: String? = "", var status: String = "",
                          var preset_id: Int = 0, var tab_access_type: String = "", var tp_version: Int = 0, var tonality_name: String = "",
                          val version_description: String? = "", var verified: Int = 0
    ) {
        fun toTab(): Tab {
            val dateToUse = if (date.isNullOrEmpty()) 0 else date!!.toLong()
            val versionDscToUse = if (version_description.isNullOrEmpty()) "" else version_description

            return Tab(
                tabId = "7567-$id", // todo: fix when search returns prefixed ids
                songId = "7567-$song_id",
                songName = song_name,
                artistName = artist_name,
                artistId = "7567-$artist_id",
                type = type,
                part = part,
                version = version,
                votes = votes,
                rating = rating,
                date = dateToUse,
                status = status,
                tabAccessType = tab_access_type,
                tonalityName = tonality_name,
                versionDescription = versionDscToUse,
                isVerified = verified == 1,
            )
        }
    }
    // region public data

    var didYouMean: String? = null

    // endregion

    constructor(didYouMean: String) : this(ArrayList(), ArrayList()) {
        this.didYouMean = didYouMean
    }

    // region private data

    @Transient
    private lateinit var songs: LinkedHashMap<String, MutableList<String>>  // songId, List<tabId>
    @Transient
    private lateinit var tabFulls: HashMap<String, Tab>          // tabId, TabBasic

    // endregion

    // region public methods

    fun getAllTabs(): List<Tab> {
        return tabFulls.values.toList()
    }

    /**
     * Every tab on this page, in the order the server ranked them
     */
    fun getTabsInOrder(): List<Tab> {
        initTabs()
        return tabs.mapNotNull { tabFulls["7567-${it.id}"] }
    }

    fun getSongs(): List<Tab> {
        initTabs()
        val result: ArrayList<Tab> = ArrayList()

        for(tabIdList in songs.values){
            result.add(tabFulls[tabIdList.first()]!!)  // add the first tab for each song
        }
        return result
    }

    // endregion

    // region private methods

    private fun initSongs() {
        if(::songs.isInitialized) {
            return
        }

        songs = LinkedHashMap()
        indexNewSongs(tabs)
    }
    private fun initTabs() {
        if(::tabFulls.isInitialized) {
            return
        }

        tabFulls = HashMap()
        indexNewTabs(tabs)
    }

    private fun indexNewSongs(newSongs: List<SearchResultTab>) {
        for (song: SearchResultTab in newSongs) {
            if(!songs.containsKey("7567-${song.song_id}")){  // todo: remove 7567 when search results return prefixed ids
                songs["7567-${song.song_id}"] = mutableListOf()
            }

            songs["7567-${song.song_id}"]!!.add("7567-${song.id}")
        }
    }
    private fun indexNewTabs(newTabs: List<SearchResultTab>){
        initSongs()
        indexNewSongs(newTabs)

        for (srTab in newTabs) {
            val tab = srTab.toTab()
            val versionsCount = songs[tab.songId]?.size
            tabFulls[tab.tabId] = if (versionsCount != null) tab.copy(versionsCount = versionsCount) else tab
        }
    }

    // endregion
}