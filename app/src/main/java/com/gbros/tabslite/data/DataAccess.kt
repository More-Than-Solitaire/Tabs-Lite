package com.gbros.tabslite.data

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.map
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.BrokenLinkedListException
import com.gbros.tabslite.data.playlist.DataPlaylistEntry
import com.gbros.tabslite.data.playlist.IDataPlaylistEntry
import com.gbros.tabslite.data.playlist.IPlaylist
import com.gbros.tabslite.data.playlist.IPlaylistEntry
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.Playlist.Companion.FAVORITES_PLAYLIST_ID
import com.gbros.tabslite.data.playlist.Playlist.Companion.TOP_TABS_PLAYLIST_ID
import com.gbros.tabslite.data.playlist.SelfContainedPlaylist
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDataType
import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.tab.TabWithDataPlaylistEntry
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * The Data Access Object for the Tab Full class.
 */
@Dao
interface DataAccess {
    //#region tab table

    @RewriteQueriesToDropUnusedColumns
    @Query("SELECT * FROM tabs LEFT JOIN (SELECT IFNULL(transpose, null) as transpose, tab_id FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID) ON tab_id = id WHERE id = :tabId")
    fun getTab(tabId: String): LiveData<Tab>

    @Query("SELECT * FROM tabs WHERE id = :tabId")
    suspend fun getTabInstance(tabId: String): TabDataType

    @RewriteQueriesToDropUnusedColumns
    @Query("SELECT * FROM tabs INNER JOIN playlist_entry ON tabs.id = playlist_entry.tab_id LEFT JOIN (SELECT id AS playlist_id, user_created, title, date_created, date_modified, description FROM playlist ) AS playlist ON playlist_entry.playlist_id = playlist.playlist_id WHERE playlist_entry.entry_id = :playlistEntryId")
    fun getTabFromPlaylistEntryId(playlistEntryId: Int): LiveData<TabWithDataPlaylistEntry?>

    @Query("SELECT DISTINCT tab_id FROM playlist_entry LEFT JOIN tabs ON tabs.id = playlist_entry.tab_id WHERE tabs.content is NULL OR tabs.content is ''")
    suspend fun getEmptyPlaylistTabIds(): List<String>

    @Query("SELECT DISTINCT tab_id FROM playlist_entry LEFT JOIN tabs ON tabs.id = playlist_entry.tab_id WHERE tabs.content is NULL OR tabs.content is '' ORDER BY playlist_entry.playlist_id DESC, playlist_entry.entry_id ASC")
    fun getEmptyPlaylistTabIdsLive(): LiveData<List<String>>

    @Query("SELECT DISTINCT tab_id FROM playlist_entry LEFT JOIN tabs ON tabs.id = playlist_entry.tab_id WHERE playlist_entry.playlist_id = :playlistId AND (tabs.id is NULL OR tabs.content is NULL OR tabs.content is '')")
    suspend fun getEmptyPlaylistTabIds(playlistId: Int): List<String>
    
    @RewriteQueriesToDropUnusedColumns
    @Query("SELECT * FROM tabs INNER JOIN playlist_entry ON tabs.id = playlist_entry.tab_id INNER JOIN playlist ON playlist_entry.playlist_id = playlist.id WHERE playlist_entry.playlist_id = :playlistId")
    fun getPlaylistTabs(playlistId: Int): LiveData<List<TabWithDataPlaylistEntry>>

    @RewriteQueriesToDropUnusedColumns
    fun getSortedPlaylistTabs(playlistId: Int): LiveData<List<TabWithDataPlaylistEntry>> = getPlaylistTabs(playlistId).map { unsorted ->
        try {
            DataPlaylistEntry.sortLinkedList(unsorted)
        }
        catch (ex: BrokenLinkedListException) {
            Log.w(TAG, "Caught broken linked list sorting playlist ${playlistId}. Attempting to recover")
            CoroutineScope(Dispatchers.IO).launch {
                // attempt to fix the broken linked list: clear and re-add all tabs
                clearPlaylist(playlistId)
                appendAll(ex.list)
            }

            // return the broken list in whatever order it's in, in an attempt to recover from the exception
            if (ex.list.isNotEmpty() && ex.list[0] is TabWithDataPlaylistEntry) {
                ex.list as List<TabWithDataPlaylistEntry>
            } else {
                listOf()
            }
        }
    }

