package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Transaction
import androidx.room.Upsert
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.BrokenLinkedListException
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistEntryWithTab
import com.gbros.tabslite.data.playlist.PlaylistSize
import com.gbros.tabslite.data.playlist.TabMembership
import com.gbros.tabslite.data.playlist.PlaylistTab

import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.Playlist.Companion.FAVORITES_PLAYLIST_ID
import com.gbros.tabslite.data.playlist.Playlist.Companion.FIRST_USER_PLAYLIST_ID
import com.gbros.tabslite.data.playlist.Playlist.Companion.TOP_TABS_PLAYLIST_ID
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.SavedSyncState
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.tab.TabName
import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.tab.TabWithTranspose
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.flow.Flow
import kotlin.time.Clock

/**
 * Every query the app makes of its database
 */
@Dao
interface DataAccess {
    //#region tab table

    /**
     * The tab with this ID, with the transposition saved with it in Favorites (null if it isn't a favorite)
     */
    @Query("SELECT tabs.*, favorites.transpose FROM tabs LEFT JOIN (SELECT tab_id, transpose FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID) AS favorites ON favorites.tab_id = tabs.id WHERE tabs.id = :tabId LIMIT 1")
    fun observeTabWithFavoriteTranspose(tabId: String): Flow<TabWithTranspose?>

    @Query("SELECT * FROM tabs WHERE id = :tabId")
    suspend fun getTabInstance(tabId: String): Tab

    /**
     * The stored tabs of a playlist, in no particular order (tabs not stored yet are left out)
     */
    @Query("SELECT DISTINCT tabs.* FROM tabs INNER JOIN playlist_entry ON tabs.id = playlist_entry.tab_id WHERE playlist_entry.playlist_id = :playlistId")
    suspend fun getTabsInPlaylist(playlistId: Int): List<Tab>

    /**
     * The stored private and pending tabs that [uid] wrote, which they can share with people
     */
    @Query("SELECT * FROM tabs WHERE contributor_user_id = :uid AND status IN ('${Tab.STATUS_PRIVATE}', '${Tab.STATUS_PENDING}')")
    suspend fun getOwnEditableTabs(uid: String): List<Tab>

    /**
     * The stored tabs among [tabIds] (at most SQLite's variable limit, 999)
     */
    @Query("SELECT * FROM tabs WHERE id IN (:tabIds)")
    suspend fun getTabs(tabIds: List<String>): List<Tab>

    /**
     * The playlist entry with this ID and its tab. Emits null until the tab is stored.
     */
    @Query("SELECT tabs.*, playlist_entry.* FROM tabs INNER JOIN playlist_entry ON tabs.id = playlist_entry.tab_id WHERE playlist_entry.entry_id = :playlistEntryId")
    fun observePlaylistTab(playlistEntryId: Int): Flow<PlaylistTab?>

    @Query("SELECT DISTINCT tab_id FROM playlist_entry LEFT JOIN tabs ON tabs.id = playlist_entry.tab_id WHERE tabs.content is NULL OR tabs.content is '' ORDER BY playlist_entry.playlist_id DESC, playlist_entry.entry_id ASC")
    fun observeEmptyPlaylistTabIds(): Flow<List<String>>

    /**
     * Every entry of a playlist, with its tab if it's stored (null until it is), in no particular
     * order
     */
    @Transaction
    @Query("SELECT playlist_entry.* FROM playlist_entry INNER JOIN playlist ON playlist_entry.playlist_id = playlist.id WHERE playlist_entry.playlist_id = :playlistId")
    fun observePlaylistEntries(playlistId: Int): Flow<List<PlaylistEntryWithTab>>

    @Query("SELECT EXISTS(SELECT 1 FROM tabs WHERE id = :tabId AND content != '' LIMIT 1)")
    suspend fun existsWithContent(tabId: String): Boolean

    /**
     * The stored tabs of a song, leaving out pending, private and taken-down ones (which only their
     * link opens, if anything) unless they're [includeTabId], written by [viewerUid] or in a
     * playlist (Favorites included)
     */
    @Query(
        "SELECT * FROM tabs WHERE song_id = :songId AND (status NOT IN ('${Tab.STATUS_PENDING}', '${Tab.STATUS_PRIVATE}', '${Tab.STATUS_TAKEDOWN}') OR id = :includeTabId " +
            "OR contributor_user_id = :viewerUid OR id IN (SELECT tab_id FROM playlist_entry))"
    )
    fun getTabsBySongId(songId: String, includeTabId: String? = null, viewerUid: String? = null): Flow<List<Tab>>

