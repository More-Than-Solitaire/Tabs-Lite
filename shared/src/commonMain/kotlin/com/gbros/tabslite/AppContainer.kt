package com.gbros.tabslite

import androidx.sqlite.SQLiteException
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.cast.CastReceiver
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.NoCastReceiverTransport
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.data.DefaultData
import com.gbros.tabslite.data.DeviceId
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.NowPlayingRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabCacheCleaner
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.UsageReporter
import com.gbros.tabslite.data.media.NowPlayingSource
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UltimateGuitarApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.concurrent.atomics.AtomicBoolean

/**
 * The app's long-lived objects (the repositories the ViewModels use), and the background work
 * that runs for as long as the app process does. Each platform creates one per process and passes
 * in its implementations of the platform interfaces: `AndroidAppContainer` in the Android app,
 * [createIosAppContainer] on iOS.
 *
 * @param edition which edition this build is. An edition without accounts passes the `No*`
 * stand-ins (`data/NoAccounts.kt`) for [auth], [googleSignIn], [entitlements], [accountFunctions]
 * and [purchases].
 * @param database the saved database, or an in-memory one if [storageFull]
 * @param backend Firestore and the backend's functions, with ultimate-guitar.com search through
 * [UltimateGuitarApi]
 * @param purchases the store's subscription purchases, given the app-wide scope
 * @param newAudioInput the microphone, for the tuner and chord following; each screen that
 * listens gets its own
 * @param newAudioOutput the speaker, for the tuner's reference tones
 * @param compactDatabase gives the space freed inside the database file back to the device
 * (`VACUUM`)
 * @param storageFull whether the device storage was too full to open the saved database, so the
 * app runs on an in-memory copy of it, saves nothing and doesn't sync playlists until it's
 * restarted. The platform copies the saved data in, then calls [savedDataCopied].
 */
