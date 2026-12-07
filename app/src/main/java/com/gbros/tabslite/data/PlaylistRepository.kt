package com.gbros.tabslite.data

import android.content.res.Resources.NotFoundException
import android.util.Log
import androidx.lifecycle.asFlow
import com.gbros.tabslite.data.playlist.BrokenLinkedListException
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistFileExportType
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.playlist.SelfContainedPlaylist
import com.gbros.tabslite.data.sync.PlaylistSharing
import com.gbros.tabslite.data.sync.PlaylistSyncer
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.data.tab.TabWithTranspose
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.Collections

/**
 * Favorites, Popular and the user's playlists: their entries and order, backups, sharing, and
 * syncing them with a Tabs Lite Pro account. Entries are a doubly linked list
 * ([PlaylistEntry.nextEntryId] / [PlaylistEntry.prevEntryId]); every change here keeps both links.
 *
 * Adding a tab to a playlist only stores the entry; the tab's content is downloaded in the
 * background (see [start]).
 */
class PlaylistRepository(
    private val database: AppDatabase,
    private val backend: TabsBackend,
    account: AccountRepository,
    /**
     * Where background work (sync, downloads, repairs) runs
     */
    private val scope: CoroutineScope,
) {
    private val dataAccess = database.dataAccess()
    private val sharing = PlaylistSharing(dataAccess, account, scope)
    private val syncer = PlaylistSyncer(dataAccess, account, sharing, scope)

    //#region background work

    /**
     * Start the playlists' background work: syncing with the signed in account, keeping shared
     * playlists up to date, refreshing Popular, and downloading playlist tabs that haven't been
     * downloaded yet. Call once.
     */
    fun start() {
        syncer.start()
        sharing.start()
        scope.launch { refreshTopTabs() }
        downloadMissingTabsInBackground()
    }

    /**
     * Replace the Popular playlist with the current most popular tabs
     */
    private suspend fun refreshTopTabs() {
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
    private fun downloadMissingTabsInBackground() {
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
                    scope.launch {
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
            .launchIn(scope)
    }

    //#endregion

    /**
     * Make a change in the app's scope rather than the screen's, so it's saved even if the screen
     * closes right away (deleting a playlist goes back; leaving saves an edited title)
     */
    fun edit(change: suspend PlaylistRepository.() -> Unit) {
        scope.launch { change() }
    }

    //#region playlists

    /**
     * A playlist's tabs in order. If its links are broken, it's shown in the best order that can be
     * recovered and relinked in that order.
     */
    fun observePlaylistTabs(playlistId: Int): Flow<List<PlaylistTab>> = dataAccess.getPlaylistTabs(playlistId).map { unsorted ->
        try {
            PlaylistEntry.sortLinkedList(unsorted) { it.entry }
        } catch (ex: BrokenLinkedListException) {
            Log.w(TAG, "Caught broken linked list sorting playlist $playlistId. Relinking it")
            // relinking changes the entries, so this emits again, sorted
            scope.launch { dataAccess.getOrderedEntriesInPlaylist(playlistId) }
            val byId = unsorted.associateBy { it.entry.entryId }
            ex.orderedEntryIds.distinct().mapNotNull { byId[it] }
        }
    }

    /**
     * The user's playlists (not Favorites or Popular)
     */
    fun observePlaylists(): Flow<List<Playlist>> = dataAccess.observePlaylists()

    /**
     * A playlist, or null once it's deleted
     */
    fun observePlaylist(playlistId: Int): Flow<Playlist?> = dataAccess.observePlaylist(playlistId)

    /**
     * The playlist entry with [entryId] and its tab; null until the tab is stored
     */
    fun observeEntry(entryId: Int): Flow<PlaylistTab?> = dataAccess.observePlaylistTab(entryId)

    /**
     * The ID of the tab in the playlist entry with [entryId], or null if there's no such entry
     */
    suspend fun entryTabId(entryId: Int): String? = dataAccess.getEntryById(entryId)?.tabId

    /**
     * The stored tab with [tabId], with the transposition saved with it in Favorites (null if it
     * isn't a favorite); null until the tab is stored
     */
    fun observeTabWithFavoriteTranspose(tabId: String): Flow<TabWithTranspose?> = dataAccess.observeTabWithFavoriteTranspose(tabId)

    fun observeIsFavorite(tabId: String): Flow<Boolean> = dataAccess.observeTabIsFavorite(tabId)

    /**
     * Whether the tab in the playlist entry with [entryId] is in Favorites
     */
    fun observeEntryIsFavorite(entryId: Int): Flow<Boolean> = dataAccess.observeEntryIsFavorite(entryId)

    /**
     * Create an empty playlist
     *
     * @return the new playlist
     */
    suspend fun createPlaylist(title: String, description: String): Playlist {
        val now = System.currentTimeMillis()
        val playlistId = dataAccess.upsert(Playlist(userCreated = true, title = title, description = description, dateCreated = now, dateModified = now)).toInt()
        return dataAccess.getPlaylist(playlistId)
    }

    suspend fun setTitle(playlistId: Int, title: String) = dataAccess.updateTitle(playlistId, title)

    suspend fun setDescription(playlistId: Int, description: String) = dataAccess.updateDescription(playlistId, description)

    suspend fun deletePlaylist(playlistId: Int) = dataAccess.deletePlaylist(playlistId)

    //#endregion

    //#region entries

    /**
     * Add a tab to the end of a playlist
     */
    suspend fun addToPlaylist(playlistId: Int, tabId: String, transpose: Int) = dataAccess.appendToPlaylist(playlistId, tabId, transpose)

    suspend fun addToFavorites(tabId: String, transpose: Int) = addToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, tabId, transpose)

    suspend fun removeFromFavorites(tabId: String) = dataAccess.deleteTabFromPlaylist(tabId, Playlist.FAVORITES_PLAYLIST_ID)

    /**
     * Move [entry] to just after [target] if [after], otherwise to just before it
     */
    suspend fun moveEntry(entry: PlaylistEntry, target: PlaylistEntry, after: Boolean) {
        if (after) {
            dataAccess.moveEntry(entry.prevEntryId, entry.nextEntryId, entry.entryId, destPrv = target.entryId, destNxt = target.nextEntryId)
        } else {
            dataAccess.moveEntry(entry.prevEntryId, entry.nextEntryId, entry.entryId, destPrv = target.prevEntryId, destNxt = target.entryId)
        }
    }

    suspend fun removeEntry(entry: PlaylistEntry) = dataAccess.removeEntryFromPlaylist(entry)

    /**
     * Save how a tab is transposed: on the playlist entry it was opened from ([entryId]), or else
     * on its Favorites entry. A tab in neither keeps no transposition.
     */
    suspend fun saveTranspose(entryId: Int?, tabId: String, transpose: Int) {
        if (entryId != null) {
            dataAccess.updateEntryTransposition(entryId, transpose)
        } else {
            dataAccess.updateFavoriteTabTransposition(tabId, transpose)
        }
    }

    //#endregion

    //#region backups

    /**
     * Every playlist except Popular (Favorites included), as the contents of a backup file
     */
    suspend fun exportBackup(): String {
        val favorites = Playlist(playlistId = Playlist.FAVORITES_PLAYLIST_ID, userCreated = false, title = "Favorites", dateCreated = 0, dateModified = 0, description = "")
        val playlists = (listOf(favorites) + dataAccess.getPlaylists()).map { playlist ->
            val entries = dataAccess.getOrderedEntriesInPlaylist(playlist.playlistId).map { SelfContainedPlaylist.Entry(it.tabId, it.transpose) }
            SelfContainedPlaylist(playlist, entries)
        }
        return Json.encodeToString(PlaylistFileExportType(playlists = playlists))
    }

    /**
     * How importing a backup went
     *
     * @param failedPlaylists How many playlists in the backup couldn't be imported
     * @param waitingForInternet Whether the tabs were added but couldn't be downloaded for lack of internet access
     */
    data class ImportResult(val failedPlaylists: Int, val waitingForInternet: Boolean)

    /**
     * Add the playlists from a backup, and download their tabs. Favorites from the backup are added
     * to Favorites; every other playlist is added as a new playlist.
     *
     * @param onProgressChange Called with the progress so far, from 0 to 1
     */
    suspend fun importBackup(playlists: List<SelfContainedPlaylist>, onProgressChange: (progress: Float) -> Unit): ImportResult {
        // at least 1 so a backup of only empty playlists doesn't divide by zero
        val totalEntries = playlists.sumOf { it.entries.size }.coerceAtLeast(1).toFloat()
        var progressBeforeThisPlaylist = 0f
        var failedPlaylists = 0
        var waitingForInternet = false

        for (playlist in playlists) {
            val shareOfProgress = playlist.entries.size / totalEntries
            try {
                import(playlist) { progress -> onProgressChange(progressBeforeThisPlaylist + progress * shareOfProgress) }
            } catch (_: TabsBackend.NoInternetException) {
                // the entries are saved; their tabs are downloaded once the app is next started with internet access
                waitingForInternet = true
                Log.i(TAG, "Import of playlist ${playlist.title} (id: ${playlist.playlistId}) completed without internet access.")
            } catch (ex: Exception) {
                failedPlaylists++
                Log.e(TAG, "Import of playlist ${playlist.title} (id: ${playlist.playlistId}) failed: ${ex.message}", ex)
            }
            progressBeforeThisPlaylist += shareOfProgress
        }
        return ImportResult(failedPlaylists, waitingForInternet)
    }

    /**
     * Add one playlist from a backup. Tabs already in Favorites aren't added to it again.
     */
    private suspend fun import(playlist: SelfContainedPlaylist, onProgressChange: (progress: Float) -> Unit) {
        // backups from before tab IDs had a source prefix only have numbers; those are all UG tabs
        val compatibilityMode = !playlist.entries.any { e -> e.tabId.contains(Regex("[A-Za-z\\-]")) }
        val entries = if (compatibilityMode) playlist.entries.map { it.copy(tabId = "7567-${it.tabId}") } else playlist.entries

        val (targetPlaylistId, entriesToImport) = if (playlist.playlistId == Playlist.FAVORITES_PLAYLIST_ID) {
            val currentFavorites = dataAccess.getAllEntriesInPlaylist(Playlist.FAVORITES_PLAYLIST_ID).map { it.tabId }.toSet()
            Playlist.FAVORITES_PLAYLIST_ID to entries.filter { it.tabId !in currentFavorites }
        } else {
            val now = System.currentTimeMillis()
            val newPlaylistId = dataAccess.upsert(
                Playlist(userCreated = playlist.userCreated, title = playlist.title, dateCreated = now, dateModified = now, description = playlist.description)
            ).toInt()
            newPlaylistId to entries
        }

        // adding the entries is the first 40% of the progress, downloading their tabs the rest
        entriesToImport.forEachIndexed { index, entry ->
            onProgressChange((index + 1) / entriesToImport.size.toFloat() * 0.4f)
            addToPlaylist(targetPlaylistId, entry.tabId, entry.transpose)
        }
        downloadMissingTabs(targetPlaylistId) { progress -> onProgressChange(0.4f + progress * 0.6f) }
    }

    /**
     * Download the tabs in a playlist whose content hasn't been downloaded yet, one at a time. Stops
     * at the first tab that fails for lack of internet; other failures skip that tab.
     */
    private suspend fun downloadMissingTabs(playlistId: Int, onProgressChange: (progress: Float) -> Unit) {
        val emptyTabs = dataAccess.getEmptyPlaylistTabIds(playlistId)
        Log.d(TAG, "Found ${emptyTabs.size} empty tabs in playlist $playlistId to fetch")
        emptyTabs.forEachIndexed { index, tabId ->
            try {
                onProgressChange((index + 1) / emptyTabs.size.toFloat())
                dataAccess.upsert(backend.fetchTab(tabId))
            } catch (ex: TabsBackend.NoInternetException) {
                Log.i(TAG, "Not connected to the internet during empty tab fetch for tab $tabId for playlist $playlistId: ${ex.message}. Skipping the rest of the tabs in this playlist.")
                throw ex  // exit the fetch if we're not connected to the internet
            } catch (ex: TabsBackend.UnavailableForLegalReasonsException) { // must be before catch for NotFoundException since this is a type of NotFoundException
                Log.i(TAG, "Tab $tabId unavailable for legal reasons.")
            } catch (ex: NotFoundException) {
                Log.e(TAG, "Tab NOT FOUND during fetch of empty tab $tabId for playlist $playlistId")
            } catch (ex: Exception) {
                Log.w(TAG, "Fetch of empty tab $tabId for playlist $playlistId failed: ${ex.message}", ex)
            }
        }
        onProgressChange(1f)
        Log.i(TAG, "Done fetching ${emptyTabs.size} empty tabs")
    }

    //#endregion

    //#region sharing

    /**
     * The sync IDs of the playlists the signed in account shares with a link
     */
    val sharedSyncIds: Flow<Set<String>> = sharing.published.map { shares -> shares.map { it.syncId }.toSet() }

    /**
     * The link a playlist is shared at, or null if it isn't shared
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeShareLink(playlistId: Int): Flow<String?> = dataAccess.observePlaylist(playlistId)
        .map { playlist -> playlist?.syncId }
        .distinctUntilChanged()
        .flatMapLatest { syncId -> if (syncId == null) flowOf(null) else sharing.shareIdFor(syncId) }
        .map { shareId -> shareId?.let(SharedPlaylist::link) }

    /**
     * Publish a playlist, or get its link if it's already shared. Needs a signed in Pro account.
     *
     * @return the link to the shared playlist
     * @throws com.gbros.tabslite.data.sync.ShareException if it couldn't be shared
     */
    suspend fun share(playlistId: Int): String = sharing.share(playlistId)

    /**
     * Stop sharing a playlist, so its link stops working
     *
     * @throws com.gbros.tabslite.data.sync.ShareException if it couldn't be unshared
     */
    suspend fun stopSharing(playlistId: Int) = sharing.stopSharing(dataAccess.getPlaylist(playlistId).syncId)

    /**
     * A playlist someone shared, or null if there's no such shared playlist (or it was unshared)
     *
     * @throws Exception if it couldn't be loaded
     */
    suspend fun loadShared(shareId: String): SharedPlaylist.Snapshot? = sharing.load(shareId)

    /**
     * Save a shared playlist as a new playlist of the user's own
     *
     * @return the new playlist's ID
     */
    suspend fun saveCopy(shared: SharedPlaylist.Snapshot): Int {
        val now = System.currentTimeMillis()
        val playlistId = dataAccess.upsert(
            Playlist(userCreated = true, title = shared.title, dateCreated = now, dateModified = now, description = shared.description)
        ).toInt()
        for (entry in shared.entries) {
            addToPlaylist(playlistId, entry.tabId, entry.transpose)
        }
        return playlistId
    }

    //#endregion
}
