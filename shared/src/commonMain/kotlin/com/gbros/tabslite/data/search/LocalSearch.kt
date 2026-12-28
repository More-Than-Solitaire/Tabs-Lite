package com.gbros.tabslite.data.search

import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.filter.SongFilter
import com.gbros.tabslite.data.filter.filterSongs
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tag.TagRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** A tab found on this device */
data class FoundTab(
    /** The tab */
    val tab: Tab,
    /** When it was last opened or played, whichever was searched for, in ms since the epoch; null if neither was */
    val at: Long? = null,
)

/** Searches the songs this device knows, for what tabslite.com's search can't look for: the user's tags and play history */
class LocalSearch(
    /** Where the tabs are stored */
    private val dataAccess: DataAccess,
    /** The user's tags */
    private val tags: TagRepository,
    /** Which tabs were opened and played */
    private val playHistory: PlayHistoryRepository,
    /** Where matching runs, off the main thread */
    private val scope: CoroutineScope,
) {
    /** Whether any tab was opened, so there's something to look for in the play history */
    val hasPlayHistory: Flow<Boolean> get() = playHistory.hasHistory

    /**
     * The tabs that match a [SearchDefinition.isLocal] definition: the last opened or played first and each song once, or else by song
     * name. Tags that were deleted don't count, and tabs that aren't stored are left out.
     */
    fun search(definition: SearchDefinition): Flow<List<FoundTab>> {
        val kinds = definition.kinds?.takeIf { it.size < TabType.entries.size }.orEmpty().map(FilterValue::OfKind)
        val recent = definition.recent
            ?: return tags.search(definition.tagIds, definition.query).map { tabs ->
                val ofKinds = if (kinds.isEmpty()) tabs else tabs.filterSongs(SongFilter(picked = kinds.toSet())) { it }.songs
                ofKinds.map { FoundTab(it) }
            }
        return combine(dataAccess.observeTabsInPlayHistory(), playHistory.recentTabs(recent), tags.tags, tags.tabsByTag) { tabs, recents, allTags, tabsByTag ->
            val byId = tabs.associateBy { it.tabId }
            val found = recents.mapNotNull { played -> byId[played.tabId]?.let { FoundTab(it, played.at) } }
            val picked = kinds + allTags.filter { it.tagId in definition.tagIds }.map { FilterValue.WithTag(it.tagId) }
            found.filterSongs(SongFilter(definition.query, picked.toSet()), tabsByTag = tabsByTag) { it.tab }.songs
                // two versions of a song are one song to someone looking for what they played
                .distinctBy { it.tab.songId.takeUnless { id -> id.isBlank() || id == NO_SONG } ?: it.tab.tabId }
        }.distinctUntilChanged().flowOn(scope.coroutineContext.minusKey(Job)) // finding lyrics reads every tab
    }

    private companion object {
        /** The song ID of a tab whose song isn't known */
        const val NO_SONG = "0"
    }
}
