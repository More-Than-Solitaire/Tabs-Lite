package com.gbros.tabslite.testing

import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.ui.tags.ManageTagsViewModel
import com.gbros.tabslite.data.tab.DraftKind
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.ui.drafts.DraftsViewModel
import com.gbros.tabslite.data.ReviewResponseRepository
import com.gbros.tabslite.data.tab.editor.EditorClipboard
import com.gbros.tabslite.ui.review.ReviewResponsesUiState
import com.gbros.tabslite.ui.review.ReviewResponsesViewModel
import android.content.Context
import android.os.Parcel
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.AppContainer
import com.gbros.tabslite.AppPlatform
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.NoAccountAuth
import com.gbros.tabslite.data.NoAccountFunctions
import com.gbros.tabslite.data.NoEntitlements
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoPasskeys
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.NoSponsorships
import com.gbros.tabslite.data.SponsorshipRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.ui.tuner.TunerViewModel
import com.gbros.tabslite.ui.tuner.TuningPickerViewModel
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.account.AccountViewModel
import com.gbros.tabslite.ui.account.SignInPromptViewModel
import com.gbros.tabslite.ui.account.SponsorViewModel
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.common.JoinViewModel
import com.gbros.tabslite.ui.common.TabSharingViewModel
import com.gbros.tabslite.ui.search.SongVersionViewModel
import com.gbros.tabslite.ui.home.HomeViewModel
import com.gbros.tabslite.ui.home.StorageStatus
import com.gbros.tabslite.ui.playlist.PlaylistViewModel
import com.gbros.tabslite.ui.playlist.SharedPlaylistViewModel
import com.gbros.tabslite.ui.search.SearchViewModel
import com.gbros.tabslite.ui.settings.AdvancedSettingsViewModel
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.data.cast.CompositeCastTransport
import com.gbros.tabslite.data.cast.WebRtcCastTransport
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.ui.tab.TabViewModel
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.UserFeedback
import com.gbros.tabslite.utilities.MetricsSink
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.util.concurrent.Executor
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * A freshly installed Tabs Lite of [edition], as a rule for one Robolectric test: real ViewModels on an
 * in-memory database, the internet replaced by [backend], and background work waiting for [settle]
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TestApp(val edition: Edition = Edition.FULL) : TestRule {

    /**
     * The internet, as far as the app can tell
     */
    val backend = FakeTabsBackend()

    /**
     * The account server: who's signed in, Pro entitlements, and the account functions
     */
    val accountServer = FakeAccountServer()

    /**
     * The Google accounts on the device, as the account picker offers them
     */
    val googleAccounts = FakeGoogleSignIn()

    /** The passkeys on the device, as its prompts offer them */
    val devicePasskeys = FakePasskeys()

    /**
     * The device's app store, selling Tabs Lite Pro
     */
    val playStore = FakePlayStore()

    /**
     * The synced and shared playlists on the server, as far as the app can tell
     */
    val remotePlaylists = FakeRemotePlaylistStore()

    /** The accounts' tags on the server */
    val remoteTags = FakeRemoteTagStore()

    /** The accounts' saved searches on the server */
    val remoteSavedSearches = FakeRemoteSavedSearchStore()

    /** The TV app on the other end of the Cast link, only connected by a test that casts */
    val castTransport = FakeCastTransport("Living room TV")

    /** The TV browsers showing tabslite.com/cast, by the codes they show; none unless a test adds one */
    val tvBrowsers = FakeCastSignaling()

    /** The WebRTC connections the phone made to [tvBrowsers] */
    val tvBrowserPeers = FakePeerChannelFactory()

    /** The phone's Cast repository: [castTransport] and [tvBrowsers] in the full edition, as the app's, and [NoCastTransport] in foss */
    val cast: CastRepository by lazy {
        val scope = TestScope(dispatcher)
        val transport = if (edition == Edition.FULL) {
            CompositeCastTransport(listOf(castTransport, WebRtcCastTransport(tvBrowsers, tvBrowserPeers, scope)), scope)
        } else {
            NoCastTransport
        }
        CastRepository(transport, scope, seekIntervalMs = 0)
    }

    /**
     * The feedback the user sent from the app, oldest first
     */
    val sentFeedback = mutableListOf<UserFeedback>()

    /** Whether sending feedback fails (the sender returns false) */
    var feedbackFails = false

    /** Adds what the user sends to [sentFeedback], unless [feedbackFails] */
    private val feedback = FeedbackSender { sent, _ ->
        if (feedbackFails) return@FeedbackSender false
        sentFeedback.add(sent)
    }

    /**
     * The files on the device the user can import from and export to
     */
    val documents = FakeDocuments()

    /** The PDF writer tabs are exported with */
    val pdfWriter = FakeTabPdfWriter()

    /**
     * The device microphone, for the tuner and chord following
     */
    val microphone = FakeMicrophone()

    /** Settings the maintainer changes without a release, such as how many chord following sessions are recorded */
    val remoteSettings = FakeRemoteSettings()

    /** Whether the device's connection is metered; metered to start with */
    val network = FakeNetworkConditions()

    /** Where chord following recordings are uploaded */
    val recordingStore = FakeChordFollowRecordingStore()

    /**
     * The device speaker, for the tuner's reference tones
     */
    val speaker = FakeSpeaker()

    /**
     * The usage metrics the app recorded
     */
    val metrics = RecordingMetrics()

    /**
     * Runs all of the app's background work. Advanced by [settle].
     */
    val dispatcher = StandardTestDispatcher()

    /** The app's in-memory database, made when the test starts */
    private lateinit var database: AppDatabase

    /** The [database]'s DAO */
    private val dataAccess: DataAccess get() = database.dataAccess()

    /** The app's repositories, wired as in production; made again by [restart] */
    private lateinit var container: TestContainer

    /** The tab repository the screens share */
    val tabs: TabRepository get() = container.tabs

    /** The app's history of the tabs opened and played */
    val playHistory: PlayHistoryRepository get() = container.playHistory

    /** The account repository, on the fake account services in the full edition and the `No*` ones in foss */
    val account: AccountRepository get() = container.account

    /** What moderators answered, which the screens share */
    private val reviews: ReviewResponseRepository get() = container.reviews

    /** Pro someone sponsors for everyone, on [accountServer] and [playStore] */
    val sponsorships: SponsorshipRepository get() = container.sponsorships

    /** The playlist repository the screens share */
    private val playlists: PlaylistRepository get() = container.playlists

    /** The user's settings */
    val settings: SettingsRepository get() = container.settings

    /**
     * The app's clock, moved on by [passHours]
     */
    private var clockMs = 1_800_000_000_000L

    /** The app's clock, at [clockMs] */
    private val clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(clockMs)
    }

    /**
     * The app's clock as its timers see it, which moves on only while the app is open and the
     * device awake ([passMinutesWhileOpen]), not when time passes asleep ([passHours])
     */
    private val timerClockMs = MutableStateFlow(clockMs)

    /**
     * The time now on the app's clock, in epoch milliseconds
     */
    val nowMs: Long get() = clockMs

    /**
     * Each opened screen's ViewModel, in a store of its own so closing the screen can clear it
     */
    private val viewModelStores = mutableListOf<ViewModelStore>()
    /** The screens open now, which stop observing when the test ends */
    private val openScreens = mutableListOf<OpenScreen>()

    /**
     * Run [block] with this app as its receiver, so it can call [newHome], [shown], [backend], ...
     * directly
     */
    fun scenario(block: TestApp.() -> Unit) {
        block()
    }

    /**
     * Let all of the app's pending background work finish (database writes, downloads, ...)
     */
    fun settle() {
        dispatcher.scheduler.advanceUntilIdle()
    }

    /**
     * Let the app's background work run for [ms] of its time, leaving what's due later (timeouts,
     * retries) waiting, as when something happens while the app waits for a server
     */
    fun settleFor(ms: Long) {
        dispatcher.scheduler.advanceTimeBy(ms)
        dispatcher.scheduler.runCurrent()
    }

    /**
     * What this state shows once the app has settled. Collects it meanwhile, like a visible screen does.
     */
    fun <T> StateFlow<T>.shown(): T {
        val collector = TestScope(dispatcher).launch { collect { } }
        try {
            settle()
            return value
        } finally {
            collector.cancel()
        }
    }

    /**
     * Sign in as the user with [uid] (a free account, unless [accountServer] gave it Pro), or sign
     * out for null
     */
    fun signIn(uid: String?) {
        accountServer.signInAs(uid)
        settle()
    }

    /** The app was upgraded from version 4.2.0, with the tabs with [tabIds] saved without an author */
    fun upgradeFromOldVersionWith(tabIds: List<String>) {
        TestScope(dispatcher).launch { dataAccess.upsert(Preference(Preference.OLD_TABS_TO_CLAIM, tabIds.joinToString(","))) }
        settle()
    }

    /** Adds the tab to the end of the playlist, even if it's in it already, as a backup or another device can */
    fun storeInPlaylist(playlistId: Int, tabId: String) {
        TestScope(dispatcher).launch { dataAccess.appendToPlaylist(playlistId, tabId, 0) }
        settle()
    }

    /**
     * Sign in as the user with [uid], with a Tabs Lite Pro subscription
     */
    fun signInWithPro(uid: String) {
        accountServer.grantPro(uid)
        accountServer.signInAs(uid)
        settle()
    }

    /** Sign in as the user with [uid], a free account that's an admin, with admin mode on unless [adminMode] is false (as it starts) */
    fun signInAsAdmin(uid: String, adminMode: Boolean = true) {
        backend.admins += uid
        accountServer.makeAdmin(uid)
        accountServer.signInAs(uid)
        settle()
        if (adminMode) newAdvancedSettings().setAdminMode(true)
        settle()
    }

    /**
     * Open the email sign-in link sent to [email] on this device, as `HomeActivity` does when the
     * link opens the app
     */
    fun openEmailSignInLink(email: String): AccountRepository.EmailLinkResult {
        val result = TestScope(dispatcher).async { account.completeEmailSignIn(FakeAccountServer.EMAIL_LINK_PREFIX + email) }
        settle()
        return result.getCompleted()
    }

    /**
     * Starts or recreates the activity as `RootNavHost` does: returns whether it opened the account
     * screen for an email sign-in link waiting for its address, which it doesn't if [accountScreenOpen]
     */
    fun startActivity(accountScreenOpen: Boolean = false): Boolean {
        settle()
        if (!account.emailLinkNeedsAccountScreen.value) return false
        account.accountScreenOpenedForEmailLink()
        return !accountScreenOpen
    }

    /**
     * End the signed in user's Tabs Lite Pro subscription, keeping them signed in
     */
    fun losePro() {
        account.signedInUid.value?.let(accountServer::endPro)
        settle()
    }

    /** The system blocks the app's network access: the device is still connected, but the app's requests fail */
    fun blockNetwork() {
        backend.failure = FakeTabsBackend.Failure.Offline
        playlists.onNetworkStateChanged(PlaylistRepository.NetworkState.Blocked)
        settle()
    }

    /**
     * The device loses its internet connection
     */
    fun disconnect() {
        backend.failure = FakeTabsBackend.Failure.Offline
        playlists.onNetworkStateChanged(PlaylistRepository.NetworkState.None)
        settle()
    }

    /**
     * The device is connected again, and the app may use the network
     */
    fun reconnect() {
        backend.failure = null
        playlists.onNetworkStateChanged(PlaylistRepository.NetworkState.Available)
        settle()
    }

    /** The user comes back to the app, which retries the playlist tab downloads that failed and fetches the moderators' answers if that's due */
    fun bringToForeground() {
        playlists.retryMissingTabDownloads()
        if (edition.accountsAvailable) reviews.refreshIfDue()
        settle()
    }

    /**
     * The app comes to the foreground while the device is [low] on storage (100 MB of 64 GB free, or
     * 10 GB if not), clearing cached tabs if low as [com.gbros.tabslite.AndroidAppContainer.onAppForeground] does
     */
    fun foregroundWithLowStorage(low: Boolean = true) {
        val mb = 1024L * 1024L
        val free = if (low) 100 * mb else 10 * 1024 * mb
        TestScope(dispatcher).launch { container.clearCacheIfStorageIsLow(usableBytes = free, totalBytes = 64 * 1024 * mb) }
        settle()
    }

    /**
     * Let [hours] pass on the app's clock
     */
    fun passHours(hours: Int) {
        clockMs += hours * 60L * 60L * 1000L
    }

    /**
     * Let [minutes] pass with the app open, so its timers run as well as its clock moving on
     */
    fun passMinutesWhileOpen(minutes: Int) {
        clockMs += minutes * 60L * 1000L
        timerClockMs.value = clockMs
        settle()
    }

    /** The app comes back to the foreground, as the account sees it ([AccountRepository.onAppForeground]) */
    fun comeToForeground() {
        account.onAppForeground()
        settle()
    }

    /**
     * Popular refreshes from the server, as it does on every launch, replacing all of its entries
     * with new ones
     */
    fun refreshPopular() {
        TestScope(dispatcher).launch { playlists.refreshTopTabs() }
        settle()
    }

    /**
     * The app reports that it's being used, as it does when it starts or comes to the foreground
     */
    fun reportUsage() {
        TestScope(dispatcher).launch { container.reportUsageNow() }
        settle()
    }

    /**
     * The system lets the app use the network again, but the server only answers after
     * [whileUnreachableMs] of the app's work has run
     */
    fun reconnectBeforeTheServerIsReachable(whileUnreachableMs: Long) {
        playlists.onNetworkStateChanged(PlaylistRepository.NetworkState.Available)
        dispatcher.scheduler.advanceTimeBy(whileUnreachableMs)
        dispatcher.scheduler.runCurrent()
        backend.failure = null
        settle()
    }

    /**
     * Open the home screen (Favorites, Popular, playlists). [storage] is the device storage, for the
     * storage full banner.
     */
    fun newHome(storage: StorageStatus = StorageStatus.Available): TestHomeScreen {
        val viewModel = keep(HomeViewModel(tabs = tabs, playlists = playlists, tags = container.tags, localSearch = container.localSearch, savedSearches = container.savedSearches, playHistory = playHistory, account = account, settings = settings, reviews = reviews, ioDispatcher = dispatcher, storage = storage, feedback = feedback, documents = documents, folderImporter = container.folderImporter, clock = clock))
        return TestHomeScreen(viewModel, documents).also(::open)
    }

    /**
     * Search for [query], as from the search bar
     */
    fun newSearch(query: String, tagIds: Set<Int> = emptySet(), recent: Recent? = null): TestSearchScreen =
        newSearchScreen(SearchDefinition(query, tagIds = tagIds, recent = recent))

    /** Open the saved search with [id], as from the Playlists tab */
    fun newSavedSearch(id: Int): TestSearchScreen = newSearchScreen(savedSearchId = id)

    /**
     * Every song by the artist with [artistId], as from an artist's name on a tab
     */
    fun newArtistSongs(artistId: String, artistName: String = ""): TestSearchScreen =
        newSearchScreen(artistId = artistId, artistName = artistName)

    /** Opens the search screen for [definition], or for the songs of the artist with [artistId] or the saved search with [savedSearchId] if it's not null */
    private fun newSearchScreen(definition: SearchDefinition = SearchDefinition(), artistId: String? = null, artistName: String = "", savedSearchId: Int? = null): TestSearchScreen {
        val viewModel = keep(
            SearchViewModel(
                definition = definition,
                artistId = artistId,
                tabs = tabs,
                songTags = container.tags,
                localSearch = container.localSearch,
                savedSearches = container.savedSearches,
                playHistory = playHistory,
                settings = settings,
                account = account,
                feedback = feedback,
                artistName = artistName,
                savedSearchId = savedSearchId,
                ioDispatcher = dispatcher,
            )
        )
        return TestSearchScreen(viewModel).also(::open)
    }

    /**
     * Open a playlist, as from the Playlists tab
     */
    fun newPlaylistScreen(playlistId: Int): TestPlaylistScreen {
        val viewModel = keep(PlaylistViewModel(playlistId = playlistId, playlists = playlists, tags = container.tags, playHistory = playHistory, account = account, feedback = feedback, reviews = reviews, exporter = container.playlistExporter, ioDispatcher = dispatcher, clock = clock))
        return TestPlaylistScreen(viewModel, documents).also(::open)
    }

    /**
     * Open the playlist shared as [shareId], as from its link
     */
    fun newSharedPlaylist(shareId: String): TestSharedPlaylistScreen {
        val viewModel = keep(SharedPlaylistViewModel(shareId = shareId, playlists = playlists, tags = container.tags, playHistory = playHistory, account = account, ioDispatcher = dispatcher, clock = clock))
        return TestSharedPlaylistScreen(viewModel).also(::open)
    }

    /**
     * Open an invite [link] to a private tab or playlist, showing the sheet to join it (over the
     * tab or playlist, which tests open themselves)
     */
    fun newJoin(link: String): TestJoinSheet {
        val invite = requireNotNull(SharingRules.parseInviteLink(link)) { "Not an invite link: $link" }
        val viewModel = keep(JoinViewModel(invite.target, invite.id, invite.secret, tabs, playlists, account))
        return TestJoinSheet(viewModel).also(::open)
    }

    /**
     * The sheet to join that opening the invite [link] shows, as the tab and shared playlist screens
     * decide with [SharingRules.inviteToJoin]; null where this edition has no accounts
     */
    fun joinSheetFor(link: String): TestJoinSheet? {
        val invite = requireNotNull(SharingRules.parseInviteLink(link)) { "Not an invite link: $link" }
        SharingRules.inviteToJoin(invite.secret, edition.accountsAvailable) ?: return null
        return newJoin(link)
    }

    /** Open Manage tags */
    fun newManageTags(): TestManageTags = TestManageTags(keep(ManageTagsViewModel(container.tags))).also(::open)

    /** Open the share dialog of the private tab with [tabId], as from the tab screen */
    fun newTabShareDialog(tabId: String): TestTabShareDialog {
        val viewModel = keep(TabSharingViewModel(tabId, tabs, playlists, account))
        return TestTabShareDialog(viewModel).also(::open)
    }

    /**
     * Open the versions of the song with [songId], as from search results, showing the versions of
     * [type] first if it has any
     */
    fun newSongVersions(songId: String, type: TabType? = null): TestSongVersionScreen {
        val viewModel = keep(SongVersionViewModel(songId = songId, tabs = tabs, account = account, reviews = reviews, tags = container.tags, localSearch = container.localSearch, settings = settings, initialType = type))
        return TestSongVersionScreen(viewModel).also(::open)
    }

    /**
     * Open the Tabs Lite Pro account screen
     */
    fun newAccountScreen(): TestAccountScreen {
        val viewModel = keep(AccountViewModel(account, sponsorships, feedback, clock, dispatcher))
        return TestAccountScreen(viewModel).also(::open)
    }

    /** The popup that asks to sign in opens, over whichever screen asked */
    fun newSignInPrompt(): TestSignInPrompt = TestSignInPrompt(keep(newSignInPromptViewModel())).also(::open)

    /** The popup's ViewModel on this app, for a test that draws the popup */
    fun newSignInPromptViewModel() = SignInPromptViewModel(account, container.accountActions, sponsorships, clock)

    /** Open the screen for sponsoring Pro for everyone, from the account screen */
    fun newSponsorScreen(): TestSponsorScreen {
        val viewModel = keep(SponsorViewModel(account, sponsorships, clock))
        return TestSponsorScreen(viewModel).also(::open)
    }

    /** Tap Thanks on the notice about who sponsors Pro */
    fun thankSponsors() {
        TestScope(dispatcher).launch { sponsorships.thank() }
        settle()
    }

    /** Close the notice about who sponsors Pro without thanking them */
    fun dismissSponsorNotice() {
        TestScope(dispatcher).launch { sponsorships.dismissNotice() }
        settle()
    }

    /**
     * Open the advanced settings screen, as from the settings dialog
     */
    fun newAdvancedSettings(): TestAdvancedSettingsScreen {
        val viewModel = keep(AdvancedSettingsViewModel(settings, account, playHistory, container.accountActions))
        return TestAdvancedSettingsScreen(viewModel).also(::open)
    }


    /**
     * Start writing a version of the song with [songId] (if null, one picked in the editor from a search for
     * [songQuery]), from the content of [startingTabId] if given, or from a file [importFile] reads
     */
    /** The chords copied last, shared by every create tab screen */
    private val editorClipboard: EditorClipboard get() = container.editorClipboard

    fun newCreateTab(songId: String? = null, startingTabId: String? = null, importFile: (suspend () -> String)? = null, songQuery: String? = null, savedState: SavedStateHandle = SavedStateHandle(), draft: String? = null): TestCreateTabScreen {
        val viewModel = keep(CreateTabViewModel(songId, startingTabId, null, tabs, playlists, settings, account, feedback, reviews, editorClipboard, importFile = importFile, initialSongQuery = songQuery, draftToOpen = draft, savedState = savedState, ioDispatcher = dispatcher))
        return TestCreateTabScreen(viewModel, editorClipboard).also(::open)
    }

    /** Open the list of drafts, as from the main menu */
    fun newDrafts(): TestDraftsScreen = TestDraftsScreen(keep(DraftsViewModel(tabs))).also(::open)

    /** The drafts on this device, as the list of them shows them */
    fun drafts(): List<DraftSummary> = newDrafts().state.shown().drafts

    /** Carry on from [draft], as from the list of drafts or its song's version menu */
    fun openDraft(draft: DraftSummary, savedState: SavedStateHandle = SavedStateHandle()): TestCreateTabScreen {
        val changesTab = draft.kind == DraftKind.Fix || draft.kind == DraftKind.OwnTab
        val viewModel = keep(
            CreateTabViewModel(
                if (draft.kind == DraftKind.NewTab) draft.startedFrom else draft.songId,
                draft.startedFrom.takeIf { draft.kind == DraftKind.NewVersion },
                draft.startedFrom.takeIf { changesTab },
                tabs, playlists, settings, account, feedback, reviews, editorClipboard,
                editOwn = draft.kind == DraftKind.OwnTab, draftToOpen = draft.editor, savedState = savedState, ioDispatcher = dispatcher,
            )
        )
        return TestCreateTabScreen(viewModel, editorClipboard).also(::open)
    }

    /** Open the list of what moderators answered, as from the main menu */
    fun newReviewResponses(): ReviewResponsesUiState = keep(ReviewResponsesViewModel(reviews)).state.shown()

    /**
     * Start suggesting a fix to the tab with [tabId] of the song with [songId], as from the tab screen's
     * Edit tab, Suggest a fix (or from a file the user picked to import, which [importFile] reads)
     */
    fun newSuggestFix(songId: String, tabId: String, importFile: (suspend () -> String)? = null, savedState: SavedStateHandle = SavedStateHandle()): TestCreateTabScreen {
        val viewModel = keep(CreateTabViewModel(songId, null, tabId, tabs, playlists, settings, account, feedback, reviews, editorClipboard, importFile = importFile, savedState = savedState, ioDispatcher = dispatcher))
        return TestCreateTabScreen(viewModel, editorClipboard).also(::open)
    }

    /**
     * Start changing the user's own private or pending tab with [tabId] of the song with [songId] in place, as
     * from the tab screen's Edit tab, Edit your tab
     */
    fun newEditOwnTab(songId: String, tabId: String): TestCreateTabScreen {
        val viewModel = keep(CreateTabViewModel(songId, null, tabId, tabs, playlists, settings, account, feedback, reviews, editorClipboard, editOwn = true, ioDispatcher = dispatcher))
        return TestCreateTabScreen(viewModel, editorClipboard).also(::open)
    }

    /**
     * Open the tuner
     */
    fun newTuner(): TestTunerScreen {
        val viewModel = keep(TunerViewModel(settings, account, microphone, speaker, feedback, audioDispatcher = dispatcher, ioDispatcher = dispatcher))
        return TestTunerScreen(viewModel).also(::open)
    }

    /**
     * Open the tuner's tuning picker on [instrument]'s tunings, as from the tuner, or on the list of
     * instruments if it's null
     */
    fun newTuningPicker(instrument: TunerInstrument? = TunerInstrument.Guitar): TestTuningPickerScreen {
        val viewModel = keep(TuningPickerViewModel(settings, account, instrument))
        return TestTuningPickerScreen(viewModel).also(::open)
    }

    /**
     * Open the tab with [tabId], as from search results or a link
     */
    fun newTabScreen(tabId: String, from: UsageMetrics.TabSource? = null): TestTabScreen = openTabScreen(tabId = tabId, entryId = null, from = from)

    /**
     * Open the playlist entry with [entryId], as from a playlist or Favorites
     */
    fun newPlaylistEntryScreen(entryId: Int, from: UsageMetrics.TabSource? = null, savedState: SavedStateHandle = SavedStateHandle()): TestTabScreen =
        openTabScreen(tabId = null, entryId = entryId, from = from, savedState = savedState)

    /** Open the tab with [tabId], its screen shown before its state is first collected rather than after */
    fun newTabScreenInFrontAtOnce(tabId: String): TestTabScreen = openTabScreen(tabId = tabId, entryId = null, inFrontAtOnce = true)

    /** Opens the tab screen for [tabId] or the playlist entry [entryId], shown and settled */
    private fun openTabScreen(tabId: String?, entryId: Int?, from: UsageMetrics.TabSource? = null, inFrontAtOnce: Boolean = false, savedState: SavedStateHandle = SavedStateHandle()): TestTabScreen {
        val viewModel = keep(
            TabViewModel(
                tabId = tabId,
                entryId = entryId,
                defaultFontSize = DEFAULT_FONT_SIZE_SP,
                tabs = tabs,
                playlists = playlists,
                songTags = container.tags,
                account = account,
                settings = settings,
                reviews = reviews,
                accountActions = container.accountActions,
                notes = container.notes,
                playHistory = playHistory,
                ioDispatcher = dispatcher,
                feedback = feedback,
                audioInput = microphone,
                documents = documents,
                pdfWriter = pdfWriter,
                openedFrom = from,
                cast = cast,
                savedState = savedState,
                // as on a phone with the Play edition, whose review sheet the foss edition doesn't have
                canAskForReview = edition == Edition.FULL,
            )
        )
        return TestTabScreen(viewModel, documents).also {
            if (inFrontAtOnce) it.comeToFront()
            open(it)
            it.comeToFront()
            settle()
        }
    }

    /** Starts [screen] observing its state, with the ViewModel [keep] stored last, and settles */
    private fun open(screen: OpenScreen) {
        screen.viewModelStore = viewModelStores.last()
        openScreens.add(screen)
        screen.startObserving(TestScope(dispatcher))
        settle()
    }

    /**
     * Close [screen], as the back button does, clearing its ViewModel
     */
    fun close(screen: OpenScreen) {
        screen.stopObserving()
        screen.viewModelStore?.clear()
        openScreens.remove(screen)
        settle()
    }

    /**
     * Leave [screen] for a while (another screen on top of it, or the app in the background) and
     * return to it, keeping its ViewModel. Its state stops being collected meanwhile.
     */
    fun leaveAndReturn(screen: OpenScreen) {
        screen.stopObserving()
        dispatcher.scheduler.advanceTimeBy(60_000)
        settle()
        screen.startObserving(TestScope(dispatcher))
        settle()
    }

    /**
     * Closes [screen] as if its process were stopped, returning [savedState] written to a parcel and read
     * back, as a new process gets it; open the screen again with that
     */
    fun stopProcess(screen: OpenScreen, savedState: SavedStateHandle): SavedStateHandle {
        close(screen)
        val bundle = bundleOf(*savedState.keys().map { it to savedState.get<Any?>(it) }.toTypedArray())
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(bundle)
            parcel.setDataPosition(0)
            val restored = requireNotNull(parcel.readBundle(javaClass.classLoader))
            @Suppress("DEPRECATION")
            return SavedStateHandle(restored.keySet().associateWith { restored.get(it) })
        } finally {
            parcel.recycle()
        }
    }

    /**
     * Keep [viewModel] until the end of the test, then clear it like Android does when its screen
     * is closed
     */
    private fun <VM : ViewModel> keep(viewModel: VM): VM {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
        }
        val store = ViewModelStore().also(viewModelStores::add)
        return ViewModelProvider(store, factory)["viewModel", viewModel.javaClass]
    }

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            start()
            try {
                base.evaluate()
            } finally {
                stop()
            }
        }
    }

    /** Builds the app on a fresh in-memory database and inserts its default rows, before each test */
    private fun start() {
        Dispatchers.setMain(dispatcher)

        // run database work inline, on whichever (test) coroutine asked for it, so settle() covers it
        val inline = Executor { it.run() }
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(inline)
            .setTransactionExecutor(inline)
            .build()
        // the tab servers see whoever is signed in, as the full edition's backend does. Without accounts the
        // app never signs in, so they always see a signed-out reader.
        if (edition.accountsAvailable) {
            TestScope(dispatcher).launch { accountServer.currentUser.collect { user -> backend.signedInUid = user?.uid; remotePlaylists.signedInUid = user?.uid } }
        }
        // the servers check invites and Pro as the Firestore rules do, on the app's clock
        backend.now = { nowMs }
        backend.isEntitled = accountServer::hasPro
        backend.playlistMembers = remotePlaylists::membersOf
        backend.playlistIsLive = remotePlaylists::isLive
        remotePlaylists.now = { nowMs }
        remotePlaylists.isEntitled = accountServer::hasPro
        UsageMetrics.sink = metrics
        startProcess()
        settle()
    }

    /** Makes the [container] and starts its repositories, as each start of the app does */
    private fun startProcess() {
        container = TestContainer()
        container.start()
    }

    /**
     * The app's process is killed, [whileClosed] happens, and the app starts again: what it kept only in memory is lost.
     * Screens open before it keep the old process's repositories.
     */
    fun restart(whileClosed: () -> Unit = {}) {
        container.appScope.cancel()
        settle()
        whileClosed()
        startProcess()
        settle()
    }

    /** The production wiring on the fakes, with its background work run by [settle] */
    private inner class TestContainer : AppContainer(
        edition = edition,
        platform = AppPlatform.ANDROID,
        database = database,
        backend = backend,
        // what an edition without accounts wires
        auth = if (edition.accountsAvailable) accountServer else NoAccountAuth,
        googleSignIn = if (edition.accountsAvailable) googleAccounts else NoGoogleSignIn,
        passkeys = if (edition.accountsAvailable) devicePasskeys else NoPasskeys,
        entitlements = if (edition.accountsAvailable) accountServer else NoEntitlements,
        accountFunctions = if (edition.accountsAvailable) accountServer else NoAccountFunctions,
        purchases = { if (edition.proAvailable) playStore else NoProPurchases },
        remotePlaylists = remotePlaylists,
        remoteTags = remoteTags.takeIf { edition.accountsAvailable },
        remoteSavedSearches = remoteSavedSearches.takeIf { edition.accountsAvailable },
        documents = documents,
        folders = documents,
        tabPdfWriter = pdfWriter,
        feedback = feedback,
        newAudioInput = { microphone },
        newAudioOutput = { speaker },
        compactDatabase = { database.openHelper.writableDatabase.execSQL("VACUUM") },
        sponsorshipSource = if (edition.accountsAvailable) accountServer else NoSponsorships,
        remoteSettings = remoteSettings,
        network = network,
        recordingStore = recordingStore,
        appScope = TestScope(dispatcher + Job()),
        clock = clock,
        waitUntil = { time -> timerClockMs.first { it >= time.toEpochMilliseconds() } },
    ) {
        /**
         * Only the repositories' own work: what else a start of the app does (fetching Popular, reporting usage) is up to
         * the test ([refreshPopular], [reportUsage])
         */
        fun start() = startRepositories()

        /** Clears cached tabs if [usableBytes] of [totalBytes] is little */
        suspend fun clearCacheIfStorageIsLow(usableBytes: Long, totalBytes: Long) =
            tabCache.clearIfStorageIsLow(usableBytes = usableBytes, totalBytes = totalBytes)

        /** Reports the app's use, if due */
        suspend fun reportUsageNow() = usage.reportIfDue()
    }

    /** Closes every screen and the database after each test */
    private fun stop() {
        UsageMetrics.sink = MetricsSink.None
        ErrorReports.reporter = ErrorReporter.None
        openScreens.forEach { it.stopObserving() }
        openScreens.clear()
        viewModelStores.forEach { it.clear() }
        viewModelStores.clear()
        settle()
        database.close()
        Dispatchers.resetMain()
    }

    companion object {
        /** The font size tab screens open with, in sp */
        private const val DEFAULT_FONT_SIZE_SP = 14f
    }
}
