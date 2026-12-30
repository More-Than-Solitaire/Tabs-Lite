package com.gbros.tabslite.ui.search

import kotlinx.coroutines.flow.Flow
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.search.FoundTab
import com.gbros.tabslite.data.search.LocalSearch
import com.gbros.tabslite.data.search.SavedSearchDetails
import com.gbros.tabslite.data.search.SavedSearchRepository
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.CreateOnWeb
import com.gbros.tabslite.ui.common.launchFeedback
import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.filter.SearchScope
import com.gbros.tabslite.data.tab.SongSearchResult
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** The saved search a [SearchUiState] is of */
data class SavedSearchUiState(
    /** Its ID on this device */
    val id: Int,
    /** Its name, or null for "Recently played" until it's renamed */
    val name: String?,
    /** Whether the user changed what it looks for since opening it, which can be saved */
    val isChanged: Boolean = false,
    /** Whether a tag it looked for was deleted, so it finds songs without it */
    val hasMissingTag: Boolean = false,
)

/** What the search results screen shows */
data class SearchUiState(
    /** Empty when listing an artist's songs */
    val query: String = "",
    /** The songs found so far, plus stored approved tabs of the searched types whose song is named exactly the query */
    val results: List<SongSearchResult> = emptyList(),
    /** The tags the results have; with any, the results are [localResults] instead of [results] */
    val tags: List<SongTag> = emptyList(),
    /** Whether the results are tabs that were opened or played on this device, or null for any tab */
    val recent: Recent? = null,
    /** The tabs on this device that have all of [tags], are [recent] and match [query], as many as were scrolled to */
    val localResults: List<FoundTab> = emptyList(),
    /** Whether only this device's songs were searched, by the user's tags or play history */
    val isLocal: Boolean = false,

    /** Null if this search doesn't let the user choose (and the type filter isn't shown) */
    val selectedTypes: Set<TabType>? = null,
    /** [LoadingState.Loading] while a page is being fetched, [LoadingState.Error] if the last fetch failed */
    val loadingState: LoadingState = LoadingState.Loading,
    /** Whether every page has been fetched, so there's no point asking for more */
    val allResultsLoaded: Boolean = false,
    /** Whether this edition has accounts */
    val accountsAvailable: Boolean = true,
    /** Whether the user has Tabs Lite Pro */
    val isPlus: Boolean = false,
    /** The signed in account's email address, which the feedback form starts with, or null */
    val accountEmail: String? = null,

    /** The saved search this is, or null if it isn't saved */
    val saved: SavedSearchUiState? = null,
    /** Whether it can be saved; not an artist's songs, or a saved search that hasn't changed */
    val canSave: Boolean = false,
    /** Whether to say what saved searches are, before the first one that's opened */
    val explainSavedSearches: Boolean = false,
    /** Whether the saved search is gone, so there's nothing to show */
    val isDeleted: Boolean = false,
    /** Whether the app remembers which tabs are opened and played */
    val keepPlayHistory: Boolean = true,
    /** The message to show the user, or null; cleared once shown */
    val userMessage: UserMessage? = null,
) {
    /** Whether every result has shown but some kinds of tab were left out, so searching all of them may find more */
    val canSearchAllTypes: Boolean
        get() = allResultsLoaded && loadingState is LoadingState.Success && selectedTypes != null && selectedTypes.size < TabType.entries.size

    /** Whether there's nothing left to look for, as the only tags of the saved search were deleted */
    val hasNothingToFind: Boolean get() = saved?.hasMissingTag == true && query.isBlank() && tags.isEmpty() && recent == null

    /** Whether Send feedback is an email (without accounts) rather than the feedback form */
    val sendsFeedbackByEmail: Boolean get() = !accountsAvailable

    /** Null for the app's own create screen */
    val createTabOnWebUrl: String? get() = if (accountsAvailable) null else CreateOnWeb.create(query)
}

