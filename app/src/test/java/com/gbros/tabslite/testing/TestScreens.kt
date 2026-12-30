package com.gbros.tabslite.testing

import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.ui.tags.ManageTagsViewModel
import com.gbros.tabslite.ui.tags.ManageTagsUiState
import com.gbros.tabslite.ui.search.SearchTagsUiState
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.ui.drafts.DraftsUiState
import com.gbros.tabslite.ui.drafts.DraftsViewModel
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.audio.SeekPrecision
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.ImmersiveMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.PlaylistExportFormat
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.data.tab.editor.CopiedText
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorClipboard
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.data.tab.editor.EditorSection
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.tuner.TunerUiState
import com.gbros.tabslite.ui.tuner.TunerViewModel
import com.gbros.tabslite.ui.tuner.TuningPickerUiState
import com.gbros.tabslite.ui.tuner.TuningPickerViewModel
import com.gbros.tabslite.ui.create.CreateTabActions
import com.gbros.tabslite.ui.create.CreateTabUiState
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.create.TextSelection
import com.gbros.tabslite.ui.account.AccountUiState
import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.data.SponsorPlan
import com.gbros.tabslite.ui.account.AccountViewModel
import com.gbros.tabslite.ui.account.SignInPromptUiState
import com.gbros.tabslite.ui.account.SignInPromptViewModel
import com.gbros.tabslite.ui.account.SponsorUiState
import com.gbros.tabslite.ui.account.SponsorViewModel
import com.gbros.tabslite.ui.common.InviteLinksChoice
import com.gbros.tabslite.ui.common.JoinUiState
import com.gbros.tabslite.ui.common.JoinViewModel
import com.gbros.tabslite.ui.common.TabSharingUiState
import com.gbros.tabslite.ui.common.TabSharingViewModel
import com.gbros.tabslite.ui.playlist.PlaylistUiState
import com.gbros.tabslite.ui.playlist.PlaylistViewModel
import com.gbros.tabslite.ui.playlist.SharedPlaylistUiState
import com.gbros.tabslite.ui.playlist.SharedPlaylistViewModel
import com.gbros.tabslite.ui.search.SearchSuggestionsUiState
import com.gbros.tabslite.ui.search.SearchUiState
import com.gbros.tabslite.ui.search.SearchViewModel
import com.gbros.tabslite.ui.search.SongVersionUiState
import com.gbros.tabslite.ui.search.SongVersionViewModel
import com.gbros.tabslite.ui.search.TabSearchBarViewModel
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.settings.AdvancedSettingsUiState
import com.gbros.tabslite.ui.settings.AdvancedSettingsViewModel
import com.gbros.tabslite.ui.tab.TabUiState
import com.gbros.tabslite.ui.home.HomeUiState
import com.gbros.tabslite.ui.home.HomeViewModel
import com.gbros.tabslite.ui.tab.TabViewModel
import com.gbros.tabslite.ui.tab.UseFlatsToggleLocation
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * A screen the test has opened. While open, it collects its state, like the composable does while
 * it's visible (some state is only computed while collected, and some actions read it).
 */
abstract class OpenScreen {
    /**
     * The state this screen collects
     */
    protected open val stateFlows: List<StateFlow<*>> = emptyList()

    /** The jobs collecting [stateFlows] while the screen is observed */
    private val collectors = mutableListOf<Job>()

    /**
     * Holds this screen's ViewModel, cleared when the screen is closed
     */
    internal var viewModelStore: ViewModelStore? = null

    /**
     * Every value each of [stateFlows] has shown, from the one the screen first drew
     */
    private val shown = mutableMapOf<StateFlow<*>, MutableList<Any?>>()

    /** Starts collecting [stateFlows] in [scope], recording each state shown */
    internal fun startObserving(scope: CoroutineScope) {
        stateFlows.forEach { flow -> collectors.add(scope.launch { flow.collect { shown.getOrPut(flow) { mutableListOf() }.add(it) } }) }
    }

    /**
     * Every state [flow] has shown since the screen opened, the first being what it drew before
     * anything loaded (states replaced before the screen collected them are left out, as on a device)
     */
    @Suppress("UNCHECKED_CAST")
    protected fun <T> everyStateShown(flow: StateFlow<T>): List<T> = shown[flow].orEmpty() as List<T>

    /** Stops collecting [stateFlows], as when the screen isn't visible */
    internal fun stopObserving() {
        collectors.forEach { it.cancel() }
        collectors.clear()
    }
}

