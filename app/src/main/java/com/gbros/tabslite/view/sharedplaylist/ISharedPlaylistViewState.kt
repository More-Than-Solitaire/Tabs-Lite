package com.gbros.tabslite.view.sharedplaylist

import androidx.lifecycle.LiveData
import com.gbros.tabslite.data.sync.SharedPlaylist

/**
 * What the shared playlist screen is showing
 */
sealed class SharedPlaylistState {
    data object Loading : SharedPlaylistState()

    /** Shared playlists can only be viewed with Tabs Lite Plus, and nobody is signed in */
    data object NeedsSignIn : SharedPlaylistState()

    /** The signed in account doesn't have Tabs Lite Plus */
    data object NeedsPlus : SharedPlaylistState()

    /** The link is wrong, or the owner stopped sharing the playlist */
    data object NotFound : SharedPlaylistState()

    /** The playlist couldn't be loaded, for example while offline */
    data object Error : SharedPlaylistState()

    data class Loaded(val playlist: SharedPlaylist.Snapshot) : SharedPlaylistState()
}

interface ISharedPlaylistViewState {
    val state: LiveData<SharedPlaylistState>

    /**
     * Whether a copy of the playlist is being saved
     */
    val isSaving: LiveData<Boolean>
}
