package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.data.filter.FilterOption
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.tag.SongTag

/** What a list that's being filtered shows about its filter ([com.gbros.tabslite.data.filter.SongFilter]) */
data class SongFilterUiState(
    /** What the user typed */
    val text: String = "",
    /** What there is to pick in each group, picked values included; groups with nothing to choose are left out */
    val options: Map<FilterGroup, List<FilterOption>> = emptyMap(),
    /** The titles of the user's playlists, by ID, for [FilterValue.InPlaylist] */
    val playlistTitles: Map<Int, String> = emptyMap(),
    /** The user's tags, by ID, for [FilterValue.WithTag] */
    val tags: Map<Int, SongTag> = emptyMap(),
    /** How many songs match */
    val shownCount: Int = 0,
    /** How many songs the list has without the filter */
    val totalCount: Int = 0,
    /** The playlist the list is filtered by, if that's the whole filter and it has more songs than the list */
    val moreInPlaylist: MoreInPlaylist? = null,
) {
    /** A playlist with [count] songs that aren't in the filtered list */
    data class MoreInPlaylist(val playlistId: Int, val title: String, val count: Int)

    /** The picked values, in the order of their groups */
    val picked: List<FilterValue> get() = options.values.flatten().filter { it.picked }.map { it.value }

    /** Whether the filter leaves anything out, or could */
    val isFiltering: Boolean get() = text.isNotBlank() || options.values.any { group -> group.any { it.picked } }
}