/** The home screen, whose [state] has Favorites, Popular, the playlists and the settings */
class TestHomeScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: HomeViewModel,
    /** The device's files, for importing and exporting playlists */
    private val documents: FakeDocuments,
) : OpenScreen() {

    /**
     * What the screen shows: Favorites, Popular, the playlists and the settings
     */
    val state: StateFlow<HomeUiState> = viewModel.state

    /**
     * Every state the screen has shown since it opened, the first being what it drew before anything loaded
     */
    val statesShown: List<HomeUiState> get() = everyStateShown(state)

    /** The search bar at the top of the screen */
    val searchBar = TestSearchBar(viewModel.tabSearchBarViewModel)

    override val stateFlows: List<StateFlow<*>> = listOf(state, searchBar.suggestions, searchBar.tags)

    /** Tap Undo on the message */
    fun tapUndo() = viewModel.onUserMessageAction(UserMessage.Action.UndoDelete).also { viewModel.onUserMessageShown() }

    /**
     * Tap Don't show again on the popup saying which files Import tab reads
     */
    fun dontShowImportTabFormatsAgain() = viewModel.dismissImportTabFormats()

    /**
     * Write [message] (and [email]) in the main menu's Send feedback form and tap Send
     */
    fun sendFeedback(message: String, email: String? = null) = viewModel.sendFeedback(message, email, screenshot = null)

    /**
     * Tap Try again on the storage full banner
     */
    fun tapStorageFullTryAgain() = viewModel.onStorageFullTryAgain()

    /**
     * Change how the Favorites list is sorted
     */
    fun sortFavorites(sortBy: SortBy) = viewModel.sortFavorites(sortBy)

    /** The screen comes to the front, from another screen or another app */
    fun comeToFront() = viewModel.onShown()

    /** Tap Filter above Favorites */
    fun openFavoritesFilter() = viewModel.openFavoritesFilter()

    /** Tap Back in the field that finds favorites */
    fun closeFavoritesFilter() = viewModel.closeFavoritesFilter()

    /** Type [text] in the field that finds favorites */
    fun setFavoritesFilterText(text: String) = viewModel.setFavoritesFilterText(text)

    /** Tap [value] in the filter row, or its chip */
    fun toggleFavoritesFilter(value: FilterValue) = viewModel.toggleFavoritesFilter(value)

    /** Tap Clear above the filtered favorites */
    fun clearFavoritesFilter() = viewModel.clearFavoritesFilter()

    /**
     * Type [query] in the Playlists tab's search field
     */
    fun searchPlaylists(query: String) = viewModel.searchPlaylists(query)

    /**
     * Create a new, empty playlist from the Playlists tab
     */
    fun createPlaylist(title: String, description: String = "") = viewModel.createPlaylist(title, description)

    /** Sort the Playlists tab by [sortBy] */
    fun sortPlaylists(sortBy: PlaylistsSortBy) = viewModel.sortPlaylists(sortBy)

    /** Delete [playlist] from the list of playlists (a swipe on iOS) */
    fun deletePlaylist(playlist: Playlist) = viewModel.deletePlaylist(playlist.playlistId)

    /** Remove the song named [songName] from the Favorites list (a swipe on iOS) */
    fun removeFavorite(songName: String) =
        viewModel.removeFavorite(state.value.favorites.songs.first { it.tab.songName == songName }.entry)

    /** Pull the Popular list down to fetch it again, returning whether it finished */
    suspend fun refreshPopular() = viewModel.refreshPopular()

    /** Reach the end of Popular, or tap Load more or Try again there */
    fun loadMorePopular() = viewModel.loadMorePopular()

    /** Change how the Popular list is sorted */
    fun sortPopular(sortBy: SortBy) = viewModel.sortPopular(sortBy)

    /**
     * Pick the song in Favorites or Popular named [songName] (a long press on the first, then taps),
     * or unpick it if it's picked
     */
    fun pickSong(songName: String) {
        val shown = state.value.favorites.songs + state.value.popular.songs
        viewModel.toggleSongSelected(shown.first { it.tab.songName == songName }.entry.entryId)
    }

    /**
     * Add the picked songs to [playlist] with the Playlists dialog
     */
    fun addPickedSongsTo(playlist: Playlist) {
        viewModel.changeSelectedSongsPlaylists(add = listOf(playlist), remove = emptyList())
    }

    /** Make [change] to the picked songs' tags and tap Done */
    fun changePickedSongsTags(change: TagRepository.Change) = viewModel.changeSelectedSongsTags(change)

    /**
     * Add the picked songs to Favorites with the heart button
     */
    fun addPickedSongsToFavorites() = viewModel.addSelectedSongsToFavorites()

    /**
     * Remove the picked songs from the list they're in, confirming it
     */
    fun removePickedSongs() = viewModel.removeSelectedSongs()

    /**
     * Import a playlist backup file containing [fileContent], as from the settings menu
     */
    fun importPlaylists(fileContent: String) = importPlaylistsFrom(documents.add("playlist-backup.json", fileContent))

    /**
     * Import the playlist backup file the user picked, named [file] on the device (see [FakeDocuments])
     */
    fun importPlaylistsFrom(file: String) = viewModel.importPlaylists(file)

    /** Pick [folder] (see [FakeDocuments]) with Import a folder of tabs, which looks for tab files in it */
    fun pickFolderToImport(folder: String) = viewModel.scanFolder(folder)

    /** Tap Import on what [pickFolderToImport] found */
    fun confirmFolderImport() = viewModel.importFolder()

    /** Tap Stop while a folder is imported */
    fun stopFolderImport() = viewModel.cancelFolderImport()

    /** Close the dialog about importing a folder */
    fun closeFolderImport() = viewModel.onFolderImportClosed()

    /** Answer the question whether to restore the settings in the backup being imported */
    fun answerRestoreSettings(restore: Boolean) = viewModel.confirmImport(restore)

    /** Close the question whether to restore the settings in the backup being imported, without an answer */
    fun cancelImport() = viewModel.cancelImport()

    /**
     * Export the playlists, and the settings if [includeSettings], to a new file named [file], as from the settings menu, and return its name
     */
    fun exportPlaylists(file: String = "Tabs Lite backup.json", includeSettings: Boolean = false): String {
        viewModel.exportPlaylists(documents.create(file), includeSettings)
        return file
    }

    /**
     * Dismiss the message the screen is showing (e.g. how an import went)
     */
    fun dismissMessage() = viewModel.onUserMessageShown()
}

/**
 * A playlist
 */
class TestPlaylistScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: PlaylistViewModel,
    /** The device's files, for exporting the playlist */
    private val documents: FakeDocuments,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<PlaylistUiState> = viewModel.state

    /**
     * Every state the screen has shown since it opened, the first being what it drew before anything loaded
     */
    val statesShown: List<PlaylistUiState> get() = everyStateShown(state)

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** Pick how the songs are sorted, above them */
    fun sort(sortBy: SortBy) = viewModel.sort(sortBy)

    /** Tap Filter above the songs */
    fun openFilter() = viewModel.openFilter()

    /** Tap Back in the field that finds songs */
    fun closeFilter() = viewModel.closeFilter()

    /** Type [text] in the field that finds songs */
    fun setFilterText(text: String) = viewModel.setFilterText(text)

    /** Tap [value] in the filter row, or its chip */
    fun toggleFilter(value: FilterValue) = viewModel.toggleFilter(value)

    /**
     * Drag the song at [fromIndex] to [toIndex]
     */
    fun drag(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        val songs = state.value.songs
        viewModel.moveEntry(songs[fromIndex].entry.entryId, songs[toIndex].entry.entryId, after = toIndex > fromIndex)
    }

    /**
     * Drop the entry [entryId] just after [targetEntryId] (or before it, if not [after]), as when a drag
     * ends; entry IDs don't change, so several drops can be made before the screen shows the first
     */
    fun drop(entryId: Int, targetEntryId: Int, after: Boolean = true) = viewModel.moveEntry(entryId, targetEntryId, after)

    /**
     * Remove the song at [index] from the playlist
     */
    fun remove(index: Int) = viewModel.entryRemoved(state.value.songs[index].entry)

    /**
     * Edit the playlist's title (as the title field saves it)
     */
    fun rename(title: String) = viewModel.titleChanged(title)

    /**
     * Edit the playlist's description (as the description field saves it)
     */
    fun describe(description: String) = viewModel.descriptionChanged(description)

    /**
     * Delete the playlist from the three dot menu, confirming the dialog
     */
    fun delete() = viewModel.playlistDeleted()

    /** Export the playlist's songs as [format] into [folder], which is made if there's none */
    fun export(format: PlaylistExportFormat, folder: String = "Documents") = viewModel.export(format, documents.addFolder(folder))

    /** Export the list of songs to a new file named [file], and return its name */
    fun exportSongList(file: String = "Songs.txt"): String {
        viewModel.export(PlaylistExportFormat.SongList, documents.create(file))
        return file
    }

    /** Close the dialog that says how an export went */
    fun closeExport() = viewModel.onExportClosed()

    /**
     * Write [message] in the three dot menu's Send feedback form and tap Send
     */
    fun sendFeedback(message: String, email: String? = null) = viewModel.sendFeedback(message, email, screenshot = null)

    /**
     * Share the playlist with a link, from the share button
     */
    fun share() = viewModel.share()

    /**
     * Stop sharing the playlist, so its link stops working
     */
    fun stopSharing() = viewModel.stopSharing()

    /**
     * Tap Create invite link in the share dialog
     */
    fun invite() = viewModel.invite()

    /**
     * Load the people with access, as the share dialog does when it opens
     */
    fun loadPeople() = viewModel.loadPeople()

    /**
     * Tap the remove button next to the person named [name] in the share dialog's People with access,
     * then Remove, keeping any invite links
     */
    fun removeMember(name: String) {
        tapRemoveMember(name)
        confirmRemoval(InviteLinksChoice.Keep)
    }

    /**
     * Tap the remove button next to the person named [name], which asks first
     * ([PlaylistUiState.confirmingRemoval])
     */
    fun tapRemoveMember(name: String) = viewModel.askToRemoveMember(state.value.people!!.single { it.name == name }.uid)

    /**
     * Pick what happens to the invite links in the dialog asking before removing someone
     */
    fun confirmRemoval(links: InviteLinksChoice) = viewModel.onRemoveMemberConfirmed(links)

    /**
     * Pick the song at [index] (a long press on the first, then taps), or unpick it if it's picked
     */
    fun pickSong(index: Int) = viewModel.toggleSongSelected(state.value.songs[index].entry.entryId)

    /**
     * Stop picking songs, with the close button or back
     */
    fun clearPickedSongs() = viewModel.clearSongSelection()

    /**
     * Add the picked songs to [playlist] with the Playlists dialog
     */
    fun addPickedSongsTo(playlist: Playlist) {
        viewModel.changeSelectedSongsPlaylists(add = listOf(playlist), remove = emptyList())
    }

    /**
     * Add the picked songs to Favorites with the heart button
     */
    fun addPickedSongsToFavorites() = viewModel.addSelectedSongsToFavorites()

    /**
     * Remove the picked songs from the list they're in, confirming it
     */
    fun removePickedSongs() = viewModel.removeSelectedSongs()

    /**
     * In the Playlists dialog, create a playlist named [title] for the picked songs
     */
    fun createPlaylistForPickedSongs(title: String) = viewModel.createPlaylistForSelectedSongs(title, "")

    /** Change which playlists the picked songs are in with the Playlists dialog, by the titles to tick and untick */
    fun changePickedSongsPlaylists(tick: List<String> = emptyList(), untick: List<String> = emptyList()) {
        val offered = state.value.selection.checklist.playlists
        viewModel.changeSelectedSongsPlaylists(offered.filter { it.title in tick }, offered.filter { it.title in untick })
    }
}

/**
 * The search bar at the top of a screen
 */
class TestSearchBar internal constructor(private val searchBar: TabSearchBarViewModel) {
    /**
     * What's typed in the search bar
     */
    val query: String get() = searchBar.query

    /**
     * The songs and searches it suggests for [query]
     */
    val suggestions: StateFlow<SearchSuggestionsUiState> = searchBar.suggestions

    /**
     * Type [text] into the search bar, replacing what's there
     */
    fun type(text: String) = searchBar.onQueryChange(text)

    /** The user's tags in the row above the keyboard */
    val tags: StateFlow<SearchTagsUiState> = searchBar.searchTags

    /** Tap Opened or Played in the row above the keyboard */
    fun tapRecent(recent: Recent) = searchBar.onRecentToggled(recent)

    /** Tap the tag called [name] in the row above the keyboard */
    fun tapTag(name: String) = searchBar.onTagToggled(tags.value.tags.first { it.tag.name == name }.tag.tagId)
}

/** The list to change and delete tags in */
class TestManageTags internal constructor(
    /** The list's ViewModel */
    private val viewModel: ManageTagsViewModel,
) : OpenScreen() {
    /** What the list shows */
    val state: StateFlow<ManageTagsUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** The ID of the tag called [name] */
    fun idOf(name: String): Int = state.value.tags.first { it.tag.name == name }.tag.tagId

    /** Give the tag called [name] the name [newName] and the [color], or combine them if there's already one of that name */
    fun update(name: String, newName: String, color: String = state.value.tags.first { it.tag.name == name }.tag.color) = viewModel.update(idOf(name), newName, color)

    /** Delete the tag called [name], confirming it */
    fun delete(name: String) = viewModel.delete(idOf(name))
}

/**
 * Search results for a query
 */
class TestSearchScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: SearchViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<SearchUiState> = viewModel.state

    /** The search bar at the top of the screen */
    val searchBar = TestSearchBar(viewModel.tabSearchBarViewModel)

    override val stateFlows: List<StateFlow<*>> = listOf(state, searchBar.suggestions)

    /**
     * Scroll to the bottom of the results, loading the next page
     */
    fun scrollToEnd() = viewModel.onMoreSearchResultsNeeded()

    /**
     * Tap Try again after a page of results failed to load
     */
    fun tapTryAgain() = viewModel.onRetry()

    /**
     * Tap the filter chip for [type], including or leaving out tabs of that type
     */
    fun tapTypeChip(type: TabType) = viewModel.onTypeToggled(type)

    /** Tap Search all kinds of tab, under the last result */
    fun searchAllTypes() = viewModel.onSearchAllTypes()

    /** Search for [definition] in a saved search's search bar */
    fun searchFor(definition: SearchDefinition) = viewModel.changeTo(definition)

    /** Tap the X on the Opened or Played chip */
    fun removeRecent() = viewModel.onRecentRemoved()

    /** Tap Save search, or Save as new, and call it [name] */
    fun save(name: String) = viewModel.save(name)

    /** Tap Update */
    fun updateSaved() = viewModel.updateSaved()

    /** Rename the saved search to [name] from its menu */
    fun rename(name: String) = viewModel.renameSaved(name)

    /** Delete the saved search from its menu, confirming it */
    fun delete() = viewModel.deleteSaved()

    /** Close the dialog that says what saved searches are */
    fun closeExplanation() = viewModel.onSavedSearchesExplained()

    /** Long press the song named [name] and tap Remove from history */
    fun removeFromHistory(name: String) = viewModel.removeFromHistory(state.value.localResults.first { it.tab.songName == name }.tab)

    /** Tap Turn on, above the played songs while the history is off */
    fun turnHistoryOn() = viewModel.setKeepPlayHistory(true)

    /** Write [message] (and [email]) in the menu's Send feedback form and tap Send */
    fun sendFeedback(message: String, email: String? = null) = viewModel.sendFeedback(message, email, screenshot = null)
}

/**
 * Every version of one song
 */
class TestSongVersionScreen internal constructor(
    /** The screen's ViewModel */
    internal val viewModel: SongVersionViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<SongVersionUiState> = viewModel.state

    /** The search bar at the top of the screen */
    val searchBar = TestSearchBar(viewModel.tabSearchBarViewModel)

    override val stateFlows: List<StateFlow<*>> = listOf(state, searchBar.suggestions)

    /**
     * Tap the tab for [type], showing the versions of that type
     */
    fun chooseType(type: TabType) = viewModel.onTypeSelected(type)

    /** Tap Try again, after the versions couldn't be fetched */
    fun retry() = viewModel.onRetry()
}

/**
 * The Tabs Lite Pro account screen
 */
class TestAccountScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: AccountViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<AccountUiState> = viewModel.state

    /**
     * Every state the screen has shown since it opened, the first being what it drew before anything loaded
     */
    val statesShown: List<AccountUiState> get() = everyStateShown(state)

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /**
     * Dismiss the error card
     */
    fun dismissError() = viewModel.dismissError()

    /** Write [message] to priority support and tap Send */
    fun sendFeedback(message: String, email: String? = null) = viewModel.sendFeedback(message, email, screenshot = null)

    /**
     * Tap Sign in with Google and pick the account the device offers
     */
    fun signInWithGoogle() = viewModel.signInWithGoogle(TestUiHost)

    /** Tap Sign in with a passkey and pick the newest one on the device */
    fun signInWithPasskey() = viewModel.signInWithPasskey(TestUiHost)

    /** Tap Add a passkey and confirm with the device's screen lock */
    fun addPasskey() = viewModel.addPasskey(TestUiHost)

    /** Remove the passkey [id] and confirm */
    fun removePasskey(id: String) = viewModel.removePasskey(id)

    /**
     * Enter [email] to finish signing in with the sign-in link that opened the app
     */
    fun finishEmailSignIn(email: String) = viewModel.finishEmailSignIn(email)

    /**
     * Tap Subscribe and finish the store's purchase sheet
     */
    fun subscribe(plan: ProPlan = ProPlan.Yearly) = viewModel.subscribe(TestUiHost, plan)

    /** Tap Restore purchases, which the iOS app has */
    fun restorePurchases() = viewModel.restorePurchases()

    /**
     * Tap Sign out
     */
    fun signOut() = viewModel.signOut()

    /**
     * Ask for a sign-in link to be emailed to [email]
     */
    fun sendEmailLink(email: String) = viewModel.sendEmailLink(email)

    /**
     * Tap Delete account and confirm
     */
    fun deleteAccount() = viewModel.deleteAccount()
}

/** The popup that asks to sign in for what was just tapped, or says it needs Pro */
class TestSignInPrompt internal constructor(
    /** The popup's ViewModel */
    private val viewModel: SignInPromptViewModel,
) : OpenScreen() {

    /** What the popup shows */
    val state: StateFlow<SignInPromptUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** Tap Sign in with Google and pick the account the device offers */
    fun signInWithGoogle() = viewModel.signInWithGoogle(TestUiHost)

    /** Tap Sign in with a passkey and pick the newest one on the device */
    fun signInWithPasskey() = viewModel.signInWithPasskey(TestUiHost)

    /** Ask for a sign-in link to be emailed to [email] */
    fun sendEmailLink(email: String) = viewModel.sendEmailLink(email)

    /** Swipe the popup away */
    fun dismiss() = viewModel.onDismiss()
}

/** The screen for sponsoring Pro for everyone */
class TestSponsorScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: SponsorViewModel,
) : OpenScreen() {

    /** What the screen shows */
    val state: StateFlow<SponsorUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** Type the name to show */
    fun typeName(name: String) = viewModel.onNameChange(name)

    /** Pick a way to pay */
    fun choosePlan(plan: SponsorPlan) = viewModel.onPlanSelected(plan)

    /** Tap the button that buys it, and finish the store's purchase sheet */
    fun buy() = viewModel.buy(TestUiHost)

    /** Tap Try again, after the purchase couldn't be linked */
    fun retryLink() = viewModel.retryLink()
}