/** Searches for the kinds of tab the user picks, which their settings keep, or opens a saved search, which keeps its own */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(
    /** What's searched for; empty when listing an artist's songs or opening a saved search */
    definition: SearchDefinition,
    /** The artist whose songs are listed, or null for a search */
    private val artistId: String?,
    /** Runs the search and finds tabs named exactly the query */
    private val tabs: TabRepository,
    /** The user's tags, to name the ones searched for */
    songTags: TagRepository,
    /** Finds songs by tag and play history on this device, for which nothing is sent */
    private val localSearch: LocalSearch,
    /** The searches the user saved */
    private val savedSearches: SavedSearchRepository,
    /** Which tabs were opened and played */
    private val playHistory: PlayHistoryRepository,
    /** Where the kinds of tab the user chose are saved */
    private val settings: SettingsRepository,
    /** Says whether this edition has accounts, and the signed in account's email and Pro status */
    private val account: AccountRepository,
    /** Sends the feedback the user writes in a saved search's menu */
    private val feedback: FeedbackSender,
    /** The search bar shows a search for this name when listing an artist's songs */
    artistName: String = "",
    /** The ID of the saved search to open instead of searching for [definition], or null */
    savedSearchId: Int? = null,
    /** Where feedback is sent, which blocks */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    /** The results loaded so far and whether more are being fetched */
    private data class Pages(
        /** In ranked order */
        val tabs: List<Tab> = emptyList(),
        /** [LoadingState.Loading] while a page is being fetched, [LoadingState.Error] if the last fetch failed */
        val loadingState: LoadingState = LoadingState.Loading,
        /** Whether the search returned an empty page, so there are no more */
        val allLoaded: Boolean = false,
        /** How many of this device's songs are shown */
        val localCount: Int = LOCAL_PAGE_SIZE,
    )

    /** What's searched for, with the kinds always filled in; null until they're known */
    private val shown = MutableStateFlow<SearchDefinition?>(null)

    /** Null until [shown] is known, and for a local search */
    private var search: TabRepository.Search? = null

    /** The results loaded so far, emptied when a new search starts */
    private val pages = MutableStateFlow(Pages())

    /** The page being fetched, or null if none has been started */
    private var pageJob: Job? = null

    /** The ID of the saved search this is, or null if it isn't saved (yet) */
    private val savedId = MutableStateFlow(savedSearchId)

    /** The message to show, or null */
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /** A saved search as it's stored; null before it's been read */
    private data class Stored(
        /** Null once it's deleted */
        val details: SavedSearchDetails?,
    )

    /** What's stored of the saved search, or null if this isn't one */
    private val stored: Flow<Stored?> = savedId.flatMapLatest { id -> if (id == null) flowOf(null) else savedSearches.observe(id).map(::Stored) }

    /** What shows until the search has started */
    private val initialState = SearchUiState(query = definition.query, recent = definition.recent, isLocal = definition.isLocal, accountsAvailable = account.accountsAvailable)

    /** The results for what's [shown] */
    private val found: Flow<SearchUiState> = shown.flatMapLatest { definition ->
        when {
            definition == null -> flowOf(initialState)
            definition.isLocal -> localResults(definition, songTags)
            // a saved search whose only tag was deleted would otherwise list every song there is
            definition.isEmpty && artistId == null -> flowOf(SearchUiState(loadingState = LoadingState.Success, allResultsLoaded = true))
            else -> onlineResults(definition)
        }
    }

    /** What the search results screen shows */
    val state: StateFlow<SearchUiState> = combine(
        found, stored, combine(savedSearches.needsExplaining, settings.settings.map { it.keepPlayHistory }.distinctUntilChanged(), ::Pair), userMessage,
        combine(account.currentUser, account.isPlus, ::Pair),
    ) { found, stored, (needsExplaining, keepPlayHistory), message, (user, isPlus) ->
        val current = shown.value
        val details = stored?.details
        val isChanged = details != null && current != null && current != details.definition.withKinds()
        found.copy(
            accountsAvailable = account.accountsAvailable,
            isPlus = isPlus,
            accountEmail = user?.email,
            saved = details?.let { SavedSearchUiState(it.id, it.search.name, isChanged, it.hasMissingTag) },
            canSave = artistId == null && current != null && !current.isEmpty && (stored == null || isChanged),
            explainSavedSearches = details != null && needsExplaining,
            isDeleted = stored != null && details == null,
            keepPlayHistory = keepPlayHistory,
            userMessage = message,
        )
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000),
        initialState,
    )

    /** This device's songs that match [definition], as many as were scrolled to */
    private fun localResults(definition: SearchDefinition, songTags: TagRepository): Flow<SearchUiState> =
        combine(songTags.tags, localSearch.search(definition), pages) { tags, songs, pages ->
            SearchUiState(
                query = definition.query,
                tags = tags.filter { it.tagId in definition.tagIds },
                recent = definition.recent,
                localResults = songs.take(pages.localCount),
                isLocal = true,
                selectedTypes = definition.kinds,
                loadingState = LoadingState.Success,
                allResultsLoaded = songs.size <= pages.localCount,
            )
        }

    /** The results of tabslite.com's search */
    private fun onlineResults(definition: SearchDefinition): Flow<SearchUiState> {
        val query = definition.query
        // stored tabs whose song is named exactly the query
        val exactMatches = if (query.isBlank()) flowOf(emptyList()) else tabs.observeExactMatches(query, allowPending = false)
        return combine(pages, exactMatches) { pages, matches ->
            SearchUiState(
                query = query,
                // tabs named exactly the query include ones users created, which search doesn't return
                results = SongSearchResult.groupBySong(pages.tabs + matches.filter { it.tabType in definition.kinds.orEmpty() }),
                selectedTypes = definition.kinds,
                loadingState = pages.loadingState,
                allResultsLoaded = pages.allLoaded,
            )
        }
    }

    /** What the search bar shows for the artist whose songs are listed, or null for a search */
    private val artistQuery: String? = if (artistId == null || artistName.isBlank()) null else SearchScope.Artist.textFor(artistName)

    /** Whether [definition] is the artist whose songs are listed, which the ID finds more accurately than the name */
    fun isThisArtist(definition: SearchDefinition): Boolean = !definition.isLocal && definition.query.trim() == artistQuery

    /** Lists the artist's songs again, of the kinds the user has picked since */
    fun searchArtistAgain() {
        viewModelScope.launch { startSearch(SearchDefinition(kinds = settings.current().searchTabTypes)) }
    }

    /** The search bar, starting with the query (or a search for the artist when listing their songs) */
    val tabSearchBarViewModel = TabSearchBarViewModel(
        initialQuery = artistQuery ?: definition.query, tabs = tabs, tags = songTags, localSearch = localSearch,
        settings = settings, scope = viewModelScope, initialTagIds = definition.tagIds, initialRecent = definition.recent,
    )

    /**
     * After a page fails this does nothing until the user retries ([onRetry]), so a failing network
     * isn't asked again and again.
     */
    fun onMoreSearchResultsNeeded() {
        if (shown.value?.isLocal == true) {
            // only once the end of what's shown is reached, which may be asked about more than once
            if (!state.value.allResultsLoaded) pages.update { it.copy(localCount = state.value.localResults.size + LOCAL_PAGE_SIZE) }
            return
        }
        if (pages.value.loadingState is LoadingState.Error) return
        loadNextPage()
    }

    /** Tries again to fetch the page that failed; does nothing unless the last fetch failed */
    fun onRetry() {
        if (pages.value.loadingState !is LoadingState.Error) return
        loadNextPage()
    }

    /** Fetches the next page, unless the types aren't known yet, a page is being fetched or there are no more */
    private fun loadNextPage() {
        val currentSearch = search ?: return  // what to search for isn't known yet
        if (pageJob?.isActive == true || pages.value.allLoaded) return
        pages.update { it.copy(loadingState = LoadingState.Loading) }
        pageJob = viewModelScope.launch {
            val loadingState = try {
                val page = withTimeoutOrNull(PAGE_TIMEOUT) { currentSearch.nextPage() }
                    ?: withTimeoutOrNull(PAGE_TIMEOUT) { currentSearch.nextPage() }
                when {
                    page == null -> LoadingState.Error(Message.SearchTimeout)
                    page.isEmpty() -> {
                        pages.update { it.copy(allLoaded = true) }
                        LoadingState.Success
                    }
                    else -> {
                        pages.update { it.copy(tabs = it.tabs + page) }
                        LoadingState.Success
                    }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: TabsBackend.NoInternetException) {
                LoadingState.Error(Message.SearchNoInternet)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error loading search results: ${ex.message}", ex, "search.load")
                LoadingState.Error(Message.SearchUnexpectedError)
            }
            pages.update { it.copy(loadingState = loadingState) }
        }
    }

    /** Includes [type] in the results or leaves it out; the last one can't be left out. Only a search of tabslite.com that isn't saved changes the setting. */
    fun onTypeToggled(type: TabType) {
        val definition = shown.value ?: return
        val current = definition.kinds.orEmpty()
        val updated = if (type in current) current - type else current + type
        if (updated.isEmpty()) return

        startSearch(definition.copy(kinds = updated))
        if (!definition.isLocal && savedId.value == null) viewModelScope.launch { settings.setSearchTabTypes(updated) }
    }

    /** Searches again for every kind of tab, for this search only: the saved kinds stay what the user picked */
    fun onSearchAllTypes() {
        startSearch((shown.value ?: return).copy(kinds = TabType.entries.toSet()))
    }

    /** Searches for songs without the tag [tagId] too */
    fun onTagRemoved(tagId: Int) {
        val definition = shown.value ?: return
        changeTo(definition.copy(tagIds = definition.tagIds - tagId))
    }

    /** Searches for songs that weren't opened or played here too */
    fun onRecentRemoved() {
        changeTo((shown.value ?: return).copy(recent = null))
    }

    /** Looks for [definition] here instead, which a saved search does with what its search bar is asked for */
    fun changeTo(definition: SearchDefinition) {
        viewModelScope.launch {
            // a search of tabslite.com starts with the user's kinds; the kinds of a local one are mostly all of them
            val before = shown.value
            val kinds = definition.kinds?.takeIf { before?.isLocal == definition.isLocal } ?: usualKinds(definition)
            tabSearchBarViewModel.show(definition)
            startSearch(definition.copy(kinds = kinds))
        }
    }

    /** Saves this search as [name], which it then is */
    fun save(name: String) {
        val definition = shown.value?.toSave() ?: return
        savedSearches.edit(onFailed = ::onSaveFailed) {
            val id = create(name, definition)
            if (id == null) {
                userMessage.value = UserMessage(Message.SavedSearchesFull, isError = true)
            } else {
                UsageMetrics.searchSaved(definition)
                savedId.value = id
                userMessage.value = UserMessage(Message.SearchSaved)
            }
        }
    }

    /** Has the saved search look for what's shown from now on */
    fun updateSaved() {
        val id = savedId.value ?: return
        val definition = shown.value?.toSave() ?: return
        savedSearches.edit(onFailed = ::onSaveFailed) { update(id, definition) }
    }

    /** Renames the saved search; does nothing for an empty name */
    fun renameSaved(name: String) {
        val id = savedId.value ?: return
        savedSearches.edit(onFailed = ::onSaveFailed) { rename(id, name) }
    }

    /** Deletes the saved search, after which [SearchUiState.isDeleted] is set and the home screen offers to bring it back */
    fun deleteSaved() {
        val id = savedId.value ?: return
        savedSearches.edit(onFailed = ::onSaveFailed) { delete(id) }
    }

    /** A change to the saved search couldn't be stored */
    private fun onSaveFailed() {
        userMessage.value = UserMessage(Message.SearchSaveFailed, isError = true)
    }

    /** What saved searches are has been explained */
    fun onSavedSearchesExplained() {
        viewModelScope.launch { savedSearches.onExplained() }
    }

    /** Forgets that the song in the results was opened or played */
    fun removeFromHistory(tab: Tab) = playHistory.forget(tab)

    /** Forgets every tab that was opened or played */
    fun clearPlayHistory() {
        viewModelScope.launch { playHistory.clear() }
    }

    /** Remembers which tabs are opened and played from now on, or stops */
    fun setKeepPlayHistory(keep: Boolean) {
        viewModelScope.launch { settings.setKeepPlayHistory(keep) }
    }

    /** Sends the user's feedback, with the screenshot if they kept it; does nothing if [message] is blank */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) =
        viewModelScope.launchFeedback(feedback, account, ioDispatcher, message, email, screenshot) { userMessage.value = it }

    /** Called once the screen has shown the user message, so it isn't shown again */
    fun onUserMessageShown() {
        userMessage.value = null
    }

    /** The kinds of tab to look for when [definition] doesn't say */
    private suspend fun usualKinds(definition: SearchDefinition): Set<TabType> =
        if (definition.isLocal) TabType.entries.toSet() else settings.current().searchTabTypes

    /** A saved search's definition with its kinds filled in the same way however the settings change */
    private fun SearchDefinition.withKinds(): SearchDefinition =
        copy(kinds = kinds ?: if (isLocal) TabType.entries.toSet() else TabType.DEFAULT_SEARCH_TYPES)

    /** This as it's stored: a local search for every kind also finds ones that a newer version of the app adds */
    private fun SearchDefinition.toSave(): SearchDefinition = if (isLocal && kinds?.size == TabType.entries.size) copy(kinds = null) else this

    /** Replaces the shown results with a new search for [definition], whose kinds are filled in */
    private fun startSearch(definition: SearchDefinition) {
        pageJob?.cancel()  // a page of the old search is no use
        val isNewQuery = definition.query != shown.value?.query
        val isOnline = !definition.isLocal && (artistId != null || !definition.isEmpty)
        search = if (isOnline) tabs.search(definition.query, artistId, definition.kinds.orEmpty()) else null
        pages.value = Pages()
        shown.value = definition
        if (!isOnline) return
        onMoreSearchResultsNeeded()
        if (isNewQuery && definition.query.isNotBlank()) viewModelScope.launch {
            // best effort: the main search results don't depend on this
            try {
                tabs.refreshExactMatches(definition.query, allowPending = false)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't fetch exact song name matches", ex)
            }
        }
    }

    init {
        UsageMetrics.searchScreenOpened(
            when {
                savedSearchId != null -> "saved"
                definition.recent != null -> "recent"
                definition.tagIds.isNotEmpty() -> "tag"
                artistId != null -> "artist"
                else -> "title"
            }
        )
        viewModelScope.launch {
            if (savedSearchId == null) {
                startSearch(definition.copy(kinds = definition.kinds ?: usualKinds(definition)))
            } else {
                // deleted on another device just now: isDeleted closes the screen
                val saved = savedSearches.observe(savedSearchId).first() ?: return@launch
                tabSearchBarViewModel.show(saved.definition)
                startSearch(saved.definition.withKinds())
            }
        }
    }

    companion object {
        /** How long a page may take before it's tried again once, then shown as timed out */
        private val PAGE_TIMEOUT = 15.seconds

        /** How many more of this device's songs are shown each time the end is scrolled to; the same as a page of tabslite.com's search */
        const val LOCAL_PAGE_SIZE = 20
    }
}
