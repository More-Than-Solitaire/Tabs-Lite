package com.gbros.tabslite

import com.gbros.tabslite.utilities.NetworkConditions
import com.gbros.tabslite.data.ChordFollowRecordingStore
import com.gbros.tabslite.data.ChordFollowUploads
import com.gbros.tabslite.data.NoPushNotifications
import com.gbros.tabslite.data.NoSponsorships
import com.gbros.tabslite.data.NoStoreReview
import com.gbros.tabslite.data.PushNotifications
import com.gbros.tabslite.data.ReviewNotificationRepository
import com.gbros.tabslite.data.SponsorshipRepository
import com.gbros.tabslite.data.SponsorshipSource
import com.gbros.tabslite.data.StoreReview
import com.gbros.tabslite.utilities.RemoteSettings
import androidx.sqlite.SQLiteException
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.data.AccountActions
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.cast.CastReceiver
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.CastUiState
import com.gbros.tabslite.data.cast.NoCastReceiverTransport
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.data.DefaultData
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.NoPasskeys
import com.gbros.tabslite.data.Passkeys
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.ReviewResponseRepository
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.SettingsBackup
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabCacheCleaner
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.search.LocalSearch
import com.gbros.tabslite.data.search.SavedSearchRepository
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.UsageReporter
import com.gbros.tabslite.data.waitUntil
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemoteItemStore
import com.gbros.tabslite.data.sync.SavedSearchSyncer
import com.gbros.tabslite.data.sync.TagSyncer
import com.gbros.tabslite.data.tab.editor.EditorClipboard
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.DocumentFolders
import com.gbros.tabslite.utilities.NoDocumentFolders
import com.gbros.tabslite.data.FolderImporter
import com.gbros.tabslite.data.LibraryBackup
import com.gbros.tabslite.data.PlaylistExporter
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.data.note.NoteRepository
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * One per process. An edition without accounts passes the `No*` stand-ins (`data/NoAccounts.kt`).
 * If [storageFull], the platform copies the saved data in before calling [startBackgroundWork].
 */