/**
 * The advanced settings screen
 */
class TestAdvancedSettingsScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: AdvancedSettingsViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<AdvancedSettingsUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** Choose the app's theme */
    fun chooseTheme(theme: ThemeSelection) = viewModel.setAppTheme(theme)

    /**
     * Turn Smart Scroll on ([AutoscrollMode.FollowChords]) or off
     */
    fun chooseAutoscrollMode(mode: AutoscrollMode) = viewModel.setAutoscrollMode(mode)

    /** The popup asking to sign in closes, as it does once the user has or swiped it away */
    fun signInPromptClosed() = viewModel.onSignInPromptClosed()

    /** Turn remembering which tabs were opened and played on or off */
    fun setKeepPlayHistory(on: Boolean) = viewModel.setKeepPlayHistory(on)

    /** Forget every tab that was opened and played */
    fun clearPlayHistory() = viewModel.clearPlayHistory()

    /** Turn admin mode on or off */
    fun setAdminMode(on: Boolean) = viewModel.setAdminMode(on)

    /** Turn changing the autoscroll speed with the volume keys on or off */
    fun setVolumeKeysSetSpeed(on: Boolean) = viewModel.setVolumeKeysSetSpeed(on)

    /** Set how opaque the autoscroll button is */
    fun setAutoscrollButtonOpacity(opacity: Float) = viewModel.setAutoscrollButtonOpacity(opacity)

    /** Choose when the system bars are hidden (the real screen only offers [ImmersiveMode.Always] with Pro) */
    fun setImmersiveMode(mode: ImmersiveMode) = viewModel.setImmersiveMode(mode)

    /**
     * Choose what a page turner or foot pedal press does (the real screen only offers some modes with Pro)
     */
    fun setPageTurnerMode(mode: PageTurnerMode) = viewModel.setPageTurnerMode(mode)

    /** Choose how chord names are written */
    fun setChordNotation(notation: ChordNotation) = viewModel.setChordNotation(notation)
}


/**
 * The tab editor: writing a new version of a song, suggesting a fix, or editing the user's own tab
 */
class TestCreateTabScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: CreateTabViewModel,
    /** The chords copied last, in any create tab screen */
    private val clipboard: EditorClipboard,
) : OpenScreen(), CreateTabActions by viewModel {

    /** What the screen shows */
    val state: StateFlow<CreateTabUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /**
     * The content in the text editor
     */
    val content: String get() = viewModel.state.value.content

    /**
     * The text in the Description field
     */
    val description: String get() = viewModel.state.value.versionDescription

    /**
     * The text in the What did you change? field, when suggesting a fix
     */
    val summary: String get() = viewModel.state.value.summary

    /**
     * Paste [markup] over everything in the editor, as when it was copied, with its chords, from another tab
     */
    fun typeContent(markup: String) {
        val staves = { viewModel.state.value.editor.content.sections.indexOfFirst { it.kind == EditorSection.Kind.Staff } }
        while (staves() != -1) viewModel.deleteStaff(staves())
        val editor = viewModel.state.value.editor.content
        val old = editor.textOf(editor.sections.first())
        val source = EditorContent.fromMarkup(markup)
        clipboard.copied = CopiedText(source, DocSelection(DocPosition(0, 0)), source.lines)
        viewModel.sectionTextChanged(0, old, TextSelection(0, old.length), composition = null)
        val text = clipboard.copied!!.text
        viewModel.sectionTextChanged(0, text, TextSelection(text.length), composition = null)
    }

    /** Pick a tab file, which [readFile] reads, with the menu's Import from a file */
    fun importFile(readFile: suspend () -> String) = viewModel.importFile(readFile)

    /**
     * Write [text] in the visual editor, replacing what's there, and leave the cursor at [cursor]
     */
    fun writeInEditor(text: String, cursor: Int = text.length) = viewModel.sectionTextChanged(0, text, TextSelection(cursor), composition = null)
}

/**
 * The instrument tuner, listening to [TestApp.microphone] once [startListening] is called
 */
class TestTunerScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: TunerViewModel,
) : OpenScreen() {

    /** What the screen shows */
    val state: StateFlow<TunerUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** Tap the string at [index], switching the tuner to manual mode with it selected */
    fun tapString(index: Int) = viewModel.selectString(index)

    /**
     * The screen is shown with the microphone permission granted
     */
    @Suppress("MissingPermission")
    fun startListening() = viewModel.startListening()

    /** Answer the microphone permission's dialog */
    fun onPermissionResult(granted: Boolean) = viewModel.onPermissionResult(granted)

    /** Tap the chip of the starred [tuning] */
    fun tapFavorite(tuning: Tuning) = viewModel.selectFavorite(tuning)

    /** Send feedback from the menu */
    fun sendFeedback(message: String, email: String? = null) = viewModel.sendFeedback(message, email, screenshot = null)

    /** Set the reference pitch of A4, in Hz (Pro only) */
    fun setA4(hz: Double) = viewModel.setA4(hz)

    /** Play the reference tone of the string at [stringIndex], or of the current string or note if null */
    fun tapReferenceTone(stringIndex: Int? = null) = viewModel.playReferenceTone(stringIndex)

    /**
     * The screen is paused (the app went to the background, or another screen opened)
     */
    fun pause() = viewModel.stopListening()
}

/**
 * The tuner's instrument and tuning picker
 */
class TestTuningPickerScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: TuningPickerViewModel,
) : OpenScreen() {

    /** What the screen shows */
    val state: StateFlow<TuningPickerUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** Open [instrument]'s list of tunings */
    fun openInstrument(instrument: TunerInstrument) = viewModel.showInstrument(instrument)

    /**
     * Go back from an instrument's tunings to the list of instruments
     */
    fun backToInstruments() = viewModel.showInstrumentList()

    /** Choose [tuning] for the tuner */
    fun chooseTuning(tuning: Tuning) = viewModel.selectTuning(tuning)

    /**
     * Save a custom tuning from the editor (a new one has a blank id)
     */
    fun saveCustomTuning(tuning: Tuning) = viewModel.saveCustomTuning(tuning)

    /** Tap the star beside [tuning] */
    fun tapStar(tuning: Tuning) = viewModel.toggleFavorite(tuning)

    /** Delete the custom [tuning] */
    fun deleteCustomTuning(tuning: Tuning) = viewModel.deleteCustomTuning(tuning)

    /** Tap the button on the message shown, which does [action] */
    fun tapMessageAction(action: UserMessage.Action) = viewModel.onUserMessageAction(action)
}

