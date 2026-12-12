@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.playlist.BrokenLinkedListException
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.TabMembership
import com.gbros.tabslite.data.playlist.PlaylistFileExportType
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.playlist.SelfContainedPlaylist
import com.gbros.tabslite.data.sync.PlaylistSharing
import com.gbros.tabslite.data.sync.PlaylistSyncer
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.sync.withWriteTimeout
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.data.tab.TabWithTranspose
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Clock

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
    private val account: AccountRepository,
    /**
     * Where synced and shared playlists are kept on the server
     */
    remotePlaylists: RemotePlaylistStore,
    /**
     * Where background work (sync, downloads, repairs) runs
     */
    private val scope: CoroutineScope,
    /**
     * The time invites are made and checked by
     */
    clock: Clock = Clock.System,
) {
    private val dataAccess = database.dataAccess()
    private val sharing = PlaylistSharing(dataAccess, account, remotePlaylists, backend, scope, clock)
    private val syncer = PlaylistSyncer(dataAccess, account, remotePlaylists, scope)

    //#region background work

    /**
     * Start the playlists' background work: syncing with the signed in account, watching which
     * playlists it shares, refreshing Popular, and downloading playlist tabs that haven't been
     * downloaded yet. Call once.
     *
     * @param sync Whether to sync with the signed in account. Off while the device storage is full,
     * since the playlists are then an in-memory copy whose changes are lost.
     */
    fun start(sync: Boolean = true) {
        startAccountWork(sync)
        scope.launch { refreshTopTabs() }
        downloadMissingTabsInBackground()
    }

    /**
     * The part of [start] that follows the signed in account: syncing with it (if [sync]) and
     * watching which playlists it shares. Safe to call more than once.
     */
    fun startAccountWork(sync: Boolean = true) {
        if (sync) syncer.start()
        sharing.start()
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
            AppLog.i(TAG, "Initial top tabs fetched successfully.")
        } catch (ex: TabsBackend.NoInternetException) {
            AppLog.i(TAG, "Initial top tabs fetch failed due to no internet connection.", ex)
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Unexpected exception during initial top tabs fetch: ${ex.message}", ex, "playlist.top_tabs")
        }
    }

    /**
     * Whether the device can reach the internet, as the system reports it
     */
    enum class NetworkState {
        /** Connected, as far as the system knows */
        Available,

        /**
         * Connected, but the system blocks this app's network access for now, e.g. while the screen
         * is off (Doze, app standby) or because of Data Saver
         */
        Blocked,

        /** Not connected */
        None,
    }

    /**
     * Where downloading the tabs in playlists that haven't been downloaded yet stands
     *
     * @param fetching Tabs being downloaded right now
     * @param failed Tabs whose last download failed for lack of internet or unexpectedly. They're
     * tried again by [retryMissingTabDownloads].
     * @param unavailable Tabs the server doesn't have or won't return. They aren't tried again
     * until the app restarts.
     * @param waitingForInternet Whether the last download failed for lack of internet
     */
    private data class MissingTabDownloads(
        val fetching: Set<String> = emptySet(),
        val failed: Set<String> = emptySet(),
        val unavailable: Set<String> = emptySet(),
        val waitingForInternet: Boolean = false,
    )

    private val downloads = MutableStateFlow(MissingTabDownloads())
    private val downloadRetries = MutableStateFlow(0)
    private val networkState = MutableStateFlow(NetworkState.Available)
    private val downloaderStarted = AtomicBoolean(false)

    /**
     * Tell the playlists how the device's connection changed, so downloads that failed for lack of
     * internet start again once it's back
     */
    fun onNetworkStateChanged(state: NetworkState) {
        val previous = networkState.getAndUpdate { state }
        AppLog.d(TAG, "Network state changed from $previous to $state")
        if (state == NetworkState.Available && previous != NetworkState.Available) {
            retryMissingTabDownloads()
        }
    }

    /**
     * Try again to download the playlist tabs whose download failed, e.g. when the app comes back
     * to the foreground
     */
    fun retryMissingTabDownloads() {
        automaticRetries.store(0)
        retryFailedDownloads()
    }

    private fun retryFailedDownloads() {
        downloads.update { it.copy(failed = emptySet(), waitingForInternet = false) }
        downloadRetries.update { it + 1 }
    }

    /**
     * How many automatic retries there have been since downloads last worked or were retried for a reason
     */
    private val automaticRetries = AtomicInt(0)
    private val automaticRetryScheduled = AtomicBoolean(false)

    /**
     * After a download fails for lack of internet while the system says the device is connected,
     * try again a few times, waiting longer each time. That happens right after the network comes
     * back, while Firestore is still reconnecting, and on phones that cut off apps in the background
     * without telling them. Otherwise a network change or the app coming to the foreground retries.
     */
    private fun scheduleAutomaticRetry() {
        if (networkState.value != NetworkState.Available) return
        val attempt = automaticRetries.load()
        if (attempt >= AUTOMATIC_RETRY_DELAYS_MS.size) return
        if (!automaticRetryScheduled.compareAndSet(false, true)) return

        scope.launch {
            delay(AUTOMATIC_RETRY_DELAYS_MS[attempt])
            automaticRetries.incrementAndFetch()
            automaticRetryScheduled.store(false)
            if (networkState.value == NetworkState.Available && downloads.value.waitingForInternet) {
                AppLog.i(TAG, "Retrying the playlist tab downloads that failed for lack of internet (attempt ${attempt + 1})")
                retryFailedDownloads()
            }
        }
    }

    /**
     * Watch for tabs that are in a playlist but haven't been downloaded, and download them in
     * batches. Adding a tab to a playlist only needs to insert the entry; this fills in the content.
     * Safe to call more than once; only the first call does anything.
     */
    @OptIn(FlowPreview::class)
    private fun downloadMissingTabsInBackground() {
        if (!downloaderStarted.compareAndSet(false, true)) return

        combine(dataAccess.observeEmptyPlaylistTabIds().distinctUntilChanged(), downloadRetries) { emptyIds, _ -> emptyIds }
            .debounce(500) // batch changes that arrive together
            .onEach { emptyIds ->
                var idsToFetch = emptyList<String>()
                downloads.update { state ->
                    idsToFetch = emptyIds.filter { it !in state.fetching && it !in state.failed && it !in state.unavailable }
                    state.copy(fetching = state.fetching + idsToFetch)
                }
                if (idsToFetch.isEmpty()) return@onEach

                AppLog.d(TAG, "New empty tabs to fetch: ${idsToFetch.size}")
                // firestore allows at most 30 disjunctions, and each tab counts three times (approved, pending, or private)
                idsToFetch.chunked(TabsBackend.MAX_TABS_PER_FETCH).forEach { batch -> scope.launch { downloadTabs(batch) } }
            }
            .launchIn(scope)
    }

    /**
     * Download and store one batch of playlist tabs, recording how it went in [downloads]
     */
    private suspend fun downloadTabs(batch: List<String>) {
        var failed = emptySet<String>()
        var unavailable = emptySet<String>()
        var waitingForInternet: Boolean? = null
        try {
            AppLog.i(TAG, "Fetching batch of ${batch.size} empty tabs.")
            val tabs = backend.fetchTabs(batch)
            // one statement per batch, rather than Room's per-tab upsert
            database.upsertTabs(tabs)
            unavailable = batch.toSet() - tabs.filter { it.content.isNotBlank() }.map { it.tabId }.toSet()
            waitingForInternet = false
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: TabsBackend.NoInternetException) {
            AppLog.i(TAG, "Empty tab fetch failed: no internet. Will retry once the internet is back.", ex)
            failed = batch.toSet()
            waitingForInternet = true
        } catch (ex: NotFoundException) {  // includes UnavailableForLegalReasonsException
            AppLog.w(TAG, "Empty tabs not found: ${ex.message}")
            unavailable = batch.toSet()
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Exception during empty tab fetch: ${ex.message}", ex, "playlist.download_tabs")
            failed = batch.toSet()
        } finally {
            downloads.update { state ->
                state.copy(
                    fetching = state.fetching - batch.toSet(),
                    failed = state.failed + failed,
                    unavailable = state.unavailable + unavailable,
                    waitingForInternet = waitingForInternet ?: state.waitingForInternet,
                )
            }
            when (waitingForInternet) {
                true -> scheduleAutomaticRetry()
                false -> automaticRetries.store(0)
                null -> {}
            }
        }
    }

    //#endregion

    /**
     * Make a change in the app's scope rather than the screen's, so it's saved even if the screen
     * closes right away (deleting a playlist goes back; leaving saves an edited title)
     */
    fun edit(change: suspend PlaylistRepository.() -> Unit) {
        scope.launch {
            // the app's scope has no exception handler, so a failed write (the disk is full, ...)
            // would crash the app
            try {
                change()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't save a playlist change: ${ex.message}", ex, "playlist.edit")
            }
        }
    }

    //#region playlists

    /**
     * A playlist's tabs in order. Entries whose tabs aren't stored yet are left out until they are.
     * If its links are broken, it's shown in the best order that can be recovered and relinked in
     * that order.
     */
    fun observePlaylistTabs(playlistId: Int): Flow<List<PlaylistTab>> = dataAccess.observePlaylistEntries(playlistId).map { unsorted ->
        // every entry is put in order, so entries whose tabs aren't stored don't break the links
        val sorted = try {
            PlaylistEntry.sortLinkedList(unsorted) { it.entry }
        } catch (ex: BrokenLinkedListException) {
            AppLog.w(TAG, "Caught broken linked list sorting playlist $playlistId. Relinking it")
            // relinking changes the entries, so this emits again, sorted
            scope.launch { dataAccess.getOrderedEntriesInPlaylist(playlistId) }
            val byId = unsorted.associateBy { it.entry.entryId }
            ex.orderedEntryIds.distinct().mapNotNull { byId[it] }
        }
        sorted.mapNotNull { row -> row.tab?.let { tab -> PlaylistTab(tab, row.entry) } }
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
     * The ID of the playlist the entry with [entryId] is in, or null if there's no such entry
     */
    suspend fun entryPlaylistId(entryId: Int): Int? = dataAccess.getEntryById(entryId)?.playlistId

    /**
     * Whether the tab with [tabId] is in Favorites, and whether it's in any user playlist
     */
    suspend fun membership(tabId: String): TabMembership = dataAccess.getTabMembership(tabId)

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
        val now = Clock.System.now().toEpochMilliseconds()
        val playlistId = dataAccess.upsert(Playlist(userCreated = true, title = title, description = description, dateCreated = now, dateModified = now)).toInt()
        return dataAccess.getPlaylist(playlistId)
    }

    suspend fun setTitle(playlistId: Int, title: String) = dataAccess.updateTitle(playlistId, title)

    suspend fun setDescription(playlistId: Int, description: String) = dataAccess.updateDescription(playlistId, description)

    suspend fun deletePlaylist(playlistId: Int) = dataAccess.deletePlaylist(playlistId)

    //#endregion

    //#region entries

    /**
     * Add a tab to the end of a playlist. A private tab isn't added to a playlist shared with a
     * link, where anyone with the link could see it; check with [canAdd] first to tell the user.
     * Nothing is added to a playlist that's been deleted meanwhile (sync deletes playlists deleted
     * on another device).
     *
     * @return whether the tab was added
     */
    suspend fun addToPlaylist(playlistId: Int, tabId: String, transpose: Int): Boolean {
        if (isLinkShared(playlistId) && dataAccess.existsWithContent(tabId) && dataAccess.getTabInstance(tabId).isPrivate) {
            AppLog.w(TAG, "Not adding private tab $tabId to playlist $playlistId, which is shared with a link")
            return false
        }
        val added = dataAccess.appendToPlaylist(playlistId, tabId, transpose)
        if (!added && dataAccess.findPlaylist(playlistId) == null) {
            AppLog.w(TAG, "Not adding tab $tabId to playlist $playlistId, which was deleted")
        }
        return added
    }

    /**
     * Whether [tab] can go in the playlist with [playlistId]: private tabs can't go in a playlist
     * shared with a link
     */
    suspend fun canAdd(playlistId: Int, tab: Tab): Boolean = !tab.isPrivate || !isLinkShared(playlistId)

    /**
     * Whether the playlist with [playlistId] is shared with a link
     */
    private suspend fun isLinkShared(playlistId: Int): Boolean = dataAccess.findPlaylist(playlistId)?.let { it.syncId in sharing.shared.value } ?: false

    /**
     * Whether the tab with [tabId] is in one of the user's playlists that's shared with a link, so
     * it can't be made private
     */
    suspend fun isInLinkSharedPlaylist(tabId: String): Boolean = dataAccess.getSyncIdsOfPlaylistsWithTab(tabId).any { it in sharing.shared.value }

    /**
     * Add [songs] to the end of a playlist in the order given, each with the transposition it has
     * where it was picked from. Private tabs are left out of a playlist shared with a link.
     *
     * @return how many were added
     */
    suspend fun addAllToPlaylist(playlistId: Int, songs: List<PlaylistTab>): Int =
        songs.count { song -> addToPlaylist(playlistId, song.tab.tabId, song.entry.transpose) }

    suspend fun addToFavorites(tabId: String, transpose: Int) = addToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, tabId, transpose)

    suspend fun removeFromFavorites(tabId: String) = dataAccess.removeTabFromPlaylist(tabId, Playlist.FAVORITES_PLAYLIST_ID)

    /**
     * Move the entry with [entryId] to just after the entry with [targetEntryId] if [after],
     * otherwise to just before it. Does nothing if it's already there.
     */
    suspend fun moveEntry(entryId: Int, targetEntryId: Int, after: Boolean) = dataAccess.moveEntry(entryId, targetEntryId, after)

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
     * @param waitingForInternet Whether the tabs were added but couldn't be downloaded for lack of
     * internet access. They're downloaded once the internet is back.
     */
    data class ImportResult(val failedPlaylists: Int, val waitingForInternet: Boolean)

    /**
     * Where importing a backup stands
     */
    sealed interface ImportStatus {
        /** No import is running, or the last one's outcome has been shown */
        data object Idle : ImportStatus

        /** Importing, with the progress so far from 0 to 1 */
        data class Running(val progress: Float) : ImportStatus

        /** The import finished */
        data class Finished(val result: ImportResult) : ImportStatus

        /** The import stopped because of an unexpected error */
        data object Failed : ImportStatus
    }

    private val _importStatus = MutableStateFlow<ImportStatus>(ImportStatus.Idle)

    /**
     * Where importing a backup stands. The import runs in the app's scope, so this outlives the
     * screen that started it.
     */
    val importStatus: StateFlow<ImportStatus> = _importStatus.asStateFlow()

    /**
     * Import a backup (see [importBackup]) in the app's scope, so it carries on when the screen that
     * started it closes or the screen turns off. Follow it with [importStatus]. Does nothing if an
     * import is already running.
     */
    fun startImport(playlists: List<SelfContainedPlaylist>) {
        var started = false
        _importStatus.update { status ->
            started = status !is ImportStatus.Running
            if (started) ImportStatus.Running(0f) else status
        }
        if (!started) return

        scope.launch {
            _importStatus.value = try {
                val result = importBackup(playlists) { progress -> _importStatus.value = ImportStatus.Running(progress) }
                // pause at 100% for a moment before the progress goes away
                _importStatus.value = ImportStatus.Running(1f)
                delay(700)
                UsageMetrics.playlistImportFinished(UsageMetrics.Outcome.SUCCESS)
                ImportStatus.Finished(result)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error during playlist import: ${ex.message}", ex, "playlist.import")
                UsageMetrics.playlistImportFinished(UsageMetrics.Outcome.ERROR)
                ImportStatus.Failed
            }
        }
    }

    /**
     * Called once the outcome of the last import has been shown, so it isn't shown again
     */
    fun onImportOutcomeShown() {
        _importStatus.update { if (it is ImportStatus.Finished || it is ImportStatus.Failed) ImportStatus.Idle else it }
    }

    /**
     * Add the playlists from a backup, and wait for their tabs to download. Favorites from the
     * backup are added to Favorites; every other playlist is added as a new playlist.
     *
     * The tabs are downloaded by the background download of playlist tabs. While the system blocks
     * the app's network access (e.g. the screen is off), this waits for it to come back rather than
     * giving up.
     *
     * @param onProgressChange Called with the progress so far, from 0 to 1
     */
    suspend fun importBackup(playlists: List<SelfContainedPlaylist>, onProgressChange: (progress: Float) -> Unit): ImportResult {
        downloadMissingTabsInBackground()  // in case the background work hasn't started

        // at least 1 so a backup of only empty playlists doesn't divide by zero
        val totalEntries = playlists.sumOf { it.entries.size }.coerceAtLeast(1).toFloat()
        var entriesDone = 0
        var failedPlaylists = 0
        val importedTabIds = mutableSetOf<String>()

        for (playlist in playlists) {
            try {
                importedTabIds += import(playlist) { onProgressChange(++entriesDone / totalEntries * ADDING_ENTRIES_PROGRESS) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                failedPlaylists++
                // not the title: the user wrote it
                ErrorReports.unexpected(TAG, "Import of playlist ${playlist.playlistId} failed: ${ex.message}", ex, "playlist.import")
            }
        }

        val waitingForInternet = awaitDownloads(importedTabIds) { progress ->
            onProgressChange(ADDING_ENTRIES_PROGRESS + progress * (1 - ADDING_ENTRIES_PROGRESS))
        }
        if (waitingForInternet) AppLog.i(TAG, "Playlist import completed without internet access.")
        return ImportResult(failedPlaylists, waitingForInternet)
    }

    /**
     * Add one playlist from a backup. Tabs already in Favorites aren't added to it again.
     *
     * @param onEntryAdded Called after each entry is added
     * @return The IDs of the tabs added
     */
    private suspend fun import(playlist: SelfContainedPlaylist, onEntryAdded: () -> Unit): List<String> {
        // backups from before tab IDs had a source prefix only have numbers; those are all UG tabs
        val compatibilityMode = !playlist.entries.any { e -> e.tabId.contains(Regex("[A-Za-z\\-]")) }
        val entries = if (compatibilityMode) playlist.entries.map { it.copy(tabId = "7567-${it.tabId}") } else playlist.entries

        val (targetPlaylistId, entriesToImport) = if (playlist.playlistId == Playlist.FAVORITES_PLAYLIST_ID) {
            val currentFavorites = dataAccess.getAllEntriesInPlaylist(Playlist.FAVORITES_PLAYLIST_ID).map { it.tabId }.toSet()
            Playlist.FAVORITES_PLAYLIST_ID to entries.filter { it.tabId !in currentFavorites }
        } else {
            val now = Clock.System.now().toEpochMilliseconds()
            val newPlaylistId = dataAccess.upsert(
                Playlist(userCreated = playlist.userCreated, title = playlist.title, dateCreated = now, dateModified = now, description = playlist.description)
            ).toInt()
            newPlaylistId to entries
        }

        entriesToImport.forEach { entry ->
            addToPlaylist(targetPlaylistId, entry.tabId, entry.transpose)
            onEntryAdded()
        }
        return entriesToImport.map { it.tabId }
    }

    /**
     * Wait until the background download has downloaded [tabIds], or can't for now
     *
     * @param onProgressChange Called with the share of [tabIds] downloaded so far, from 0 to 1
     * @return Whether some of them couldn't be downloaded because the device isn't connected to the
     * internet
     */
    private suspend fun awaitDownloads(tabIds: Set<String>, onProgressChange: (progress: Float) -> Unit): Boolean {
        var tabsToDownload: Int? = null
        return combine(dataAccess.observeEmptyPlaylistTabIds(), downloads, networkState) { emptyIds, state, network ->
            val remaining = emptyIds.filter { it in tabIds && it !in state.unavailable }
            val total = tabsToDownload ?: remaining.size.coerceAtLeast(1).also { tabsToDownload = it }
            onProgressChange((1f - remaining.size.toFloat() / total).coerceIn(0f, 1f))

            when {
                remaining.isEmpty() -> false
                // still downloading, or not started yet
                remaining.any { it !in state.failed } -> null
                // the system blocks the app's network access (e.g. the screen is off), or says the
                // device is connected: they're downloaded again once the network is back
                state.waitingForInternet && network != NetworkState.None -> null
                // failed unexpectedly, or not connected. They're tried again later.
                else -> state.waitingForInternet
            }
        }.filterNotNull().first()
    }

    //#endregion

    //#region sharing

    /**
     * The sync IDs of the playlists the signed in account shares with a link
     */
    val sharedSyncIds: Flow<Set<String>> = sharing.shared

    /**
     * The link a playlist is shared at, or null if it isn't shared
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeShareLink(playlistId: Int): Flow<String?> = dataAccess.observePlaylist(playlistId)
        .map { playlist -> playlist?.syncId }
        .distinctUntilChanged()
        .flatMapLatest { syncId ->
            if (syncId == null) flowOf(null) else sharing.isShared(syncId).map { shared -> if (shared) SharedPlaylist.link(syncId) else null }
        }

    /**
     * Share a playlist, or get its link if it's already shared. Needs a signed in Pro account.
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
     * A playlist someone shared, with a link or with the signed-in user, or null if there's no such
     * shared playlist (or it was unshared)
     *
     * @throws Exception if it couldn't be loaded
     */
    suspend fun loadShared(shareId: String): SharedPlaylist.Snapshot? = sharing.load(shareId)

    //#endregion

    //#region sharing with people

    /**
     * The sync IDs of the signed in account's playlists that are shared with people
     */
    val sharedWithPeopleSyncIds: Flow<Set<String>> = sharing.members.map { it.keys }.distinctUntilChanged()

    /**
     * The people a playlist is shared with (their uids)
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeMembers(playlistId: Int): Flow<List<String>> = dataAccess.observePlaylist(playlistId)
        .map { playlist -> playlist?.syncId }
        .distinctUntilChanged()
        .flatMapLatest { syncId -> if (syncId == null) flowOf(emptyList()) else sharing.membersOf(syncId) }

    /**
     * A new invite link to a playlist. Needs a signed in Pro account, and a playlist that isn't
     * shared with a link.
     *
     * @throws com.gbros.tabslite.data.sync.SharingException if the playlist can't be shared with people
     */
    suspend fun invite(playlistId: Int): String = sharing.invite(playlistId)

    /**
     * Who a playlist is shared with, with the name each person chose
     */
    suspend fun peopleWithAccess(playlistId: Int): List<SharingRules.Access> = sharing.peopleWithAccess(playlistId)

    /**
     * Stop sharing a playlist with the person with [memberUid]. They're also taken off the
     * account's private tabs in it that they joined through it.
     */
    suspend fun removeMember(playlistId: Int, memberUid: String) {
        val syncId = dataAccess.getPlaylist(playlistId).syncId
        sharing.removeMember(syncId, memberUid)

        val uid = account.signedInUid.value ?: return
        val ownPrivateTabIds = dataAccess.getTabsInPlaylist(playlistId).filter { it.isPrivate && it.isWrittenBy(uid) }.map { it.tabId }
        // what the server has now, since people join the tabs from their own devices
        val readByMember = ownPrivateTabIds.chunked(TabsBackend.MAX_TABS_PER_FETCH).flatMap { chunk ->
            try {
                backend.fetchTabs(chunk)
            } catch (ex: NotFoundException) {
                emptyList()
            }
        }.filter { memberUid in it.readers }
        for (tab in readByMember) {
            if (SharingRules.cameThroughPlaylist(backend.fetchTabAccess(tab.tabId, memberUid), syncId)) {
                withWriteTimeout { backend.removeTabReader(tab.tabId, memberUid) }
                dataAccess.upsert(tab.copy(readers = tab.readers - memberUid))
            }
        }
    }

    /**
     * Join a playlist with the invite [secret] from its link, showing [name] to its owner
     *
     * @throws com.gbros.tabslite.data.sync.SharingException if the invite can't be used
     */
    suspend fun joinShared(shareId: String, secret: String, name: String) = sharing.join(shareId, secret, name)

    /**
     * Whether the signed in user can open the playlist [shareId] already, so needn't join it
     */
    suspend fun hasAccess(shareId: String): Boolean = sharing.hasAccess(shareId)

    /**
     * Join the private tabs in a playlist shared with the signed in user ([SharedPlaylist.Snapshot.isMember])
     * that they can't read yet, one at a time, and store the tabs they can read. Tabs its owner
     * hasn't shared through it can't be joined.
     *
     * @param shareId The playlist's ID
     * @return The IDs of the playlist's tabs the user still can't read
     * @throws TabsBackend.NoInternetException if the server can't be reached
     */
    suspend fun joinTabsOf(shareId: String, playlist: SharedPlaylist.Snapshot): Set<String> {
        val uid = account.signedInUid.value
        val tabIds = playlist.entries.map { it.tabId }.distinct()
        if (uid == null || !playlist.isMember) return emptySet()

        // stored tabs the user can read don't need downloading again
        val readable = tabIds.chunked(500)
            .flatMap { chunk -> dataAccess.getTabs(chunk) }
            .filter { it.content.isNotBlank() && (!it.isPrivate || uid in it.readers) }
            .mapTo(mutableSetOf()) { it.tabId }
        (tabIds - readable).chunked(TabsBackend.MAX_TABS_PER_FETCH).forEach { chunk ->
            val fetched = try {
                backend.fetchTabs(chunk)
            } catch (ex: NotFoundException) {
                emptyList()
            }
            database.upsertTabs(fetched)
            fetched.filter { it.content.isNotBlank() }.mapTo(readable) { it.tabId }
        }

        // private tabs have Firestore IDs; tabs from ultimate-guitar.com that didn't load were taken down
        val toJoin = SharingRules.tabsToJoin(tabIds, readable).filter { !it.startsWith(UG_TAB_ID_PREFIX) }
        if (toJoin.isEmpty()) return (tabIds - readable).toSet()

        val name = sharing.nameIn(shareId)
            ?: SharingRules.suggestedName(account.currentUser.value?.displayName).ifEmpty { DEFAULT_MEMBER_NAME }
        val joined = mutableSetOf<String>()
        for (tabId in toJoin) {
            try {
                withWriteTimeout { backend.joinTab(tabId, uid, SharingRules.accessDocument(uid, name, SharingRules.Via.Playlist(shareId))) }
                dataAccess.upsert(backend.fetchTab(tabId))
                joined += tabId
            } catch (ex: AccessDeniedException) {
                // not the owner's, or not shared through this playlist (yet)
                AppLog.i(TAG, "Couldn't join tab $tabId through playlist $shareId")
            } catch (ex: NotFoundException) {
                AppLog.i(TAG, "Tab $tabId in playlist $shareId isn't readable after joining")
            }
        }
        onTabsJoined(joined)
        return (tabIds - readable - joined).toSet()
    }

    /**
     * Download the joined tabs that are in the user's playlists, which may have been marked
     * unavailable when they couldn't be read
     */
    private fun onTabsJoined(tabIds: Set<String>) {
        if (tabIds.isEmpty()) return
        downloads.update { it.copy(unavailable = it.unavailable - tabIds) }
        downloadRetries.update { it + 1 }
    }

    /**
     * Save a shared playlist as a new playlist of the user's own
     *
     * @return the new playlist's ID
     */
    suspend fun saveCopy(shared: SharedPlaylist.Snapshot): Int {
        val now = Clock.System.now().toEpochMilliseconds()
        val playlistId = dataAccess.upsert(
            Playlist(userCreated = true, title = shared.title, dateCreated = now, dateModified = now, description = shared.description)
        ).toInt()
        for (entry in shared.entries) {
            addToPlaylist(playlistId, entry.tabId, entry.transpose)
        }
        return playlistId
    }

    //#endregion

    companion object {
        /**
         * The start of the IDs of tabs from ultimate-guitar.com
         */
        private const val UG_TAB_ID_PREFIX = "7567-"

        /**
         * The name shown to the author of a private tab joined through a playlist, when the member
         * has no name on record
         */
        private const val DEFAULT_MEMBER_NAME = "Playlist member"

        /**
         * The share of an import's progress taken by adding the entries; downloading their tabs is
         * the rest
         */
        private const val ADDING_ENTRIES_PROGRESS = 0.4f

        /**
         * How long to wait before each automatic retry of downloads that failed for lack of internet
         * while the device was connected (see [scheduleAutomaticRetry])
         */
        private val AUTOMATIC_RETRY_DELAYS_MS = listOf(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L)
    }
}
