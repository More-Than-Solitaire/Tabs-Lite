package com.gbros.tabslite.ui.search

import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.NowPlayingRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG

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

/**
 * What the song versions screen shows
 */
data class SongVersionUiState(
    /**
     * The song's name, or empty until its versions load
     */
    val songName: String = "",

    /**
     * How many versions the song has of each type, in [TabType] order. Types it has none of are
     * left out.
     */
    val typeCounts: Map<TabType, Int> = emptyMap(),

    /**
     * The type whose versions are shown, or null until the versions load
     */
    val selectedType: TabType? = null,

    /**
     * The song's versions of [selectedType], most voted first
     */
    val versions: List<Tab> = emptyList(),

    /**
     * Goes up each time the view model sets the search bar's text itself (to the song's name, once
     * it's known), so the screen shows [TabSearchBarViewModel.query] again
     */
    val searchQueryRevision: Int = 0,
)

/**
 * Lists every version of one song, one type at a time
 *
 * @param [initialType] the type to show first, if the song has any versions of it
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SongVersionViewModel(
    private val songId: String,
    private val tabs: TabRepository,
    account: AccountRepository,
    nowPlaying: NowPlayingRepository,
    initialType: TabType? = null,
) : ViewModel() {

    // pending, private and taken-down tabs only if they're the signed-in user's own or saved in a playlist
    private val versions = account.signedInUid.flatMapLatest { uid -> tabs.observeVersions(songId, viewerUid = uid) }

    /**
     * The type the user picked, or null to show the song's first type
     */
    private val chosenType = MutableStateFlow(initialType)

    private val searchQueryRevision = MutableStateFlow(0)

    val state: StateFlow<SongVersionUiState> = combine(versions, chosenType, searchQueryRevision) { versions, chosen, searchQueryRevision ->
        val byType = versions.filter { it.tabType != null }.groupBy { it.tabType!! }
        val typeCounts = TabType.entries.filter { it in byType }.associateWith { byType.getValue(it).size }
        val selected = chosen?.takeIf { it in byType } ?: typeCounts.keys.firstOrNull()
        SongVersionUiState(
            songName = versions.firstOrNull()?.songName.orEmpty(),
            typeCounts = typeCounts,
            selectedType = selected,
            versions = byType[selected].orEmpty().sortedByDescending { it.votes },
            searchQueryRevision = searchQueryRevision,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SongVersionUiState())

    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = tabs, nowPlaying = nowPlaying, scope = viewModelScope)

    /**
     * Show the versions of [type]
     */
    fun onTypeSelected(type: TabType) {
        chosenType.value = type
    }

    init {
        // search results only include some versions; this adds the rest, including ones users created
        viewModelScope.launch {
            try {
                tabs.refreshVersions(songId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Error fetching all tabs for song $songId", ex, "song.versions")
            }
        }

        // show the song's name in the search bar once it's known, unless the user has already
        // changed the search bar (even if they cleared it again)
        viewModelScope.launch {
            val songName = versions.first { it.isNotEmpty() }.first().songName
            if (!tabSearchBarViewModel.userEdited) {
                tabSearchBarViewModel.showQuery(songName)
                searchQueryRevision.value++
            }
        }
    }
}