    @Query("SELECT * FROM tabs WHERE song_name = :songName AND (:allowPending OR status == '${Tab.STATUS_APPROVED}')")
    fun getTabsBySongName(songName: String, allowPending: Boolean = false): Flow<List<Tab>>

    @Upsert
    suspend fun upsert(tab: Tab)

    @Upsert
    suspend fun upsertAll(tabs: List<Tab>)

    /**
     * Insert any of the passed tabs that aren't already in the database, in a single transaction.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTabsIfMissing(tabs: List<Tab>)

    /**
     * Forget the downloaded content of every tab that isn't in a playlist (Favorites and Popular
     * included), except [keepTabIds]. The rest of each tab stays, as search results store it.
     *
     * @return how many tabs' content was forgotten
     */
    @Query("UPDATE tabs SET content = '' WHERE content != '' AND id NOT IN (SELECT tab_id FROM playlist_entry) AND id NOT IN (:keepTabIds)")
    suspend fun clearContentOfTabsNotInPlaylists(keepTabIds: List<String>): Int

    /**
     * Get top 7 downloaded tabs whose id, title, or artist matches the provided query, with the
     * playlist entry each is in, if any. Only one version of each song is shown (the user can open
     * another from it): the one in the most recently created playlist (user playlists, then
     * Favorites, then Popular), or else the most popular. Songs are ranked the same way.
     *
     * SQLite takes a row's other columns from the row with the maximum when a query has a single
     * `MAX()`, which picks each song's version (window functions need a newer SQLite than Android
     * 7 has). The rank is dropped from what's returned.
     */
    @RewriteQueriesToDropUnusedColumns
    @Query("SELECT tabs.*, playlist_entry.entry_id, playlist_entry.playlist_id, " +
            // playlist IDs first (a tab in no playlist last), then votes
            "MAX(COALESCE(playlist.id, -3) * 1000000000 + tabs.votes) AS song_rank FROM tabs " +
            "LEFT JOIN playlist_entry ON tabs.id = playlist_entry.tab_id " +
            "LEFT JOIN playlist ON playlist_entry.playlist_id = playlist.id " +
            "WHERE content != '' AND (tabs.id = :query OR song_name LIKE '%' || :query || '%' OR artist_name LIKE '%' || :query || '%') " +
            "GROUP BY song_id ORDER BY song_rank DESC LIMIT 7")
    fun findMatchingSongs(query: String): Flow<List<TabSuggestion>>

    //#endregion

    //#region playlist table

    /**
     * The user's playlists (not Favorites or Popular)
     */
    @Query("SELECT * FROM playlist WHERE id >= $FIRST_USER_PLAYLIST_ID")
    fun observePlaylists(): Flow<List<Playlist>>

    /**
     * The user's playlists (not Favorites or Popular)
     */
    @Query("SELECT * FROM playlist WHERE id >= $FIRST_USER_PLAYLIST_ID")
    suspend fun getPlaylists(): List<Playlist>

    @Query("UPDATE playlist SET title = :newTitle, date_modified = :now WHERE id = :playlistId AND title != :newTitle")
    suspend fun updateTitle(playlistId: Int, newTitle: String, now: Long = Clock.System.now().toEpochMilliseconds())

    @Query("UPDATE playlist SET description = :newDescription, date_modified = :now WHERE id = :playlistId AND description != :newDescription")
    suspend fun updateDescription(playlistId: Int, newDescription: String, now: Long = Clock.System.now().toEpochMilliseconds())

    /**
     * Record that the songs in a playlist changed now, for sorting by date modified
     */
    @Query("UPDATE playlist SET date_modified = :now WHERE id = :playlistId")
    suspend fun setModified(playlistId: Int, now: Long = Clock.System.now().toEpochMilliseconds())

    /**
     * Observe a playlist. Emits null if the playlist doesn't exist (e.g. after it's deleted).
     */
    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    fun observePlaylist(playlistId: Int): Flow<Playlist?>

    /**
     * The playlist with [playlistId]. Throws if there's none, so use [findPlaylist] for one that
     * may have been deleted (sync deletes playlists deleted on another device at any time).
     */
    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    suspend fun getPlaylist(playlistId: Int): Playlist

