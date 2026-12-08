package com.gbros.tabslite

import android.content.Context
import android.database.sqlite.SQLiteException
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.DefaultData
import com.gbros.tabslite.data.DeviceId
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.PlaylistRepository.NetworkState
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.utilities.BackendConnection
import com.gbros.tabslite.utilities.LowStorage
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The app's long-lived objects, and the background work that runs for as long as the app process
 * does. Created once by [TabsLiteApplication]; get it with [Context.appContainer].
 */
class AppContainer(private val context: Context) {
    /**
     * Opened on first use, since it can't be opened when the device storage is full
     */
    val database: AppDatabase by lazy { AppDatabase.getInstance(context) }

    private val dataAccess: DataAccess get() = database.dataAccess()

    /**
     * The client ID sent to ultimate-guitar.com, saved so it stays the same between app runs
     */
    private val deviceId = DeviceId { dataAccess }

    val backend: TabsBackend = BackendConnection.apply { deviceIdSource = deviceId }

    /**
     * For work that should outlive any one screen
     */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings: SettingsRepository by lazy { SettingsRepository(dataAccess) }

    val tabs: TabRepository by lazy { TabRepository(dataAccess, backend) }

    val account: AccountRepository by lazy { AccountRepository(context, dataAccess, appScope) }

    val playlists: PlaylistRepository by lazy { PlaylistRepository(database, backend, account, appScope) }

    private val backgroundWorkStarted = AtomicBoolean(false)

    /**
     * Start the app-wide background work: account and playlist sync, the rows every install needs,
     * the Popular tabs, and downloading playlist tabs that haven't been downloaded yet. Opens the
     * database, so call it once storage is known to be available. Safe to call more than once; only
     * the first call does anything.
     */
    fun startBackgroundWork() {
        if (!backgroundWorkStarted.compareAndSet(false, true)) return

        account.start()
        playlists.start()
        watchNetwork()

        appScope.launch {
            // these writes are the first database access on startup, so they're where a full or
            // failing disk shows up. Log instead of crashing; the rows are re-inserted on every launch
            try {
                DefaultData.insert(dataAccess)
            } catch (ex: SQLiteException) {
                Log.e(TAG, "Couldn't insert the default playlists: ${ex.message}", ex)
            }
        }
    }

    /**
     * Called when the app comes to the foreground. Downloads that failed while it was in the
     * background (where the system may block its network access) are tried again, and cached tabs
     * are cleared if the device is low on storage.
     */
    fun onAppForeground() {
        if (!backgroundWorkStarted.get()) return
        playlists.retryMissingTabDownloads()
        clearCachedTabsIfStorageIsLow()
    }

    /**
     * If the device is low on storage ([LowStorage]), forget the content of downloaded tabs that
     * aren't in a playlist or open, and shrink the database file to give the space back. They're
     * downloaded again when next opened. Android has no broadcast for low storage any more, so this
     * is checked each time the app comes to the foreground.
     */
    private fun clearCachedTabsIfStorageIsLow() {
        appScope.launch {
            val dir = context.filesDir
            if (!LowStorage.isLow(dir.usableSpace, dir.totalSpace)) return@launch
            try {
                val cleared = tabs.clearUnusedContent()
                Log.i(TAG, "Low on storage (${dir.usableSpace} bytes free): cleared the content of $cleared cached tabs")
                // clearing only frees pages inside the database file; VACUUM gives them back to the
                // device. It needs some temporary space, so it can fail when storage is very low.
                if (cleared > 0) database.openHelper.writableDatabase.execSQL("VACUUM")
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
