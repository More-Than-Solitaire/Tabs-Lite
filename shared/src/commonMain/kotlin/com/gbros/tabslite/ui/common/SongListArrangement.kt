package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.filter.SongFilter
import com.gbros.tabslite.data.filter.filterSongs
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.data.history.SongPlays
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** How long songs stay where they are after they're played, which is long enough to go through the list in one sitting */
private val ORDER_KEPT_FOR: Duration = 4.hours

/** The songs of Favorites or a playlist, also a shared one, as its screen shows them: sorted as the user chose and filtered, without changing the playlist itself */
class SongListArrangement(
    /** The songs, in the playlist's own order */
    private val songs: Flow<List<PlaylistTab>>,
    /** The user's playlist whose songs are listed, which can be Favorites, or null if it's someone else's */
    private val playlistId: Int?,
    /** What metrics call the screen */
    private val page: String,
    /** The playlists to filter by */
    private val playlists: PlaylistRepository,
    /** The tags to filter by */
    private val tags: TagRepository,
    /** When and how often songs were played, to sort by */
    private val playHistory: PlayHistoryRepository,
    /** The order the user chose */
    chosenSort: Flow<SortBy>,
    /** The orders there are, given whether a play history is kept; the first is used when the chosen one isn't there */
    sortOptions: (keepsPlayHistory: Boolean) -> List<SortBy>,
    /** Where songs are filtered, which reads all their lyrics */
    private val ioDispatcher: CoroutineDispatcher,
    /** The time */
    private val clock: Clock,
) : SongFilterActions {
    /** What the songs are filtered by, or null while the filter is closed */
    private val filter = MutableStateFlow<SongFilter?>(null)

    /** The plays the songs are sorted by, and since when: a song that moved as soon as it was played would take the list with it */
    private class HeldPlays(val plays: SongPlays, val since: Instant)

    /** The plays the songs are sorted by, or null to sort by the latest */
    private val heldPlays = MutableStateFlow<HeldPlays?>(null)

    /** What the user typed to filter the songs, empty while the filter is closed */
    val filterText: String get() = filter.value?.text.orEmpty()

    /** How to sort the songs */
    private class Order(
        val sortBy: SortBy,
        val options: List<SortBy>,
        /** The plays to sort by */
        val sortedPlays: SongPlays = SongPlays(),
        /** The plays to show, or null to show none */
        val shownPlays: SongPlays? = null,
    )

    /** How to sort the songs: as the user chose, or by the default if that needs a play history and none is kept */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val order: Flow<Order> = combine(chosenSort, playHistory.keepsHistory) { chosen, keepsHistory ->
        val options = sortOptions(keepsHistory)
        Order(chosen.takeIf { it in options } ?: options.first(), options)
    }.flatMapLatest { order ->
        if (!order.sortBy.usesPlayHistory) return@flatMapLatest flowOf(order)
        combine(playHistory.songPlays, heldPlays) { latest, held ->
            val sorted = held?.plays?.takeUnless { it.isForgottenIn(latest) }
                ?: latest.also { heldPlays.value = HeldPlays(it, clock.now()) }
            Order(order.sortBy, order.options, sorted, latest)
        }
    }

    /** The list, sorted, and filtered while the filter is open */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: Flow<SongListUiState> = filter.map { it != null }.distinctUntilChanged().flatMapLatest { filtering ->
        if (!filtering) {
            combine(songs, order, ::listSongs)
        } else {
            combine(
                songs, order, filter.filterNotNull(),
                combine(playlists.observePlaylists(), playlists.observeTabsInUserPlaylists(), ::Pair),
                combine(tags.tags, tags.tabsByTag, ::Pair),
                ::filterList,
            )
                .flowOn(ioDispatcher) // finding lyrics reads every tab
        }
    }

    /** All the [songs], in [order] */
    private fun listSongs(songs: List<PlaylistTab>, order: Order) = SongListUiState(
        songs = order.sortBy.sort(songs, order.sortedPlays),
        sortBy = order.sortBy,
        sortOptions = order.options,
        lastPlayed = order.shownPlays?.takeIf { order.sortBy == SortBy.NotPlayedRecently }?.let { plays ->
            buildMap { for (song in songs) plays.lastPlayed(song.tab)?.let { put(song.tab.tabId, it) } }
        },
        timesPlayed = order.shownPlays?.takeIf { order.sortBy == SortBy.MostPlayed }?.let { plays -> songs.associate { it.tab.tabId to plays.count(it.tab) } },
    )

    /** The [songs] that match [filter], in [order] */
    private fun filterList(
        songs: List<PlaylistTab>, order: Order, filter: SongFilter, playlists: Pair<List<Playlist>, Map<Int, Set<String>>>, tags: Pair<List<SongTag>, Map<Int, Set<String>>>,
    ): SongListUiState {
        val (allPlaylists, tabsInPlaylists) = playlists
        val (allTags, tabsByTag) = tags
        // every song is in the playlist that's listed, so filtering by it would do nothing
        val titles = allPlaylists.filter { it.playlistId != playlistId }.associate { it.playlistId to it.title }
        val tagsById = allTags.associateBy { it.tagId }
        // a playlist or tag that's gone, or can't be shown, can't be unpicked either
        val shownFilter = filter.copy(picked = filter.picked.filterTo(LinkedHashSet()) {
            when (it) {
                is FilterValue.InPlaylist -> it.playlistId in titles
                is FilterValue.WithTag -> it.tagId in tagsById
                else -> true
            }
        })
        val list = listSongs(songs, order)
        val all = list.songs
        val filtered = all.filterSongs(shownFilter, tabsInPlaylists.filterKeys { it in titles }, tabsByTag.filterKeys { it in tagsById }) { it.tab }
        val onlyPlaylist = (shownFilter.picked.singleOrNull() as? FilterValue.InPlaylist)?.takeIf { filter.text.isBlank() && playlistId == Playlist.FAVORITES_PLAYLIST_ID }
        val more = onlyPlaylist?.let { value ->
            val count = (tabsInPlaylists[value.playlistId].orEmpty() - songs.mapTo(HashSet()) { it.tab.tabId }).size
            SongFilterUiState.MoreInPlaylist(value.playlistId, titles.getValue(value.playlistId), count).takeIf { count > 0 }
        }
        return list.copy(
            songs = filtered.songs,
            filter = SongFilterUiState(filter.text, filtered.options, titles, tagsById, filtered.songs.size, all.size, more),
            allSongs = all,
        )
    }

    /** Sorts by the latest plays, if the songs are sorted by plays; for when the user picks an order, also the one it already was */
    fun useLatestPlays() {
        heldPlays.value = null
    }

    /** The screen came to the front. The songs are sorted by the latest plays if they last were longer than [ORDER_KEPT_FOR] ago. */
    fun onShown() {
        heldPlays.update { held -> held?.takeIf { clock.now() - it.since < ORDER_KEPT_FOR } }
    }

    /** Opens the filter, with nothing picked or typed; does nothing if it's open */
    override fun openFilter() {
        if (filter.value != null) return
        filter.value = SongFilter()
        UsageMetrics.songFilterOpened(page)
    }

    /** Closes the filter, which shows every song again */
    override fun closeFilter() {
        filter.value = null
    }

    /** Shows only the songs that match [text] and the picked values */
    override fun setFilterText(text: String) = filter.update { it?.copy(text = text) }

    /** Picks [value] to filter by, or unpicks it */
    override fun toggleFilter(value: FilterValue) {
        val current = filter.value ?: return
        if (value !in current.picked) UsageMetrics.songFilterPicked(page, value.group.metricName)
        filter.value = current.toggled(value)
    }

    /** Unpicks every value and empties the text, leaving the filter open */
    override fun clearFilter() = filter.update { it?.let { SongFilter() } }
}
