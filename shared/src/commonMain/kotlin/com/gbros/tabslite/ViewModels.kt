package com.gbros.tabslite

import androidx.lifecycle.SavedStateHandle
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.ui.account.AccountViewModel
import com.gbros.tabslite.ui.account.SignInPromptViewModel
import com.gbros.tabslite.ui.account.SponsorViewModel
import com.gbros.tabslite.ui.account.TvApprovalViewModel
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
import com.gbros.tabslite.ui.search.QuickSearchViewModel
import com.gbros.tabslite.ui.search.SearchViewModel
import com.gbros.tabslite.ui.search.SongVersionViewModel
import com.gbros.tabslite.ui.settings.AdvancedSettingsViewModel
import com.gbros.tabslite.ui.tab.TabViewModel
import com.gbros.tabslite.ui.tags.ManageTagsViewModel
import com.gbros.tabslite.ui.tuner.TunerViewModel
import com.gbros.tabslite.ui.tuner.TuningPickerViewModel
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlin.time.Clock

/**
 * Makes each screen's ViewModel from [app]'s repositories, on every platform and in the scenario tests. What differs by
 * platform or screen is a parameter; the constructor's others are only for tests.
 */
class ViewModels(
    /** The repositories and services the ViewModels are built with */
    private val app: AppContainer,
    /** Where blocking work runs */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Where the tuner detects pitch and makes its reference tones */
    private val audioDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** The time */
    private val clock: Clock = Clock.System,
    /** The link to a TV */
    private val cast: CastRepository = app.cast,
) {
    /** The home screen's; [recentlyPlayedName] is what this language calls the "Recently played" saved search */
    fun home(recentlyPlayedName: String, storage: StorageStatus): HomeViewModel = HomeViewModel(
        tabs = app.tabs,
        playlists = app.playlists,
        tags = app.tags,
        localSearch = app.localSearch,
        savedSearches = app.savedSearches,
        playHistory = app.playHistory,
        account = app.account,
        settings = app.settings,
        reviews = app.reviews,
        ioDispatcher = ioDispatcher,
        storage = storage,
        feedback = app.feedback,
        documents = app.documents,
        libraryBackup = app.libraryBackup,
        folderImporter = app.folderImporter,
        recentlyPlayedName = recentlyPlayedName,
        clock = clock,
    )

    /** The search bar's on a screen of its own */
    fun quickSearch(): QuickSearchViewModel = QuickSearchViewModel(app.tabs, app.tags, app.localSearch, app.settings)

    /** The results of searching for [definition] */
    fun search(definition: SearchDefinition): SearchViewModel = searchViewModel(definition)

    /** The search screen's, showing the saved search with [id] */
    fun savedSearch(id: Int): SearchViewModel = searchViewModel(savedSearchId = id)

    /** The search screen's, listing the songs of the artist [artistId]; the search bar starts with [artistName], or empty if it's blank */
    fun artistSongs(artistId: String, artistName: String): SearchViewModel = searchViewModel(artistId = artistId, artistName = artistName)

    /** A search screen's, for [definition], an artist's songs or a saved search */
    private fun searchViewModel(definition: SearchDefinition = SearchDefinition(), artistId: String? = null, artistName: String = "", savedSearchId: Int? = null) = SearchViewModel(
        definition = definition,
        artistId = artistId,
        tabs = app.tabs,
        songTags = app.tags,
        localSearch = app.localSearch,
        savedSearches = app.savedSearches,
        playHistory = app.playHistory,
        settings = app.settings,
        account = app.account,
        feedback = app.feedback,
        artistName = artistName,
        savedSearchId = savedSearchId,
        ioDispatcher = ioDispatcher,
    )

    /** The versions of the song [songId], showing [type] first if it has any */
    fun songVersions(songId: String, type: TabType?): SongVersionViewModel = SongVersionViewModel(
        songId = songId,
        tabs = app.tabs,
        account = app.account,
        reviews = app.reviews,
        tags = app.tags,
        localSearch = app.localSearch,
        settings = app.settings,
        initialType = type,
    )

    /**
     * The tab screen's, for the tab [tabId] or the playlist entry [entryId]; the other is null. [canListen] is whether the
     * device has a microphone; the rest are as in [TabViewModel].
     */
    fun tab(
        tabId: String?,
        entryId: Int?,
        defaultFontSize: Float,
        canListen: Boolean = true,
        openedWithInvite: Boolean = false,
        openedFrom: UsageMetrics.TabSource? = null,
        openedFromLink: Boolean = entryId == null && (openedFrom ?: UsageMetrics.TabSource.LINK) == UsageMetrics.TabSource.LINK,
        savedState: SavedStateHandle = SavedStateHandle(),
        canAskForReview: Boolean = false,
    ): TabViewModel = TabViewModel(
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
        audioInput = if (canListen) app.newAudioInput() else null,
        ioDispatcher = ioDispatcher,
        feedback = app.feedback,
        documents = app.documents,
        pdfWriter = app.tabPdfWriter,
        openedWithInvite = openedWithInvite,
        openedFrom = openedFrom,
        openedFromLink = openedFromLink,
        cast = cast,
        savedState = savedState,
        canAskForReview = canAskForReview,
    )

    /** The playlist screen's, for the playlist [playlistId] */
    fun playlist(playlistId: Int): PlaylistViewModel = PlaylistViewModel(
        playlistId = playlistId,
        playlists = app.playlists,
        tags = app.tags,
        playHistory = app.playHistory,
        account = app.account,
        feedback = app.feedback,
        reviews = app.reviews,
        exporter = app.playlistExporter,
        ioDispatcher = ioDispatcher,
        clock = clock,
    )

    /** The playlist shared with the share ID [shareId] */
    fun sharedPlaylist(shareId: String): SharedPlaylistViewModel = SharedPlaylistViewModel(
        shareId = shareId,
        playlists = app.playlists,
        tags = app.tags,
        playHistory = app.playHistory,
        account = app.account,
        ioDispatcher = ioDispatcher,
        clock = clock,
    )

    /** The list to rename and delete tags in */
    fun manageTags(): ManageTagsViewModel = ManageTagsViewModel(app.tags)

    /**
     * The tab editor's. [startingTabId] is the tab a new version starts from, [editTabId] the tab to fix (or change in
     * place, with [editOwn]), and [importFile] reads a file whose text is imported. The rest are as in [CreateTabViewModel].
     */
    fun createTab(
        songId: String? = null,
        startingTabId: String? = null,
        editTabId: String? = null,
        editOwn: Boolean = false,
        importFile: (suspend () -> String)? = null,
        songQuery: String? = null,
        draft: String? = null,
        savedState: SavedStateHandle = SavedStateHandle(),
    ): CreateTabViewModel = CreateTabViewModel(
        selectedSongId = songId,
        startingContentTabId = startingTabId,
        editTabId = editTabId,
        tabs = app.tabs,
        playlists = app.playlists,
        settings = app.settings,
        account = app.account,
        feedback = app.feedback,
        reviews = app.reviews,
        reviewNotifications = app.reviewNotifications,
        clipboard = app.editorClipboard,
        importFile = importFile,
        editOwn = editOwn,
        initialSongQuery = songQuery,
        draftToOpen = draft,
        savedState = savedState,
        ioDispatcher = ioDispatcher,
    )

    /** The list of the user's unfinished tabs */
    fun drafts(): DraftsViewModel = DraftsViewModel(app.tabs)

    /** The list of moderators' answers */
    fun reviewResponses(): ReviewResponsesViewModel = ReviewResponsesViewModel(app.reviews)

    /** The tuner's */
    fun tuner(): TunerViewModel = TunerViewModel(
        settings = app.settings,
        account = app.account,
        audioInput = app.newAudioInput(),
        audioOutput = app.newAudioOutput(),
        feedback = app.feedback,
        audioDispatcher = audioDispatcher,
        ioDispatcher = ioDispatcher,
    )

    /** The tuning picker's, showing [instrument]'s tunings, or the list of instruments if null */
    fun tuningPicker(instrument: TunerInstrument?): TuningPickerViewModel = TuningPickerViewModel(app.settings, app.account, instrument)

    /** The advanced settings screen's */
    fun advancedSettings(): AdvancedSettingsViewModel = AdvancedSettingsViewModel(app.settings, app.account, app.playHistory, app.accountActions, app.reviewNotifications)

    /** The account screen's */
    fun account(): AccountViewModel = AccountViewModel(app.account, app.sponsorships, app.feedback, clock, ioDispatcher)

    /** The popup's that asks to sign in for what was just tapped */
    fun signInPrompt(): SignInPromptViewModel = SignInPromptViewModel(app.account, app.accountActions, app.sponsorships, clock)

    /** The screen's for sponsoring Pro for everyone */
    fun sponsor(): SponsorViewModel = SponsorViewModel(app.account, app.sponsorships, clock)

    /** The dialog's that says who sponsors Pro */
    fun sponsorNotice(): SponsorNoticeViewModel = SponsorNoticeViewModel(app.sponsorships)

    /** The screen's that approves signing in on a TV, with the code from the link that opened it, or null */
    fun tvApproval(linkCode: String?, savedState: SavedStateHandle = SavedStateHandle()): TvApprovalViewModel = TvApprovalViewModel(app.account, linkCode, savedState)

    /** Joining the private tab [id], or the playlist with the share ID [id], with the invite [secret] from its link */
    fun join(target: SharingRules.Target, id: String, secret: String): JoinViewModel = JoinViewModel(target, id, secret, app.tabs, app.playlists, app.account)

    /** The sharing dialog's of the private tab [tabId] */
    fun tabSharing(tabId: String): TabSharingViewModel = TabSharingViewModel(tabId, app.tabs, app.playlists, app.account)

    /** The cast bar's */
    fun castBar(): CastBarViewModel = CastBarViewModel(cast)

    /** The cast picker's */
    fun castPicker(): CastPickerViewModel = CastPickerViewModel(cast)
}
