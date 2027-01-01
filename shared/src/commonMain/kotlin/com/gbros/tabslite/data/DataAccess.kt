package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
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
import com.gbros.tabslite.data.history.Play
import com.gbros.tabslite.data.note.DeviceNote
import com.gbros.tabslite.data.history.RecentTab
import com.gbros.tabslite.data.history.TabPlays
import com.gbros.tabslite.data.playlist.BrokenLinkedListException
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistEntryWithTab
import com.gbros.tabslite.data.playlist.PlaylistSize
import com.gbros.tabslite.data.playlist.TabMembership
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.playlist.SavedTab

import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.Playlist.Companion.FAVORITES_PLAYLIST_ID
import com.gbros.tabslite.data.playlist.Playlist.Companion.FIRST_USER_PLAYLIST_ID
import com.gbros.tabslite.data.playlist.Playlist.Companion.TOP_TABS_PLAYLIST_ID
import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.RemoteSavedSearches
import com.gbros.tabslite.data.sync.RemoteTags
import com.gbros.tabslite.data.sync.SavedSyncState
import com.gbros.tabslite.data.sync.SavedSearchSyncState
import com.gbros.tabslite.data.sync.SavedTagSyncState
import com.gbros.tabslite.data.sync.SearchSyncState
import com.gbros.tabslite.data.sync.StoredSavedSyncState
import com.gbros.tabslite.data.sync.StoredSyncState
import com.gbros.tabslite.data.sync.SyncState
import com.gbros.tabslite.data.sync.TagSyncState
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.SuggestedFix
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.tag.TaggedTab
import com.gbros.tabslite.data.tab.TabName
import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.tab.TabWithTranspose
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.flow.Flow
import kotlin.time.Clock

/** The Room DAO for the app's database */
@Dao
interface DataAccess {
    /** The transposition is null if the tab isn't a favorite */
    @Query("SELECT tabs.*, favorites.transpose FROM tabs LEFT JOIN (SELECT tab_id, transpose FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID) AS favorites ON favorites.tab_id = tabs.id WHERE tabs.id = :tabId LIMIT 1")
    fun observeTabWithFavoriteTranspose(tabId: String): Flow<TabWithTranspose?>

    /** The stored tab with [tabId]; throws if it isn't stored */
    @Query("SELECT * FROM tabs WHERE id = :tabId")
    suspend fun getTabInstance(tabId: String): Tab

    /** In no particular order; tabs not stored yet are left out */
    @Query("SELECT DISTINCT tabs.* FROM tabs INNER JOIN playlist_entry ON tabs.id = playlist_entry.tab_id WHERE playlist_entry.playlist_id = :playlistId")
    suspend fun getTabsInPlaylist(playlistId: Int): List<Tab>

    /** The stored private and pending tabs that [uid] wrote */
    @Query("SELECT * FROM tabs WHERE contributor_user_id = :uid AND status IN ('${Tab.STATUS_PRIVATE}', '${Tab.STATUS_PENDING}')")
    suspend fun getOwnEditableTabs(uid: String): List<Tab>

    /** Marks the downloaded private tabs that [uid] wrote as only on this device, so they're never downloaded again, or forgotten when that fails */
    @Query(
        "UPDATE tabs SET status = '${Tab.STATUS_GONE}', readers = '[]', shared_via = '[]' " +
            "WHERE contributor_user_id = :uid AND status = '${Tab.STATUS_PRIVATE}' AND content != ''"
    )
    suspend fun keepPrivateTabsOf(uid: String)

    /** At most 999 [tabIds], SQLite's variable limit */
    @Query("SELECT * FROM tabs WHERE id IN (:tabIds)")
    suspend fun getTabs(tabIds: List<String>): List<Tab>

    /** Emits null until the tab is stored */
    @Query("SELECT tabs.*, playlist_entry.* FROM tabs INNER JOIN playlist_entry ON tabs.id = playlist_entry.tab_id WHERE playlist_entry.entry_id = :playlistEntryId")
    fun observePlaylistTab(playlistEntryId: Int): Flow<PlaylistTab?>

    /** IDs of the tabs in playlists or with a tag that aren't stored or have no content yet, tabs in playlists first */
    @Query(
        "SELECT DISTINCT saved.tab_id FROM (SELECT tab_id, playlist_id, entry_id FROM playlist_entry UNION ALL SELECT tab_id, -10, 0 FROM tab_tag) AS saved " +
            "LEFT JOIN tabs ON tabs.id = saved.tab_id WHERE tabs.content is NULL OR tabs.content is '' ORDER BY saved.playlist_id DESC, saved.entry_id ASC"
    )
    fun observeEmptySavedTabIds(): Flow<List<String>>

    /** In no particular order, each with its tab if it's stored (null until it is) */
    @Transaction
    @Query("SELECT playlist_entry.* FROM playlist_entry INNER JOIN playlist ON playlist_entry.playlist_id = playlist.id WHERE playlist_entry.playlist_id = :playlistId")
    fun observePlaylistEntries(playlistId: Int): Flow<List<PlaylistEntryWithTab>>

    /** Whether the tab with [tabId] is stored with its content */
    @Query("SELECT EXISTS(SELECT 1 FROM tabs WHERE id = :tabId AND content != '' LIMIT 1)")
    suspend fun existsWithContent(tabId: String): Boolean

    /**
     * Leaves out pending, private, declined, deleted and taken-down tabs (which only their link opens, if anything)
     * unless they're [includeTabId], written by [viewerUid], in a playlist or tagged. Downloaded pending tabs with no author are
     * listed too: the user may have submitted them from version 4.2.0 or older, which had no accounts.
     */
    @Query(
        "SELECT * FROM tabs WHERE song_id = :songId AND (status NOT IN ('${Tab.STATUS_PENDING}', '${Tab.STATUS_PRIVATE}', '${Tab.STATUS_TAKEDOWN}', '${Tab.STATUS_REJECTED}', '${Tab.STATUS_GONE}') OR id = :includeTabId " +
            "OR contributor_user_id = :viewerUid OR id IN (SELECT tab_id FROM playlist_entry) OR id IN (SELECT tab_id FROM tab_tag) " +
            "OR (status = '${Tab.STATUS_PENDING}' AND contributor_user_id = '${Tab.NO_AUTHOR}' AND content != ''))"
    )
    fun getTabsBySongId(songId: String, includeTabId: String? = null, viewerUid: String? = null): Flow<List<Tab>>

    /** The stored tabs of the song named [songName]: only approved ones, unless [allowPending] (then every status) */
    @Query("SELECT * FROM tabs WHERE song_name = :songName AND (:allowPending OR status == '${Tab.STATUS_APPROVED}')")
    fun getTabsBySongName(songName: String, allowPending: Boolean = false): Flow<List<Tab>>

    /** Makes the account [uid] the author of the stored tabs with [tabIds], at most 998 */
    @Query("UPDATE tabs SET contributor_user_id = :uid, contributor_user_name = '' WHERE id IN (:tabIds)")
    suspend fun setAuthor(tabIds: List<String>, uid: String)

    /** Stores [tab], replacing any stored tab with its ID */
    @Upsert
    suspend fun upsert(tab: Tab)

    /** Stores [tabs], replacing any stored tabs with their IDs */
    @Upsert
    suspend fun upsertAll(tabs: List<Tab>)

    /** Stores those of [tabs] that aren't stored yet, leaving the stored ones as they are */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTabsIfMissing(tabs: List<Tab>)

    /**
     * The rest of each tab stays, as search results store it. Returns how many tabs' content was forgotten. Unpublished
     * tabs are kept: one the user deleted elsewhere, stored as pending until it's next opened, may have its only copy here. That includes
     * ones with no author, since the user may have submitted them from version 4.2.0 or older, which had no accounts.
     */
    @Query(
        "UPDATE tabs SET content = '' WHERE content != '' AND id NOT IN (SELECT tab_id FROM playlist_entry) AND id NOT IN (SELECT tab_id FROM tab_tag) AND id NOT IN (:keepTabIds) " +
            "AND status NOT IN ('${Tab.STATUS_REJECTED}', '${Tab.STATUS_GONE}', '${Tab.STATUS_PENDING}', '${Tab.STATUS_PRIVATE}')"
    )
    suspend fun clearContentOfUnsavedTabs(keepTabIds: List<String>): Int

