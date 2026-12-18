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
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabCacheCleaner
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.UsageReporter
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
 * One per process. An edition without accounts passes the `No*` stand-ins (`data/NoAccounts.kt`).
 * If [storageFull], the platform copies the saved data in, then calls [savedDataCopied].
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

    private val savedDataCopy = CompletableDeferred<Unit>().apply { if (!storageFull) complete(Unit) }

    /** Read only once the saved data is copied, so a full device keeps its ID. */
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

    val cast: CastRepository by lazy { CastRepository(castTransport, appScope) }

    val castReceiver: CastReceiver by lazy { CastReceiver(castReceiverTransport, appScope) }

    /** Not reported while storage is full: the in-memory database would forget that it was reported. */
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

    /** Each screen that listens gets its own. */
    fun newAudioInput(): AudioInput = newAudioInput.invoke()

    fun newAudioOutput(): AudioOutput = newAudioOutput.invoke()

    private val backgroundWorkStarted = AtomicBoolean(false)

    protected val isBackgroundWorkStarted: Boolean get() = backgroundWorkStarted.load()

    /**
     * Only the first call does anything. If [storageFull], playlists aren't synced, since sync would
     * take the in-memory playlists, whose changes are lost, for the real ones.
     */
    open fun startBackgroundWork() {
        if (!backgroundWorkStarted.compareAndSet(false, true)) return
        startWork()
    }

    /** Once the saved data is in the in-memory database, or couldn't be copied */
    protected fun savedDataCopied() {
        savedDataCopy.complete(Unit)
    }

    protected open fun startWork() {
        account.start()
        playlists.start(sync = !storageFull)
        appScope.launch {
            account.isPlus.first { it }
            castTransport.start()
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
        reportUsage()
    }

    protected val tabCache by lazy { TabCacheCleaner(tabs, dataAccess, compactDatabase = compactDatabase) }
}

private const val USAGE_REPORT_DELAY_MS = 15_000L