/**
 * A tab being viewed. [state] is what it shows; the methods are what the user can do.
 */
class TestTabScreen internal constructor(
    /** The screen's ViewModel, for a test of what works on it, like the TV's end of casting */
    internal val viewModel: TabViewModel,
    /** The device's files, for exporting the tab */
    private val documents: FakeDocuments,
) : OpenScreen() {

    /** What the screen shows */
    val state: StateFlow<TabUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** Make [change] to this tab's tags and tap Done */
    fun changeTags(change: TagRepository.Change) = viewModel.onTagsChanged(change)

    /**
     * Tap the heart, adding this tab to Favorites (or removing it if it's already there)
     */
    fun tapFavorite() = viewModel.onFavoriteButtonClick()

    /**
     * Tap one of the "Your rating" stars
     */
    fun rate(stars: Int) = viewModel.onRate(stars)

    /** The popup asking to sign in closes, as it does once the user has or swiped it away */
    fun signInPromptClosed() = viewModel.onSignInPromptClosed()

    /** The card with the moderators' answer appears, as it does as soon as the state has one */
    fun seeReviewCard() = viewModel.onReviewCardShown()

    /** Tap Close on the card about an approval */
    fun closeReviewCard() = viewModel.onDismissReviewCard()

    /** Tap Keep private on the card about a declined tab */
    fun keepPrivate() = viewModel.onCancelReview()

    /** Tap Discard fix on the card about a declined fix, and confirm it */
    fun discardFix() = viewModel.onDiscardDeclinedFix()

    /** Show the store's review sheet the state asked for, as the screen does */
    fun showReviewSheet() = viewModel.onReviewAsked()

    /**
     * Write [text] in the note dialog and tap Save (an empty note deletes it)
     */
    fun saveNote(text: String) = viewModel.onSaveNote(text)

    /** Tap Save only on this device in the popup that asks to sign in for the note */
    fun saveNotesOnDevice() = viewModel.onSaveNotesOnDevice()

    /** Tap Delete under the note that's still only on this device */
    fun deleteLeftoverNote() = viewModel.onDeleteLeftoverNote()

    /**
     * Tap Try again where the note that didn't load would be
     */
    fun retryNote() = viewModel.onRetryNote()

    /**
     * Tap Send feedback in the three-dot menu, write [message] and tap Send
     */
    fun reportProblem(message: String, email: String? = null) = viewModel.sendFeedback(message, email, screenshot = null)

    /**
     * Tap Reload in the three-dot menu, loading the tab from the internet again
     */
    fun reload() = viewModel.onReload()

    /**
     * Open the version menu
     */
    fun openVersions() = viewModel.onVersionsOpened()

    /**
     * Pick which instrument chord diagrams are shown for
     */
    fun chooseInstrument(instrument: Instrument) = viewModel.onInstrumentSelected(instrument)

    /** Turn fitting songs on the page on or off */
    fun fitSongs(fit: Boolean) = viewModel.onFitSongOnPageChange(fit)

    /** The screen worked out that the song fits on the page at [fontSizeSp] (null for none) */
    fun songFitsAt(fontSizeSp: Float?) = viewModel.onFitTextSize(fontSizeSp)

    /** Pick how many columns songs are shown in */
    fun chooseColumns(columns: SongColumns) = viewModel.onSongColumnsChange(columns)

    /** Pick compact spacing, or the usual spacing */
    fun chooseCompactSpacing(compact: Boolean) = viewModel.onCompactSpacingChange(compact)

    /** Make the pinned chords [columns] chords wide in landscape */
    fun makePinnedChordsWide(columns: Int) = viewModel.onPinnedChordColumnsChange(columns)

    /** Make the pinned chords [rows] rows tall in portrait */
    fun makePinnedChordsTall(rows: Int) = viewModel.onPinnedChordRowsChange(rows)

    /**
     * Tap the pin button, with the screen in [landscape] or portrait
     */
    fun pinChords(pinned: Boolean, landscape: Boolean) = viewModel.onChordsPinnedToggled(pinned, landscape)

    /**
     * Stop showing the tab on the TV (the Stop button of the remote)
     */
    fun stopCasting() = viewModel.onCastStop()

    /** Transpose the tab on the TV by [halfSteps] with the remote */
    fun remoteTranspose(halfSteps: Int) = viewModel.onCastTranspose(halfSteps)

    /** Pick how far the TV simplifies chords with the remote's menu; the last level shows them as written */
    fun remoteSimplifyLevel(level: Int) = viewModel.onCastSimplifyLevel(level)

    /** Start or stop the TV's autoscroll with the remote */
    fun remotePlayPause(running: Boolean) = viewModel.onCastAutoscroll(running)

    /** Pick timed autoscroll on the TV or Smart Scroll on the phone with the remote's chip */
    fun remoteAutoscrollMode(mode: AutoscrollMode) = viewModel.onCastAutoscrollModeChange(mode)

    /** Scroll the tab on the TV a page down ([forward]) or up with the remote */
    fun remotePage(forward: Boolean) = viewModel.onCastScrollPage(forward)

    /** Scroll the phone's tab by hand to the content [position], [percent] (0..1) of the way through, which the TV follows */
    fun remoteScrolledTo(position: Float, percent: Float) = viewModel.onCastScrolledTo(position, percent)

    /**
     * Pick which tuning chord diagrams are shown in (this also picks its instrument)
     */
    fun chooseTuning(tuning: ChordTuning) = viewModel.onTuningSelected(tuning)

    /**
     * Transpose the tab up a half step
     */
    fun transposeUp() = viewModel.onTransposeUpClick()

    /** Pick a key in the menu of easier keys, by its half steps from how the tab is written */
    fun chooseKey(transpose: Int) = viewModel.onKeyChosen(transpose)

    /**
     * Tap the button that transposes down a half step
     */
    fun transposeDown() = viewModel.onTransposeDownClick()

    /**
     * Tap the button that transposes back to the original key
     */
    fun resetTranspose() = viewModel.onTransposeResetClick()

    /**
     * Check or uncheck "Use flats" in the three-dot menu
     */
    fun setUseFlats(useFlats: Boolean) = viewModel.onUseFlatsToggled(useFlats, UseFlatsToggleLocation.Menu)

    /**
     * Tap a chord in the tab, which opens its shapes. [chord] is the name the chord button was
     * given, always in English.
     */
    fun tapChord(chord: String) =
        viewModel.onChordClick(chord, state.value.content.flatMap { it.content.chords }.firstOrNull { it.chord == chord }?.original)

    /** Switch the open chord's shapes to the chord the tab has, or back to the simplified one */
    fun showOriginalChord(showOriginal: Boolean) = viewModel.onChordDetailsOriginalChange(showOriginal)

    /** Close the chord's shapes */
    fun closeChord() = viewModel.onChordDetailsDismiss()

    /**
     * Tap Simplify, which opens the simplify chords sheet
     */
    fun openSimplify() = viewModel.onSimplifyOpened()

    /** Pick [mode] in the view mode sheet */
    fun pickViewMode(mode: TabViewMode) = viewModel.onViewModeChange(mode)

    /**
     * Move the simplify chords slider to [level], from 0 (majors only) to 4 (every chord as written)
     */
    fun setSimplifyLevel(level: Int) = viewModel.onSimplifyLevelChange(level)

    /**
     * Flip the Customize switch in the simplify chords sheet
     */
    fun setCustomizeSimplify(customize: Boolean) = viewModel.onSimplifyCustomizeToggled(customize)

    /**
     * Tap a chord kind's chip in the simplify chords sheet's Customize section
     */
    fun keepChordQuality(quality: ChordQuality, keep: Boolean) = viewModel.onSimplifyQualityToggled(quality, keep)

    /**
     * Press the autoscroll play/pause button
     */
    fun tapAutoscroll() = viewModel.onAutoscrollButtonClick()

    /** Press a Bluetooth pedal without Pro */
    fun pressPageTurnerWithoutPro() {
        check(state.value.pageTurnerNeedsPro) { "The press would do nothing, or turn the page" }
        viewModel.onPageTurnerNeedsPro()
    }

    /** Press a volume key while autoscroll runs, and let it go */
    fun pressVolumeKey(up: Boolean) {
        check(state.value.volumeKeysActive) { "The key would change the volume" }
        viewModel.onVolumeKeyStep(faster = up)
        viewModel.onVolumeKeyReleased()
    }

    /** Press the keyboard shortcut for faster or slower autoscroll */
    fun pressSpeedShortcut(faster: Boolean) = viewModel.onKeyboardSpeedStep(faster)

    /** Press the keyboard shortcut for the normal text size */
    fun resetZoom() = viewModel.onZoomReset()

    /** Pinch to zoom the tab's text by [factor], then let go */
    fun zoom(factor: Float) {
        viewModel.onZoom(factor)
        viewModel.onZoomFinished()
    }

    /** Drag the autoscroll speed slider to [position], from 0 (slowest) to 1 (fastest), then let go */
    fun setAutoscrollSpeed(position: Float) {
        viewModel.onAutoscrollSliderValueChange(position)
        viewModel.onAutoscrollSliderValueChangeFinished()
    }

    /**
     * Leave the screen, e.g. by switching to another app
     */
    fun leaveApp() = viewModel.onScreenHidden()

    /**
     * Come back to this screen, from another one on top of it or another app
     */
    fun comeToFront() = viewModel.onScreenShown()

    /** Tap Try again on the remote */
    fun retryCast() = viewModel.onCastRetry()

    /** Set the TV's autoscroll speed with the remote, from 0 (slowest) to 1 (fastest) */
    fun remoteSpeed(speed: Float) = viewModel.onCastAutoscrollSpeed(speed)

    /** On a TV: what a phone asked for */
    fun phoneSends(command: CastCommand) = viewModel.onRemoteCommand(command)

    /**
     * Pick timed autoscroll or chord following with the toggle by the autoscroll button
     */
    fun chooseAutoscrollMode(mode: AutoscrollMode) = viewModel.onAutoscrollModeChange(mode)

    /**
     * Answer the request for the microphone
     */
    fun answerMicrophoneRequest(allow: Boolean) = viewModel.onMicrophonePermissionResult(allow)

    /**
     * Start listening to the microphone to follow chords, as the screen does once the permission is granted
     */
    fun startListening() = viewModel.startListening()

    /**
     * Stop listening to the microphone, as the screen does when following pauses
     */
    fun stopListening() = viewModel.stopListening()

    /**
     * Tell chord following which chord the player is at, as the screen does after scrolling by hand
     */
    fun setFollowPosition(eventIndex: Int) = viewModel.onFollowPositionSet(eventIndex)

    /**
     * Tap the chord at [eventIndex] while following chords, or the line near it if not [exact], as the tab does
     */
    fun tapFollowedChord(eventIndex: Int, exact: Boolean = true) =
        viewModel.onFollowPositionTapped(eventIndex, if (exact) SeekPrecision.Exact else SeekPrecision.Near)

    /**
     * Dismiss the message the screen is showing, as the snackbar does once it's gone
     */
    fun dismissMessage() = viewModel.onUserMessageShown()

    /**
     * Tap the button on the message shown, as for the Calibrate button when chord following isn't working well
     */
    fun tapMessageAction(action: UserMessage.Action) = viewModel.onUserMessageAction(action)

    /**
     * While calibrating chord following, tap Next chord
     */
    fun nextChordWhileCalibrating() = viewModel.onCalibrationNext()

    /**
     * While calibrating chord following, tap Done
     */
    fun finishCalibrating() = viewModel.onCalibrationDone()

    /**
     * While calibrating chord following, tap Cancel
     */
    fun cancelCalibrating() = viewModel.onCalibrationCancel()

    /**
     * Export the tab in [format] to a new file named [file], as from the menu's Export, and return its name
     */
    fun export(format: TabFileFormat, file: String = "tab.${format.name.lowercase()}"): String {
        viewModel.onExport(format, documents.create(file))
        return file
    }

    /**
     * Add this tab to [playlist] with the Playlists dialog
     */
    fun addToPlaylist(playlist: Playlist) {
        viewModel.onPlaylistsChanged(add = listOf(playlist), remove = emptyList())
    }

    /** Change which playlists this tab is in with the Playlists dialog, by the titles to tick and untick */
    fun changePlaylists(tick: List<String> = emptyList(), untick: List<String> = emptyList()) {
        val offered = state.value.playlistChecklist.playlists
        viewModel.onPlaylistsChanged(offered.filter { it.title in tick }, offered.filter { it.title in untick })
    }

    /** Switch to the playlist entry [TabUiState.openPlaylistEntry], as the screen does once a tab was added to a playlist */
    fun openedAsPlaylistEntry() = viewModel.onPlaylistEntryOpened()

    /**
     * Tap Submit for review on the user's own private tab, and confirm
     */
    fun submitForReview() = viewModel.onSubmitForReview()

    /** Tap Publish on an admin's own tab, and confirm */
    fun publish() = viewModel.onPublish()

    /** Delete the user's own private tab, here and on the server */
    fun deleteTab() = viewModel.onDeleteTab()

    /**
     * Tap Cancel review on the user's own tab that's waiting for review
     */
    fun cancelReview() = viewModel.onCancelReview()
}