    /**
     * SQLite takes a row's other columns from the row with the maximum when a query has a single
     * `MAX()`, which picks each song's version (window functions need a newer SQLite than Android 7 has).
     */
    @RewriteQueriesToDropUnusedColumns
    @Query("SELECT tabs.*, playlist_entry.entry_id, playlist_entry.playlist_id, " +
            "MAX(COALESCE(playlist.id, -3) * 1000000000 + tabs.votes) AS song_rank FROM tabs " +
            "LEFT JOIN playlist_entry ON tabs.id = playlist_entry.tab_id " +
            "LEFT JOIN playlist ON playlist_entry.playlist_id = playlist.id " +
            "WHERE content != '' AND (tabs.id = :query OR song_name LIKE '%' || :query || '%' OR artist_name LIKE '%' || :query || '%') " +
            "GROUP BY song_id ORDER BY song_rank DESC LIMIT 7")
    fun findMatchingSongs(query: String): Flow<List<TabSuggestion>>

    /** The artists of the downloaded songs, the one with the most voted song first */
    @Query("SELECT artist_name FROM tabs WHERE content != '' GROUP BY artist_name ORDER BY MAX(votes) DESC LIMIT 1000")
    fun observeArtistNames(): Flow<List<String>>

    /** The titles of the downloaded songs, the most voted first */
    @Query("SELECT song_name FROM tabs WHERE content != '' GROUP BY song_name ORDER BY MAX(votes) DESC LIMIT 1000")
    fun observeSongNames(): Flow<List<String>>

    /** Not Favorites or Popular */
    @Query("SELECT * FROM playlist WHERE id >= $FIRST_USER_PLAYLIST_ID")
    fun observePlaylists(): Flow<List<Playlist>>

    /** Not Favorites or Popular */
    @Query("SELECT * FROM playlist WHERE id >= $FIRST_USER_PLAYLIST_ID")
    suspend fun getPlaylists(): List<Playlist>

    /** Renames the playlist and marks it modified at [now], unless it already has [newTitle] */
    @Query("UPDATE playlist SET title = :newTitle, date_modified = :now WHERE id = :playlistId AND title != :newTitle")
    suspend fun updateTitle(playlistId: Int, newTitle: String, now: Long = Clock.System.now().toEpochMilliseconds())

    /** Changes the playlist's description and marks it modified at [now], unless it's already [newDescription] */
    @Query("UPDATE playlist SET description = :newDescription, date_modified = :now WHERE id = :playlistId AND description != :newDescription")
    suspend fun updateDescription(playlistId: Int, newDescription: String, now: Long = Clock.System.now().toEpochMilliseconds())

    /** For sorting by date modified */
    @Query("UPDATE playlist SET date_modified = :now WHERE id = :playlistId")
    suspend fun setModified(playlistId: Int, now: Long = Clock.System.now().toEpochMilliseconds())

    /** Emits null if the playlist doesn't exist (e.g. after it's deleted) */
    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    fun observePlaylist(playlistId: Int): Flow<Playlist?>

    /**
     * Throws if there's none, so use [findPlaylist] for one that may have been deleted (sync deletes
     * playlists deleted on another device at any time).
     */
    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    suspend fun getPlaylist(playlistId: Int): Playlist

    /** The playlist with [playlistId], or null if there's none (e.g. after it's deleted) */
    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    suspend fun findPlaylist(playlistId: Int): Playlist?

    /** The sync IDs of the playlists the tab with [tabId] is in */
    @Query("SELECT DISTINCT playlist.sync_id FROM playlist INNER JOIN playlist_entry ON playlist_entry.playlist_id = playlist.id WHERE playlist_entry.tab_id = :tabId")
    suspend fun getSyncIdsOfPlaylistsWithTab(tabId: String): List<String>

    /** Whether the playlist has a stored private tab in it */
    @Query("SELECT EXISTS (SELECT 1 FROM playlist_entry INNER JOIN tabs ON tabs.id = playlist_entry.tab_id WHERE playlist_entry.playlist_id = :playlistId AND tabs.status = '${Tab.STATUS_PRIVATE}')")
    suspend fun hasPrivateTab(playlistId: Int): Boolean

    /** Stores [playlist], replacing any playlist with its ID */
    @Upsert
    suspend fun upsert(playlist: Playlist): Long

    /** Stores [playlist] unless one with its ID exists; returns the new row's ID, or -1 if it existed */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(playlist: Playlist): Long

    /** Deletes only the playlist's row; [deletePlaylist] also deletes its entries */
    @Query("DELETE FROM playlist WHERE id = :playlistId")
    suspend fun deletePlaylistRow(playlistId: Int)

    /** Deletes a playlist and its entries */
    @Transaction
    suspend fun deletePlaylist(playlistId: Int) {
        clearPlaylist(playlistId)
        deletePlaylistRow(playlistId)
    }

    /** The playlist's last entry (the one with no next link), or null if it's empty */
    @Query("SELECT * FROM playlist_entry WHERE playlist_id = :playlistId AND next_entry_id IS NULL")
    suspend fun getLastEntryInPlaylist(playlistId: Int): PlaylistEntry?

    /** The entry with [entryId], or null if there's none */
    @Query("SELECT * FROM playlist_entry WHERE entry_id = :entryId")
    suspend fun getEntryById(entryId: Int): PlaylistEntry?

    /** Sets the next link of entry [thisEntryId] (null for none) */
    @Query("UPDATE playlist_entry SET next_entry_id = :nextEntryId WHERE entry_id = :thisEntryId")
    suspend fun setNextEntryId(thisEntryId: Int?, nextEntryId: Int?)

    /** Sets the previous link of entry [thisEntryId] (null for none) */
    @Query("UPDATE playlist_entry SET prev_entry_id = :prevEntryId WHERE entry_id = :thisEntryId")
    suspend fun setPrevEntryId(thisEntryId: Int?, prevEntryId: Int?)

    /**
     * [srcPrv] and [srcNxt] must be [src]'s current links, and [src] must not be [destPrv] or
     * [destNxt]; use [moveEntry], which reads the current links and skips moves that change nothing.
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
     * The links are read here rather than taken from the caller, whose copies may be from before an
     * earlier move. Does nothing if either entry is gone or they're in different playlists.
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
     * Returns the removed entry as it was, for [restoreEntry], or null if it was already gone. Its current links
     * are read here, since the caller's copy may be from before a move.
     */
    @Transaction
    suspend fun removeEntryFromPlaylist(entry: PlaylistEntry): PlaylistEntry? =
        getEntryById(entry.entryId)?.also { unlinkAndDelete(it) }

    /**
     * Puts back an entry [removeEntryFromPlaylist] removed, beside a neighbour it had, or at the end if both are gone.
     * Does nothing if its playlist was deleted, or if it's a favorite that was added again.
     */
    @Transaction
    suspend fun restoreEntry(removed: PlaylistEntry) {
        if (getEntryById(removed.entryId) != null) return
        val previous = removed.prevEntryId?.let { getEntryById(it) }
        val next = removed.nextEntryId?.let { getEntryById(it) }
        if (!appendToPlaylist(removed.playlistId, removed.tabId, removed.transpose)) return
        val added = getLastEntryInPlaylist(removed.playlistId) ?: return
        updateDateAdded(added.entryId, removed.dateAdded)
        when {
            previous != null -> moveEntry(added.entryId, previous.entryId, after = true)
            next != null -> moveEntry(added.entryId, next.entryId, after = false)
        }
    }

    /** Sets when the entry was added, in milliseconds since the epoch */
    @Query("UPDATE playlist_entry SET date_added = :dateAdded WHERE entry_id = :entryId")
    suspend fun updateDateAdded(entryId: Int, dateAdded: Long)

    /** Removes the entries with [entryIds] from their playlists, skipping ones that are already gone */
    @Transaction
    suspend fun removeEntries(entryIds: Collection<Int>) {
        for (entryId in entryIds) {
            unlinkAndDelete(getEntryById(entryId) ?: continue)
        }
    }

    /** Removes every entry of the tab from the playlist, linking the neighbours of each to each other */
    @Transaction
    suspend fun removeTabFromPlaylist(tabId: String, playlistId: Int) {
        for (entryId in getEntryIdsOfTab(playlistId, tabId)) {
            unlinkAndDelete(getEntryById(entryId) ?: continue)
        }
    }

    /** IDs of the tab's entries in the playlist */
    @Query("SELECT entry_id FROM playlist_entry WHERE playlist_id = :playlistId AND tab_id = :tabId")
    suspend fun getEntryIdsOfTab(playlistId: Int, tabId: String): List<Int>

