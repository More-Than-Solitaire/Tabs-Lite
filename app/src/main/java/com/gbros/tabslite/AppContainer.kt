@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite

import android.annotation.SuppressLint
import android.content.Context
import android.database.sqlite.SQLiteException
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.DATABASE_NAME
import com.gbros.tabslite.data.copySavedData
import com.gbros.tabslite.data.getInstance
import com.gbros.tabslite.data.inMemory
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.DefaultData
import com.gbros.tabslite.data.DeviceId
import com.gbros.tabslite.data.NowPlayingRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.PlaylistRepository.NetworkState
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabCacheCleaner
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.media.MediaSessionNowPlayingSource
import com.gbros.tabslite.platform.AndroidTabPdfWriter
import com.gbros.tabslite.platform.ContentResolverDocumentFiles
import com.gbros.tabslite.platform.FirestoreRemotePlaylistStore
import com.gbros.tabslite.platform.MicrophoneAudioInput
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.platform.CredentialManagerGoogleSignIn
import com.gbros.tabslite.platform.FirebaseAccountAuth
import com.gbros.tabslite.platform.FirebaseAccountFunctions
import com.gbros.tabslite.platform.FirestoreEntitlementSource
import com.gbros.tabslite.platform.PlayBillingPurchases
import com.gbros.tabslite.utilities.BackendConnection
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.SentryFeedback
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * The app's long-lived objects, and the background work that runs for as long as the app process
 * does. Created once by [TabsLiteApplication]; get it with [Context.appContainer].
 */
class AppContainer(private val context: Context) {
    /**
     * Whether the device storage was too full to open the saved database when the app started. The
     * app then runs on an in-memory copy of it, saves nothing and doesn't sync playlists, until it's
     * restarted.
     */
    val storageFull: Boolean = isStorageFull(context)

    /**
     * The saved database, opened on first use; or, if [storageFull], an in-memory database that
     * [startBackgroundWork] fills with a copy of the saved one
     */
    val database: AppDatabase by lazy {
        if (storageFull) AppDatabase.inMemory(context) else AppDatabase.getInstance(context)
    }

    private val dataAccess: DataAccess get() = database.dataAccess()

    /**
     * Completed once the in-memory database has the saved data, if [storageFull]
     */
    private val savedDataCopied = CompletableDeferred<Unit>().apply { if (!storageFull) complete(Unit) }

    /**
     * The client ID sent to ultimate-guitar.com, saved so it stays the same between app runs. Read
     * only once the saved data is copied, so a full device keeps its ID.
     */
    private val deviceId = DeviceId(
        load = {
            savedDataCopied.await()
            dataAccess.getPreferenceValue(Preference.DEVICE_ID)
        },
        save = { dataAccess.upsert(Preference(Preference.DEVICE_ID, it)) },
    )

