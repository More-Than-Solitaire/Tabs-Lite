package com.gbros.tabslite.data.tab

/** [song] is one version of the song, for its name, artist and ID; [typeCounts] is in [TabType] order. */
data class SongSearchResult(
    val song: Tab,
    val typeCounts: Map<TabType, Int>,
) {
    val firstType: TabType? get() = typeCounts.keys.firstOrNull()

    companion object {
        /**
         * Keeps the order songs first appear in. Tabs of types the app can't show are left out, and
         * so is a song with none it can show.
         */
        fun groupBySong(tabs: List<Tab>): List<SongSearchResult> = tabs
            .filter { it.tabType != null }
            .distinctBy { it.tabId }
            .groupBy { it.songId }  // groupBy keeps the order keys first appear in
            .map { (_, versions) ->
                val counts = versions.groupingBy { it.tabType!! }.eachCount()
                SongSearchResult(
                    song = versions.first(),
                    typeCounts = TabType.entries.filter { it in counts }.associateWith { counts.getValue(it) },
                )
            }
    }
}