/**
 * A playlist someone shared, opened from its link
 */
class TestSharedPlaylistScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: SharedPlaylistViewModel,
) : OpenScreen() {

    /**
     * What the screen shows
     */
    val state: StateFlow<SharedPlaylistUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** Pick how to sort the songs */
    fun sort(sortBy: SortBy) = viewModel.sort(sortBy)

    /** Tap Filter */
    fun openFilter() = viewModel.openFilter()

    /** Go back from the filter */
    fun closeFilter() = viewModel.closeFilter()

    /** Type [text] in the field that finds songs, replacing what's there */
    fun setFilterText(text: String) = viewModel.setFilterText(text)

    /** Pick [value] to filter by, or unpick it */
    fun toggleFilter(value: FilterValue) = viewModel.toggleFilter(value)

    /** Tap More filters, or Try again after the songs couldn't be downloaded */
    fun downloadDetails() = viewModel.downloadDetails()

    /**
     * Tap Save a copy. The screen then opens the playlist in [SharedPlaylistUiState.savedCopyPlaylistId].
     */
    fun saveCopy() = viewModel.saveCopy()

    /**
     * The screen opened the saved copy
     */
    fun openedSavedCopy() = viewModel.onSavedCopyOpened()
}

/**
 * The sheet shown over a private tab or playlist opened from an invite link, to join it
 */
