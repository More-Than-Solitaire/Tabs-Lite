package com.gbros.tabslite.ui.search

import com.gbros.tabslite.data.search.LocalSearch
import com.gbros.tabslite.data.tag.TagRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ReviewResponseRepository
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the song versions screen shows */
data class SongVersionUiState(
    /** Empty until the versions load */
    val songName: String = "",

    /** In [TabType] order; types the song has none of are left out */
    val typeCounts: Map<TabType, Int> = emptyMap(),

    /** Null until the versions load */
    val selectedType: TabType? = null,

    /** Most voted first */
    val versions: List<Tab> = emptyList(),

    /** The tabs moderators answered about that the user hasn't seen the answer to, which the list marks */
    val newResponseTabIds: Set<String> = emptySet(),

    /** Fetching the song's versions; after an error, [versions] still has the ones already on the device */
    val loadingState: LoadingState = LoadingState.Loading,

    /** Goes up each time the view model sets the search bar's text itself, so the screen shows it again */
    val searchQueryRevision: Int = 0,
)

/** [initialType] is shown first only if the song has any versions of it. */
@OptIn(ExperimentalCoroutinesApi::class)
class SongVersionViewModel(
    /** The song whose versions are shown */
    private val songId: String,
    /** The song's versions, and the search bar's suggestions */
    private val tabs: TabRepository,
    account: AccountRepository,
    /** What moderators answered about the user's tabs and fixes */
    reviews: ReviewResponseRepository,
    /** The user's tags, to search by */
    tags: TagRepository,
    /** Finds songs by tag and play history */
    localSearch: LocalSearch,
    /** Where the kinds of tab the search bar looks for are saved */
    settings: SettingsRepository,
    initialType: TabType? = null,
) : ViewModel() {

    /** The song's versions; pending, private and taken-down tabs only if they're the signed-in user's own or saved in a playlist */
    private val versions = account.signedInUid.flatMapLatest { uid -> tabs.observeVersions(songId, viewerUid = uid) }

    /** Null to show the song's first type */
    private val chosenType = MutableStateFlow(initialType)

    /** Goes up each time this sets the search bar's text itself */
    private val searchQueryRevision = MutableStateFlow(0)

    /** Whether the versions are being fetched, or how that went */
    private val loadingState = MutableStateFlow<LoadingState>(LoadingState.Loading)

    /** What the song versions screen shows */
    val state: StateFlow<SongVersionUiState> = combine(versions, chosenType, loadingState, searchQueryRevision, reviews.unreadTabIds) { versions, chosen, loadingState, searchQueryRevision, newResponses ->
        val byType = versions.filter { it.tabType != null }.groupBy { it.tabType!! }
        val typeCounts = TabType.entries.filter { it in byType }.associateWith { byType.getValue(it).size }
        val selected = chosen?.takeIf { it in byType } ?: typeCounts.keys.firstOrNull()
        SongVersionUiState(
            songName = versions.firstOrNull()?.songName.orEmpty(),
            typeCounts = typeCounts,
            selectedType = selected,
            versions = byType[selected].orEmpty().sortedByDescending { it.votes },
            newResponseTabIds = newResponses,
            loadingState = loadingState,
            searchQueryRevision = searchQueryRevision,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SongVersionUiState())

    /** The search bar, which shows the song's name once it's known unless the user changed it first */
    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = tabs, tags = tags, localSearch = localSearch, settings = settings, scope = viewModelScope)

    /** Shows the versions of [type] */
    fun onTypeSelected(type: TabType) {
        chosenType.value = type
    }

    /** Tries again to fetch the versions; does nothing unless the last try failed */
    fun onRetry() {
        if (loadingState.value is LoadingState.Error) loadVersions()
    }

    /** Search results only include some versions; this adds the rest, including ones users created */
    private fun loadVersions() {
        loadingState.value = LoadingState.Loading
        viewModelScope.launch {
            loadingState.value = try {
                tabs.refreshVersions(songId)
                LoadingState.Success
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: TabsBackend.NoInternetException) {
                LoadingState.Error(Message.SearchNoInternet)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Error fetching all tabs for song $songId", ex, "song.versions")
                LoadingState.Error(Message.SearchUnexpectedError)
            }
        }
    }

    init {
        loadVersions()

        // unless the user has already changed the search bar, even if they cleared it again
        viewModelScope.launch {
            val songName = versions.first { it.isNotEmpty() }.first().songName
            if (!tabSearchBarViewModel.userEdited) {
                tabSearchBarViewModel.showQuery(songName)
                searchQueryRevision.value++
            }
        }
    }
}
