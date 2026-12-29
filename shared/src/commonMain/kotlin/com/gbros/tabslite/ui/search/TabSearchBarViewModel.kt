package com.gbros.tabslite.ui.search

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.Flow
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.search.LocalSearch
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.filter.SearchCompletion
import com.gbros.tabslite.data.filter.SearchScope
import com.gbros.tabslite.data.filter.SearchText
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the search bar suggests for its query */
data class SearchSuggestionsUiState(
    /** Up to 7 downloaded songs matching the query, with the playlist entry each is in, if any */
    val tabs: List<TabSuggestion> = emptyList(),
    /** Searches to suggest: song and artist names for the query, or the query finished with one */
    val searches: List<SuggestedSearch> = emptyList(),
)

/** A search the search bar suggests */
data class SuggestedSearch(
    /** The text to search for */
    val query: String,
    /** The name [query] finishes what's typed with, or null if it takes the place of all of it */
    val completion: String? = null,
) {
    /** What the list shows: only what would be added to what's typed, after an ellipsis */
    val label: String get() = if (completion == null) query else "\u2026$completion"
}

/** The user's tags in the search bar, to search only the songs with every one picked */
data class SearchTagsUiState(
    /** The tags some song with the picked ones has, and the picked ones, by name */
    val tags: List<Item> = emptyList(),
) {
    /** A [tag], how many songs it would leave, and whether it's picked */
    data class Item(val tag: SongTag, val songCount: Int, val picked: Boolean)

    /** The IDs of the picked tags; while there are any, a search only looks at the songs with them, on this device */
    val picked: Set<Int> get() = tags.filter { it.picked }.mapTo(LinkedHashSet()) { it.tag.tagId }
}