open class AppContainer(
    /** Which edition this build is */
    val edition: Edition,
    /** What this build runs on */
    platform: AppPlatform,
    /** The saved database, or an in-memory one if [storageFull] */
    val database: AppDatabase,
    /** The network layer the repositories fetch from and send to */
    val backend: TabsBackend,
    auth: AccountAuth,
    googleSignIn: GoogleSignIn,
    entitlements: EntitlementSource,
    accountFunctions: AccountFunctions,
    purchases: (CoroutineScope) -> ProPurchases,
    remotePlaylists: RemotePlaylistStore,
    /** The account's tags; null without accounts, where tags stay on the device */
    remoteTags: RemoteItemStore?,
    /** The account's saved searches; null without accounts, and on devices that don't list them */
    remoteSavedSearches: RemoteItemStore?,
    /** Reads and writes the files the user picks */
    val documents: DocumentFiles,
    /** Writes a tab as a PDF, for export */
    val tabPdfWriter: TabPdfWriter,
    /** Sends the user's feedback */
    val feedback: FeedbackSender,
    /** Creates a new microphone input on each call */
    private val newAudioInput: () -> AudioInput,
    /** Creates a new speaker output on each call */
    private val newAudioOutput: () -> AudioOutput,
    /** Gives the space freed inside the database file back to the device (`VACUUM` on Android) */
    private val compactDatabase: () -> Unit,
    /** Reads and creates folders the user picks */
    private val folders: DocumentFolders = NoDocumentFolders,
    /** Whether the storage was too full for the saved database, so the app runs on an in-memory copy */
    val storageFull: Boolean = false,
    /** The phone's connection to the TV app, started once the account has Pro */
    private val castTransport: CastTransport = NoCastTransport,
    sponsorshipSource: SponsorshipSource = NoSponsorships,
    passkeys: Passkeys = NoPasskeys,
    castReceiverTransport: CastReceiverTransport = NoCastReceiverTransport,
    /** Settings changed without a release, such as how many chord following sessions are recorded */
    private val remoteSettings: RemoteSettings = RemoteSettings.None,
    /** Whether the connection is metered, so large uploads wait */
    network: NetworkConditions = NetworkConditions.Unknown,
    /** Where chord following recordings are uploaded */
    recordingStore: ChordFollowRecordingStore = ChordFollowRecordingStore.None,
    /** The store's review sheet, shown once per account after a 5-star rating */
    val storeReview: StoreReview = NoStoreReview,
    /** This device's push notifications, for the moderators' answers */
    pushNotifications: PushNotifications = NoPushNotifications,
    /** For work that outlives any one screen */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** The time, which tests move on by hand */
    private val clock: Clock = Clock.System,
    /** Waits until [clock] reaches the time given */
    private val waitUntil: suspend (Instant) -> Unit = clock::waitUntil,
) {
    /** The database's only DAO */
    private val dataAccess: DataAccess get() = database.dataAccess()

    /** The user's settings */
    val settings: SettingsRepository by lazy { SettingsRepository(dataAccess) }

    /** Tabs, search, song versions, chord shapes and creating songs and tabs */
    val tabs: TabRepository by lazy { TabRepository(database, backend, clock, scope = appScope, chordFollowUploads = ChordFollowUploads(backend, appScope, remoteSettings, network, recordingStore), isAdmin = { account.awaitIsAdmin() }) }

    /** Sign-in, Pro status and purchases */
    val account: AccountRepository by lazy {
        AccountRepository(
            dataAccess = dataAccess,
            scope = appScope,
            auth = auth,
            googleSignIn = googleSignIn,
            passkeys = passkeys,
            entitlements = entitlements,
            functions = accountFunctions,
            purchases = purchases(appScope),
            accountsAvailable = edition.accountsAvailable,
            proAvailable = edition.proAvailable,
            clock = clock,
            waitUntil = waitUntil,
            beforeSignOut = { reviewNotifications.onSigningOut() },
        )
    }

    /** Pro someone sponsors for everyone: who does, the notice that says so, and sponsoring it */
    val sponsorships: SponsorshipRepository by lazy { SponsorshipRepository(dataAccess, appScope, account, sponsorshipSource, accountFunctions, clock) }

    /** What a signed out user asked for that needs an account, done once they've signed in */
    val accountActions: AccountActions by lazy { AccountActions(dataAccess, account, tabs, settings, appScope, clock) }

    /** The notes written without an account, added to one at sign-in */
    val notes: NoteRepository by lazy { NoteRepository(dataAccess, backend, account, appScope, playlists::awaitReconnected, canMove = !storageFull) }

    /** The user's own tags for songs */
    val tags: TagRepository by lazy { TagRepository(dataAccess, appScope, clock) }

    /** Syncs [tags] with the account; null without accounts */
    private val tagSyncer: TagSyncer? by lazy { remoteTags?.let { TagSyncer(dataAccess, account, it, appScope) } }

    /** Syncs [savedSearches] with the account; null without accounts */
    private val savedSearchSyncer: SavedSearchSyncer? by lazy { remoteSavedSearches?.let { SavedSearchSyncer(dataAccess, account, it, appScope) } }

    /** Playlists and Favorites, with sharing and sync */
    val playlists: PlaylistRepository by lazy { PlaylistRepository(database, backend, account, remotePlaylists, appScope, clock) }

    /** Exports and imports backup files */
    val libraryBackup: LibraryBackup by lazy { LibraryBackup(dataAccess, playlists, SettingsBackup(settings, tabs, account), tags, savedSearches, appScope) }

    /** Imports folders of tab files */
    val folderImporter: FolderImporter by lazy { FolderImporter(documents, folders, tabs, playlists, account, appScope) }

    /** Exports playlists' tabs and song lists */
    val playlistExporter: PlaylistExporter by lazy { PlaylistExporter(documents, folders, tabs, playlists, settings, account, tabPdfWriter, appScope) }

    /** Which tabs were opened and played here; not on Apple TV, which has nowhere to show them */
    val playHistory: PlayHistoryRepository by lazy { PlayHistoryRepository(dataAccess, settings, appScope, clock, waitUntil, available = platform != AppPlatform.APPLE_TV) }

    /** Finds songs by the user's tags and play history */
    val localSearch: LocalSearch by lazy { LocalSearch(dataAccess, tags, playHistory, appScope) }

    /** The searches the user saved; not on Apple TV, which has nowhere to list them */
    val savedSearches: SavedSearchRepository by lazy { SavedSearchRepository(dataAccess, settings, appScope, clock, available = platform != AppPlatform.APPLE_TV) }

    /** What moderators answered about the user's tabs and fixes */
    val reviews: ReviewResponseRepository by lazy { ReviewResponseRepository(dataAccess, backend, tabs, account.signedInUid, appScope, clock) }

    /** Whether this shows the moderators' answers: not on a TV, where nothing can be submitted */
    private val showsReviews = edition.accountsAvailable && platform in listOf(AppPlatform.ANDROID, AppPlatform.IOS)

    /** Tells the user about those answers, with a notification on this device and by email */
    val reviewNotifications: ReviewNotificationRepository by lazy {
        ReviewNotificationRepository(
            settings = settings,
            dataAccess = dataAccess,
            backend = backend,
            functions = accountFunctions,
            push = if (showsReviews) pushNotifications else NoPushNotifications,
            currentUser = auth.currentUser,
            scope = appScope,
            platformName = platform.metricName,
            showsReviews = showsReviews,
        )
    }

    /** Shared by every tab editor, so chords can be copied from one tab to another */
    val editorClipboard = EditorClipboard()

    /** The phone as a remote for the TV app; casting only happens with a real [CastTransport] */
    val cast: CastRepository by lazy { CastRepository(castTransport, appScope) }

    /** The TV app as that remote controls it; commands only arrive with a real [CastReceiverTransport] */
    val castReceiver: CastReceiver by lazy { CastReceiver(castReceiverTransport, appScope) }

    /** Makes the screens' ViewModels */
    open val viewModels: ViewModels by lazy { ViewModels(this) }

    /** Not reported while storage is full: the in-memory database would forget that it was reported. */
    protected val usage: UsageReporter by lazy {
        UsageReporter({ dataAccess }, settings, platform, account, today = { clock.todayIn(TimeZone.UTC) })
    }

    /** Reports the app's use, if due, [USAGE_REPORT_DELAY_MS] from now; not while [storageFull] */
    private fun reportUsage() {
        if (storageFull) return
        appScope.launch {
            // give the account and its Pro status time to load, since they're reported too
            delay(USAGE_REPORT_DELAY_MS)
            usage.reportIfDue()
        }
    }

    /** Each screen that listens gets its own. */
    fun newAudioInput(): AudioInput = newAudioInput.invoke()

    /** A new speaker output, for the tuner's reference tones */
    fun newAudioOutput(): AudioOutput = newAudioOutput.invoke()

    /** Whether [startBackgroundWork] has run, so it only runs once */
    private val backgroundWorkStarted = AtomicBoolean(false)

    /** Whether [startBackgroundWork] has run */
    protected val isBackgroundWorkStarted: Boolean get() = backgroundWorkStarted.load()

    /**
     * Only the first call does anything. If [storageFull], playlists aren't synced, since sync would
     * take the in-memory playlists, whose changes are lost, for the real ones.
     */
    open fun startBackgroundWork() {
        if (!backgroundWorkStarted.compareAndSet(false, true)) return
        startWork()
    }

    /**
     * Starts what the repositories do for as long as the app runs: following the account, and syncing and sharing its
     * playlists. Inserts the default rows too.
     */
    protected fun startRepositories() {
        account.start()
        sponsorships.start()
        if (edition.accountsAvailable) accountActions.start()
        notes.start()
        playlists.startAccountWork(sync = !storageFull)
        savedSearches.start()
        if (!storageFull) tagSyncer?.start()
        if (!storageFull) savedSearchSyncer?.start()
        // not from the in-memory copy, which would forget that they were claimed
        if (edition.accountsAvailable && !storageFull) {
            appScope.launch { tabs.claimOldTabsOnSignIn(account.signedInUid, onClaimed = { if (showsReviews) reviews.refreshNow() }) }
        }
        if (showsReviews) {
            reviews.start()
            reviewNotifications.start()
        }
        appScope.launch {
            // a full or failing disk shows up here: log instead of crashing; the rows are re-inserted on
            // every launch
            try {
                DefaultData.insert(dataAccess)
            } catch (ex: SQLiteException) {
                ErrorReports.unexpected(TAG, "Couldn't insert the default playlists: ${ex.message}", ex, "data.default_playlists")
            }
        }
    }

    /** Starts the repositories, refreshes what's fetched on each start, starts Pro's cast transport and reports usage */
    protected open fun startWork() {
        startRepositories()
        playHistory.start()
        playlists.start(sync = !storageFull)
        appScope.launch { remoteSettings.refresh() }
        appScope.launch {
            account.isPlus.first { it }
            castTransport.start()
            cast.uiState.map { it is CastUiState.Connected }.distinctUntilChanged().collect { connected -> if (connected) account.onProFeatureUsed(ProFeature.Cast) }
        }
        reportUsage()
    }

    /**
     * Downloads that failed while the app was in the background (where the system may block its
     * network access) are tried again.
     */
    open fun onAppForeground() {
        account.onAppForeground()
        if (!isBackgroundWorkStarted) return
        playlists.retryMissingTabDownloads()
        if (showsReviews) {
            reviews.refreshIfDue()
            reviewNotifications.onAppForeground()
        }
        reportUsage()
    }

    /** The app went to the background: sends the tab views the backend is holding, before the app may be stopped */
    open fun onAppBackground() {
        appScope.launch { backend.flushTabViews() }
    }

    /** Clears cached tabs' content when storage is low, at most once a day */
    protected val tabCache by lazy { TabCacheCleaner(tabs, dataAccess, compactDatabase = compactDatabase, now = { clock.now().toEpochMilliseconds() }) }
}

/** How long after the app starts or comes to the foreground its use is reported, in ms */
private const val USAGE_REPORT_DELAY_MS = 15_000L