    /**
     * The playlist with [playlistId], or null if there's none (e.g. after it's deleted)
     */
    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    suspend fun findPlaylist(playlistId: Int): Playlist?

    /**
     * The sync IDs of the playlists the tab with [tabId] is in
     */
    @Query("SELECT DISTINCT playlist.sync_id FROM playlist INNER JOIN playlist_entry ON playlist_entry.playlist_id = playlist.id WHERE playlist_entry.tab_id = :tabId")
    suspend fun getSyncIdsOfPlaylistsWithTab(tabId: String): List<String>

    /**
     * Whether the playlist with [playlistId] has a private tab in it
     */
    @Query("SELECT EXISTS (SELECT 1 FROM playlist_entry INNER JOIN tabs ON tabs.id = playlist_entry.tab_id WHERE playlist_entry.playlist_id = :playlistId AND tabs.status = '${Tab.STATUS_PRIVATE}')")
    suspend fun hasPrivateTab(playlistId: Int): Boolean

    @Upsert
    suspend fun upsert(playlist: Playlist): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(playlist: Playlist): Long

    @Query("DELETE FROM playlist WHERE id = :playlistId")
    suspend fun deletePlaylistRow(playlistId: Int)

    /**
     * Delete a playlist and its entries
     */
    @Transaction
    suspend fun deletePlaylist(playlistId: Int) {
        clearPlaylist(playlistId)
        deletePlaylistRow(playlistId)
    }

    //#endregion

    //#region playlist entry table

    @Query("SELECT * FROM playlist_entry WHERE playlist_id = :playlistId AND next_entry_id IS NULL")
    suspend fun getLastEntryInPlaylist(playlistId: Int): PlaylistEntry?

    @Query("SELECT * FROM playlist_entry WHERE entry_id = :entryId")
    suspend fun getEntryById(entryId: Int): PlaylistEntry?

    @Query("UPDATE playlist_entry SET next_entry_id = :nextEntryId WHERE entry_id = :thisEntryId")
    suspend fun setNextEntryId(thisEntryId: Int?, nextEntryId: Int?)

    @Query("UPDATE playlist_entry SET prev_entry_id = :prevEntryId WHERE entry_id = :thisEntryId")
    suspend fun setPrevEntryId(thisEntryId: Int?, prevEntryId: Int?)

    /**
     * Move entry [src] to between [destPrv] and [destNxt], relinking its old and new neighbours in
     * one statement. [srcPrv] and [srcNxt] are its current links. [src] must not be [destPrv] or
     * [destNxt]; use [moveEntry] (by IDs), which reads the current links and skips moves that change
     * nothing.
     */
    @Query("""
            UPDATE playlist_entry SET next_entry_id = (CASE entry_id
                    when :srcPrv then :srcNxt
                    when :src then :destNxt
                    when :destPrv then :src
                    else next_entry_id
                    END),
                prev_entry_id = (CASE entry_id
                    when :srcNxt then :srcPrv
                    when :src then :destPrv
                    when :destNxt then :src
                    else prev_entry_id
                    END)
            WHERE entry_id IN (:src, :srcPrv, :srcNxt, :destPrv, :destNxt)
            """)
    suspend fun relinkMovedEntry(srcPrv: Int?, srcNxt: Int?, src: Int, destPrv: Int?, destNxt: Int?)

    /**
     * Move the entry with [entryId] to just after the entry with [targetEntryId] if [after],
     * otherwise to just before it. The links are read here rather than taken from the caller, whose
     * copies may be from before an earlier move. Does nothing if either entry is gone, they're in
     * different playlists, or the entry is already there.
     */
    @Transaction
    suspend fun moveEntry(entryId: Int, targetEntryId: Int, after: Boolean) {
        if (entryId == targetEntryId) return
        val entry = getEntryById(entryId) ?: return
        val target = getEntryById(targetEntryId) ?: return
        if (entry.playlistId != target.playlistId) return
        if (after) {
            if (target.nextEntryId == entryId) return
            relinkMovedEntry(entry.prevEntryId, entry.nextEntryId, entryId, destPrv = targetEntryId, destNxt = target.nextEntryId)
        } else {
            if (target.prevEntryId == entryId) return
            relinkMovedEntry(entry.prevEntryId, entry.nextEntryId, entryId, destPrv = target.prevEntryId, destNxt = targetEntryId)
        }
        setModified(entry.playlistId)
    }

