package com.gbros.tabslite

import android.content.Intent
import android.database.sqlite.SQLiteException
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.asFlow
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.map
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AccountManager
import com.gbros.tabslite.utilities.PlaylistShareManager
import com.gbros.tabslite.utilities.PlaylistSyncManager
import com.gbros.tabslite.utilities.BackendConnection
import com.gbros.tabslite.utilities.HardwareKeyInterceptingLayout
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.view.homescreen.StorageFullScreen
import com.gbros.tabslite.view.playlists.PlaylistsSortBy
import com.gbros.tabslite.view.songlist.SortBy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.Collections

@AndroidEntryPoint
class HomeActivity : ComponentActivity() {
    /**
     * Links that open the app while it's running, for the navigation graph to handle
     */
    private val newIntents = MutableSharedFlow<Intent>(extraBufferCapacity = 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()  // enabled by default on Android 15+ (API 35+), but this is for lower Android versions

        // With no free storage the database can't even be opened (SQLite needs to create its -shm
        // file), and every screen depends on it, so explain the problem instead of crashing
        if (filesDir.usableSpace < MIN_FREE_STORAGE_BYTES) {
            Log.w(TAG, "Device storage is full (${filesDir.usableSpace} bytes free). Not opening the database.")
            setContent {
                AppTheme {
                    StorageFullScreen(onTryAgain = ::recreate)
                }
            }
            return
        }

        val database = AppDatabase.getInstance(applicationContext)
        val dataAccess = database.dataAccess()
        AccountManager.init(applicationContext)
        PlaylistSyncManager.start(dataAccess)
        PlaylistShareManager.start()
        launchInitialFetchAndSetupJobs(database)
        handleEmailSignInLink(intent, dataAccess)
        val darkModePref = dataAccess.getLivePreference(Preference.APP_THEME).map { themePref ->
            return@map ThemeSelection.valueOf(themePref?.value ?: ThemeSelection.System.name)
        }

        val composeView = ComposeView(this).apply {
            setContent {
                AppTheme(theme = darkModePref.observeAsState(ThemeSelection.System).value) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(color = MaterialTheme.colorScheme.background)
                    ) {
                        TabsLiteNavGraph(newIntents)
                    }
                }
            }
        }

        // wrap the content so Bluetooth page turner presses can be intercepted before Android's
        // touch mode handling swallows the first one
        val rootLayout = HardwareKeyInterceptingLayout(this).apply {
            addView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        setContentView(rootLayout)
        rootLayout.requestFocus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // the storage full screen is showing and the database can't be opened. Keep the link so
        // onCreate handles it once there's space and the user taps Try again (which recreates).
        if (filesDir.usableSpace < MIN_FREE_STORAGE_BYTES) {
            setIntent(intent)
            return
        }
        handleEmailSignInLink(intent, AppDatabase.getInstance(applicationContext).dataAccess())
        newIntents.tryEmit(intent)
    }

    /**
     * Finish signing in if this activity was opened by an emailed sign-in link
     */
    private fun handleEmailSignInLink(intent: Intent?, dataAccess: DataAccess) {
        val link = intent?.data?.toString()
        if (!AccountManager.isEmailSignInLink(link)) return

        lifecycleScope.launch {
            val message = when (val result = AccountManager.completeEmailSignIn(dataAccess, link!!)) {
                AccountManager.EmailLinkResult.SignedIn -> getString(R.string.account_email_sign_in_succeeded)
                // the navigation graph opens the account screen, which asks for the address
                AccountManager.EmailLinkResult.NeedsEmail -> return@launch
                is AccountManager.EmailLinkResult.Failed -> getString(R.string.account_email_sign_in_failed, result.message)
            }
            Toast.makeText(this@HomeActivity, message, Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Launch the startup jobs for TabsLite, including pre-loading top tabs, ensuring preferences
     * are created, and loading any tabs that the user favorited or added to a playlist, but weren't
     * downloaded successfully at the time
     */
    private fun launchInitialFetchAndSetupJobs(database: AppDatabase) {
        val dataAccess = database.dataAccess()
        CoroutineScope(Dispatchers.IO).launch {
            fetchTopTabs(database)
        }

        // these writes are the first database access on startup, so they're where a full or failing
        // disk shows up. Log instead of crashing; the rows are re-inserted on every launch anyway
        CoroutineScope(Dispatchers.IO).launch {
            try {
                initializeUserPreferences(dataAccess)
            } catch (ex: SQLiteException) {
                Log.e(TAG, "Couldn't initialize user preferences: ${ex.message}", ex)
            }
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                initializeDefaultPlaylists(dataAccess)
            } catch (ex: SQLiteException) {
                Log.e(TAG, "Couldn't initialize default playlists: ${ex.message}", ex)
            }
        }

        launchAndObserveEmptyTabs(database)
    }

    /**
     * fetch the most popular tabs
     */
    private suspend fun fetchTopTabs(database: AppDatabase) {
        try {
            BackendConnection.fetchTopTabs(database)
            Log.i(TAG, "Initial top tabs fetched successfully.")
        } catch (ex: BackendConnection.NoInternetException) {
            Log.i(TAG, "Initial top tabs fetch failed due to no internet connection.", ex)
        } catch (ex: Exception) {
            Log.e(TAG, "Unexpected exception during initial top tabs fetch: ${ex.message}", ex)
        }
    }

    /**
     * set default preferences if they aren't already set
     */
    private suspend fun initializeUserPreferences(dataAccess: DataAccess) {
        // one batched insert rather than a transaction per preference
        dataAccess.insertPreferences(listOf(
            Preference(Preference.FAVORITES_SORT, SortBy.DateAdded.name),
            Preference(Preference.POPULAR_SORT, SortBy.Popularity.name),
            Preference(Preference.PLAYLIST_SORT, PlaylistsSortBy.Name.name),
            Preference(Preference.AUTOSCROLL_DELAY, .5f.toString()),
            Preference(Preference.INSTRUMENT, Instrument.Guitar.name),
            Preference(Preference.USE_FLATS, false.toString()),
            Preference(Preference.APP_THEME, ThemeSelection.System.name),
            Preference(Preference.PIN_CHORDS, false.toString()),
            Preference(Preference.FONT_STYLE, FontStyle.Modern.name),
            Preference(Preference.PAGE_TURNER_MODE, PageTurnerMode.Autoscroll.name),
        ))
    }

    /**
     * create favorites and popular tabs playlists if they don't exist
     */
    private suspend fun initializeDefaultPlaylists(dataAccess: DataAccess) {
        dataAccess.insert(Playlist(
            playlistId = Playlist.TOP_TABS_PLAYLIST_ID,
            userCreated = false,
            title = "Popular",
            dateCreated = System.currentTimeMillis(),
            dateModified = System.currentTimeMillis(),
            description = "Popular tabs amongst users globally"
        ))
        dataAccess.insert(Playlist(
            playlistId = Playlist.FAVORITES_PLAYLIST_ID,
            userCreated = true,
            title = "Favorites",
            dateCreated = System.currentTimeMillis(),
            dateModified = System.currentTimeMillis(),
            description = "Your favorite tabs, stored offline for easy access"
        ))
    }

    /**
     * Observes the database for tabs that are in a playlist but haven't been downloaded.
     * It batches these tabs and fetches them from the internet. The process is managed
     * within a coroutine Flow to handle lifecycle and prevent redundant fetches.
     */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private fun launchAndObserveEmptyTabs(database: AppDatabase): Job {
        val scope = CoroutineScope(Dispatchers.IO)
        val currentlyFetching = Collections.synchronizedSet(mutableSetOf<String>())

        return database.dataAccess().getEmptyPlaylistTabIdsLive().asFlow()
            .distinctUntilChanged()
            .debounce(500) // Debounce to batch incoming changes
            .filter { it.isNotEmpty() }
            .onEach { allEmptyIds ->
                val idsToFetch = allEmptyIds.filter { it !in currentlyFetching }

                if (idsToFetch.isNotEmpty()) {
                    currentlyFetching.addAll(idsToFetch)
                    Log.d(TAG, "New empty tabs to fetch: ${idsToFetch.size}. Total pending: ${currentlyFetching.size}")

                    // Process in chunks to avoid overwhelming the network or database
                    // firestore has a max of 30 disjunctions, multiply this by two for status in [accepted, pending]
                    idsToFetch.chunked(15).forEach { batch ->
                        scope.launch {
                            try {
                                Log.i(TAG, "Fetching batch of ${batch.size} empty tabs.")
                                // one statement per batch, rather than Room's per-tab upsert
                                database.upsertTabs(BackendConnection.downloadTabs(batch))
                            } catch (ex: BackendConnection.NoInternetException) {
                                Log.i(TAG, "Empty tab fetch failed: no internet. Will retry later.", ex)
                            } catch (ex: Exception) {
                                Log.e(TAG, "Exception during empty tab fetch: ${ex.message}", ex)
                            } finally {
                                // Remove this batch from the set after attempting to fetch
                                currentlyFetching.removeAll(batch.toSet())
                            }
                        }
                    }
                }
            }
            .launchIn(scope)
    }

    companion object {
        /**
         * Below this much free space, the database can't reliably be opened
         */
        private const val MIN_FREE_STORAGE_BYTES = 1024L * 1024L
    }
}

