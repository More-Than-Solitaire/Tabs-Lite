package com.gbros.tabslite.ui.home

import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SongFilterActions
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.Screenshot

/** What the user can do on the home screen, apart from picking songs ([com.gbros.tabslite.ui.common.SongSelectionActions]) */
interface HomeActions : FolderImportActions {
    /** Filtering Favorites */
    val favoritesFilter: SongFilterActions get() = object : SongFilterActions {}
    /** The user picked how to sort Favorites */
    fun sortFavorites(sortBy: SortBy) {}
    /** The user picked how to sort Popular */
    fun sortPopular(sortBy: SortBy) {}
    /** The user got to the end of Popular, or asked for more songs there */
    fun loadMorePopular() {}
    /** The user picked how to sort the playlists */
    fun sortPlaylists(sortBy: PlaylistsSortBy) {}
    /** The user changed the text the playlists are filtered by */
    fun searchPlaylists(query: String) {}
    /** Creates an empty playlist */
    fun createPlaylist(title: String, description: String) {}
    /** Writes a backup of the playlists, and of the settings if asked to, to the file the user picked (a URI) */
    fun exportPlaylists(destinationFile: String, includeSettings: Boolean) {}
    /** Imports the backup file the user picked (a URI) */
    fun importPlaylists(sourceFile: String) {}
    /** The user answered [HomeUiState.askToRestoreSettings] */
    fun confirmImport(restoreSettings: Boolean) {}
    /** The user closed [HomeUiState.askToRestoreSettings]'s question, so nothing is imported */
    fun cancelImport() {}
    /** Sends feedback from the feedback form; the email is null if the user left it out */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) {}
    /** The user asked not to be told again which files Import tab reads */
    fun dismissImportTabFormats() {}
    /** The user tapped Try again on the storage full warning */
    fun onStorageFullTryAgain() {}
    /** The snackbar finished showing [HomeUiState.userMessage] */
    fun onUserMessageShown() {}
    /** The user tapped the message's button */
    fun onUserMessageAction(action: UserMessage.Action) {}
    /** The user settled on a page, or the screen opened on it */
    fun onPageViewed(page: HomePage) {}
}

/** What the user can do about importing a folder of tab files */
interface FolderImportActions {
    /** Looks for tab files in the folder the user picked (a URI) */
    fun scanFolder(folder: String) {}
    /** Imports the files found */
    fun importFolder() {}
    /** Ends the import after the file it's on */
    fun cancelFolderImport() {}
    /** The user closed what was found, or how the import went */
    fun onFolderImportClosed() {}
}