    /**
     * Remove [entry] from its playlist, linking its neighbours to each other. Its current links are
     * read here, since the caller's copy may be from before a move.
     */
    @Transaction
    suspend fun removeEntryFromPlaylist(entry: PlaylistEntry) {
        unlinkAndDelete(getEntryById(entry.entryId) ?: return)
    }

    /**
     * Remove every entry of the tab with [tabId] from the playlist with [playlistId], linking the
     * neighbours of each to each other
     */
    @Transaction
    suspend fun removeTabFromPlaylist(tabId: String, playlistId: Int) {
        for (entryId in getEntryIdsOfTab(playlistId, tabId)) {
            unlinkAndDelete(getEntryById(entryId) ?: continue)
        }
    }

    @Query("SELECT entry_id FROM playlist_entry WHERE playlist_id = :playlistId AND tab_id = :tabId")
    suspend fun getEntryIdsOfTab(playlistId: Int, tabId: String): List<Int>

    @Query("SELECT entry_id FROM playlist_entry WHERE tab_id = :tabId")
    suspend fun getEntryIdsOfTabInAllPlaylists(tabId: String): List<Int>

    @Query("DELETE FROM tabs WHERE id = :tabId")
    suspend fun deleteTabRow(tabId: String)

    /**
     * Forget the tab with [tabId] here: remove it from every playlist (Favorites included), linking
     * the neighbours of each entry to each other, and delete the stored tab
     */
    @Transaction
    suspend fun deleteTab(tabId: String) {
        for (entryId in getEntryIdsOfTabInAllPlaylists(tabId)) {
            unlinkAndDelete(getEntryById(entryId) ?: continue)
        }
        deleteTabRow(tabId)
    }

    /**
     * Link [entry]'s neighbours to each other and delete it. [entry] must have its current links.
     */
    suspend fun unlinkAndDelete(entry: PlaylistEntry) {
        if (entry.prevEntryId != null) setNextEntryId(entry.prevEntryId, entry.nextEntryId)
        if (entry.nextEntryId != null) setPrevEntryId(entry.nextEntryId, entry.prevEntryId)
        deleteEntry(entry.entryId)
        setModified(entry.playlistId)
    }

    /**
     * Add the tab with [tabId] to the end of a playlist. A tab is only in Favorites once, so adding
     * it there again does nothing, and nothing is added to a user's playlist that doesn't exist
     * (any more). Favorites always takes tabs, even before its row is inserted.
     *
     * @return whether the tab was added
     */
    @Transaction
    suspend fun appendToPlaylist(playlistId: Int, tabId: String, transpose: Int): Boolean {
        if (Playlist.isUserPlaylist(playlistId) && findPlaylist(playlistId) == null) return false
        if (playlistId == FAVORITES_PLAYLIST_ID && tabExistsInFavorites(tabId)) return false
        val lastEntry = getLastEntryInPlaylist(playlistId = playlistId)
        val newEntry = PlaylistEntry(entryId = 0, playlistId = playlistId, tabId = tabId, nextEntryId = null, prevEntryId = lastEntry?.entryId, dateAdded = Clock.System.now().toEpochMilliseconds(), transpose = transpose )
        val newEntryId = insert(newEntry).toInt()
        if (lastEntry != null) setNextEntryId(lastEntry.entryId, newEntryId)
        setModified(playlistId)
        return true
    }

    /**
     * Store [playlist] with these tabs in it, each with its transposition, all together or not at all
     *
     * @return the playlist's ID
     */
    @Transaction
    suspend fun insertPlaylistWithTabs(playlist: Playlist, tabs: List<Pair<String, Int>>): Int {
        val playlistId = upsert(playlist).toInt()
        for ((tabId, transpose) in tabs) appendToPlaylist(playlistId, tabId, transpose)
        return playlistId
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: PlaylistEntry): Long

    @Query("DELETE FROM playlist_entry WHERE entry_id = :entryId")
    suspend fun deleteEntry(entryId: Int)

    @Query("DELETE FROM playlist_entry WHERE playlist_id = :playlistId")
    suspend fun clearPlaylist(playlistId: Int)

