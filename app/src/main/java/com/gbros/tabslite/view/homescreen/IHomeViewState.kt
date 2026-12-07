package com.gbros.tabslite.view.homescreen

import androidx.lifecycle.LiveData
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.view.playlists.PlaylistsSortBy
import com.gbros.tabslite.view.usermessage.UserMessage

interface IHomeViewState {
    /**
     * The percent value (0 to 100) for any ongoing import/export operation
     */
    val playlistImportProgress: LiveData<Float>

    /**
     * The result of the last import or export, to show the user (cleared once shown)
     */
    val userMessage: LiveData<UserMessage?>

    /**
     * The user's saved playlists
     */
    val playlists: LiveData<List<Playlist>>

    /**
     * The sync IDs of the playlists the signed in account shares with a link
     */
    val sharedPlaylistSyncIds: LiveData<Set<String>>

    /**
     * The selected sort option for playlists
     */
    val playlistsSortBy: LiveData<PlaylistsSortBy>

    /**
     * The selected theme (system, dark, or light)
     */
    val selectedAppTheme: LiveData<ThemeSelection>

    /**
     * The selected font style
     */
    val selectedFontStyle: LiveData<FontStyle>

    /**
     * The selected page turner / foot pedal behavior
     */
    val selectedPageTurnerMode: LiveData<PageTurnerMode>

    /**
     * Whether autoscroll scrolls at a set speed or follows the chords being played
     */
    val selectedAutoscrollMode: LiveData<AutoscrollMode>

    /**
     * Whether the signed in account has Tabs Lite Pro, which page turner / foot pedal support needs
     */
    val isPlus: LiveData<Boolean>
}