    val backend: TabsBackend = BackendConnection.apply { deviceIdSource = deviceId }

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
            auth = FirebaseAccountAuth(context),
            googleSignIn = CredentialManagerGoogleSignIn(context),
            entitlements = FirestoreEntitlementSource(),
            functions = FirebaseAccountFunctions(),
            purchases = PlayBillingPurchases(context.applicationContext, appScope),
        )
    }

    val playlists: PlaylistRepository by lazy { PlaylistRepository(database, backend, account, FirestoreRemotePlaylistStore(), appScope) }

    val nowPlaying: NowPlayingRepository by lazy { NowPlayingRepository(settings, account, MediaSessionNowPlayingSource(context)) }

    /**
     * The files the user picks to import from or export to
     */
    val documents: DocumentFiles by lazy { ContentResolverDocumentFiles(context.contentResolver) }

    val tabPdfWriter: TabPdfWriter = AndroidTabPdfWriter

    val feedback: FeedbackSender = SentryFeedback

    /**
     * The microphone, for the tuner and chord following. Each screen that listens gets its own.
     */
    fun newAudioInput(): AudioInput = MicrophoneAudioInput(context)

    private val backgroundWorkStarted =AtomicBoolean(false)

    /**
     * Start the app-wide background work: account and playlist sync, the rows every install needs,
     * the Popular tabs, and downloading playlist tabs that haven't been downloaded yet. Safe to call
     * more than once; only the first call does anything.
     *
     * If [storageFull], the saved data is copied into the in-memory database first, Firestore keeps
     * its cache in memory instead of on the full disk, and playlists aren't synced: sync would take
     * the in-memory playlists, whose changes are lost, for the real ones.
     */
    fun startBackgroundWork() {
        if (!backgroundWorkStarted.compareAndSet(false, true)) return

        if (!storageFull) {
            startWork()
            return
        }

        BackendConnection.keepCacheInMemory()  // before anything uses Firestore
        appScope.launch {
            try {
                val rows = database.copySavedData(context.getDatabasePath(DATABASE_NAME))
                Log.i(TAG, "Storage is full: copied $rows saved rows into memory")
            } catch (ex: Exception) {
                // the lists start empty instead
                ErrorReports.unexpected(TAG, "Couldn't copy the saved database into memory: ${ex.message}", ex, "storage.copy_saved_data")
            }
            savedDataCopied.complete(Unit)
            // after the copy, so Popular's refresh and the default rows don't clash with it
            withContext(Dispatchers.Main) { startWork() }
        }
    }

    private fun startWork() {
        account.start()
        playlists.start(sync = !storageFull)
        watchNetwork()

        appScope.launch {
            // these writes are the first database access on startup, so they're where a full or
            // failing disk shows up. Log instead of crashing; the rows are re-inserted on every launch
            try {
                DefaultData.insert(dataAccess)
            } catch (ex: SQLiteException) {
                ErrorReports.unexpected(TAG, "Couldn't insert the default playlists: ${ex.message}", ex, "data.default_playlists")
            }
        }
    }

    /**
     * Called when the app comes to the foreground. Downloads that failed while it was in the
     * background (where the system may block its network access) are tried again, cached tabs
     * are cleared if the device is low on storage, and notification access is checked again, since
     * the user may have changed it in the system settings.
     */
    fun onAppForeground() {
        if (!backgroundWorkStarted.load()) return
        playlists.retryMissingTabDownloads()
        clearCachedTabsIfStorageIsLow()
        nowPlaying.refreshAccess()
    }

    /**
     * Clears cached tabs when storage is low, at most once a day. VACUUM gives the space freed inside
     * the database file back to the device; it needs some temporary space, so it can fail when
     * storage is very low.
     */
    private val tabCache by lazy {
        TabCacheCleaner(tabs, dataAccess, compactDatabase = { database.openHelper.writableDatabase.execSQL("VACUUM") })
    }

    /**
     * If the device is low on storage, forget the content of downloaded tabs that aren't in a
     * playlist or open (see [TabCacheCleaner]). Android has no broadcast for low storage any more,
     * so this is checked each time the app comes to the foreground.
     */
    private fun clearCachedTabsIfStorageIsLow() {
        appScope.launch {
            val dir = context.filesDir
            try {
                val cleared = tabCache.clearIfStorageIsLow(dir.usableSpace, dir.totalSpace) ?: return@launch
                Log.i(TAG, "Low on storage (${dir.usableSpace} bytes free): cleared the content of $cleared cached tabs")
            } catch (ex: SQLiteException) {
                Log.w(TAG, "Couldn't clear cached tabs: ${ex.message}", ex)
            }
        }
    }

    /**
     * Tell the playlists when the device's connection changes, including when the system blocks or
     * unblocks the app's network access (e.g. Doze while the screen is off), so downloads carry on
     * once the internet is back
     */
    private fun watchNetwork() {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java) ?: return
        try {
            if (connectivityManager.activeNetwork == null) playlists.onNetworkStateChanged(NetworkState.None)
            connectivityManager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = playlists.onNetworkStateChanged(NetworkState.Available)

                override fun onLost(network: Network) = playlists.onNetworkStateChanged(NetworkState.None)

                // only called on Android 10+ (API 29)
                override fun onBlockedStatusChanged(network: Network, blocked: Boolean) =
                    playlists.onNetworkStateChanged(if (blocked) NetworkState.Blocked else NetworkState.Available)
            })
        } catch (ex: RuntimeException) {
            // e.g. a SecurityException on some devices, or too many callbacks registered
            Log.w(TAG, "Couldn't watch the network state: ${ex.message}", ex)
        }
    }
}

/**
 * The app's [AppContainer]
 */
val Context.appContainer: AppContainer
    get() = (applicationContext as TabsLiteApplication).container

/**
 * Below this much free space the saved database can't be opened (SQLite has to create its -wal and
 * -shm files, and Room writes on opening), so the app runs on an in-memory copy instead
 */
private const val MIN_FREE_STORAGE_BYTES = 1024L * 1024L

/**
 * Whether the device storage is too full to open the saved database. Free space, not
 * StorageManager.getAllocatableBytes: SQLite needs the space now, not after the system clears caches.
 */
@SuppressLint("UsableSpace")
fun isStorageFull(context: Context): Boolean = context.filesDir.usableSpace < MIN_FREE_STORAGE_BYTES