/** The search bar several screens share, as part of the screen's view model, running in its [scope] */
@OptIn(ExperimentalCoroutinesApi::class)
class TabSearchBarViewModel(
    initialQuery: String = "",
    /** Where the suggestions are read and fetched */
    private val tabs: TabRepository,
    /** The user's tags, to search by */
    private val tags: TagRepository,
    /** Finds songs by tag and play history */
    private val localSearch: LocalSearch,
    /** Where the kinds of tab searches look for are saved */
    private val settings: SettingsRepository,
    /** The owning screen's scope, so fetches stop when it closes */
    private val scope: CoroutineScope,
    /** The IDs of the tags picked from the start */
    initialTagIds: Set<Int> = emptySet(),
    /** Whether only opened or played tabs are searched from the start */
    initialRecent: Recent? = null,
) {
    /** The screen keeps what the field shows itself, so typing never waits on this. */
    val query: String get() = queries.value

    /** The query in the search bar */
    private val queries = MutableStateFlow(initialQuery)

    /** The IDs of the tags the user picked, of which some may have been deleted */
    private val pickedTagIds = MutableStateFlow(initialTagIds)

    /** The user's tags to search by */
    val searchTags: StateFlow<SearchTagsUiState> = combine(tags.tags, tags.tabsByTag, pickedTagIds) { all, tabsByTag, picked ->
        val pickedTags = all.filter { it.tagId in picked }
        val left = pickedTags.map { tabsByTag[it.tagId].orEmpty() }.reduceOrNull { left, tabs -> left intersect tabs }
        SearchTagsUiState(all.mapNotNull { tag ->
            val songs = tabsByTag[tag.tagId].orEmpty().let { if (left == null) it else it intersect left }
            SearchTagsUiState.Item(tag, songs.size, tag.tagId in picked).takeIf { it.picked || it.songCount > 0 }
        })
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), SearchTagsUiState())

    /** Searches only the songs with the tag [tagId] too, or no longer */
    fun onTagToggled(tagId: Int) {
        if (tagId !in pickedTagIds.value) UsageMetrics.songFilterPicked("search", FilterGroup.Tags.metricName)
        pickedTagIds.update { if (tagId in it) it - tagId else it + tagId }
    }

    /** Backs [recent] */
    private val _recent = MutableStateFlow(initialRecent)

    /** Whether only tabs that were opened or played on this device are searched, or null for any tab */
    val recent: StateFlow<Recent?> = _recent.asStateFlow()

    /** Whether any tab was opened, so there's something to look for in the play history */
    val hasPlayHistory: StateFlow<Boolean> = localSearch.hasPlayHistory.stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    /** Searches only the [recent] tabs, or any again if that's what was picked */
    fun onRecentToggled(recent: Recent) {
        if (_recent.value != recent) UsageMetrics.songFilterPicked("search", "recent")
        _recent.update { if (it == recent) null else recent }
    }

    /** What searching now would look for; its kinds are the settings' */
    val definition: SearchDefinition get() = SearchDefinition(query, tagIds = searchTags.value.picked, recent = recent.value)

    /** Counts up when [show] sets what's searched for, for the screen to take over the query */
    val revision: StateFlow<Int> get() = _revision

    /** Backs [revision] */
    private val _revision = MutableStateFlow(0)

    /** Sets the query, tags and [recent] to [definition]'s, without counting it as the user's change */
    fun show(definition: SearchDefinition) {
        showQuery(definition.query)
        pickedTagIds.value = definition.tagIds
        _recent.value = definition.recent
        _revision.update { it + 1 }
    }

    /** The searches suggested last, kept on screen (those still matching) until the new query's arrive */
    private var shownSearches: List<String> = emptyList()

    /** What the search bar suggests for the current query */
    val suggestions: StateFlow<SearchSuggestionsUiState> = combine(searchTags.map { it.picked }.distinctUntilChanged(), _recent, ::Pair)
        .flatMapLatest { (tagIds, recent) -> if (tagIds.isEmpty() && recent == null) onlineSuggestions() else localSuggestions(tagIds, recent) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), SearchSuggestionsUiState())

    /** The songs with the tags [tagIds] that are [recent] and match the query, which may be empty */
    private fun localSuggestions(tagIds: Set<Int>, recent: Recent?): Flow<SearchSuggestionsUiState> = queries.flatMapLatest { query ->
        localSearch.search(SearchDefinition(query, tagIds = tagIds, recent = recent))
            .map { found -> SearchSuggestionsUiState(found.take(MAX_LOCAL_SUGGESTIONS).map { TabSuggestion(it.tab, entryId = null, playlistId = null) }) }
    }

    /** Downloaded songs and searches like the query, or that finish it if it has syntax */
    private fun onlineSuggestions(): Flow<SearchSuggestionsUiState> = queries.flatMapLatest { query ->
        val completions = SearchCompletion.of(query)
        if (completions != null) return@flatMapLatest completedSearches(query, completions)
        val words = SearchText.withoutSyntax(query)
        combine(tabs.tabSuggestions(words), tabs.searchSuggestions(words)) { tabSuggestions, stored ->
            // without this, the list would empty and refill on every key while each query's suggestions download
            val searches = if (words.isBlank()) emptyList() else stored ?: TabRepository.matchingSuggestions(shownSearches, words)
            shownSearches = searches
            SearchSuggestionsUiState(tabSuggestions, searches.map { SuggestedSearch(it) })
        }
    }

    /** The names found last by what they finish, kept on screen (those still fitting) until the new query's arrive */
    private val foundNames = MutableStateFlow<Map<NamePlace, List<String>>>(emptyMap())

    /** A place in the query for a name, which stays the same while the name is typed */
    private data class NamePlace(val scope: SearchScope, val before: String) {
        constructor(completion: SearchCompletion) : this(completion.scope, completion.before)
    }

    /** Downloaded songs that match [query], and it finished with each name that fits one of [completions] */
    private fun completedSearches(query: String, completions: List<SearchCompletion>): Flow<SearchSuggestionsUiState> {
        val text = SearchText.parse(query)
        val songs = if (text.plainText.isEmpty()) flowOf(emptyList()) else tabs.tabSuggestions(text.plainText)
        val searches = completions.map { completion ->
            combine(foundNames, tabs.savedNames(completion)) { found, saved ->
                val names = completion.fitting(found[NamePlace(completion)].orEmpty() + saved)
                names.take(MAX_COMPLETIONS).map { SuggestedSearch(completion.complete(it), completion = it) }
            }
        }.fold(flowOf(emptyList<SuggestedSearch>())) { all, more -> combine(all, more) { a, b -> a + b } }
        return combine(songs, searches) { found, suggested ->
            // the names were only looked through for the words, wherever they're to match
            SearchSuggestionsUiState(found.filter { text.matches(it.tab.songName, it.tab.artistName, ignorePunctuation = true) { "" } }, suggested)
        }
    }

    /** The kinds of tab searches look for */
    val kinds: StateFlow<Set<TabType>> = settings.settings.map { it.searchTabTypes }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), Settings().searchTabTypes)

    /** Adds [kind] to the ones searches look for, or leaves it out; the last one can't be left out */
    fun onKindToggled(kind: TabType) {
        scope.launch {
            val current = settings.current().searchTabTypes
            val updated = if (kind in current) current - kind else current + kind
            if (updated.isNotEmpty()) settings.setSearchTabTypes(updated)
        }
    }

    /** The user changed the query, rather than only the screen setting it with [showQuery] */
    var userEdited: Boolean = false
        private set

    /** The fetch of search suggestions for the latest query, or null before the first */
    private var fetching: Job? = null

    /** The user changed the query to [newQuery]: shows it, and fetches search suggestions for it once they pause */
    fun onQueryChange(newQuery: String) {
        userEdited = true
        queries.value = newQuery
        fetchSuggestions(newQuery, TYPING_PAUSE_MS)
    }

    /** Sets the query to [newQuery] without counting it as the user's change; its search suggestions wait for [onOpened] */
    fun showQuery(newQuery: String) {
        fetching?.cancel()
        queries.value = newQuery
    }

    /** The user opened the search bar: fetches search suggestions for the query it already has */
    fun onOpened() = fetchSuggestions(query, delayMs = 0)

    /** Fetches search suggestions for what was [typed] in [delayMs], in place of any fetch before; none for a blank one */
    private fun fetchSuggestions(typed: String, delayMs: Long) {
        fetching?.cancel()
        val completions = SearchCompletion.of(typed)
        // with a tag or Recent picked only this device's songs are searched, so nothing is asked of the server
        if (typed.isBlank() || pickedTagIds.value.isNotEmpty() || _recent.value != null) return
        fetching = scope.launch {
            // each fetch is a request to the server, so typing a word doesn't make one per letter
            delay(delayMs)
            try {
                if (completions == null) {
                    tabs.refreshSearchSuggestions(SearchText.withoutSyntax(typed))
                } else {
                    foundNames.value = completions.associate { NamePlace(it) to tabs.findNames(it) }
                }
            } catch (ex: TabsBackend.NoInternetException) {
                AppLog.i(TAG, "No internet connection for search suggestions: ${ex.message}")
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't fetch search suggestions", ex)
            }
        }
    }

    private companion object {
        /** How long after a key the user has paused typing, in ms; the same as the web's `SearchBox` */
        const val TYPING_PAUSE_MS = 200L

        /** The most names suggested to finish a query with; the same as tabslite.com suggests for one without syntax */
        const val MAX_COMPLETIONS = 10

        /** The most songs of a search on this device listed while typing; searching shows the rest */
        const val MAX_LOCAL_SUGGESTIONS = 50
    }
}
