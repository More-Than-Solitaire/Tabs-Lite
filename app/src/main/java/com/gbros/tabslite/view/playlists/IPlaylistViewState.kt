package com.gbros.tabslite.view.playlists

import androidx.lifecycle.LiveData
import com.gbros.tabslite.data.tab.TabWithDataPlaylistEntry

interface IPlaylistViewState {
    /**
     * The title of the playlist to display
     */
    val title: LiveData<String>

    /**
     * The description of the playlist to display
     */
    val description: LiveData<String>

    /**
     * The ordered list of songs in the playlist
     */
    val songs: LiveData<List<TabWithDataPlaylistEntry>>

    /**
     * Whether the signed in account has Tabs Lite Plus, which sharing needs
     */
    val isPlus: LiveData<Boolean>

    /**
     * The link this playlist is shared at, or null if it isn't shared
     */
    val shareLink: LiveData<String?>

    /**
     * Whether the playlist is being shared or unshared
     */
    val isUpdatingShare: LiveData<Boolean>

    /**
     * The last sharing error to show, or null
     */
    val shareError: LiveData<String?>
}
