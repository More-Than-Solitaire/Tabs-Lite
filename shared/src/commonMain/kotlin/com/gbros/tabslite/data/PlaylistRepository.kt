
package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.search.SavedSearchBackup
import com.gbros.tabslite.data.search.SavedSearchRepository
import com.gbros.tabslite.data.tag.TagBackup
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.playlist.BrokenLinkedListException
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.TabMembership
import com.gbros.tabslite.data.playlist.PlaylistFileExportType
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.playlist.SavedTab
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.time.Clock

/** Entries are a doubly linked list; every change here keeps both links. */
class PlaylistRepository(
    /** Where playlists and their tabs are stored */
    private val database: AppDatabase,
    /** Fetches Popular and tabs, and adds and removes the readers of private tabs */
    private val backend: TabsBackend,
    /** The signed in account, which playlists sync with and are shared from */
    private val account: AccountRepository,
    remotePlaylists: RemotePlaylistStore,
    /** Writes and restores the settings in backups */
    private val settingsBackup: SettingsBackup,
    /** The user's tags, which backups have too */
    private val tags: TagRepository,
    /** The searches the user saved, which backups have too */
    private val savedSearches: SavedSearchRepository,
    /** Where background work, [edit]s and imports run */
    private val scope: CoroutineScope,
    clock: Clock = Clock.System,
) {
    /** [database]'s DAO */
    private val dataAccess = database.dataAccess()
    /** Shares playlists with a link and with people */
    private val sharing = PlaylistSharing(dataAccess, account, remotePlaylists, backend.sharing, scope, clock)
    /** Syncs playlists with the signed in account */
    private val syncer = PlaylistSyncer(dataAccess, account, remotePlaylists, scope)

    /**
     * Call once. [sync] is off while the device storage is full, since the playlists are then an
     * in-memory copy whose changes are lost.
     */
    fun start(sync: Boolean = true) {
        startAccountWork(sync)
        scope.launch { refreshTopTabs() }
        downloader.start()
    }

    /** Safe to call more than once */
    fun startAccountWork(sync: Boolean = true) {
        if (sync) syncer.start()
        sharing.start()
    }

    /** The Popular list, of which only the first page is a stored playlist */
    val popular = PagedSongs(database, backend::fetchTopTabs, storedFirstPage = observePlaylistTabs(Playlist.TOP_TABS_PLAYLIST_ID))

    /** The songs last submitted to Tabs Lite, which Popular can show instead; not stored, and empty until they're loaded */
    val newlyAdded = PagedSongs(database, backend::fetchNewlyAddedTabs, storedFirstPage = null, firstEntryId = Int.MIN_VALUE / 2)

    /** Replaces Popular with the current most popular tabs; an empty or failed fetch leaves it as it is */
    suspend fun refreshTopTabs() {
        try {
            popular.refresh()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: TabsBackend.NoInternetException) {
            AppLog.i(TAG, "Top tabs fetch failed due to no internet connection.", ex)
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Unexpected exception during top tabs fetch: ${ex.message}", ex, "playlist.top_tabs")
        }
    }

    /** Whether the device can reach the internet, as the system reports it */
    enum class NetworkState {
        Available,

        /**
         * Connected, but the system blocks this app's network access for now, e.g. while the screen
         * is off (Doze, app standby) or because of Data Saver
         */
        Blocked,
        None,
    }

    /** Downloads the playlists' tabs that haven't been downloaded */
    private val downloader = MissingTabDownloader(database, backend, scope)

    /** Records how the device's connection changed; when it comes back, failed tab downloads are tried again */
    fun onNetworkStateChanged(state: NetworkState) = downloader.onNetworkStateChanged(state)

    /** Returns once the app can use the network again after it couldn't; never on iOS, which doesn't report the connection */
    suspend fun awaitReconnected() = downloader.awaitReconnected()

    /** Tries again to download the playlist tabs whose download failed */
    fun retryMissingTabDownloads() = downloader.retry()

    /**
     * In the app's scope rather than the screen's, so it's saved even if the screen closes right away
     * (deleting a playlist goes back; leaving saves an edited title)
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

    /**
     * Entries whose tabs aren't stored yet are left out until they are. If its links are broken,
     * it's shown in the best order that can be recovered and relinked in that order.
     */
    fun observePlaylistTabs(playlistId: Int): Flow<List<PlaylistTab>> = dataAccess.observePlaylistEntries(playlistId).map { unsorted ->
        // every entry is put in order, so entries whose tabs aren't stored don't break the links
        val sorted = try {
            PlaylistEntry.sortLinkedList(unsorted) { it.entry }
        } catch (ex: BrokenLinkedListException) {
            AppLog.w(TAG, "Caught broken linked list sorting playlist $playlistId. Relinking it")
            // relinking changes the entries, so this emits again, sorted
            scope.launch { dataAccess.repairLinks(playlistId) }
            val byId = unsorted.associateBy { it.entry.entryId }
            ex.orderedEntryIds.distinct().mapNotNull { byId[it] }
        }
        sorted.mapNotNull { row -> row.tab?.let { tab -> PlaylistTab(tab, row.entry) } }
    }

    /** Not Favorites or Popular */
    fun observePlaylists(): Flow<List<Playlist>> = dataAccess.observePlaylists()

    /** Null once it's deleted */
    fun observePlaylist(playlistId: Int): Flow<Playlist?> = dataAccess.observePlaylist(playlistId)

    /** Null until the tab is stored */
    fun observeEntry(entryId: Int): Flow<PlaylistTab?> = dataAccess.observePlaylistTab(entryId)

    /** The playlist with [playlistId], or null if there's none */
    suspend fun findPlaylist(playlistId: Int): Playlist? = dataAccess.findPlaylist(playlistId)

    /** The playlist's entries in order, also those whose tabs aren't stored yet */
    suspend fun entriesOf(playlistId: Int): List<PlaylistEntry> = dataAccess.getOrderedEntriesInPlaylist(playlistId)

    /** The ID of the tab in the entry with [entryId], or null if there's no such entry */
    suspend fun entryTabId(entryId: Int): String? = dataAccess.getEntryById(entryId)?.tabId

    /** The ID of the playlist the entry with [entryId] is in, or null if there's no such entry */
    suspend fun entryPlaylistId(entryId: Int): Int? = dataAccess.getEntryById(entryId)?.playlistId

    /** Whether the tab is in Favorites, and whether it's in any user playlist */
    suspend fun membership(tabId: String): TabMembership = dataAccess.getTabMembership(tabId)

    /** The transposition is null if it isn't a favorite; the whole is null until the tab is stored */
    fun observeTabWithFavoriteTranspose(tabId: String): Flow<TabWithTranspose?> = dataAccess.observeTabWithFavoriteTranspose(tabId)

    /** Which of the song's stored tabs are in Favorites or the user's playlists, once for each they're in */
    fun observeSavedTabsOfSong(songId: String): Flow<List<SavedTab>> = dataAccess.observeSavedTabsOfSong(songId)

    /** Whether the tab is in Favorites, as that changes */
    fun observeIsFavorite(tabId: String): Flow<Boolean> = dataAccess.observeTabIsFavorite(tabId)

    /** The IDs of the tabs in Favorites, as they change */
    fun observeFavoriteTabIds(): Flow<Set<String>> = dataAccess.observeFavoriteTabIds().map { it.toSet() }.distinctUntilChanged()

    /** The IDs of the user's own playlists the tab is in, as they change */
    fun observeUserPlaylistIdsOfTab(tabId: String): Flow<Set<Int>> =
        dataAccess.observeUserPlaylistIdsOfTab(tabId).map { it.toSet() }.distinctUntilChanged()

    /** The IDs of the tabs in each of the user's own playlists, by playlist ID (left out if it's empty), as they change */
    fun observeTabsInUserPlaylists(): Flow<Map<Int, Set<String>>> =
        dataAccess.observeTabsInUserPlaylists().map { saved -> saved.groupBy({ it.playlistId }, { it.tabId }).mapValues { it.value.toSet() } }.distinctUntilChanged()

    /** Creates an empty playlist and returns it */
    suspend fun createPlaylist(title: String, description: String): Playlist =
        dataAccess.getPlaylist(insertPlaylist(title, description))

    /** Stores a new, empty playlist and returns its ID */
    private suspend fun insertPlaylist(title: String, description: String, userCreated: Boolean = true): Int =
        dataAccess.upsert(newPlaylist(title, description, userCreated)).toInt()

    /** A new, empty playlist created and modified now, not stored yet */
    private fun newPlaylist(title: String, description: String, userCreated: Boolean = true): Playlist {
        val now = Clock.System.now().toEpochMilliseconds()
        return Playlist(userCreated = userCreated, title = title, description = description, dateCreated = now, dateModified = now)
    }

    /** Renames the playlist */
    suspend fun setTitle(playlistId: Int, title: String) = dataAccess.updateTitle(playlistId, title)

    /** Changes the playlist's description */
    suspend fun setDescription(playlistId: Int, description: String) = dataAccess.updateDescription(playlistId, description)

    /** Deletes a playlist and its entries */
    suspend fun deletePlaylist(playlistId: Int) = dataAccess.deletePlaylist(playlistId)

    /**
     * A private tab isn't added to a playlist shared with a link, where anyone with the link could
     * see it; check with [canAdd] first to tell the user.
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

    /** The ID of the playlist's last entry, the one [addToPlaylist] just added; null if it's empty or doesn't exist */
    suspend fun lastEntryId(playlistId: Int): Int? = dataAccess.getLastEntryInPlaylist(playlistId)?.entryId

    /** Whether [tab] can go in the playlist: private tabs can't go in a playlist shared with a link */
    suspend fun canAdd(playlistId: Int, tab: Tab): Boolean = !tab.isPrivate || !isLinkShared(playlistId)

    /** Whether the playlist is shared with a link */
    private suspend fun isLinkShared(playlistId: Int): Boolean = dataAccess.findPlaylist(playlistId)?.let { it.syncId in sharing.shared.value } ?: false

    /** If so, the tab can't be made private */
    suspend fun isInLinkSharedPlaylist(tabId: String): Boolean = dataAccess.getSyncIdsOfPlaylistsWithTab(tabId).any { it in sharing.shared.value }

    /** Returns how many were added: private tabs are left out of a playlist shared with a link */
    suspend fun addAllToPlaylist(playlistId: Int, songs: List<PlaylistTab>): Int =
        songs.count { song -> addToPlaylist(playlistId, song.tab.tabId, song.entry.transpose) }

    /** What [changePlaylists] did */
    data class PlaylistsChange(
        /** How many of the songs were added to each playlist, by its ID; left out if it was deleted meanwhile */
        val added: Map<Int, Int>,
        /** Whether a private tab was left out of a playlist shared with a link */
        val leftPrivateOut: Boolean,
    ) {
        /** How many times a song was added to a playlist */
        val addedCount: Int get() = added.values.sum()
    }

    /**
     * Adds [songs] (each with its transposition), in that order, to those of the playlists [add] they aren't in yet, and
     * removes every copy of them from the playlists [remove]
     */
    suspend fun changePlaylists(songs: List<Pair<Tab, Int>>, add: List<Playlist>, remove: List<Playlist>): PlaylistsChange {
        for (playlist in remove) {
            for ((tab, _) in songs) dataAccess.removeTabFromPlaylist(tab.tabId, playlist.playlistId)
        }
        val added = mutableMapOf<Int, Int>()
        var leftPrivateOut = false
        for (playlist in add) {
            val playlistId = playlist.playlistId
            if (dataAccess.findPlaylist(playlistId) == null) {
                AppLog.w(TAG, "Not adding ${songs.size} tabs to playlist $playlistId, which was deleted")
                continue
            }
            val (allowed, private) = songs.partition { (tab, _) -> canAdd(playlistId, tab) }
            if (private.isNotEmpty()) leftPrivateOut = true
            added[playlistId] = allowed.count { (tab, transpose) -> dataAccess.appendToPlaylistIfMissing(playlistId, tab.tabId, transpose) }
        }
        return PlaylistsChange(added, leftPrivateOut)
    }

    /** Adds the tab to the end of Favorites, as [addToPlaylist] does; returns whether it was added */
    suspend fun addToFavorites(tabId: String, transpose: Int) = addToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, tabId, transpose)

    /** Removes the tab from Favorites */
    suspend fun removeFromFavorites(tabId: String) = dataAccess.removeTabFromPlaylist(tabId, Playlist.FAVORITES_PLAYLIST_ID)

    /** Moves the entry to just after the entry [targetEntryId] if [after], otherwise to just before it */
    suspend fun moveEntry(entryId: Int, targetEntryId: Int, after: Boolean) = dataAccess.moveEntry(entryId, targetEntryId, after)

    /** Removes [entry] from its playlist, linking its neighbours to each other */
    suspend fun removeEntry(entry: PlaylistEntry) = dataAccess.removeEntryFromPlaylist(entry)

    /** Removes the entries with [entryIds] from their playlists, all or none of them */
    suspend fun removeEntries(entryIds: Collection<Int>) = dataAccess.removeEntries(entryIds)

    /** Saves how a tab is transposed: on the entry [entryId] if given, otherwise on the tab's Favorites entry */
    suspend fun saveTranspose(entryId: Int?, tabId: String, transpose: Int) {
        if (entryId != null) {
            dataAccess.updateEntryTransposition(entryId, transpose)
        } else {
            dataAccess.updateFavoriteTabTransposition(tabId, transpose)
        }
    }

    /** Favorites, the user's playlists (not Popular), tags and saved searches, and the settings if [includeSettings], as the contents of a backup file */
    suspend fun exportBackup(includeSettings: Boolean): String {
        val favorites = Playlist(playlistId = Playlist.FAVORITES_PLAYLIST_ID, userCreated = false, title = DefaultData.FAVORITES_TITLE, dateCreated = 0, dateModified = 0, description = "")
        val playlists = (listOf(favorites) + dataAccess.getPlaylists()).map { playlist ->
            val entries = dataAccess.getOrderedEntriesInPlaylist(playlist.playlistId).map { SelfContainedPlaylist.Entry(it.tabId, it.transpose) }
            SelfContainedPlaylist(playlist, entries)
        }
        return Json.encodeToString(PlaylistFileExportType(playlists = playlists, settings = if (includeSettings) settingsBackup.export() else null, tags = tags.export(), savedSearches = savedSearches.export()))
    }

    /**
     * With [waitingForInternet], the tabs were added and are downloaded once the internet is back. With [settingsNeedPro],
     * some of the backup's settings weren't restored because they need Tabs Lite Pro.
     */
    data class ImportResult(val failedPlaylists: Int, val waitingForInternet: Boolean, val settingsNeedPro: Boolean = false)

    /** Where importing a backup stands */
    sealed interface ImportStatus {
        /** No import is running, or the last one's outcome has been shown */
        data object Idle : ImportStatus

        /** [progress] is from 0 to 1 */
        data class Running(val progress: Float) : ImportStatus
        /** The import finished with [result] */
        data class Finished(val result: ImportResult) : ImportStatus
        /** The import stopped because of an unexpected error */
        data object Failed : ImportStatus
    }

    /** Backs [importStatus] */
    private val _importStatus = MutableStateFlow<ImportStatus>(ImportStatus.Idle)

    /** The import runs in the app's scope, so this outlives the screen that started it */
    val importStatus: StateFlow<ImportStatus> = _importStatus.asStateFlow()

    /**
     * In the app's scope, so it carries on when the screen that started it closes or the screen
     * turns off. Does nothing if an import is already running. Restores [settings] too, unless it's null, and adds [tags] and [searches] to the user's.
     */
    fun startImport(playlists: List<SelfContainedPlaylist>, settings: JsonObject? = null, tags: List<TagBackup> = emptyList(), searches: List<SavedSearchBackup> = emptyList()) {
        var started = false
        _importStatus.update { status ->
            started = status !is ImportStatus.Running
            if (started) ImportStatus.Running(0f) else status
        }
        if (!started) return

        scope.launch {
            _importStatus.value = try {
                // first: the playlists may wait a long time for the network, and the user may change settings meanwhile
                val settingsNeedPro = settings != null && settingsBackup.restore(settings)
                val result = importBackup(playlists, tags, searches) { progress -> _importStatus.value = ImportStatus.Running(progress) }
                    .copy(settingsNeedPro = settingsNeedPro)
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

    /** So the outcome isn't shown again */
    fun onImportOutcomeShown() {
        _importStatus.update { if (it is ImportStatus.Finished || it is ImportStatus.Failed) ImportStatus.Idle else it }
    }

    /**
     * While the system blocks the app's network access (e.g. the screen is off), this waits for it
     * to come back rather than giving up. [onProgressChange] gets 0 to 1.
     */
    suspend fun importBackup(
        playlists: List<SelfContainedPlaylist>, tags: List<TagBackup> = emptyList(), searches: List<SavedSearchBackup> = emptyList(), onProgressChange: (progress: Float) -> Unit,
    ): ImportResult {
        downloader.start() // in case the background work hasn't started

        // at least 1 so a backup of only empty playlists doesn't divide by zero
        val totalEntries = playlists.sumOf { it.entries.size }.coerceAtLeast(1).toFloat()
        var entriesDone = 0
        var failedPlaylists = 0
        val importedTabIds = this.tags.import(tags).toMutableSet()
        savedSearches.import(searches)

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

        val waitingForInternet = downloader.await(importedTabIds) { progress ->
            onProgressChange(ADDING_ENTRIES_PROGRESS + progress * (1 - ADDING_ENTRIES_PROGRESS))
        }
        if (waitingForInternet) AppLog.i(TAG, "Playlist import completed without internet access.")
        return ImportResult(failedPlaylists, waitingForInternet)
    }

    /** Tabs already in Favorites aren't added to it again. Returns the IDs of the tabs added. */
    private suspend fun import(playlist: SelfContainedPlaylist, onEntryAdded: () -> Unit): List<String> {
        // backups from before tab IDs had a source prefix only have numbers; those are all UG tabs
        val compatibilityMode = playlist.entries.none { entry -> entry.tabId.contains(LETTER_OR_DASH) }
        val entries = if (compatibilityMode) playlist.entries.map { it.copy(tabId = Tab.UG_ID_PREFIX + it.tabId) } else playlist.entries

        val (targetPlaylistId, entriesToImport) = if (playlist.playlistId == Playlist.FAVORITES_PLAYLIST_ID) {
            val currentFavorites = dataAccess.getAllEntriesInPlaylist(Playlist.FAVORITES_PLAYLIST_ID).map { it.tabId }.toSet()
            Playlist.FAVORITES_PLAYLIST_ID to entries.filter { it.tabId !in currentFavorites }
        } else {
            insertPlaylist(playlist.title, playlist.description, playlist.userCreated) to entries
        }

        entriesToImport.forEach { entry ->
            addToPlaylist(targetPlaylistId, entry.tabId, entry.transpose)
            onEntryAdded()
        }
        return entriesToImport.map { it.tabId }
    }

    /** The sync IDs of the playlists the signed in account shares with a link; empty when signed out or without Pro */
    val sharedSyncIds: Flow<Set<String>> = whileSharing(sharing.shared, emptySet())

    /** [shared] with Pro, or [none] without it: the server pauses sharing until the account has Pro again */
    private fun <T> whileSharing(shared: Flow<T>, none: T): Flow<T> =
        combine(shared, account.isSharingOn) { value, isOn -> if (isOn) value else none }.distinctUntilChanged()

    /** The link the playlist is shared at, or null if it isn't shared with a link or the account has no Pro */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeShareLink(playlistId: Int): Flow<String?> = dataAccess.observePlaylist(playlistId)
        .map { playlist -> playlist?.syncId }
        .distinctUntilChanged()
        .flatMapLatest { syncId ->
            if (syncId == null) flowOf(null)
            else whileSharing(sharing.isShared(syncId).map { shared -> if (shared) SharedPlaylist.link(syncId) else null }, null)
        }

    /**
     * Gets its link if it's already shared. Needs a signed in Pro account.
     * @throws com.gbros.tabslite.data.sync.SharingException if the playlist can't be shared with a link
     */
    suspend fun share(playlistId: Int): String = sharing.share(playlistId)

    /** @throws com.gbros.tabslite.data.sync.WriteQueuedException if the server didn't answer in time; sharing stops once it does */
    suspend fun stopSharing(playlistId: Int) = sharing.stopSharing(dataAccess.getPlaylist(playlistId).syncId)

    /**
     * Null if there's no such shared playlist (or it was unshared).
     * @throws Exception if it couldn't be loaded
     */
    suspend fun loadShared(shareId: String): SharedPlaylist.Snapshot? = sharing.load(shareId)

    /** The sync IDs of the signed in account's playlists that are shared with people; empty without Pro */
    val sharedWithPeopleSyncIds: Flow<Set<String>> = whileSharing(sharing.members.map { it.keys }, emptySet())

    /** Their uids; empty without Pro */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeMembers(playlistId: Int): Flow<List<String>> = dataAccess.observePlaylist(playlistId)
        .map { playlist -> playlist?.syncId }
        .distinctUntilChanged()
        .flatMapLatest { syncId -> if (syncId == null) flowOf(emptyList()) else whileSharing(sharing.membersOf(syncId), emptyList()) }

    /**
     * Needs a signed in Pro account, and a playlist that isn't shared with a link.
     * @throws com.gbros.tabslite.data.sync.SharingException if the playlist can't be shared with people
     */
    suspend fun invite(playlistId: Int): String = sharing.invite(playlistId)

    /** Who the playlist is shared with, by the name each joined under where known; empty when signed out */
    suspend fun peopleWithAccess(playlistId: Int): List<SharingRules.Access> = sharing.peopleWithAccess(playlistId)

    /** Invite links that still work could let someone removed come back */
    suspend fun hasLiveInvites(playlistId: Int): Boolean = sharing.hasLiveInvites(dataAccess.getPlaylist(playlistId).syncId)

    /** Cancels the playlist's invite links that still work; people who joined stay */
    suspend fun cancelInviteLinks(playlistId: Int) = sharing.cancelInviteLinks(dataAccess.getPlaylist(playlistId).syncId)

    /**
     * They're also taken off the account's private and pending tabs they joined through it, first, so a
     * failure partway can be tried again; the tabs are checked again after, in case they joined one in between.
     */
    suspend fun removeMember(playlistId: Int, memberUid: String) {
        val syncId = dataAccess.getPlaylist(playlistId).syncId
        val uid = account.signedInUid.value
        if (uid != null) removeFromTabsSharedThrough(playlistId, syncId, uid, memberUid)
        sharing.removeMember(syncId, memberUid)
        if (uid != null) removeFromTabsSharedThrough(playlistId, syncId, uid, memberUid)
    }

    /**
     * A pending tab keeps its readers for when its review is cancelled, so it counts too. A declined one doesn't, though it
     * keeps them as well: the server only lets it change by being submitted again or made private.
     */
    private suspend fun removeFromTabsSharedThrough(playlistId: Int, syncId: String, uid: String, memberUid: String) {
        val inPlaylist = dataAccess.getTabsInPlaylist(playlistId).filter { it.isEditableBy(uid) && it.status != Tab.STATUS_REJECTED }
        val sharedThrough = dataAccess.getOwnEditableTabs(uid).filter { syncId in it.sharedVia }
        val tabIds = (inPlaylist + sharedThrough).map { it.tabId }.distinct()
        // what the server has now, since people join the tabs from their own devices
        val readByMember = tabIds.chunked(TabsBackend.MAX_TABS_PER_FETCH).flatMap { chunk ->
            try {
                backend.fetchTabs(chunk)
            } catch (ex: NotFoundException) {
                emptyList()
            }
        }.filter { it.isEditableBy(uid) && it.status != Tab.STATUS_REJECTED && memberUid in it.readers }
        for (tab in readByMember) {
            if (SharingRules.cameThroughPlaylist(backend.sharing.fetchTabAccess(tab.tabId, memberUid), syncId)) {
                withWriteTimeout { backend.sharing.removeTabReader(tab.tabId, memberUid) }
                dataAccess.upsert(tab.copy(readers = tab.readers - memberUid))
            }
        }
    }

    /** @throws com.gbros.tabslite.data.sync.SharingException if the invite can't be used */
    suspend fun joinShared(shareId: String, secret: String, name: String) = sharing.join(shareId, secret, name)

    /** Whether the signed in user can already open the shared playlist [shareId] */
    suspend fun hasAccess(shareId: String): Boolean = sharing.hasAccess(shareId)

    /**
     * Returns the IDs of the playlist's tabs the user still can't read.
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
        val toJoin = SharingRules.tabsToJoin(tabIds, readable).filter { !it.startsWith(Tab.UG_ID_PREFIX) }
        if (toJoin.isEmpty()) return (tabIds - readable).toSet()

        val name = sharing.nameIn(shareId)
            ?: SharingRules.suggestedName(account.currentUser.value?.displayName).ifEmpty { DEFAULT_MEMBER_NAME }
        val joined = mutableSetOf<String>()
        for (tabId in toJoin) {
            try {
                withWriteTimeout { backend.sharing.joinTab(tabId, uid, SharingRules.accessDocument(uid, name, SharingRules.Via.Playlist(shareId))) }
                dataAccess.upsert(backend.fetchTab(tabId))
                joined += tabId
            } catch (ex: AccessDeniedException) {
                // not the owner's, or not shared through this playlist (yet)
                AppLog.i(TAG, "Couldn't join tab $tabId through playlist $shareId")
            } catch (ex: NotFoundException) {
                AppLog.i(TAG, "Tab $tabId in playlist $shareId isn't readable after joining")
            }
        }
        // the joined tabs that are in the user's playlists may have been marked unavailable
        downloader.retryUnavailable(joined)
        return (tabIds - readable - joined).toSet()
    }

    /** The stored tabs of a shared playlist by ID, without private ones the signed in user can't read; the rest may be missing or lack content */
    suspend fun storedTabsOf(playlist: SharedPlaylist.Snapshot): Map<String, Tab> {
        val uid = account.signedInUid.value
        return playlist.entries.map { it.tabId }.distinct().chunked(500)
            .flatMap { chunk -> dataAccess.getTabs(chunk) }
            .filter { !it.isPrivate || uid in it.readers }
            .associateBy { it.tabId }
    }

    /**
     * Downloads and stores the tabs with [tabIds]; ones the user can't read are skipped.
     * @throws TabsBackend.NoInternetException if the server can't be reached, with what was downloaded until then stored
     */
    suspend fun downloadTabs(tabIds: Collection<String>) = tabIds.distinct().chunked(TabsBackend.MAX_TABS_PER_FETCH).forEach { chunk ->
        val fetched = try {
            backend.fetchTabs(chunk)
        } catch (ex: NotFoundException) {
            emptyList()
        }
        // the content already here may be the last copy
        val stored = fetched.filter { it.content.isBlank() }.map { it.tabId }.let { dataAccess.getTabs(it) }.associateBy { it.tabId }
        database.upsertTabs(fetched.map { tab -> stored[tab.tabId]?.let { tab.copy(content = it.content) } ?: tab })
    }

    /** Saves a shared playlist as a new playlist of the user's own and returns its ID */
    suspend fun saveCopy(shared: SharedPlaylist.Snapshot): Int =
        dataAccess.insertPlaylistWithTabs(newPlaylist(shared.title, shared.description), shared.entries.map { it.tabId to it.transpose })

    companion object {
        /** A character no tab ID had before IDs got a source prefix, when they were all numbers */
        private val LETTER_OR_DASH = Regex("[A-Za-z\\-]")

        /** The name a member joins tabs under when there's no other name for them */
        private const val DEFAULT_MEMBER_NAME = "Playlist member"

        /** The share of an import's progress taken by adding the entries; downloading their tabs is the rest */
        private const val ADDING_ENTRIES_PROGRESS = 0.4f
    }
}
