package com.gbros.tabslite

import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.ui.tags.ManageTagsViewModel
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.ui.account.AccountViewModel
import com.gbros.tabslite.ui.account.SignInPromptViewModel
import com.gbros.tabslite.ui.cast.CastBarViewModel
import com.gbros.tabslite.ui.cast.CastPickerViewModel
import com.gbros.tabslite.ui.common.JoinViewModel
import com.gbros.tabslite.ui.common.SponsorNoticeViewModel
import com.gbros.tabslite.ui.common.TabSharingViewModel
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.drafts.DraftsViewModel
import com.gbros.tabslite.ui.home.HomeViewModel
import com.gbros.tabslite.ui.home.StorageStatus
import com.gbros.tabslite.ui.playlist.PlaylistViewModel
import com.gbros.tabslite.ui.playlist.SharedPlaylistViewModel
import com.gbros.tabslite.ui.review.ReviewResponsesViewModel
import com.gbros.tabslite.ui.search.SearchViewModel
import com.gbros.tabslite.ui.search.SongVersionViewModel
import com.gbros.tabslite.ui.settings.AdvancedSettingsViewModel
import com.gbros.tabslite.ui.tab.TabViewModel
import com.gbros.tabslite.ui.tuner.TunerViewModel
import com.gbros.tabslite.ui.tuner.TuningPickerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/**
 * The ViewModels of the iOS and tvOS apps' screens. Kotlin default arguments aren't Swift defaults, so the defaults are filled in here rather than in
 * Swift.
 */
