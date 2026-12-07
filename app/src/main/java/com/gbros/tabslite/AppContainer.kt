package com.gbros.tabslite

import android.content.Context
import android.content.res.Resources.NotFoundException
import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.lifecycle.asFlow
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.DefaultData
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.utilities.BackendConnection
import com.gbros.tabslite.utilities.PlaylistShareManager
import com.gbros.tabslite.utilities.PlaylistSyncManager
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.Collections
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

    val dataAccess: DataAccess get() = database.dataAccess()

    val backend: TabsBackend = BackendConnection

    /**
     * For work that should outlive any one screen
     */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings: SettingsRepository by lazy { SettingsRepository(dataAccess) }

    val tabs: TabRepository by lazy { TabRepository(dataAccess, backend) }

    val account: AccountRepository by lazy { AccountRepository(context, dataAccess, appScope) }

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
        PlaylistSyncManager.start(dataAccess, account)
        PlaylistShareManager.start(account)

        appScope.launch {
            // these writes are the first database access on startup, so they're where a full or
            // failing disk shows up. Log instead of crashing; the rows are re-inserted on every launch
            try {
                DefaultData.insert(dataAccess)
            } catch (ex: SQLiteException) {
                Log.e(TAG, "Couldn't insert the default playlists: ${ex.message}", ex)
            }
        }

        appScope.launch { fetchTopTabs() }
        downloadMissingPlaylistTabs()
    }

    /**
     * Replace the Popular playlist with the current most popular tabs
     */
    private suspend fun fetchTopTabs() {
        try {
            val topTabs = backend.fetchTopTabs()
            if (topTabs.isEmpty()) {
                // don't overwrite with an empty list
                throw NotFoundException("Top tabs result was empty")
            }

            // replace the top tabs playlist with these tabs in a single transaction
            database.replaceTopTabs(topTabs)
            Log.i(TAG, "Initial top tabs fetched successfully.")
        } catch (ex: TabsBackend.NoInternetException) {
            Log.i(TAG, "Initial top tabs fetch failed due to no internet connection.", ex)
        } catch (ex: Exception) {
            Log.e(TAG, "Unexpected exception during initial top tabs fetch: ${ex.message}", ex)
        }
    }

    /**
     * Watch for tabs that are in a playlist but haven't been downloaded, and download them in
     * batches. Adding a tab to a playlist only needs to insert the entry; this fills in the content.
     */
    @OptIn(FlowPreview::class)
    private fun downloadMissingPlaylistTabs() {
        val currentlyFetching = Collections.synchronizedSet(mutableSetOf<String>())

        dataAccess.getEmptyPlaylistTabIdsLive().asFlow()
            .distinctUntilChanged()
            .debounce(500) // batch changes that arrive together
            .filter { it.isNotEmpty() }
            .onEach { allEmptyIds ->
                val idsToFetch = allEmptyIds.filter { it !in currentlyFetching }
                if (idsToFetch.isEmpty()) return@onEach

                currentlyFetching.addAll(idsToFetch)
                Log.d(TAG, "New empty tabs to fetch: ${idsToFetch.size}. Total pending: ${currentlyFetching.size}")

                // firestore allows at most 30 disjunctions, and each tab counts twice for status in [approved, pending]
                idsToFetch.chunked(15).forEach { batch ->
                    appScope.launch {
                        try {
                            Log.i(TAG, "Fetching batch of ${batch.size} empty tabs.")
                            // one statement per batch, rather than Room's per-tab upsert
                            database.upsertTabs(backend.fetchTabs(batch))
                        } catch (ex: TabsBackend.NoInternetException) {
                            Log.i(TAG, "Empty tab fetch failed: no internet. Will retry later.", ex)
                        } catch (ex: Exception) {
                            Log.e(TAG, "Exception during empty tab fetch: ${ex.message}", ex)
                        } finally {
                            currentlyFetching.removeAll(batch.toSet())
                        }
                    }
                }
            }
            .launchIn(appScope)
    }
}

/**
 * The app's [AppContainer]
 */
val Context.appContainer: AppContainer
    get() = (applicationContext as TabsLiteApplication).container