    /** IDs of the tab's entries in every playlist, Favorites and Popular included */
    @Query("SELECT entry_id FROM playlist_entry WHERE tab_id = :tabId")
    suspend fun getEntryIdsOfTabInAllPlaylists(tabId: String): List<Int>

    /** Deletes only the stored tab; [deleteTab] also removes it from playlists */
    @Query("DELETE FROM tabs WHERE id = :tabId")
    suspend fun deleteTabRow(tabId: String)

    /** Removes the tab from every playlist (Favorites and Popular included), relinking them, and from its tags, and deletes the stored tab */
    @Transaction
    suspend fun deleteTab(tabId: String) {
        for (entryId in getEntryIdsOfTabInAllPlaylists(tabId)) {
            unlinkAndDelete(getEntryById(entryId) ?: continue)
        }
        removeAllTagsFromTab(tabId)
        deleteTabRow(tabId)
    }

    /** Every saved search, in no particular order */
    @Query("SELECT * FROM saved_search")
    fun observeSavedSearches(): Flow<List<SavedSearch>>

    /** Every saved search, first saved first */
    @Query("SELECT * FROM saved_search ORDER BY date_created, id")
    suspend fun getSavedSearches(): List<SavedSearch>

    /** The saved search with [id], or null if there's none */
    @Query("SELECT * FROM saved_search WHERE id = :id")
    suspend fun findSavedSearch(id: Int): SavedSearch?

    /** How many saved searches there are */
    @Query("SELECT COUNT(*) FROM saved_search")
    suspend fun countSavedSearches(): Int

    /** Stores [search] and returns its ID; throws if its sync ID is taken */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(search: SavedSearch): Long

    /** Stores [search], unless there's one with its ID or sync ID */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNew(search: SavedSearch)

    /** Stores the changed [search] in place of the one with its ID */
    @Update
    suspend fun update(search: SavedSearch)

    /** Deletes the saved search with [id] */
    @Query("DELETE FROM saved_search WHERE id = :id")
    suspend fun deleteSavedSearch(id: Int)

    /** Every tag, in no particular order */
    @Query("SELECT * FROM tag")
    fun observeTags(): Flow<List<SongTag>>

    /** Every tag, in no particular order */
    @Query("SELECT * FROM tag")
    suspend fun getTags(): List<SongTag>

    /** The tag with [tagId], or null if there's none */
    @Query("SELECT * FROM tag WHERE id = :tagId")
    suspend fun findTag(tagId: Int): SongTag?

    /** Every song's tags */
    @Query("SELECT * FROM tab_tag")
    fun observeTaggedTabs(): Flow<List<TaggedTab>>

    /** Every song's tags, first tagged first */
    @Query("SELECT * FROM tab_tag ORDER BY date_added, tab_id")
    suspend fun getTaggedTabs(): List<TaggedTab>

    /** The IDs of the tab's tags */
    @Query("SELECT tag_id FROM tab_tag WHERE tab_id = :tabId")
    fun observeTagIdsOfTab(tabId: String): Flow<List<Int>>

    /** The stored tabs that have a tag, each once */
    @Query("SELECT * FROM tabs WHERE id IN (SELECT tab_id FROM tab_tag)")
    fun observeTabsWithTags(): Flow<List<Tab>>

    /** Stores [tag] and returns its ID; throws if its sync ID is taken */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(tag: SongTag): Long

    /** Tags songs, leaving the ones that already have the tag as they are */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTaggedTabs(tagged: List<TaggedTab>)

    /** How many songs have the tag */
    @Query("SELECT COUNT(*) FROM tab_tag WHERE tag_id = :tagId")
    suspend fun countTabsWithTag(tagId: Int): Int

    /** How many tabs have any tag */
    @Query("SELECT COUNT(DISTINCT tab_id) FROM tab_tag")
    suspend fun countTabsWithTags(): Int

    /** Removes the tag from the tab */
    @Query("DELETE FROM tab_tag WHERE tag_id = :tagId AND tab_id = :tabId")
    suspend fun removeTagFromTab(tagId: Int, tabId: String)

    /** Removes every tag from the tab */
    @Query("DELETE FROM tab_tag WHERE tab_id = :tabId")
    suspend fun removeAllTagsFromTab(tabId: String)

    /** Changes the tag's name and color; [updateOrMergeTag] checks that no other tag has the name */
    @Query("UPDATE tag SET name = :name, color = :color WHERE id = :tagId")
    suspend fun setTag(tagId: Int, name: String, color: String)

    /** Deletes only the tag's own row; [deleteTag] also takes it off its songs */
    @Query("DELETE FROM tag WHERE id = :tagId")
    suspend fun deleteTagRow(tagId: Int)

    /** Takes the tag off every song */
    @Query("DELETE FROM tab_tag WHERE tag_id = :tagId")
    suspend fun removeTagFromAllTabs(tagId: Int)

    /** Gives the songs with the tag [fromTagId] the tag [toTagId] too */
    @Query("INSERT OR IGNORE INTO tab_tag (tag_id, tab_id, date_added) SELECT :toTagId, tab_id, date_added FROM tab_tag WHERE tag_id = :fromTagId")
    suspend fun copyTaggedTabs(fromTagId: Int, toTagId: Int)

    /** Deletes a tag and takes it off its songs */
    @Transaction
    suspend fun deleteTag(tagId: Int) {
        removeTagFromAllTabs(tagId)
        deleteTagRow(tagId)
    }

    /** The tag whose name has the same [SongTag.key] as [name], or null if there's none; [exceptTagId] doesn't count */
    suspend fun findTagByName(name: String, exceptTagId: Int? = null): SongTag? {
        // SQLite can't compare without accents
        val key = SongTag.key(name)
        return getTags().firstOrNull { it.tagId != exceptTagId && SongTag.key(it.name) == key }
    }

    /** Has the saved searches that look for the tag with the sync ID [oldSyncId] look for [newSyncId] instead */
    @Transaction
    suspend fun replaceTagInSavedSearches(oldSyncId: String, newSyncId: String) {
        for (search in getSavedSearches()) {
            if (oldSyncId in search.tags) update(search.copy(tags = search.tags.map { if (it == oldSyncId) newSyncId else it }.distinct()))
        }
    }

    /** Gives the tag the [name] and [color], or moves its songs and saved searches to the other tag of that name if there is one; does nothing if it was deleted */
    @Transaction
    suspend fun updateOrMergeTag(tagId: Int, name: String, color: String) {
        val tag = findTag(tagId) ?: return
        val existing = findTagByName(name, exceptTagId = tagId)
        if (existing == null) {
            setTag(tagId, name, color)
        } else {
            replaceTagInSavedSearches(tag.syncId, existing.syncId)
            copyTaggedTabs(tagId, existing.tagId)
            deleteTag(tagId)
        }
    }

    /**
     * Adds the tags [add] and [create] (made if there's none of that name) to the tabs, and removes the tags
     * [remove]. Returns false if some were left out as there are too many tags, or too many songs with one.
     */
    @Transaction
    suspend fun changeTags(tabIds: List<String>, add: Set<Int>, remove: Set<Int>, create: List<TagRepository.NewTag>, now: Long): Boolean {
        for (tagId in remove) for (tabId in tabIds) removeTagFromTab(tagId, tabId)
        var hadRoom = true
        val tagIds = add.filterTo(LinkedHashSet()) { findTag(it) != null } // it may have been deleted meanwhile
        for ((name, color) in create) {
            val existing = findTagByName(name)
            when {
                existing != null -> tagIds += existing.tagId
                getTags().size >= SongTag.MAX_TAGS -> hadRoom = false
                else -> tagIds += insert(SongTag(name = name, color = color ?: TagColor.suggest(getTags().map { it.color }), dateCreated = now)).toInt()
            }
        }
        for (tagId in tagIds) {
            val room = SongTag.MAX_SONGS - countTabsWithTag(tagId)
            if (tabIds.size > room) hadRoom = false
            insertTaggedTabs(tabIds.take(room.coerceAtLeast(0)).map { TaggedTab(tagId, it, now) })
        }
        return hadRoom
    }

    /** [entry] must have its current links */
    suspend fun unlinkAndDelete(entry: PlaylistEntry) {
        if (entry.prevEntryId != null) setNextEntryId(entry.prevEntryId, entry.nextEntryId)
        if (entry.nextEntryId != null) setPrevEntryId(entry.nextEntryId, entry.prevEntryId)
        deleteEntry(entry.entryId)
        setModified(entry.playlistId)
    }

