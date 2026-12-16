package com.gbros.tabslite

import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.ui.account.AccountViewModel
import com.gbros.tabslite.ui.cast.CastBarViewModel
import com.gbros.tabslite.ui.common.JoinViewModel
import com.gbros.tabslite.ui.common.TabSharingViewModel
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.home.HomeViewModel
import com.gbros.tabslite.ui.home.StorageStatus
import com.gbros.tabslite.ui.playlist.PlaylistViewModel
import com.gbros.tabslite.ui.playlist.SharedPlaylistViewModel
import com.gbros.tabslite.ui.search.SearchViewModel
import com.gbros.tabslite.ui.search.SongVersionViewModel
import com.gbros.tabslite.ui.settings.AdvancedSettingsViewModel
import com.gbros.tabslite.ui.tab.TabViewModel
import com.gbros.tabslite.ui.tuner.TunerViewModel
import com.gbros.tabslite.ui.tuner.TuningPickerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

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
        // iOS doesn't watch for full storage, so the storage-full banner never shows there
        storage = StorageStatus.Available,
        feedback = app.feedback,
        documents = app.documents,
    )

    fun search(query: String): SearchViewModel = SearchViewModel(query, artistId = null, letUserChooseTypes = true, app.tabs, app.settings, app.nowPlaying, app.account)

    fun artistSongs(artistId: String): SearchViewModel = SearchViewModel("", artistId, letUserChooseTypes = true, app.tabs, app.settings, app.nowPlaying, app.account)


    fun songVersions(songId: String, type: TabType?): SongVersionViewModel = SongVersionViewModel(songId, app.tabs, app.account, app.nowPlaying, type)

    /**
     * @param openedWithInvite whether the tab was opened from an invite link to a private tab, which
     * the user can't read until they join it
     */
    fun tab(tabId: String, openedWithInvite: Boolean): TabViewModel = tabViewModel(tabId = tabId, entryId = null, openedWithInvite = openedWithInvite)

    fun playlistEntry(entryId: Int): TabViewModel = tabViewModel(tabId = null, entryId = entryId, openedWithInvite = false)

    private fun tabViewModel(tabId: String?, entryId: Int?, openedWithInvite: Boolean) = TabViewModel(
        tabId = tabId,
        entryId = entryId,
        defaultFontSize = DEFAULT_FONT_SIZE,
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
        cast = app.cast,
    )

    fun playlist(playlistId: Int): PlaylistViewModel = PlaylistViewModel(playlistId, app.playlists, app.account, app.feedback)

    fun sharedPlaylist(shareId: String): SharedPlaylistViewModel = SharedPlaylistViewModel(shareId, app.playlists, app.account)

    /**
     * @param songId the song the tab is for, or null for a new tab whose song is picked in the editor
     * @param importFile a document ([com.gbros.tabslite.utilities.DocumentFiles]) whose text starts
     * the tab's content, or null
     * @param editOwn whether [editTabId] is the user's own private or pending tab, edited in place
     * @param songQuery what the song picker searches for to start with, when [songId] is null
     */
    fun createTab(songId: String?, tabId: String?, editTabId: String?, importFile: String?, editOwn: Boolean, songQuery: String?): CreateTabViewModel = CreateTabViewModel(
        selectedSongId = songId,
        startingContentTabId = tabId,
        editTabId = editTabId,
        tabs = app.tabs,
        playlists = app.playlists,
        settings = app.settings,
        account = app.account,
        feedback = app.feedback,
        importFile = importFile?.let { document -> { app.documents.readText(document) ?: throw IllegalStateException("Couldn't read the file to import") } },
        editOwn = editOwn,
        initialSongQuery = songQuery,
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

    fun castBar(): CastBarViewModel = CastBarViewModel(app.cast)


    private companion object {
        /** The tab text size before the user zooms, in points: Android's body text size (16sp) */
        const val DEFAULT_FONT_SIZE = 16f
    }
}