    @Query("SELECT EXISTS(SELECT 1 FROM tabs WHERE id = :tabId AND content != '' LIMIT 1)")
    suspend fun existsWithContent(tabId: String): Boolean

    @Query("SELECT *, 0 as transpose FROM tabs WHERE song_id = :songId")
    fun getTabsBySongId(songId: String): LiveData<List<Tab>>

    @Query("SELECT *, 0 as transpose FROM tabs WHERE song_name = :songName AND (:allowPending OR status == 'approved')")
    fun getTabsBySongName(songName: String, allowPending: Boolean = false): Flow<List<Tab>>

    @Query("SELECT *, 0 as transpose FROM tabs WHERE song_id = :songId LIMIT 1")
    fun getFirstTabBySongId(songId: String): LiveData<Tab?>

    @Upsert
    suspend fun upsert(tab: TabDataType)

    @Upsert
    suspend fun upsertAll(tabs: List<TabDataType>)


    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tab: TabDataType)

    /**
     * Insert any of the passed tabs that aren't already in the database, in a single transaction.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTabsIfMissing(tabs: List<TabDataType>)

    /**
     * Get top 7 downloaded tabs whose id, title, or artist matches the provided query
     */
    @Query("SELECT * FROM (" +
            "SELECT id as tab_id, * FROM tabs " +
            "LEFT JOIN playlist_entry ON tabs.id = playlist_entry.tab_id " +
            "LEFT JOIN (SELECT id AS playlist_id, user_created, title, date_created, date_modified, description FROM playlist ) AS playlist ON playlist_entry.playlist_id = playlist.playlist_id " +
            "WHERE content != '' AND (id = :query OR song_name LIKE '%' || :query || '%' OR artist_name LIKE '%' || :query || '%')" +
            "ORDER BY playlist.playlist_id DESC, tabs.votes DESC" + // start with the most recently created user playlists, then sort by popularity so for recent songs the one that shows up is the most popular
            ") as q GROUP BY song_id LIMIT 7") // only show one version of each song; user can navigate to a different version if they want
    fun findMatchingSongs(query: String): LiveData<List<TabWithDataPlaylistEntry>>

    //#endregion

    //#region playlist table

    @Query("SELECT * FROM playlist WHERE id != $FAVORITES_PLAYLIST_ID AND id != $TOP_TABS_PLAYLIST_ID")
    fun getLivePlaylists(): LiveData<List<Playlist>>

    @Query("SELECT * FROM playlist WHERE id != $FAVORITES_PLAYLIST_ID AND id != $TOP_TABS_PLAYLIST_ID")
    suspend fun getPlaylists(): List<Playlist>

    @Query("UPDATE playlist SET title = :newTitle WHERE id = :playlistId")
    suspend fun updateTitle(playlistId: Int, newTitle: String)

    @Query("UPDATE playlist SET description = :newDescription WHERE id = :playlistId")
    suspend fun updateDescription(playlistId: Int, newDescription: String)

    /**
     * Observe a playlist. Emits null if the playlist doesn't exist (e.g. after it's deleted).
     */
    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    fun getLivePlaylist(playlistId: Int): LiveData<Playlist?>

    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    suspend fun getPlaylist(playlistId: Int): Playlist

    @Upsert
    suspend fun upsert(playlist: Playlist): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(playlist: Playlist): Long

    @Query("DELETE FROM playlist WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Int)

    //#endregion

    //#region playlist entry table

    @Query("SELECT * FROM playlist_entry WHERE playlist_id = :playlistId AND next_entry_id IS NULL")
    suspend fun getLastEntryInPlaylist(playlistId: Int): DataPlaylistEntry?

    @Query("SELECT * FROM playlist_entry WHERE entry_id = :entryId")
    suspend fun getEntryById(entryId: Int): DataPlaylistEntry?

    @Query("UPDATE playlist_entry SET next_entry_id = :nextEntryId WHERE entry_id = :thisEntryId")
    suspend fun setNextEntryId(thisEntryId: Int?, nextEntryId: Int?)

    @Query("UPDATE playlist_entry SET prev_entry_id = :prevEntryId WHERE entry_id = :thisEntryId")
    suspend fun setPrevEntryId(thisEntryId: Int?, prevEntryId: Int?)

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
            """)
    suspend fun moveEntry(srcPrv: Int?, srcNxt: Int?, src: Int, destPrv: Int?, destNxt: Int?)

    /**
     * Move an entry to before another entry
     */
    suspend fun moveEntryBefore(entry: IDataPlaylistEntry, beforeEntry: IDataPlaylistEntry) {
        moveEntry(entry.prevEntryId, entry.nextEntryId, entry.entryId, beforeEntry.prevEntryId, beforeEntry.entryId)
    }

    /**
     * Move an entry to after another entry
     */
    suspend fun moveEntryAfter(entry: IDataPlaylistEntry, afterEntry: IDataPlaylistEntry) {
        moveEntry(entry.prevEntryId, entry.nextEntryId, entry.entryId, afterEntry.entryId, afterEntry.nextEntryId)
    }

    @Transaction
    suspend fun removeEntryFromPlaylist(entry: IDataPlaylistEntry) {
        if (entry.prevEntryId != null) {
            // Update the next entry ID of the previous entry to skip the removed entry
            setNextEntryId(entry.prevEntryId, entry.nextEntryId)
        }

        if (entry.nextEntryId != null) {
            // Update the previous entry ID of the next entry to skip the removed entry
            setPrevEntryId(entry.nextEntryId, entry.prevEntryId)
        }

        // Remove the entry itself
        deleteEntry(entry.entryId)
    }

    @Update
    fun update(entry: DataPlaylistEntry)

    @Query("INSERT INTO playlist_entry (playlist_id, tab_id, next_entry_id, prev_entry_id, date_added, transpose) VALUES (:playlistId, :tabId, :nextEntryId, :prevEntryId, :dateAdded, :transpose)")
    suspend fun insert(playlistId: Int, tabId: String, nextEntryId: Int?, prevEntryId: Int?, dateAdded: Long, transpose: Int)

    suspend fun insertToFavorites(tabId: String, transpose: Int)
            = appendToPlaylist(FAVORITES_PLAYLIST_ID, tabId, transpose)

    @Transaction
    suspend fun appendToPlaylist(playlistId: Int, tabId: String, transpose: Int) {
        val lastEntry = getLastEntryInPlaylist(playlistId = playlistId)
        val newEntry = DataPlaylistEntry(entryId = 0, playlistId = playlistId, tabId = tabId, nextEntryId = null, prevEntryId = lastEntry?.entryId, dateAdded = System.currentTimeMillis(), transpose = transpose )
        val newEntryId = insert(newEntry).toInt()

        if (lastEntry != null) {
            val updatedLastEntry = DataPlaylistEntry(entryId = lastEntry.entryId, playlistId = lastEntry.playlistId, tabId = lastEntry.tabId, nextEntryId = newEntryId, prevEntryId = lastEntry.prevEntryId, dateAdded = lastEntry.dateAdded, transpose = lastEntry.transpose)
            update(updatedLastEntry)
        }
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: DataPlaylistEntry): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntries(entries: List<DataPlaylistEntry>): List<Long>

    @Update
    suspend fun updateEntries(entries: List<DataPlaylistEntry>)

    /**
     * Replace the contents of the top tabs playlist with the passed tabs, in order, in a single
     * transaction. Tabs that aren't in the database yet are inserted (without content) so they
     * show up in the Popular list.
     */
    @Transaction
    suspend fun replaceTopTabs(tabs: List<TabDataType>) {
        clearPlaylist(TOP_TABS_PLAYLIST_ID)
        insertTabsIfMissing(tabs)

        // insert the entries unlinked to get their IDs, then link them in one batch update
        val now = System.currentTimeMillis()
        val unlinkedEntries = tabs.map { tab ->
            DataPlaylistEntry(entryId = 0, playlistId = TOP_TABS_PLAYLIST_ID, tabId = tab.tabId, nextEntryId = null, prevEntryId = null, dateAdded = now, transpose = 0)
        }
        val entryIds = insertEntries(unlinkedEntries).map { it.toInt() }
        val linkedEntries = unlinkedEntries.mapIndexed { index, entry ->
            entry.copy(
                entryId = entryIds[index],
                prevEntryId = entryIds.getOrNull(index - 1),
                nextEntryId = entryIds.getOrNull(index + 1),
            )
        }
        updateEntries(linkedEntries)
    }

    @Query("DELETE FROM playlist_entry WHERE entry_id = :entryId")
    suspend fun deleteEntry(entryId: Int)

    @Query("DELETE FROM playlist_entry WHERE playlist_id = :playlistId AND tab_id = :tabId")
    suspend fun deleteTabFromPlaylist(tabId: String, playlistId: Int)

    suspend fun deleteTabFromFavorites(tabId: String) = deleteTabFromPlaylist(tabId, FAVORITES_PLAYLIST_ID)

    @Query("DELETE FROM playlist_entry WHERE playlist_id = :playlistId")
    suspend fun clearPlaylist(playlistId: Int)

    /**
     * Append the tabs in the passed list to their playlist(s). Does not respect passed ordering.
     */
    @Transaction
    suspend fun appendAll(playlistEntries: List<IDataPlaylistEntry>) {
        for (entry in playlistEntries) {
            appendToPlaylist(entry.playlistId, entry.tabId, entry.transpose)
        }
    }

    suspend fun clearTopTabsPlaylist() = clearPlaylist(TOP_TABS_PLAYLIST_ID)

    @Query("SELECT * FROM playlist_entry WHERE playlist_id = :playlistId")
    suspend fun getAllEntriesInPlaylist(playlistId: Int): List<DataPlaylistEntry>

    suspend fun getSortedEntriesInPlaylist(playlistId: Int): List<IPlaylistEntry> {
        val allEntries = getAllEntriesInPlaylist(playlistId = playlistId)
        try {
            return DataPlaylistEntry.sortLinkedList(allEntries)
        }
        catch (ex: BrokenLinkedListException) {
            Log.w(TAG, "Caught broken linked list getting sorted entries for playlist ${playlistId}. Attempting to recover")
            // attempt to fix the broken linked list: clear and re-add all tabs
            clearPlaylist(playlistId)
            appendAll(ex.list)

            // return the broken list in whatever order it's in, in an attempt to recover from the exception
            return ex.list
        }
    }

    suspend fun getSelfContainedPlaylists(playlists: List<IPlaylist>): List<SelfContainedPlaylist> {
        val selfContainedPlaylists: MutableList<SelfContainedPlaylist> = mutableListOf()
        for (playlist in playlists) {
            selfContainedPlaylists.add(SelfContainedPlaylist(playlist, getSortedEntriesInPlaylist(playlist.playlistId)))
        }

        return selfContainedPlaylists
    }

    @Query("SELECT EXISTS(SELECT * FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID AND tab_id = :tabId)")
    fun tabExistsInFavoritesLive(tabId: String): LiveData<Boolean>

    @Query("SELECT EXISTS(SELECT * FROM playlist_entry as favorites INNER JOIN (SELECT * FROM playlist_entry WHERE entry_id = :entryId) AS source ON source.tab_id = favorites.tab_id WHERE favorites.playlist_id = $FAVORITES_PLAYLIST_ID)")
    fun playlistEntryExistsInFavorites(entryId: Int): LiveData<Boolean>

    @Query("SELECT EXISTS(SELECT * FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID AND tab_id = :tabId)")
    suspend fun tabExistsInFavorites(tabId: String): Boolean

    @Query("UPDATE playlist_entry SET transpose = :transpose WHERE playlist_id = $FAVORITES_PLAYLIST_ID AND tab_id = :tabId")
    suspend fun updateFavoriteTabTransposition(tabId: String, transpose: Int)

    @Query("UPDATE playlist_entry SET transpose = :transpose WHERE entry_id = :entryId")
    suspend fun updateEntryTransposition(entryId: Int, transpose: Int)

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

    @Query("SELECT * FROM chord_variation WHERE chord_id = :chordId AND instrument = :instrument")
    suspend fun getChordVariations(chordId: String, instrument: Instrument): List<ChordVariation>

    /**
     * Get one variation for each chordId
     */
    @Query("SELECT * FROM chord_variation WHERE chord_id IN (:chordIds) AND instrument = :instrument GROUP BY chord_id")
    fun getFirstChordVariations(chordIds: List<String>, instrument: Instrument): LiveData<List<ChordVariation>>

    @Query("SELECT * FROM chord_variation WHERE chord_id = :chordId AND instrument = :instrument")
    fun chordVariations(chordId: String, instrument: Instrument): LiveData<List<ChordVariation>>

    @Query("SELECT DISTINCT chord_id FROM chord_variation WHERE chord_id IN (:chordIds) AND instrument = :instrument")
    suspend fun findAll(chordIds: List<String>, instrument: Instrument): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chords: List<ChordVariation>)

    //#endregion

    //#region playlist sync

    /**
     * Every playlist that syncs to a Tabs Lite Plus account: Favorites and user playlists, never Popular
     */
    @Query("SELECT * FROM playlist WHERE id != $TOP_TABS_PLAYLIST_ID")
    suspend fun getSyncablePlaylists(): List<Playlist>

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
     * A playlist's entries in order. If the linked list is broken, it's relinked in place, keeping
     * entry IDs and dates (unlike [getSortedEntriesInPlaylist], which re-adds every entry).
     */
    @Transaction
    suspend fun getOrderedEntriesInPlaylist(playlistId: Int): List<DataPlaylistEntry> {
        val allEntries = getAllEntriesInPlaylist(playlistId)
        return try {
            DataPlaylistEntry.sortLinkedList(allEntries)
        } catch (ex: BrokenLinkedListException) {
            Log.w(TAG, "Relinking broken linked list for playlist $playlistId")
            val byId = allEntries.associateBy { it.entryId }
            val ordered = ex.list.mapNotNull { byId[it.entryId] }.distinctBy { it.entryId }
            relink(ordered.map { it.entryId })
            ordered
        }
    }

    /**
     * Make a local playlist match synced content, creating it if it doesn't exist. Entries that are
     * still in the playlist keep their IDs. Favorites' title and description are never changed.
     */
    @Transaction
    suspend fun applySyncedPlaylist(syncId: String, dateCreated: Long, content: PlaylistSync.Content) {
        val existing = getPlaylistBySyncId(syncId)
        val playlistId = when {
            syncId == PlaylistSync.FAVORITES_SYNC_ID -> FAVORITES_PLAYLIST_ID
            existing == null -> insert(
                Playlist(
                    userCreated = true,
                    title = content.title,
                    dateCreated = dateCreated,
                    dateModified = System.currentTimeMillis(),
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
                    DataPlaylistEntry(playlistId, slot.entry.tabId, null, null, slot.entry.dateAdded, slot.entry.transpose)
                ).toInt()
            }
        }
        relink(orderedEntryIds)
    }

    /**
     * Delete a playlist and its entries because it was deleted on another device. Favorites is never deleted.
     */
    @Transaction
    suspend fun deleteSyncedPlaylist(syncId: String) {
        val playlist = getPlaylistBySyncId(syncId) ?: return
        if (playlist.playlistId == FAVORITES_PLAYLIST_ID || playlist.playlistId == TOP_TABS_PLAYLIST_ID) return
        clearPlaylist(playlist.playlistId)
        deletePlaylist(playlist.playlistId)
    }

    @Query("SELECT * FROM sync_state")
    suspend fun getSyncStates(): List<SyncState>

    @Upsert
    suspend fun upsert(syncState: SyncState)

    @Query("DELETE FROM sync_state WHERE sync_id = :syncId")
    suspend fun deleteSyncState(syncId: String)

    @Query("DELETE FROM sync_state")
    suspend fun clearSyncStates()

    //#endregion

    //#region preference table

    @Query("SELECT * FROM preferences WHERE name = :name")
    fun getLivePreference(name: String): LiveData<Preference?>

    @Query("SELECT value FROM preferences WHERE name = :name")
    suspend fun getPreferenceValue(name: String): String?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(pref: Preference)

    /**
     * Insert any of these preferences that aren't already set, in a single transaction
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPreferences(prefs: List<Preference>)

    @Upsert
    suspend fun upsert(preference: Preference)

    //#endregion

    //#region search suggestions table

    @Upsert
    suspend fun upsert(searchSuggestions: SearchSuggestions)

    /**
     * Gets raw search suggestion data from the database. Note that the query string must be 5
     * characters or fewer - no search suggestions. You should probably use [getSearchSuggestions]
     * unless you specifically need this function
     */
    @Query("SELECT * FROM search_suggestions WHERE `query` = :query")
    fun getRawSearchSuggestions(query: String): LiveData<SearchSuggestions?>

    fun getSearchSuggestions(query: String): LiveData<List<String>> = getRawSearchSuggestions(query.take(5)).map { s ->
        s?.suggestedSearches?.filter { suggestion -> suggestion.contains(other = query, ignoreCase = true) } ?: listOf()
    }

    //#endregion
}