    @Query("SELECT * FROM playlist_entry WHERE playlist_id = :playlistId")
    suspend fun getAllEntriesInPlaylist(playlistId: Int): List<PlaylistEntry>

    @Query("SELECT EXISTS(SELECT * FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID AND tab_id = :tabId)")
    fun observeTabIsFavorite(tabId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT * FROM playlist_entry as favorites INNER JOIN (SELECT * FROM playlist_entry WHERE entry_id = :entryId) AS source ON source.tab_id = favorites.tab_id WHERE favorites.playlist_id = $FAVORITES_PLAYLIST_ID)")
    fun observeEntryIsFavorite(entryId: Int): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT * FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID AND tab_id = :tabId)")
    suspend fun tabExistsInFavorites(tabId: String): Boolean

    @Query("UPDATE playlist_entry SET transpose = :transpose WHERE playlist_id = $FAVORITES_PLAYLIST_ID AND tab_id = :tabId")
    suspend fun updateFavoriteTabTransposition(tabId: String, transpose: Int)

    @Query("UPDATE playlist_entry SET transpose = :transpose WHERE entry_id = :entryId")
    suspend fun updateEntryTransposition(entryId: Int, transpose: Int)

    //#endregion

    //#region tab draft table

    @Query("SELECT draft FROM tab_draft WHERE editor = :editor")
    suspend fun getTabDraft(editor: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveTabDraft(draft: TabDraft)

    @Query("DELETE FROM tab_draft WHERE editor = :editor")
    suspend fun deleteTabDraft(editor: String)

    //#endregion

    //#region tab settings table

    @Query("SELECT * FROM tab_settings WHERE tab_id = :tabId")
    suspend fun getTabSettings(tabId: String): TabSettings?

    @Query("INSERT OR IGNORE INTO tab_settings (tab_id) VALUES (:tabId)")
    suspend fun ensureTabSettingsRow(tabId: String)

    @Query("UPDATE tab_settings SET font_size_sp = :fontSizeSp WHERE tab_id = :tabId")
    suspend fun updateTabFontSize(tabId: String, fontSizeSp: Float)

    @Query("UPDATE tab_settings SET autoscroll_slider_position = :position WHERE tab_id = :tabId")
    suspend fun updateTabAutoscrollPosition(tabId: String, position: Float)

    /**
     * Save the zoom level for a tab. Insert-then-update rather than an UPSERT clause, because
     * SQLite only supports ON CONFLICT DO UPDATE from 3.24 (API 30+) and minSdk is 24.
     */
    @Transaction
    suspend fun setTabFontSize(tabId: String, fontSizeSp: Float) {
        ensureTabSettingsRow(tabId)
        updateTabFontSize(tabId, fontSizeSp)
    }

    /**
     * Save the autoscroll slider position for a tab. See [setTabFontSize].
     */
    @Transaction
    suspend fun setTabAutoscrollPosition(tabId: String, position: Float) {
        ensureTabSettingsRow(tabId)
        updateTabAutoscrollPosition(tabId, position)
    }

    //#endregion

    //#region chord variation table

    /**
     * Get one variation for each chordId
     */
    @Query("SELECT * FROM chord_variation WHERE chord_id IN (:chordIds) AND instrument = :instrument AND tuning = :tuning GROUP BY chord_id")
    fun observeFirstChordVariations(chordIds: List<String>, instrument: Instrument, tuning: String): Flow<List<ChordVariation>>

    @Query("SELECT * FROM chord_variation WHERE chord_id = :chordId AND instrument = :instrument AND tuning = :tuning")
    fun observeChordVariations(chordId: String, instrument: Instrument, tuning: String): Flow<List<ChordVariation>>

    @Query("SELECT DISTINCT chord_id FROM chord_variation WHERE chord_id IN (:chordIds) AND instrument = :instrument AND tuning = :tuning")
    suspend fun findAll(chordIds: List<String>, instrument: Instrument, tuning: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chords: List<ChordVariation>)

    //#endregion

    //#region usage metrics

    /**
     * Favorites and each user playlist (never Popular), with how many tabs each has, for usage metrics
     */
    @Query(
        "SELECT id AS playlistId, TRIM(description) != '' AS hasDescription, " +
            "(SELECT COUNT(*) FROM playlist_entry WHERE playlist_entry.playlist_id = playlist.id) AS tabCount " +
            "FROM playlist WHERE id != $TOP_TABS_PLAYLIST_ID"
    )
    suspend fun getPlaylistSizes(): List<PlaylistSize>

    /**
     * Whether the tab with [tabId] is in Favorites, and whether it's in any user playlist
     */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM playlist_entry WHERE tab_id = :tabId AND playlist_id = $FAVORITES_PLAYLIST_ID) AS inFavorites, " +
            "EXISTS(SELECT 1 FROM playlist_entry WHERE tab_id = :tabId AND playlist_id >= $FIRST_USER_PLAYLIST_ID) AS inPlaylist"
    )
    suspend fun getTabMembership(tabId: String): TabMembership

    /**
     * How many tabs have their content saved on the device
     */
    @Query("SELECT COUNT(*) FROM tabs WHERE content != ''")
    suspend fun countDownloadedTabs(): Int

    //#endregion

    //#region playlist sync and sharing

    /**
     * The song and artist names of the given tabs that are downloaded. Keep the list under SQLite's
     * 999 variable limit.
     */
    @Query("SELECT id, song_name, artist_name FROM tabs WHERE id IN (:tabIds)")
    suspend fun getTabNames(tabIds: List<String>): List<TabName>

    /**
     * The user's playlists that sync to a Tabs Lite Pro account. Favorites syncs too, under its own
     * fixed ID ([PlaylistSync.FAVORITES_SYNC_ID]); Popular never does.
     */
    suspend fun getSyncedUserPlaylists(): List<Playlist> = getPlaylists().filter { playlist -> playlist.syncId.isNotBlank() }

    @Query("SELECT * FROM playlist WHERE sync_id = :syncId")
    suspend fun getPlaylistBySyncId(syncId: String): Playlist?

    /**
     * Emits whenever the playlist or playlist_entry table changes (the value itself means nothing)
     */
    @Query("SELECT (SELECT COUNT(*) FROM playlist) + (SELECT COUNT(*) FROM playlist_entry)")
    fun observePlaylistChanges(): Flow<Int>

    @Query("UPDATE playlist_entry SET prev_entry_id = :prevEntryId, next_entry_id = :nextEntryId WHERE entry_id = :entryId")
    suspend fun setLinks(entryId: Int, prevEntryId: Int?, nextEntryId: Int?)

    /**
     * Link the given entries into a list in this order
     */
    suspend fun relink(orderedEntryIds: List<Int>) {
        orderedEntryIds.forEachIndexed { index, entryId ->
            setLinks(entryId, orderedEntryIds.getOrNull(index - 1), orderedEntryIds.getOrNull(index + 1))
        }
    }

    /**
     * A playlist's entries in order. This also repairs the playlist: if its linked list is broken,
     * it's relinked in the best order that can be recovered, keeping entry IDs and dates.
     */
    @Transaction
    suspend fun getOrderedEntriesInPlaylist(playlistId: Int): List<PlaylistEntry> {
        val allEntries = getAllEntriesInPlaylist(playlistId)
        return try {
            PlaylistEntry.sortLinkedList(allEntries)
        } catch (ex: BrokenLinkedListException) {
            AppLog.w(TAG, "Relinking broken linked list for playlist $playlistId")
            val byId = allEntries.associateBy { it.entryId }
            val ordered = ex.orderedEntryIds.mapNotNull { byId[it] }.distinctBy { it.entryId }
            relink(ordered.map { it.entryId })
            ordered
        }
    }

    /**
     * Relink the playlist with [playlistId] if its linked list is broken
     */
    suspend fun repairLinks(playlistId: Int) {
        getOrderedEntriesInPlaylist(playlistId)
    }

    /**
     * The hash of a local playlist's synced content ([PlaylistSync.Content.hash]), or null if there's
     * no playlist with [syncId]. Favorites always has one, even before its playlist row exists.
     */
    suspend fun localSyncHash(syncId: String): String? {
        val playlist = getPlaylistBySyncId(syncId)
        val playlistId = when {
            syncId == PlaylistSync.FAVORITES_SYNC_ID -> FAVORITES_PLAYLIST_ID
            playlist == null -> return null
            else -> playlist.playlistId
        }
        val entries = getOrderedEntriesInPlaylist(playlistId).map { it.toSyncEntry() }
        return PlaylistSync.contentOf(syncId, playlist?.title.orEmpty(), playlist?.description.orEmpty(), entries).hash
    }

    /**
     * Make a local playlist match synced content, creating it if it doesn't exist. Entries that are
     * still in the playlist keep their IDs. Favorites' title and description are never changed.
     *
     * @param expectedLocalHash The local playlist's [localSyncHash] when the change was planned
     * (null if it didn't exist then). If the playlist has changed since, nothing is changed, so an
     * edit made while syncing isn't overwritten; the next sync plans again from it.
     * @return Whether the playlist was changed
     */
    @Transaction
    suspend fun applySyncedPlaylist(syncId: String, dateCreated: Long, content: PlaylistSync.Content, expectedLocalHash: String?): Boolean {
        if (localSyncHash(syncId) != expectedLocalHash) return false
        val existing = getPlaylistBySyncId(syncId)
        val playlistId = when {
            syncId == PlaylistSync.FAVORITES_SYNC_ID -> FAVORITES_PLAYLIST_ID
            existing == null -> insert(
                Playlist(
                    userCreated = true,
                    title = content.title,
                    dateCreated = dateCreated,
                    dateModified = Clock.System.now().toEpochMilliseconds(),
                    description = content.description,
                    syncId = syncId,
                )
            ).toInt()
            else -> {
                if (existing.title != content.title) updateTitle(existing.playlistId, content.title)
                if (existing.description != content.description) updateDescription(existing.playlistId, content.description)
                existing.playlistId
            }
        }

        val existingEntries = getOrderedEntriesInPlaylist(playlistId)
            .map { PlaylistSync.ExistingEntry(it.entryId, it.tabId, it.transpose) }
        val changes = PlaylistSync.planEntryChanges(existingEntries, content.entries)
        for (entryId in changes.deleteEntryIds) deleteEntry(entryId)
        for ((entryId, transpose) in changes.transposeUpdates) updateEntryTransposition(entryId, transpose)
        val orderedEntryIds = changes.order.map { slot ->
            when (slot) {
                is PlaylistSync.EntryChanges.Slot.Keep -> slot.entryId
                is PlaylistSync.EntryChanges.Slot.Insert -> insert(
                    PlaylistEntry(playlistId = playlistId, tabId = slot.entry.tabId, nextEntryId = null, prevEntryId = null, dateAdded = slot.entry.dateAdded, transpose = slot.entry.transpose)
                ).toInt()
            }
        }
        relink(orderedEntryIds)
        setModified(playlistId)
        return true
    }

    /**
     * Delete a playlist and its entries because it was deleted on another device. Favorites is never deleted.
     *
     * @param expectedLocalHash The local playlist's [localSyncHash] when the deletion was planned. If
     * it has changed since, it's kept, so an edit made while syncing isn't lost.
     * @return Whether the playlist was deleted
     */
    @Transaction
    suspend fun deleteSyncedPlaylist(syncId: String, expectedLocalHash: String?): Boolean {
        val playlist = getPlaylistBySyncId(syncId) ?: return false
        if (playlist.playlistId == FAVORITES_PLAYLIST_ID || playlist.playlistId == TOP_TABS_PLAYLIST_ID) return false
        if (localSyncHash(syncId) != expectedLocalHash) return false
        deletePlaylist(playlist.playlistId)
        return true
    }

    @Query("SELECT * FROM sync_state")
    suspend fun getSyncStates(): List<SyncState>

    @Upsert
    suspend fun upsert(syncState: SyncState)

    @Query("DELETE FROM sync_state WHERE sync_id = :syncId")
    suspend fun deleteSyncState(syncId: String)

    @Query("SELECT * FROM sync_state WHERE sync_id = :syncId")
    suspend fun getSyncState(syncId: String): SyncState?

    @Query("DELETE FROM sync_state")
    suspend fun clearSyncStates()

    @Query("SELECT * FROM saved_sync_state WHERE account_uid = :accountUid")
    suspend fun getSavedSyncStates(accountUid: String): List<SavedSyncState>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedSyncStates(states: List<SavedSyncState>)

    @Query("DELETE FROM saved_sync_state WHERE account_uid = :accountUid")
    suspend fun deleteSavedSyncStates(accountUid: String)

    @Query("UPDATE saved_sync_state SET local_sync_id = :newSyncId WHERE local_sync_id = :oldSyncId")
    suspend fun changeSavedLocalSyncId(oldSyncId: String, newSyncId: String)

    /**
     * Get local playlists ready to sync with the account [toUid] instead of [fromUid] (null if no
     * account has synced here), as [PlaylistSync.switchAccount] describes: the sync states with
     * [fromUid] are saved for when it returns, and the playlists get [toUid]'s sync IDs and sync
     * states, the ones saved when this device last left it, or new ones.
     */
    @Transaction
    suspend fun switchSyncAccount(fromUid: String?, toUid: String) {
        val localSyncIds = getSyncedUserPlaylists().map { playlist -> playlist.syncId }
        val current = getSyncStates().map { state -> PlaylistSync.SyncedState(state.syncId, state.lastSyncedHash, PlaylistSync.decode(state.lastSyncedContent)) }
        val returning = getSavedSyncStates(toUid).map { state ->
            PlaylistSync.SavedState(state.syncId, state.localSyncId, state.lastSyncedHash, PlaylistSync.decode(state.lastSyncedContent))
        }
        val switch = PlaylistSync.switchAccount(localSyncIds, current, returning, RemotePlaylists::newId)

        deleteSavedSyncStates(toUid)
        if (fromUid != null) deleteSavedSyncStates(fromUid)
        clearSyncStates()
        // the new IDs are all different from every current one, so renaming one at a time can't clash
        for ((oldSyncId, newSyncId) in switch.renames) {
            if (oldSyncId == newSyncId) continue
            changePlaylistSyncId(oldSyncId, newSyncId)
            changeSavedLocalSyncId(oldSyncId, newSyncId)
        }
        if (fromUid != null) {
            insertSavedSyncStates(
                switch.saved.map { state -> SavedSyncState(fromUid, state.syncId, state.localSyncId, state.hash, state.content?.let(PlaylistSync::encode)) }
            )
        }
        for (state in switch.syncStates) {
            upsert(SyncState(state.syncId, state.hash, state.content?.let(PlaylistSync::encode)))
        }
        upsert(Preference(Preference.SYNC_ACCOUNT_UID, toUid))
    }

    @Query("UPDATE playlist SET sync_id = :newSyncId WHERE sync_id = :oldSyncId")
    suspend fun changePlaylistSyncId(oldSyncId: String, newSyncId: String)

    @Query("UPDATE sync_state SET sync_id = :newSyncId WHERE sync_id = :oldSyncId")
    suspend fun changeSyncStateId(oldSyncId: String, newSyncId: String)

    /**
     * Give user playlists whose sync ID isn't a playlist ID the account accepts (older versions used
     * UUIDs with dashes) the ID [RemotePlaylists.upgradeId] gives them, keeping their sync state.
     */
    @Transaction
    suspend fun upgradeSyncIds() {
        val playlists = getSyncedUserPlaylists()
        val taken = playlists.mapTo(mutableSetOf()) { playlist -> playlist.syncId }
        for (playlist in playlists) {
            if (RemotePlaylists.isId(playlist.syncId)) continue
            val upgraded = RemotePlaylists.upgradeId(playlist.syncId).takeUnless { it in taken } ?: RemotePlaylists.newId()
            changePlaylistSyncId(playlist.syncId, upgraded)
            changeSyncStateId(playlist.syncId, upgraded)
            changeSavedLocalSyncId(playlist.syncId, upgraded)
            taken += upgraded
        }
    }

    //#endregion

    //#region preference table

    /**
     * Every stored preference. Read them as [Settings] through [SettingsRepository].
     */
    @Query("SELECT * FROM preferences")
    fun observePreferences(): Flow<List<Preference>>

    @Query("SELECT value FROM preferences WHERE name = :name")
    suspend fun getPreferenceValue(name: String): String?

    @Upsert
    suspend fun upsert(preference: Preference)

    /** Saves [preferences] in one write, so nothing sees some of them changed and not others */
    @Upsert
    suspend fun upsertPreferences(preferences: List<Preference>)

    //#endregion

    //#region search suggestions table

    @Upsert
    suspend fun upsert(searchSuggestions: SearchSuggestions)

    /**
     * The suggestions stored for a query's first 5 characters. Read them through
     * [TabRepository.searchSuggestions], which filters them to the whole query.
     */
    @Query("SELECT * FROM search_suggestions WHERE `query` = :query")
    fun getRawSearchSuggestions(query: String): Flow<SearchSuggestions?>

    //#endregion
}
