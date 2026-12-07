package com.gbros.tabslite.ui.search

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.viewmodel.TabSearchBarViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
     * The song's versions, most voted first
     */
    val versions: List<Tab> = emptyList(),
)

/**
 * Lists every version of one song
 */
class SongVersionViewModel(private val songId: String, private val tabs: TabRepository) : ViewModel() {

    private val versions = tabs.observeVersions(songId)

    val state: StateFlow<SongVersionUiState> = versions
        .map { versions -> SongVersionUiState(songName = versions.firstOrNull()?.songName.orEmpty(), versions = versions.sortedByDescending { it.votes }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SongVersionUiState())

    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = tabs, scope = viewModelScope)

    init {
        // search results only include some versions; this adds the rest, including ones users created
        viewModelScope.launch {
            try {
                tabs.refreshVersions(songId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.e(TAG, "Error fetching all tabs for song $songId", ex)
            }
        }

        // show the song's name in the search bar once it's known
        viewModelScope.launch {
            val songName = versions.first { it.isNotEmpty() }.first().songName
            tabSearchBarViewModel.onQueryChange(songName)
        }
    }
}