open class AppContainer(
    val edition: Edition,
    val database: AppDatabase,
    val backend: TabsBackend,
    auth: AccountAuth,
    googleSignIn: GoogleSignIn,
    entitlements: EntitlementSource,
    accountFunctions: AccountFunctions,
    purchases: (CoroutineScope) -> ProPurchases,
    remotePlaylists: RemotePlaylistStore,
    nowPlayingSource: NowPlayingSource,
    val documents: DocumentFiles,
    val tabPdfWriter: TabPdfWriter,
    val feedback: FeedbackSender,
    private val newAudioInput: () -> AudioInput,
    private val newAudioOutput: () -> AudioOutput,
    private val compactDatabase: () -> Unit,
    val storageFull: Boolean = false,
    private val castTransport: CastTransport = NoCastTransport,
    castReceiverTransport: CastReceiverTransport = NoCastReceiverTransport,
) {
    private val dataAccess: DataAccess get() = database.dataAccess()

    /**
     * Completed once the in-memory database has the saved data, if [storageFull]
     */
    private val savedDataCopy = CompletableDeferred<Unit>().apply { if (!storageFull) complete(Unit) }

    /**
     * The client ID sent to ultimate-guitar.com, saved so it stays the same between app runs. Read
     * only once the saved data is copied, so a full device keeps its ID.
     */
    private val deviceId = DeviceId(
        load = {
            savedDataCopy.await()
            dataAccess.getPreferenceValue(Preference.DEVICE_ID)
        },
        save = { dataAccess.upsert(Preference(Preference.DEVICE_ID, it)) },
    )

    init {
        UltimateGuitarApi.deviceIdSource = deviceId
    }

    /**
     * For work that should outlive any one screen
     */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings: SettingsRepository by lazy { SettingsRepository(dataAccess) }

    val tabs: TabRepository by lazy { TabRepository(dataAccess, backend) }

    val account: AccountRepository by lazy {
        AccountRepository(
            dataAccess = dataAccess,
            scope = appScope,
            auth = auth,
            googleSignIn = googleSignIn,
            entitlements = entitlements,
            functions = accountFunctions,
            purchases = purchases(appScope),
            accountsAvailable = edition.accountsAvailable,
        )
    }

    val playlists: PlaylistRepository by lazy { PlaylistRepository(database, backend, account, remotePlaylists, appScope) }

    /** The phone as a remote for the TV app; casting only happens with a real [CastTransport] */
    val cast: CastRepository by lazy { CastRepository(castTransport, appScope) }

    /** The TV app as that remote controls it; commands only arrive with a real [CastReceiverTransport] */
    val castReceiver: CastReceiver by lazy { CastReceiver(castReceiverTransport, appScope) }

    val nowPlaying: NowPlayingRepository by lazy { NowPlayingRepository(settings, account, nowPlayingSource) }

    /**
     * Reports once a day that the app was used, with the user's settings, and once a month how
     * many playlists and tabs they keep. Not while storage is full: the in-memory database would
     * forget that it was reported.
     */
    private val usage by lazy {
        UsageReporter({ dataAccess }, settings, { (account.signedInUid.value != null) to account.isPlus.value })
    }

    private fun reportUsage() {
        if (storageFull) return
        appScope.launch {
            // give the account and its Pro status time to load, since they're reported too
            delay(USAGE_REPORT_DELAY_MS)
            usage.reportIfDue()
        }
    }

    /**
     * The microphone, for the tuner and chord following. Each screen that listens gets its own.
     */
    fun newAudioInput(): AudioInput = newAudioInput.invoke()

    /**
     * The speaker, for the tuner's reference tones
     */
    fun newAudioOutput(): AudioOutput = newAudioOutput.invoke()

    private val backgroundWorkStarted = AtomicBoolean(false)

    /**
     * Whether [startBackgroundWork] has run
     */
    protected val isBackgroundWorkStarted: Boolean get() = backgroundWorkStarted.load()

    /**
     * Start the app-wide background work: account and playlist sync, the rows every install needs,
     * the Popular tabs, and downloading playlist tabs that haven't been downloaded yet. Safe to call
     * more than once; only the first call does anything.
     *
     * If [storageFull], the platform starts this once it has copied the saved data in (see
     * [savedDataCopied]); playlists aren't synced then, since sync would take the in-memory
     * playlists, whose changes are lost, for the real ones.
     */
    open fun startBackgroundWork() {
        if (!backgroundWorkStarted.compareAndSet(false, true)) return
        startWork()
    }

    /**
     * The saved data is in the in-memory database (or couldn't be copied), if [storageFull]
     */
    protected fun savedDataCopied() {
        savedDataCopy.complete(Unit)
    }

    /**
     * Starts the work [startBackgroundWork] describes. Platforms add their own (e.g. watching the
     * network).
     */
    protected open fun startWork() {
        account.start()
        playlists.start(sync = !storageFull)
        appScope.launch {
            account.isPlus.first { it }
            castTransport.start()
        }

        appScope.launch {
            // these writes are the first database access on startup, so they're where a full or
            // failing disk shows up. Log instead of crashing; the rows are re-inserted on every launch
            try {
                DefaultData.insert(dataAccess)
            } catch (ex: SQLiteException) {
                ErrorReports.unexpected(TAG, "Couldn't insert the default playlists: ${ex.message}", ex, "data.default_playlists")
            }
        }
        reportUsage()
    }

    /**
     * Called when the app comes to the foreground. Downloads that failed while it was in the
     * background (where the system may block its network access) are tried again, and notification
     * access is checked again, since the user may have changed it in the system settings. The day's
     * use is reported, if the app stayed open since another day.
     */
    open fun onAppForeground() {
        if (!isBackgroundWorkStarted) return
        playlists.retryMissingTabDownloads()
        nowPlaying.refreshAccess()
        reportUsage()
    }

    /**
     * Clears cached tabs when storage is low, at most once a day
     */
    protected val tabCache by lazy { TabCacheCleaner(tabs, dataAccess, compactDatabase = compactDatabase) }
}

/**
 * How long after the app starts or comes to the foreground its use is reported
 */
private const val USAGE_REPORT_DELAY_MS = 15_000L
