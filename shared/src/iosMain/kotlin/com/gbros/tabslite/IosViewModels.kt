package com.gbros.tabslite

import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.ui.account.AccountViewModel
import com.gbros.tabslite.ui.common.JoinViewModel
import com.gbros.tabslite.ui.common.TabSharingViewModel
import com.gbros.tabslite.ui.create.CreateSongViewModel
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.home.HomeViewModel
import com.gbros.tabslite.ui.home.StorageStatus
import com.gbros.tabslite.ui.playlist.PlaylistViewModel
import com.gbros.tabslite.ui.playlist.SharedPlaylistViewModel
import com.gbros.tabslite.ui.search.SearchViewModel
import com.gbros.tabslite.ui.search.SongVersionViewModel
import com.gbros.tabslite.ui.settings.AdvancedSettingsViewModel
import com.gbros.tabslite.ui.tab.TabPageLayout
import com.gbros.tabslite.ui.tab.TabViewModel
import com.gbros.tabslite.ui.tuner.TunerViewModel
import com.gbros.tabslite.ui.tuner.TuningPickerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.StateFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.ui.search.TabSearchBarViewModel

/**
 * Builds each screen's ViewModel for the iOS app, from the route's arguments and [app]'s
 * repositories, as each destination in the Android app's `RootNavHost.kt` does. Kotlin default
 * arguments aren't Swift defaults, so the defaults are filled in here rather than in Swift.
 */
class IosViewModels(private val app: AppContainer) {
    fun home(): HomeViewModel = HomeViewModel(
        tabs = app.tabs,
        playlists = app.playlists,
        account = app.account,
        settings = app.settings,
        nowPlaying = app.nowPlaying,
        ioDispatcher = Dispatchers.IO,
        storage = StorageStatus.Available,
        feedback = app.feedback,
        documents = app.documents,
    )

    fun search(query: String): SearchViewModel = SearchViewModel(query, artistId = null, allowPending = false, letUserChooseTypes = true, app.tabs, app.settings, app.nowPlaying, app.edition)

    fun artistSongs(artistId: String): SearchViewModel = SearchViewModel("", artistId, allowPending = false, letUserChooseTypes = true, app.tabs, app.settings, app.nowPlaying, app.edition)

    /**
     * The search for the song a new tab is a version of: tabs waiting for review count, and every
     * kind of tab is searched for
     */
    fun songSelection(query: String): SearchViewModel = SearchViewModel(query, artistId = null, allowPending = true, letUserChooseTypes = false, app.tabs, app.settings, app.nowPlaying, app.edition)

    fun songVersions(songId: String, type: TabType?): SongVersionViewModel = SongVersionViewModel(songId, app.tabs, app.account, app.nowPlaying, type)

    /**
     * @param openedWithInvite whether the tab was opened from an invite link to a private tab, which
     * the user can't read until they join it
     * @param smallestScreenWidth the length of the screen's shortest side, in points: an iPad's tabs
     * start with bigger text ([TabPageLayout.defaultFontSize])
     */
    fun tab(tabId: String, openedWithInvite: Boolean, smallestScreenWidth: Float): TabViewModel =
        tabViewModel(tabId = tabId, entryId = null, openedWithInvite = openedWithInvite, smallestScreenWidth = smallestScreenWidth)

    fun playlistEntry(entryId: Int, smallestScreenWidth: Float): TabViewModel =
        tabViewModel(tabId = null, entryId = entryId, openedWithInvite = false, smallestScreenWidth = smallestScreenWidth)

    private fun tabViewModel(tabId: String?, entryId: Int?, openedWithInvite: Boolean, smallestScreenWidth: Float) = TabViewModel(
        tabId = tabId,
        entryId = entryId,
        defaultFontSize = TabPageLayout.defaultFontSize(DEFAULT_FONT_SIZE, smallestScreenWidth),
        tabs = app.tabs,
        playlists = app.playlists,
        account = app.account,
        settings = app.settings,
        audioInput = app.newAudioInput(),
        ioDispatcher = Dispatchers.IO,
        feedback = app.feedback,
        documents = app.documents,
        pdfWriter = app.tabPdfWriter,
        openedWithInvite = openedWithInvite,
    )

    fun playlist(playlistId: Int): PlaylistViewModel = PlaylistViewModel(playlistId, app.playlists, app.account)

    fun sharedPlaylist(shareId: String): SharedPlaylistViewModel = SharedPlaylistViewModel(shareId, app.playlists, app.edition)

    fun createSong(songName: String): CreateSongViewModel = CreateSongViewModel(songName, app.tabs, app.account)

    /**
     * @param importFile a document ([com.gbros.tabslite.utilities.DocumentFiles]) whose text starts
     * the tab's content, or null
     * @param editOwn whether [editTabId] is the user's own private or pending tab, edited in place
     */
    fun createTab(songId: String, tabId: String?, editTabId: String?, importFile: String?, editOwn: Boolean): CreateTabViewModel = CreateTabViewModel(
        selectedSongId = songId,
        startingContentTabId = tabId,
        editTabId = editTabId,
        tabs = app.tabs,
        playlists = app.playlists,
        settings = app.settings,
        account = app.account,
        importFile = importFile?.let { document -> { app.documents.readText(document) ?: throw IllegalStateException("Couldn't read the file to import") } },
        editOwn = editOwn,
    )

    fun tuner(): TunerViewModel = TunerViewModel(app.settings, app.account, app.newAudioInput(), app.newAudioOutput())

    fun tuningPicker(instrument: TunerInstrument?): TuningPickerViewModel = TuningPickerViewModel(app.settings, app.account, instrument)

    fun advancedSettings(): AdvancedSettingsViewModel = AdvancedSettingsViewModel(app.settings, app.account, app.nowPlaying)

    fun account(): AccountViewModel = AccountViewModel(app.account)

    /**
     * Joining the private tab [id] with the invite [secret] from its link
     */
    fun joinTab(id: String, secret: String): JoinViewModel = JoinViewModel(SharingRules.Target.Tab, id, secret, app.tabs, app.playlists, app.account)

    /**
     * Joining the playlist [id] (its share ID) shared with people, with the invite [secret] from its link
     */
    fun joinPlaylist(id: String, secret: String): JoinViewModel = JoinViewModel(SharingRules.Target.Playlist, id, secret, app.tabs, app.playlists, app.account)

    /**
     * The share sheet of the private tab [tabId]
     */
    fun tabSharing(tabId: String): TabSharingViewModel = TabSharingViewModel(tabId, app.tabs, app.playlists, app.account)

    fun createTabStart(): CreateTabStartViewModel = CreateTabStartViewModel(app)

    private companion object {
        /**
         * The tab text size before the user zooms, in points: Android's body text size (16sp). An
         * iPad's is bigger.
         */
        const val DEFAULT_FONT_SIZE = 16f
    }
}

/**
 * The start of creating a tab (`CreateTabRoute`): a search for the tab's song, which needs an account
 * to submit. The Android destination builds this from a [TabSearchBarViewModel] and the account.
 */
class CreateTabStartViewModel(app: AppContainer) : ViewModel() {
    val tabSearchBarViewModel = TabSearchBarViewModel(tabs = app.tabs, nowPlaying = app.nowPlaying, scope = viewModelScope)

    val signedInUid: StateFlow<String?> = app.account.signedInUid
}