    /**
     * A tab is only in Favorites once, and nothing is added to a user's playlist that doesn't exist
     * (any more). Favorites takes tabs even before its row is inserted. Returns whether it was added.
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

    /** Adds the tab to the end of the playlist as [appendToPlaylist] does, unless it's already in it; returns whether it was added */
    @Transaction
    suspend fun appendToPlaylistIfMissing(playlistId: Int, tabId: String, transpose: Int): Boolean =
        getEntryIdsOfTab(playlistId, tabId).isEmpty() && appendToPlaylist(playlistId, tabId, transpose)

    /** Stores the new [playlist] with [tabs] (tab ID and transposition) appended, in one transaction; returns its ID */
    @Transaction
    suspend fun insertPlaylistWithTabs(playlist: Playlist, tabs: List<Pair<String, Int>>): Int {
        val playlistId = upsert(playlist).toInt()
        for ((tabId, transpose) in tabs) appendToPlaylist(playlistId, tabId, transpose)
        return playlistId
    }

    /** Stores [entry] and returns its ID; throws if the ID is taken */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: PlaylistEntry): Long

    /** Deletes the entry without relinking its neighbours ([unlinkAndDelete] relinks them) */
    @Query("DELETE FROM playlist_entry WHERE entry_id = :entryId")
    suspend fun deleteEntry(entryId: Int)

    /** Deletes every entry of the playlist */
    @Query("DELETE FROM playlist_entry WHERE playlist_id = :playlistId")
    suspend fun clearPlaylist(playlistId: Int)

    /** Every entry of the playlist, in no particular order */
    @Query("SELECT * FROM playlist_entry WHERE playlist_id = :playlistId")
    suspend fun getAllEntriesInPlaylist(playlistId: Int): List<PlaylistEntry>

    /** Whether the tab is in Favorites, emitted again whenever that may have changed */
    @Query("SELECT EXISTS(SELECT * FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID AND tab_id = :tabId)")
    fun observeTabIsFavorite(tabId: String): Flow<Boolean>

    /** The IDs of the tabs in Favorites, in no particular order */
    @Query("SELECT tab_id FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID")
    fun observeFavoriteTabIds(): Flow<List<String>>

    /** Which of the song's stored tabs are in Favorites or a user playlist, once for each they're in */
    @Query(
        "SELECT DISTINCT playlist_entry.tab_id, playlist_entry.playlist_id FROM playlist_entry INNER JOIN tabs ON tabs.id = playlist_entry.tab_id " +
            "WHERE tabs.song_id = :songId AND (playlist_entry.playlist_id = $FAVORITES_PLAYLIST_ID OR playlist_entry.playlist_id >= $FIRST_USER_PLAYLIST_ID)"
    )
    fun observeSavedTabsOfSong(songId: String): Flow<List<SavedTab>>

    /** The IDs of the user's own playlists the tab is in, each once */
    @Query("SELECT DISTINCT playlist_id FROM playlist_entry WHERE tab_id = :tabId AND playlist_id >= $FIRST_USER_PLAYLIST_ID")
    fun observeUserPlaylistIdsOfTab(tabId: String): Flow<List<Int>>

    /** Every tab in the user's own playlists, once for each playlist it's in */
    @Query("SELECT DISTINCT tab_id, playlist_id FROM playlist_entry WHERE playlist_id >= $FIRST_USER_PLAYLIST_ID")
    fun observeTabsInUserPlaylists(): Flow<List<SavedTab>>

    /** Whether the tab is in Favorites */
    @Query("SELECT EXISTS(SELECT * FROM playlist_entry WHERE playlist_id = $FAVORITES_PLAYLIST_ID AND tab_id = :tabId)")
    suspend fun tabExistsInFavorites(tabId: String): Boolean

    /** Saves the transposition of the tab's Favorites entry */
    @Query("UPDATE playlist_entry SET transpose = :transpose WHERE playlist_id = $FAVORITES_PLAYLIST_ID AND tab_id = :tabId")
    suspend fun updateFavoriteTabTransposition(tabId: String, transpose: Int)

    /** Saves the transposition of the entry */
    @Query("UPDATE playlist_entry SET transpose = :transpose WHERE entry_id = :entryId")
    suspend fun updateEntryTransposition(entryId: Int, transpose: Int)

    /** The draft saved under [editor], or null if there's none */
    @Query("SELECT * FROM tab_draft WHERE editor = :editor")
    suspend fun getTabDraft(editor: String): TabDraft?

    /** Every draft, last edited first; those with no known date are last, the last saved of them first */
    // SQLite sorts null as the smallest, and saving a draft gives it a new rowid
    @Query("SELECT editor, song_id, song_name, artist_name, first_line, edited_at FROM tab_draft ORDER BY edited_at DESC, rowid DESC")
    fun observeDrafts(): Flow<List<DraftSummary>>

    /** The drafts for the song with [songId], in the order of [observeDrafts] */
    @Query("SELECT editor, song_id, song_name, artist_name, first_line, edited_at FROM tab_draft WHERE song_id = :songId ORDER BY edited_at DESC, rowid DESC")
    fun observeDraftsOfSong(songId: String): Flow<List<DraftSummary>>

    /** The editors of the drafts saved for [editor] (its own, and those [saveAnotherTabDraft] numbered), last edited first */
    @Query("SELECT editor FROM tab_draft WHERE editor = :editor OR substr(editor, 1, length(:editor) + 1) = :editor || '${TabDraft.NUMBER_SEPARATOR}' ORDER BY edited_at DESC, rowid DESC")
    suspend fun getTabDraftEditors(editor: String): List<String>

    /** Saves [draft] for its editor without replacing the drafts that has; returns the editor it's saved under, numbered if there were any */
    @Transaction
    suspend fun saveAnotherTabDraft(draft: TabDraft): String {
        val latest = getTabDraftEditors(draft.editor).maxOfOrNull(TabDraft::numberOf)
        val savedUnder = if (latest == null) draft.editor else "${draft.editor}${TabDraft.NUMBER_SEPARATOR}${latest + 1}"
        saveTabDraft(draft.copy(editor = savedUnder))
        return savedUnder
    }

    /** Saves [draft], which was deleted, as it was; under another number if a draft saved since has its editor */
    @Transaction
    suspend fun restoreTabDraft(draft: TabDraft) {
        if (getTabDraft(draft.editor) == null) saveTabDraft(draft)
        else saveAnotherTabDraft(draft.copy(editor = TabDraft.withoutNumber(draft.editor)))
    }

    /** Replaces only what's encoded in the draft saved under [editor], if it's still there */
    @Query("UPDATE tab_draft SET draft = :draft WHERE editor = :editor")
    suspend fun updateTabDraft(editor: String, draft: String)

    /** Saves [draft], replacing any saved for its editor */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveTabDraft(draft: TabDraft)

    /** Deletes the draft saved under [editor] */
    @Query("DELETE FROM tab_draft WHERE editor = :editor")
    suspend fun deleteTabDraft(editor: String)

    /** The fix the account [uid] suggested to the tab that's waiting for review, or null */
    @Query("SELECT * FROM suggested_fix WHERE tab_id = :tabId AND uid = :uid")
    fun observeSuggestedFix(tabId: String, uid: String): Flow<SuggestedFix?>

    /** As [observeSuggestedFix], as it is now */
    @Query("SELECT * FROM suggested_fix WHERE tab_id = :tabId AND uid = :uid")
    suspend fun getSuggestedFix(tabId: String, uid: String): SuggestedFix?

    /** Saves [fix], replacing the account's earlier one to the same tab */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSuggestedFix(fix: SuggestedFix)

    /** Deletes the account's fix to the tab if it still has this [content]: one suggested since then is kept */
    @Query("DELETE FROM suggested_fix WHERE tab_id = :tabId AND uid = :uid AND content = :content")
    suspend fun deleteSuggestedFix(tabId: String, uid: String, content: String)

    /** The tab's saved font size and autoscroll position, or null if it has no settings row */
    @Query("SELECT * FROM tab_settings WHERE tab_id = :tabId")
    suspend fun getTabSettings(tabId: String): TabSettings?

    /** Every tab's saved font size and autoscroll position */
    @Query("SELECT * FROM tab_settings ORDER BY tab_id")
    suspend fun getAllTabSettings(): List<TabSettings>

    /** Creates the tab's settings row, with nothing saved, if it doesn't exist */
    @Query("INSERT OR IGNORE INTO tab_settings (tab_id) VALUES (:tabId)")
    suspend fun ensureTabSettingsRow(tabId: String)

    /** Saves the tab's font size, if it has a settings row */
    @Query("UPDATE tab_settings SET font_size_sp = :fontSizeSp WHERE tab_id = :tabId")
    suspend fun updateTabFontSize(tabId: String, fontSizeSp: Float)

    /** Saves the tab's autoscroll slider position, if it has a settings row */
    @Query("UPDATE tab_settings SET autoscroll_slider_position = :position WHERE tab_id = :tabId")
    suspend fun updateTabAutoscrollPosition(tabId: String, position: Float)

    /**
     * Insert-then-update rather than an UPSERT clause, because SQLite only supports ON CONFLICT DO
     * UPDATE from 3.24 (API 30+) and minSdk is 24.
     */
    @Transaction
    suspend fun setTabFontSize(tabId: String, fontSizeSp: Float) {
        ensureTabSettingsRow(tabId)
        updateTabFontSize(tabId, fontSizeSp)
    }

    /** See [setTabFontSize] */
    @Transaction
    suspend fun setTabAutoscrollPosition(tabId: String, position: Float) {
        ensureTabSettingsRow(tabId)
        updateTabAutoscrollPosition(tabId, position)
    }

    /** One stored variation of each of [chordIds] that has one, for [instrument] in [tuning] */
    @Query("SELECT * FROM chord_variation WHERE chord_id IN (:chordIds) AND instrument = :instrument AND tuning = :tuning GROUP BY chord_id")
    fun observeFirstChordVariations(chordIds: List<String>, instrument: Instrument, tuning: String): Flow<List<ChordVariation>>

    /** Every stored variation of [chordId] for [instrument] in [tuning] */
    @Query("SELECT * FROM chord_variation WHERE chord_id = :chordId AND instrument = :instrument AND tuning = :tuning")
    fun observeChordVariations(chordId: String, instrument: Instrument, tuning: String): Flow<List<ChordVariation>>

    /** Those of [chordIds] that have a stored variation for [instrument] in [tuning] */
    @Query("SELECT DISTINCT chord_id FROM chord_variation WHERE chord_id IN (:chordIds) AND instrument = :instrument AND tuning = :tuning")
    suspend fun findAll(chordIds: List<String>, instrument: Instrument, tuning: String): List<String>

    /** Stores [chords], replacing stored ones with the same ID, instrument and tuning */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chords: List<ChordVariation>)

    /** Favorites and each user playlist (never Popular), with how many tabs each has */
    @Query(
        "SELECT id AS playlistId, TRIM(description) != '' AS hasDescription, " +
            "(SELECT COUNT(*) FROM playlist_entry WHERE playlist_entry.playlist_id = playlist.id) AS tabCount " +
            "FROM playlist WHERE id != $TOP_TABS_PLAYLIST_ID"
    )
    suspend fun getPlaylistSizes(): List<PlaylistSize>

    /** Whether the tab is in Favorites, and whether it's in any user playlist */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM playlist_entry WHERE tab_id = :tabId AND playlist_id = $FAVORITES_PLAYLIST_ID) AS inFavorites, " +
            "EXISTS(SELECT 1 FROM playlist_entry WHERE tab_id = :tabId AND playlist_id >= $FIRST_USER_PLAYLIST_ID) AS inPlaylist"
    )
    suspend fun getTabMembership(tabId: String): TabMembership

    /** How many stored tabs have their content */
    @Query("SELECT COUNT(*) FROM tabs WHERE content != ''")
    suspend fun countDownloadedTabs(): Int

    /** Keep [tabIds] under SQLite's 999 variable limit */
    @Query("SELECT id, song_name, artist_name FROM tabs WHERE id IN (:tabIds)")
    suspend fun getTabNames(tabIds: List<String>): List<TabName>

    /** Favorites syncs too, under its own fixed ID ([PlaylistSync.FAVORITES_SYNC_ID]), but isn't here */
    suspend fun getSyncedUserPlaylists(): List<Playlist> = getPlaylists().filter { playlist -> playlist.syncId.isNotBlank() }

    /** The playlist with [syncId], or null if there's none */
    @Query("SELECT * FROM playlist WHERE sync_id = :syncId")
    suspend fun getPlaylistBySyncId(syncId: String): Playlist?

    /** The value itself means nothing */
    @Query("SELECT (SELECT COUNT(*) FROM playlist) + (SELECT COUNT(*) FROM playlist_entry)")
    fun observePlaylistChanges(): Flow<Int>

    /** Emits whenever something in [getSavedData] may have changed; the value itself means nothing */
    @Query("SELECT (SELECT COUNT(*) FROM playlist) + (SELECT COUNT(*) FROM playlist_entry) + (SELECT COUNT(*) FROM preferences) + (SELECT COUNT(*) FROM sync_state) + (SELECT COUNT(*) FROM tag) + (SELECT COUNT(*) FROM tab_tag) + (SELECT COUNT(*) FROM tag_sync_state)")
    fun observeSavedDataChanges(): Flow<Int>

    /** The stored preferences */
    @Query("SELECT * FROM preferences")
    suspend fun getPreferences(): List<Preference>

    /** What [DatabaseBackup] keeps a copy of */
    @Transaction
    suspend fun getSavedData(): SavedData {
        val syncedHashes = getSyncStates().associate { it.syncId to it.lastSyncedHash }
        val syncedTagHashes = getTagSyncStates().associate { it.syncId to it.lastSyncedHash }
        val favorites = findPlaylist(FAVORITES_PLAYLIST_ID)
        val tagged = getTaggedTabs().groupBy { it.tagId }
        return SavedData(
            playlists = (listOfNotNull(favorites) + getPlaylists()).map { playlist ->
                SavedData.SavedPlaylist(
                    syncId = playlist.syncId,
                    title = playlist.title,
                    description = playlist.description,
                    created = playlist.dateCreated,
                    modified = playlist.dateModified,
                    syncedHash = syncedHashes[playlist.syncId],
                    entries = getOrderedEntriesInPlaylist(playlist.playlistId).map { SavedData.SavedEntry(it.tabId, it.transpose, it.dateAdded) },
                )
            },
            preferences = getPreferences().filter { it.name != Preference.PENDING_SIGN_IN_EMAIL }.associate { it.name to it.value },
            tags = getTags().map { tag ->
                SavedData.SavedTag(tag.syncId, tag.name, tag.color, tag.dateCreated, tagged[tag.tagId].orEmpty().map { SavedData.SavedEntry(it.tabId, d = it.dateAdded) }, syncedTagHashes[tag.syncId])
            },
        )
    }

    /** Stores [data] if this database is new, without even a Favorites playlist; returns whether it was */
    @Transaction
    suspend fun restoreIfNew(data: SavedData): Boolean {
        if (findPlaylist(FAVORITES_PLAYLIST_ID) != null) return false
        for (saved in data.playlists) {
            val isFavorites = saved.syncId == PlaylistSync.FAVORITES_SYNC_ID
            val playlist = Playlist(
                playlistId = if (isFavorites) FAVORITES_PLAYLIST_ID else 0,
                userCreated = true,
                title = saved.title,
                dateCreated = saved.created,
                dateModified = saved.modified,
                description = saved.description,
                syncId = saved.syncId,
            )
            val insertedId = insert(playlist).toInt()
            val playlistId = if (isFavorites) FAVORITES_PLAYLIST_ID else insertedId
            relink(saved.entries.map { entry ->
                insert(PlaylistEntry(playlistId = playlistId, tabId = entry.t, nextEntryId = null, prevEntryId = null, dateAdded = entry.d, transpose = entry.s)).toInt()
            })
            if (saved.syncedHash != null) upsert(SyncState(saved.syncId, saved.syncedHash))
        }
        for (saved in data.tags) {
            val tagId = insert(SongTag(name = saved.name, color = saved.color, syncId = saved.syncId, dateCreated = saved.created)).toInt()
            insertTaggedTabs(saved.entries.map { TaggedTab(tagId, it.t, it.d) })
            if (saved.syncedHash != null) upsert(TagSyncState(saved.syncId, saved.syncedHash))
        }
        upsertPreferences(data.preferences.map { (name, value) -> Preference(name, value) })
        return true
    }

    /** Sets both links of the entry (null for none) */
    @Query("UPDATE playlist_entry SET prev_entry_id = :prevEntryId, next_entry_id = :nextEntryId WHERE entry_id = :entryId")
    suspend fun setLinks(entryId: Int, prevEntryId: Int?, nextEntryId: Int?)

    /** Links the entries into a list in this order */
    suspend fun relink(orderedEntryIds: List<Int>) {
        orderedEntryIds.forEachIndexed { index, entryId ->
            setLinks(entryId, orderedEntryIds.getOrNull(index - 1), orderedEntryIds.getOrNull(index + 1))
        }
    }

    /**
     * This also repairs the playlist: if its linked list is broken, it's relinked in the best order
     * that can be recovered, keeping entry IDs and dates.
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

    /** Relinks the playlist if its linked list is broken */
    suspend fun repairLinks(playlistId: Int) {
        getOrderedEntriesInPlaylist(playlistId)
    }

    /**
     * Null if there's no playlist with [syncId]. Favorites always has one, even before its playlist
     * row exists.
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
     * If the playlist's [localSyncHash] is no longer [expectedLocalHash], nothing is changed, so an
     * edit made while syncing isn't overwritten. Favorites' title and description are never changed.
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
     * If the playlist's [localSyncHash] is no longer [expectedLocalHash], it's kept, so an edit made
     * while syncing isn't lost. Favorites is never deleted.
     */
    @Transaction
    suspend fun deleteSyncedPlaylist(syncId: String, expectedLocalHash: String?): Boolean {
        val playlist = getPlaylistBySyncId(syncId) ?: return false
        if (playlist.playlistId == FAVORITES_PLAYLIST_ID || playlist.playlistId == TOP_TABS_PLAYLIST_ID) return false
        if (localSyncHash(syncId) != expectedLocalHash) return false
        deletePlaylist(playlist.playlistId)
        return true
    }

    /** Every stored sync state */
    @Query("SELECT * FROM sync_state")
    suspend fun getSyncStates(): List<SyncState>

    /** Stores [syncState], replacing any with its sync ID */
    @Upsert
    suspend fun upsert(syncState: SyncState)

    /** Deletes the sync state of [syncId] */
    @Query("DELETE FROM sync_state WHERE sync_id = :syncId")
    suspend fun deleteSyncState(syncId: String)

    /** Deletes every sync state */
    @Query("DELETE FROM sync_state")
    suspend fun clearSyncStates()

    /** The sync states saved for when [accountUid] syncs on this device again */
    @Query("SELECT * FROM saved_sync_state WHERE account_uid = :accountUid")
    suspend fun getSavedSyncStates(accountUid: String): List<SavedSyncState>

    /** Stores [states], replacing any with the same account and sync ID */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedSyncStates(states: List<SavedSyncState>)

    /** Deletes the sync states saved for [accountUid] */
    @Query("DELETE FROM saved_sync_state WHERE account_uid = :accountUid")
    suspend fun deleteSavedSyncStates(accountUid: String)

    /** Changes the local playlist sync ID that saved sync states refer to */
    @Query("UPDATE saved_sync_state SET local_sync_id = :newSyncId WHERE local_sync_id = :oldSyncId")
    suspend fun changeSavedLocalSyncId(oldSyncId: String, newSyncId: String)

    /**
     * [fromUid] is null if no account has synced here. Its sync states are saved for when it
     * returns, as [PlaylistSync.switchAccount] describes.
     */
    @Transaction
    suspend fun switchSyncAccount(fromUid: String?, toUid: String) {
        switchAccount(
            fromUid = fromUid,
            toUid = toUid,
            localSyncIds = getSyncedUserPlaylists().map { it.syncId },
            current = getSyncStates(),
            returning = getSavedSyncStates(toUid),
            deleteSaved = { uid -> deleteSavedSyncStates(uid) },
            clearStates = { clearSyncStates() },
            rename = { oldSyncId, newSyncId ->
                changePlaylistSyncId(oldSyncId, newSyncId)
                changeSavedLocalSyncId(oldSyncId, newSyncId)
            },
            save = { uid, states -> insertSavedSyncStates(states.map { SavedSyncState(uid, it.syncId, it.localSyncId, it.hash, it.encodedContent()) }) },
            restore = { upsert(SyncState(it.syncId, it.hash, it.encodedContent())) },
            accountPreference = Preference.SYNC_ACCOUNT_UID,
        )
    }

    /**
     * What [switchSyncAccount] does, for any kind of what syncs: each keeps its states in tables of its own, which these functions read and
     * write. Call it in a transaction, as a switch that stops halfway would leave sync IDs without their states.
     */
    private suspend fun switchAccount(
        fromUid: String?,
        toUid: String,
        localSyncIds: List<String>,
        current: List<StoredSyncState>,
        returning: List<StoredSavedSyncState>,
        deleteSaved: suspend (uid: String) -> Unit,
        clearStates: suspend () -> Unit,
        rename: suspend (oldSyncId: String, newSyncId: String) -> Unit,
        save: suspend (uid: String, states: List<PlaylistSync.SavedState>) -> Unit,
        restore: suspend (PlaylistSync.SyncedState) -> Unit,
        accountPreference: String,
    ) {
        val switch = PlaylistSync.switchAccount(localSyncIds, current.map { it.toSyncedState() }, returning.map { it.toSavedState() }, RemotePlaylists::newId)

        deleteSaved(toUid)
        if (fromUid != null) deleteSaved(fromUid)
        clearStates()
        // the new IDs are all different from every current one, so renaming one at a time can't clash
        for ((oldSyncId, newSyncId) in switch.renames) if (oldSyncId != newSyncId) rename(oldSyncId, newSyncId)
        // after renaming, as these already have the new local IDs
        if (fromUid != null) save(fromUid, switch.saved)
        for (state in switch.syncStates) restore(state)
        upsert(Preference(accountPreference, toUid))
    }

    //#region syncing tags

    /** Emits at first, and whenever a tag or its songs may have changed; the value itself means nothing */
    @Query("SELECT (SELECT COUNT(*) FROM tag) + (SELECT COUNT(*) FROM tab_tag)")
    fun observeTagChanges(): Flow<Int>

    /** The tag with [syncId], or null if there's none */
    @Query("SELECT * FROM tag WHERE sync_id = :syncId")
    suspend fun getTagBySyncId(syncId: String): SongTag?

    /** The songs with the tag, in no particular order */
    @Query("SELECT * FROM tab_tag WHERE tag_id = :tagId")
    suspend fun getTabsWithTag(tagId: Int): List<TaggedTab>

    /** Every tag as sync compares it with the account's */
    @Transaction
    suspend fun getLocalTags(): List<PlaylistSync.LocalPlaylist> {
        val tagged = getTaggedTabs().groupBy { it.tagId }
        return getTags().map { tag -> PlaylistSync.LocalPlaylist(tag.syncId, tag.dateCreated, contentOf(tag, tagged[tag.tagId].orEmpty())) }
    }

    /** The hash of the tag [syncId] as sync compares it, or null if there's no such tag */
    suspend fun tagSyncHash(syncId: String): String? = getTagBySyncId(syncId)?.let { contentOf(it, getTabsWithTag(it.tagId)).hash }

    /** [tag] with the songs [tagged] as sync compares it */
    private fun contentOf(tag: SongTag, tagged: List<TaggedTab>): PlaylistSync.Content =
        RemoteTags.contentOf(tag.name, tag.color, tagged.map { PlaylistSync.Entry(it.tabId, transpose = 0, dateAdded = it.dateAdded) })

    /**
     * Makes the tag [syncId] match [content], creating it if needed. If its [tagSyncHash] is no longer [expectedLocalHash], nothing is
     * changed, so an edit made while syncing isn't overwritten, and it returns false.
     *
     * If another tag here has the same name, the two become one with the songs of both: the one with the lower sync ID, so every device keeps
     * the same one. The next sync then deletes the other from the account, as its sync state is there but the tag isn't.
     */
    @Transaction
    suspend fun applySyncedTag(syncId: String, dateCreated: Long, content: PlaylistSync.Content, expectedLocalHash: String?): Boolean {
        if (tagSyncHash(syncId) != expectedLocalHash) return false
        val existing = getTagBySyncId(syncId)
        val sameName = findTagByName(content.title, exceptTagId = existing?.tagId)
        if (sameName != null && sameName.syncId < syncId) {
            insertTaggedTabs(content.entries.map { TaggedTab(sameName.tagId, it.tabId, it.dateAdded) })
            if (existing != null) deleteTag(existing.tagId)
            replaceTagInSavedSearches(syncId, sameName.syncId)
            // it may have had all the songs already, and only a change starts the next sync
            setTag(sameName.tagId, sameName.name, sameName.color)
            return true
        }

        val color = RemoteTags.colorOf(content)
        val tagId = existing?.tagId ?: insert(SongTag(name = content.title, color = color, syncId = syncId, dateCreated = dateCreated)).toInt()
        if (existing != null && (existing.name != content.title || existing.color != color)) setTag(tagId, content.title, color)
        val target = content.entries.mapTo(mutableSetOf()) { it.tabId }
        for (tagged in getTabsWithTag(tagId)) if (tagged.tabId !in target) removeTagFromTab(tagId, tagged.tabId)
        insertTaggedTabs(content.entries.map { TaggedTab(tagId, it.tabId, it.dateAdded) })
        if (sameName != null) {
            copyTaggedTabs(sameName.tagId, tagId)
            deleteTag(sameName.tagId)
            replaceTagInSavedSearches(sameName.syncId, syncId)
        }
        return true
    }

    /** Deletes the tag [syncId]. If its [tagSyncHash] is no longer [expectedLocalHash], it's kept, so an edit made while syncing isn't lost, and it returns false. */
    @Transaction
    suspend fun deleteSyncedTag(syncId: String, expectedLocalHash: String?): Boolean {
        val tag = getTagBySyncId(syncId) ?: return false
        if (tagSyncHash(syncId) != expectedLocalHash) return false
        deleteTag(tag.tagId)
        return true
    }

    /** Every tag's sync state */
    @Query("SELECT * FROM tag_sync_state")
    suspend fun getTagSyncStates(): List<TagSyncState>

    /** Stores [syncState], replacing any with its sync ID */
    @Upsert
    suspend fun upsert(syncState: TagSyncState)

    /** Deletes the sync state of the tag [syncId] */
    @Query("DELETE FROM tag_sync_state WHERE sync_id = :syncId")
    suspend fun deleteTagSyncState(syncId: String)

    /** Deletes every tag's sync state */
    @Query("DELETE FROM tag_sync_state")
    suspend fun clearTagSyncStates()

    /** The tags' sync states saved for when [accountUid] syncs on this device again */
    @Query("SELECT * FROM saved_tag_sync_state WHERE account_uid = :accountUid")
    suspend fun getSavedTagSyncStates(accountUid: String): List<SavedTagSyncState>

    /** Stores [states], replacing any with the same account and sync ID */
    @Upsert
    suspend fun insertSavedTagSyncStates(states: List<SavedTagSyncState>)

    /** Deletes the tags' sync states saved for [accountUid] */
    @Query("DELETE FROM saved_tag_sync_state WHERE account_uid = :accountUid")
    suspend fun deleteSavedTagSyncStates(accountUid: String)

    /** Changes the local sync ID that the tags' saved sync states refer to */
    @Query("UPDATE saved_tag_sync_state SET local_sync_id = :newSyncId WHERE local_sync_id = :oldSyncId")
    suspend fun changeSavedLocalTagSyncId(oldSyncId: String, newSyncId: String)

    /** Changes a tag's sync ID */
    @Query("UPDATE tag SET sync_id = :newSyncId WHERE sync_id = :oldSyncId")
    suspend fun changeTagSyncId(oldSyncId: String, newSyncId: String)

    /** As [switchSyncAccount], for tags */
    @Transaction
    suspend fun switchTagSyncAccount(fromUid: String?, toUid: String) {
        switchAccount(
            fromUid = fromUid,
            toUid = toUid,
            localSyncIds = getTags().map { it.syncId },
            current = getTagSyncStates(),
            returning = getSavedTagSyncStates(toUid),
            deleteSaved = { uid -> deleteSavedTagSyncStates(uid) },
            clearStates = { clearTagSyncStates() },
            rename = { oldSyncId, newSyncId ->
                changeTagSyncId(oldSyncId, newSyncId)
                replaceTagInSavedSearches(oldSyncId, newSyncId)
                changeSavedLocalTagSyncId(oldSyncId, newSyncId)
            },
            save = { uid, states -> insertSavedTagSyncStates(states.map { SavedTagSyncState(uid, it.syncId, it.localSyncId, it.hash, it.encodedContent()) }) },
            restore = { upsert(TagSyncState(it.syncId, it.hash, it.encodedContent())) },
            accountPreference = Preference.TAG_SYNC_ACCOUNT_UID,
        )
    }

    //#endregion

    //#region syncing saved searches

    /** Emits at first, and whenever a saved search may have changed; the value itself means nothing */
    @Query("SELECT COUNT(*) FROM saved_search")
    fun observeSavedSearchChanges(): Flow<Int>

    /** The saved search with [syncId], or null if there's none */
    @Query("SELECT * FROM saved_search WHERE sync_id = :syncId")
    suspend fun getSavedSearchBySyncId(syncId: String): SavedSearch?

    /**
     * Makes the saved search [syncId] match [content], creating it if needed. If its content's hash is no longer [expectedLocalHash] (null
     * for none), nothing is changed, so an edit made while syncing isn't overwritten, and it returns false.
     */
    @Transaction
    suspend fun applySyncedSearch(syncId: String, dateCreated: Long, content: PlaylistSync.Content, expectedLocalHash: String?, now: Long): Boolean {
        val existing = getSavedSearchBySyncId(syncId)
        if (existing?.let { RemoteSavedSearches.contentOf(it).hash } != expectedLocalHash) return false
        if (existing == null) {
            insert(RemoteSavedSearches.apply(content, SavedSearch(syncId = syncId, name = null, dateCreated = dateCreated, dateModified = now)))
        } else {
            update(RemoteSavedSearches.apply(content, existing.copy(dateModified = now)))
        }
        return true
    }

    /** Deletes the saved search [syncId]. If its content's hash is no longer [expectedLocalHash], it's kept, so an edit made while syncing isn't lost, and it returns false. */
    @Transaction
    suspend fun deleteSyncedSearch(syncId: String, expectedLocalHash: String?): Boolean {
        val search = getSavedSearchBySyncId(syncId) ?: return false
        if (RemoteSavedSearches.contentOf(search).hash != expectedLocalHash) return false
        deleteSavedSearch(search.id)
        return true
    }

    /** Every saved search's sync state */
    @Query("SELECT * FROM search_sync_state")
    suspend fun getSearchSyncStates(): List<SearchSyncState>

    /** Stores [syncState], replacing any with its sync ID */
    @Upsert
    suspend fun upsert(syncState: SearchSyncState)

    /** Deletes the sync state of the saved search [syncId] */
    @Query("DELETE FROM search_sync_state WHERE sync_id = :syncId")
    suspend fun deleteSearchSyncState(syncId: String)

    /** Deletes every saved search's sync state */
    @Query("DELETE FROM search_sync_state")
    suspend fun clearSearchSyncStates()

    /** The saved searches' sync states kept for when [accountUid] syncs on this device again */
    @Query("SELECT * FROM saved_search_sync_state WHERE account_uid = :accountUid")
    suspend fun getSavedSearchSyncStates(accountUid: String): List<SavedSearchSyncState>

    /** Stores [states], replacing any with the same account and sync ID */
    @Upsert
    suspend fun insertSavedSearchSyncStates(states: List<SavedSearchSyncState>)

    /** Deletes the saved searches' sync states kept for [accountUid] */
    @Query("DELETE FROM saved_search_sync_state WHERE account_uid = :accountUid")
    suspend fun deleteSavedSearchSyncStates(accountUid: String)

    /** Changes the local sync ID that the saved searches' kept sync states refer to */
    @Query("UPDATE saved_search_sync_state SET local_sync_id = :newSyncId WHERE local_sync_id = :oldSyncId")
    suspend fun changeSavedLocalSearchSyncId(oldSyncId: String, newSyncId: String)

    /** Changes a saved search's sync ID */
    @Query("UPDATE saved_search SET sync_id = :newSyncId WHERE sync_id = :oldSyncId")
    suspend fun changeSearchSyncId(oldSyncId: String, newSyncId: String)

    /** As [switchSyncAccount], for saved searches. "Recently played" keeps its sync ID, which is the same in every account. */
    @Transaction
    suspend fun switchSearchSyncAccount(fromUid: String?, toUid: String) {
        switchAccount(
            fromUid = fromUid,
            toUid = toUid,
            localSyncIds = getSavedSearches().map { it.syncId }.filter { it != SavedSearch.RECENTLY_PLAYED_SYNC_ID },
            current = getSearchSyncStates(),
            returning = getSavedSearchSyncStates(toUid),
            deleteSaved = { uid -> deleteSavedSearchSyncStates(uid) },
            clearStates = { clearSearchSyncStates() },
            rename = { oldSyncId, newSyncId ->
                changeSearchSyncId(oldSyncId, newSyncId)
                changeSavedLocalSearchSyncId(oldSyncId, newSyncId)
            },
            save = { uid, states -> insertSavedSearchSyncStates(states.map { SavedSearchSyncState(uid, it.syncId, it.localSyncId, it.hash, it.encodedContent()) }) },
            restore = { upsert(SearchSyncState(it.syncId, it.hash, it.encodedContent())) },
            accountPreference = Preference.SEARCH_SYNC_ACCOUNT_UID,
        )
    }

    //#endregion

    /** Changes a playlist's sync ID */
    @Query("UPDATE playlist SET sync_id = :newSyncId WHERE sync_id = :oldSyncId")
    suspend fun changePlaylistSyncId(oldSyncId: String, newSyncId: String)

    /** Changes the sync ID a sync state is stored under */
    @Query("UPDATE sync_state SET sync_id = :newSyncId WHERE sync_id = :oldSyncId")
    suspend fun changeSyncStateId(oldSyncId: String, newSyncId: String)

    /** Older versions used UUIDs with dashes, which aren't playlist IDs the account accepts */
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

    /** The moderators' answers to the account [uid], latest first */
    @Query("SELECT * FROM review_response WHERE account_uid = :uid ORDER BY reviewed_at DESC, tab_id")
    fun observeReviewResponses(uid: String): Flow<List<ReviewResponse>>

    /** The moderators' answers to the account [uid] */
    @Query("SELECT * FROM review_response WHERE account_uid = :uid")
    suspend fun getReviewResponses(uid: String): List<ReviewResponse>

    /** The moderators' answer about the tab with [tabId], or null if there's none */
    @Query("SELECT * FROM review_response WHERE tab_id = :tabId")
    suspend fun getReviewResponse(tabId: String): ReviewResponse?

    /** Stores [responses], replacing any about the same tabs */
    @Upsert
    suspend fun upsertReviewResponses(responses: List<ReviewResponse>)

    /** Marks the answer about the tab with [tabId] as seen, if it's stored */
    @Query("UPDATE review_response SET is_read = 1 WHERE tab_id = :tabId")
    suspend fun markReviewResponseRead(tabId: String)

    /** Deletes the answer about the tab with [tabId], if it's stored */
    @Query("DELETE FROM review_response WHERE tab_id = :tabId")
    suspend fun deleteReviewResponse(tabId: String)

    /** Deletes every account's answers */
    @Query("DELETE FROM review_response")
    suspend fun deleteReviewResponses()

    /** Stores [responses] as the only answers */
    @Transaction
    suspend fun replaceReviewResponses(responses: List<ReviewResponse>) {
        deleteReviewResponses()
        upsertReviewResponses(responses)
    }

    /** Read them as [Settings] through [SettingsRepository] */
    @Query("SELECT * FROM preferences")
    fun observePreferences(): Flow<List<Preference>>

    /** The stored value of the preference [name], or null if it isn't stored */
    @Query("SELECT value FROM preferences WHERE name = :name")
    suspend fun getPreferenceValue(name: String): String?

    /** Stores [preference], replacing any with its name */
    @Upsert
    suspend fun upsert(preference: Preference)

    /** Deletes the stored value of the preference [name], if there is one */
    @Query("DELETE FROM preferences WHERE name = :name")
    suspend fun deletePreference(name: String)

    /** Saves [preferences] in one write, so nothing sees some of them changed and not others */
    @Upsert
    suspend fun upsertPreferences(preferences: List<Preference>)

    /** Stores [searchSuggestions], replacing any for its query */
    @Upsert
    suspend fun upsert(searchSuggestions: SearchSuggestions)

    /**
     * Stored under [TabRepository.suggestionKey] of the query; read them through
     * [TabRepository.searchSuggestions].
     */
    @Query("SELECT * FROM search_suggestions WHERE `query` = :query")
    fun getRawSearchSuggestions(query: String): Flow<SearchSuggestions?>

    /** This device's note on the tab [tabId] as it changes, or null if it has none */
    @Query("SELECT text FROM device_note WHERE tab_id = :tabId")
    fun observeDeviceNote(tabId: String): Flow<String?>

    /** This device's note on the tab [tabId], or null if it has none */
    @Query("SELECT * FROM device_note WHERE tab_id = :tabId")
    suspend fun getDeviceNote(tabId: String): DeviceNote?

    /** The tabs that have a note on this device */
    @Query("SELECT tab_id FROM device_note")
    suspend fun getDeviceNoteTabIds(): List<String>

    /** Stores [note] in place of the one on the same tab */
    @Upsert
    suspend fun upsert(note: DeviceNote)

    /** Deletes this device's note on the tab [tabId] */
    @Query("DELETE FROM device_note WHERE tab_id = :tabId")
    suspend fun deleteDeviceNote(tabId: String)

    /** Deletes this device's note on the tab [tabId] if it's still [text] */
    @Query("DELETE FROM device_note WHERE tab_id = :tabId AND text = :text")
    suspend fun deleteDeviceNote(tabId: String, text: String)

    /** Stores a new time a tab was opened, and returns its ID */
    @Insert
    suspend fun insert(play: Play): Long

    /** The last time [tabId] was opened, if that or playing it was after [after], in ms since the epoch */
    @Query("SELECT * FROM play_history WHERE tab_id = :tabId AND MAX(opened_at, COALESCE(played_at, 0)) > :after ORDER BY opened_at DESC, id DESC LIMIT 1")
    suspend fun getPlayAfter(tabId: String, after: Long): Play?

    /** Moves the time the tab was opened as [playId] on to [openedAt] */
    @Query("UPDATE play_history SET opened_at = :openedAt WHERE id = :playId")
    suspend fun setOpened(playId: Int, openedAt: Long)

    /** Sets when the tab opened as [playId] was played, if it's still in the history */
    @Query("UPDATE play_history SET played_at = :playedAt WHERE id = :playId")
    suspend fun setPlayed(playId: Int, playedAt: Long)

    /** Records that [tabId] was opened at [openedAt], as the same time as before if that was after [continuesAfter]. Returns its ID. */
    @Transaction
    suspend fun recordOpened(tabId: String, openedAt: Long, continuesAfter: Long): Int {
        val before = getPlayAfter(tabId, continuesAfter) ?: return insert(Play(tabId = tabId, openedAt = openedAt)).toInt()
        setOpened(before.id, openedAt)
        return before.id
    }

    /** Every tab that was opened, once, with when it last was, newest first */
    @Query("SELECT tab_id, MAX(opened_at) AS at FROM play_history GROUP BY tab_id ORDER BY at DESC")
    fun observeOpenedTabs(): Flow<List<RecentTab>>

    /** Every tab that was played, once, with when it last was, newest first */
    @Query("SELECT tab_id, MAX(played_at) AS at FROM play_history WHERE played_at IS NOT NULL GROUP BY tab_id ORDER BY at DESC")
    fun observePlayedTabs(): Flow<List<RecentTab>>

    /** Every tab that was played, once, with its song, when it last was and how many times */
    @Query("SELECT play_history.tab_id, tabs.song_id, MAX(played_at) AS last_at, COUNT(*) AS count FROM play_history LEFT JOIN tabs ON tabs.id = play_history.tab_id WHERE played_at IS NOT NULL GROUP BY play_history.tab_id")
    fun observePlaysOfTabs(): Flow<List<TabPlays>>

    /** The stored tabs that are in the play history, each once */
    @Query("SELECT * FROM tabs WHERE id IN (SELECT tab_id FROM play_history)")
    fun observeTabsInPlayHistory(): Flow<List<Tab>>

    /** The IDs of the song's tabs that are in the play history */
    @Query("SELECT DISTINCT tabs.id FROM tabs INNER JOIN play_history ON play_history.tab_id = tabs.id WHERE tabs.song_id = :songId")
    suspend fun getTabIdsOfSong(songId: String): List<String>

    /** Forgets that the tabs [tabIds] were opened or played */
    @Query("DELETE FROM play_history WHERE tab_id IN (:tabIds)")
    suspend fun removeFromPlayHistory(tabIds: List<String>)

    /** Whether any tab is in the play history */
    @Query("SELECT EXISTS(SELECT 1 FROM play_history)")
    fun observeHasPlayHistory(): Flow<Boolean>

    /** Forgets every tab that was opened or played */
    @Query("DELETE FROM play_history")
    suspend fun clearPlayHistory()

    /** Forgets the times a tab was last opened or played before [before], in ms since the epoch */
    @Query("DELETE FROM play_history WHERE MAX(opened_at, COALESCE(played_at, 0)) < :before")
    suspend fun deletePlaysBefore(before: Long)
}