class TestJoinSheet internal constructor(
    /** The sheet's ViewModel */
    private val viewModel: JoinViewModel,
) : OpenScreen() {

    /** What the sheet shows */
    val state: StateFlow<JoinUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /**
     * Type [name] in the Your name field, replacing what's there
     */
    fun typeName(name: String) = viewModel.onNameChange(name)

    /**
     * Tap Open
     */
    fun join() = viewModel.join()
}

/**
 * The share dialog of a private tab, opened from the tab screen
 */
class TestTabShareDialog internal constructor(
    /** The dialog's ViewModel */
    private val viewModel: TabSharingViewModel,
) : OpenScreen() {

    /** What the dialog shows */
    val state: StateFlow<TabSharingUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /**
     * Tap Create invite link
     */
    fun createInvite() = viewModel.createInvite()

    /**
     * Load the people with access, as the dialog does when it opens for the tab's author
     */
    fun loadPeople() = viewModel.loadPeople()

    /**
     * Tap the remove button next to the person named [name] in People with access, then confirm,
     * keeping any invite links
     */
    fun remove(name: String) {
        tapRemove(name)
        confirmRemoval(InviteLinksChoice.Keep)
    }

    /**
     * Tap the remove button next to the person named [name], which asks first
     * ([TabSharingUiState.confirmingRemoval])
     */
    fun tapRemove(name: String) = viewModel.askToRemovePerson(state.value.people!!.single { it.name == name }.uid)

    /**
     * Pick what happens to the invite links in the dialog asking before removing someone
     */
    fun confirmRemoval(links: InviteLinksChoice) = viewModel.onRemovePersonConfirmed(links)

    /**
     * Tap Leave, on a tab someone shared with the user
     */
    fun leave() = viewModel.leave()
}

/** Every version the version menu lists, section by section */
fun TabUiState.listedVersions(): List<Tab> = versionGroups.flatMap { it.versions }

/** Makes a playlist named [title] holding [songs], added in that order from each tab's screen; returns its ID */
fun TestApp.playlistOf(title: String, vararg songs: String): Int {
    newHome().createPlaylist(title)
    val playlist = newHome().state.shown().playlists.single { it.title == title }
    for (song in songs) {
        val tab = backend.addTab(songName = song, artistName = "Artist")
        newTabScreen(tab.tabId).addToPlaylist(playlist)
        settle()
    }
    return playlist.playlistId
}

/** The list of drafts */
class TestDraftsScreen internal constructor(
    /** The screen's ViewModel */
    private val viewModel: DraftsViewModel,
) : OpenScreen() {
    /** What the screen shows */
    val state: StateFlow<DraftsUiState> = viewModel.state

    override val stateFlows: List<StateFlow<*>> = listOf(state)

    /** Delete [draft] with the button on its row */
    fun delete(draft: DraftSummary) = viewModel.delete(draft.editor)

    /** Tap Undo on the message that a draft was deleted, which goes away */
    fun undo() {
        viewModel.onUserMessageAction(UserMessage.Action.UndoDelete)
        viewModel.onUserMessageShown()
    }
}
