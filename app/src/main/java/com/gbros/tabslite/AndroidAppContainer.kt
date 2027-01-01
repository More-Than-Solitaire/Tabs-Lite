@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite

import android.annotation.SuppressLint
import android.content.Context
import android.database.sqlite.SQLiteException
import android.net.ConnectivityManager
import android.net.Network
import android.os.StrictMode
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.DATABASE_NAME
import com.gbros.tabslite.data.PlaylistRepository.NetworkState
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.cast.SettingsSavedTvs
import com.gbros.tabslite.data.copySavedData
import com.gbros.tabslite.data.getInstance
import com.gbros.tabslite.data.inMemory
import com.gbros.tabslite.platform.AndroidTabPdfWriter
import com.gbros.tabslite.platform.AudioTrackOutput
import com.gbros.tabslite.platform.ContentResolverDocumentFiles
import com.gbros.tabslite.platform.ContentResolverDocumentFolders
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.platform.MicrophoneAudioInput
import com.gbros.tabslite.utilities.loadMicrophonePreferences
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.platform.AndroidNetworkConditions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * The Android [AppContainer], with the edition's services from [EditionServices]; it also runs in memory
 * when storage is full, watches the network and clears cached tabs when storage is low.
 */
class AndroidAppContainer private constructor(
    /** For the database path, the files directory, system services and the microphone preferences */
    private val context: Context,
    storageFull: Boolean,
    database: AppDatabase,
) : AppContainer(
    edition = EditionServices.edition,
    platform = EditionServices.platform(context),
    database = database,
    backend = EditionServices.backend,
    auth = EditionServices.auth(context),
    googleSignIn = EditionServices.googleSignIn(context),
    passkeys = EditionServices.passkeys(context),
    entitlements = EditionServices.entitlements(),
    accountFunctions = EditionServices.accountFunctions(),
    purchases = { scope -> EditionServices.purchases(context, scope) },
    remotePlaylists = EditionServices.remotePlaylists(),
    remoteTags = EditionServices.remoteTags(),
    remoteSavedSearches = EditionServices.remoteSavedSearches(),
    sponsorshipSource = EditionServices.sponsorships(),
    castTransport = EditionServices.castTransport(context, SettingsSavedTvs(SettingsRepository(database.dataAccess()))),
    castReceiverTransport = EditionServices.castReceiverTransport(context),
    remoteSettings = EditionServices.remoteSettings(),
    recordingStore = EditionServices.recordingStore(),
    storeReview = EditionServices.storeReview(context),
    pushNotifications = EditionServices.pushNotifications(context),
    network = AndroidNetworkConditions(context),
    documents = ContentResolverDocumentFiles(context.contentResolver),
    folders = ContentResolverDocumentFolders(context.contentResolver),
    tabPdfWriter = AndroidTabPdfWriter,
    feedback = EditionServices.feedback(),
    newAudioInput = { MicrophoneAudioInput(context) },
    newAudioOutput = { AudioTrackOutput() },
    compactDatabase = { database.openHelper.writableDatabase.execSQL("VACUUM") },
    storageFull = storageFull,
) {
    constructor(context: Context) : this(context, isStorageFull(context))

    private constructor(context: Context, storageFull: Boolean) : this(
        context,
        storageFull,
        // the saved database; or, if the storage is full, an in-memory database that
        // startBackgroundWork fills with a copy of the saved one
        if (storageFull) AppDatabase.inMemory(context) else AppDatabase.getInstance(context),
    )

    /** Whether the copy of the saved data has started, so it's only made once */
    private val copyStarted = AtomicBoolean(false)

    /**
     * If [storageFull], the saved data is copied into the in-memory database first, and Firestore
     * keeps its cache in memory instead of on the full disk.
     */
    override fun startBackgroundWork() {
        if (!storageFull) {
            super.startBackgroundWork()
            return
        }
        if (!copyStarted.compareAndSet(false, true)) return

        EditionServices.keepCacheInMemory()  // before anything uses Firestore
        appScope.launch {
            try {
                val rows = database.copySavedData(context.getDatabasePath(DATABASE_NAME))
                AppLog.i(TAG, "Storage is full: copied $rows saved rows into memory")
            } catch (ex: Exception) {
                // the lists start empty instead
                ErrorReports.unexpected(TAG, "Couldn't copy the saved database into memory: ${ex.message}", ex, "storage.copy_saved_data")
            }
            // after the copy, so Popular's refresh and the default rows don't clash with it
            withContext(Dispatchers.Main) { super@AndroidAppContainer.startBackgroundWork() }
        }
    }

    override fun startWork() {
        super.startWork()
        watchNetwork()
        // the tuner and chord following read these on the main thread
        appScope.launch(Dispatchers.IO) { context.loadMicrophonePreferences() }
    }

    /**
     * Also clears cached tabs if the device is low on storage
     */
    override fun onAppForeground() {
        super.onAppForeground()
        if (isBackgroundWorkStarted) clearCachedTabsIfStorageIsLow()
    }

    /**
     * Clears cached tabs if the device is low on storage ([com.gbros.tabslite.data.TabCacheCleaner]).
     * Android has no broadcast for low storage any more, so it's checked on each return to the foreground.
     */
    private fun clearCachedTabsIfStorageIsLow() {
        appScope.launch {
            val dir = context.filesDir
            try {
                val cleared = tabCache.clearIfStorageIsLow(dir.usableSpace, dir.totalSpace) ?: return@launch
                AppLog.i(TAG, "Low on storage (${dir.usableSpace} bytes free): cleared the content of $cleared cached tabs")
            } catch (ex: SQLiteException) {
                AppLog.w(TAG, "Couldn't clear cached tabs: ${ex.message}", ex)
            }
        }
    }

    /**
     * Tells the playlists when the connection changes or the system blocks or unblocks the app's
     * network, so failed downloads are retried once it's back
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
            // e.g. too many callbacks registered
            AppLog.w(TAG, "Couldn't watch the network state: ${ex.message}", ex)
        }
    }
}

/**
 * The app's [AppContainer]
 */
val Context.appContainer: AndroidAppContainer
    get() = (applicationContext as TabsLiteApplication).container

/** Free space (bytes) below which the saved database isn't opened and the app runs on an in-memory copy */
private const val MIN_FREE_STORAGE_BYTES = 1024L * 1024L

/**
 * Whether the device storage is too full to open the saved database. Free space, not
 * StorageManager.getAllocatableBytes: SQLite needs the space now, not after the system clears caches.
 */
@SuppressLint("UsableSpace")
fun isStorageFull(context: Context): Boolean {
    // the container needs the answer before it opens the database, on the main thread; it's one
    // stat of the files directory, so StrictMode is told it's allowed
    val policy = StrictMode.allowThreadDiskReads()
    try {
        return context.filesDir.usableSpace < MIN_FREE_STORAGE_BYTES
    } finally {
        StrictMode.setThreadPolicy(policy)
    }
}
