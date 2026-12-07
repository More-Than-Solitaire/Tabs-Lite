package com.gbros.tabslite.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.asLiveData
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.utilities.combine
import com.gbros.tabslite.view.songlist.ISongListViewState
import com.gbros.tabslite.view.songlist.SortBy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The view model to handle business logic for [com.gbros.tabslite.view.songlist.SongListView]. Meant
 * to be used as a sub-view under another view model
 *
 * @param sortBy How these tabs are sorted (a setting)
 * @param saveSortBy Save a new [sortBy] setting
 */
class SongListViewModel(
    playlistId: Int,
    override val sortBy: LiveData<SortBy>,
    private val saveSortBy: suspend (SortBy) -> Unit,
    dataAccess: DataAccess,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): ISongListViewState {

    //#region view state

    /**
     * The tabs to display in this song list
     */
    override val songs: LiveData<List<PlaylistTab>> = dataAccess.getPlaylistTabs(playlistId).asLiveData().combine(sortBy) { playlistTabs, currentSortBy ->
        when(currentSortBy) {
            SortBy.Name -> playlistTabs?.sortedBy { it.tab.songName } ?: listOf()
            SortBy.Popularity -> playlistTabs?.sortedByDescending { it.tab.votes } ?: listOf()
            SortBy.ArtistName -> playlistTabs?.sortedBy { it.tab.artistName } ?: listOf()
            SortBy.DateAdded -> playlistTabs?.sortedByDescending { it.entry.dateAdded } ?: listOf()
            null -> playlistTabs ?: listOf()
        }
    }

    //#endregion

    //#region public methods

    fun onSortSelectionChange(sortSelection: SortBy) {
        CoroutineScope(ioDispatcher).launch {
            saveSortBy(sortSelection)
        }
    }

    //#endregion
}