class IosViewModels(
    /** The repositories and services the ViewModels are built with */
    private val app: AppContainer,
    /** The size tabs are shown at until the user zooms, in points */
    private val defaultFontSize: Float,
) {
    /** For the iPhone and iPad app, with the size of Android's body text */
    constructor(app: AppContainer) : this(app, defaultFontSize = 16f)

    /** The home screen's ViewModel; [recentlyPlayedName] is what this language calls the "Recently played" saved search */
    fun home(recentlyPlayedName: String): HomeViewModel = HomeViewModel(
        tabs = app.tabs,
        playlists = app.playlists,
        tags = app.tags,
        localSearch = app.localSearch,
        savedSearches = app.savedSearches,
        playHistory = app.playHistory,
        account = app.account,
        settings = app.settings,
        reviews = app.reviews,
        ioDispatcher = Dispatchers.IO,
        // iOS doesn't watch for full storage, so the storage-full banner never shows there
        storage = StorageStatus.Available,
        feedback = app.feedback,
        documents = app.documents,
        folderImporter = app.folderImporter,
        recentlyPlayedName = recentlyPlayedName,
    )

    /** The ViewModel of the results of searching for [definition] */
    fun search(definition: SearchDefinition): SearchViewModel = searchViewModel(definition)

    /** The search screen's ViewModel, showing the saved search with [id] */
    fun savedSearch(id: Int): SearchViewModel = searchViewModel(SearchDefinition(), savedSearchId = id)

    /** The search screen's ViewModel, listing the songs of the artist [artistId] */
    fun artistSongs(artistId: String): SearchViewModel = searchViewModel(SearchDefinition(), artistId = artistId)

    /** A search screen's ViewModel */
    private fun searchViewModel(definition: SearchDefinition, artistId: String? = null, savedSearchId: Int? = null) = SearchViewModel(
        definition, artistId, app.tabs, app.tags, app.localSearch, app.savedSearches, app.playHistory, app.settings, app.account, app.feedback, savedSearchId = savedSearchId,
    )


    /** The ViewModel of the versions of the song [songId], showing [type] first if it has any */
    fun songVersions(songId: String, type: TabType?): SongVersionViewModel = SongVersionViewModel(songId, app.tabs, app.account, app.reviews, app.tags, app.localSearch, app.settings, type)

    /** The tab screen's ViewModel for the tab [tabId]; [openedWithInvite] says whether it was opened from an invite link */
    fun tab(tabId: String, openedWithInvite: Boolean): TabViewModel = tabViewModel(tabId = tabId, entryId = null, openedWithInvite = openedWithInvite)

    /** The tab screen's ViewModel for the playlist entry [entryId] */
    fun playlistEntry(entryId: Int): TabViewModel = tabViewModel(tabId = null, entryId = entryId, openedWithInvite = false)

    /** The tab screen's ViewModel, for the tab [tabId] or the playlist entry [entryId] */
    private fun tabViewModel(tabId: String?, entryId: Int?, openedWithInvite: Boolean) = TabViewModel(
        tabId = tabId,
        entryId = entryId,
        defaultFontSize = defaultFontSize,
        tabs = app.tabs,
        playlists = app.playlists,
        songTags = app.tags,
        account = app.account,
        settings = app.settings,
        reviews = app.reviews,
        accountActions = app.accountActions,
        notes = app.notes,
        playHistory = app.playHistory,
        audioInput = app.newAudioInput(),
        ioDispatcher = Dispatchers.IO,
        feedback = app.feedback,
        documents = app.documents,
        pdfWriter = app.tabPdfWriter,
        openedWithInvite = openedWithInvite,
        cast = app.cast,
    )

    /** The playlist screen's ViewModel for the playlist [playlistId] */
    fun playlist(playlistId: Int): PlaylistViewModel = PlaylistViewModel(playlistId, app.playlists, app.tags, app.playHistory, app.account, app.feedback, app.reviews, app.playlistExporter)

    /** The ViewModel of the list to rename and delete tags in */
    fun manageTags(): ManageTagsViewModel = ManageTagsViewModel(app.tags)

    /** The ViewModel of the playlist shared with the share ID [shareId] */
    fun sharedPlaylist(shareId: String): SharedPlaylistViewModel = SharedPlaylistViewModel(shareId, app.playlists, app.tags, app.playHistory, app.account)

    /**
     * The create screen's ViewModel. [tabId] is the tab a new version starts from, [importFile] a document
     * whose text is imported, [songQuery] the song search to start with when [songId] is null, and [draft] the
     * editor of the draft to carry on from.
     */
    fun createTab(songId: String?, tabId: String?, editTabId: String?, importFile: String?, editOwn: Boolean, songQuery: String?, draft: String?): CreateTabViewModel = CreateTabViewModel(
        selectedSongId = songId,
        startingContentTabId = tabId,
        editTabId = editTabId,
        tabs = app.tabs,
        playlists = app.playlists,
        settings = app.settings,
        account = app.account,
        feedback = app.feedback,
        reviews = app.reviews,
        clipboard = app.editorClipboard,
        importFile = importFile?.let { document -> { app.documents.readText(document) ?: throw IllegalStateException("Couldn't read the file to import") } },
        editOwn = editOwn,
        initialSongQuery = songQuery,
        draftToOpen = draft,
    )

    /** The tuner screen's ViewModel */
    fun tuner(): TunerViewModel = TunerViewModel(app.settings, app.account, app.newAudioInput(), app.newAudioOutput(), app.feedback)

    /** The tuning picker's ViewModel, showing [instrument]'s tunings, or the list of instruments if null */
    fun tuningPicker(instrument: TunerInstrument?): TuningPickerViewModel = TuningPickerViewModel(app.settings, app.account, instrument)

    /** The advanced settings screen's ViewModel */
    fun advancedSettings(): AdvancedSettingsViewModel = AdvancedSettingsViewModel(app.settings, app.account, app.playHistory, app.accountActions)

    /** The ViewModel of the list of moderators' answers */
    fun reviewResponses(): ReviewResponsesViewModel = ReviewResponsesViewModel(app.reviews)

    /** The ViewModel of the list of the user's unfinished tabs */
    fun drafts(): DraftsViewModel = DraftsViewModel(app.tabs)

    /** The account screen's ViewModel */
    fun account(): AccountViewModel = AccountViewModel(app.account, app.sponsorships, app.feedback)

    /** The ViewModel of the popup that asks to sign in for what was just tapped */
    fun signInPrompt(): SignInPromptViewModel = SignInPromptViewModel(app.account, app.accountActions, app.sponsorships)

    /** Joining the private tab [id] with the invite [secret] from its link */
    fun joinTab(id: String, secret: String): JoinViewModel = JoinViewModel(SharingRules.Target.Tab, id, secret, app.tabs, app.playlists, app.account)

    /** [id] is the playlist's share ID. */
    fun joinPlaylist(id: String, secret: String): JoinViewModel = JoinViewModel(SharingRules.Target.Playlist, id, secret, app.tabs, app.playlists, app.account)

    /** The sharing sheet of the private tab [tabId] */
    fun tabSharing(tabId: String): TabSharingViewModel = TabSharingViewModel(tabId, app.tabs, app.playlists, app.account)

    /** The dialog that says who sponsors Pro */
    fun sponsorNotice(): SponsorNoticeViewModel = SponsorNoticeViewModel(app.sponsorships)

    /** The cast bar's ViewModel */
    fun castBar(): CastBarViewModel = CastBarViewModel(app.cast)

    /** The cast picker's ViewModel */
    fun castPicker(): CastPickerViewModel = CastPickerViewModel(app.cast)
}
