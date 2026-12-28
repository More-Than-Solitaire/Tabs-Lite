package com.gbros.tabslite.data.search

import androidx.sqlite.SQLiteException
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** The searches the user saved. Every edition has them, without an account. */
class SavedSearchRepository(
    /** Where they're stored */
    private val dataAccess: DataAccess,
    /** Says whether the first one was added and explained */
    private val settings: SettingsRepository,
    /** Where [edit]s run */
    private val scope: CoroutineScope,
    /** When searches are saved and changed */
    private val clock: Clock,
    /** Whether this device lists them at all */
    private val available: Boolean = true,
) {
    /** Every saved search, in no particular order */
    val searches: Flow<List<SavedSearchDetails>> = combine(dataAccess.observeSavedSearches(), dataAccess.observeTags()) { searches, tags ->
        searches.map { SavedSearchDetails.of(it, tags) }
    }.distinctUntilChanged()

    /** The saved search with [id], or null once it's deleted */
    fun observe(id: Int): Flow<SavedSearchDetails?> = searches.map { all -> all.firstOrNull { it.id == id } }.distinctUntilChanged()

    /** Whether to explain what saved searches are to someone opening one, as nothing has yet */
    val needsExplaining: Flow<Boolean> = settings.settings.map { !it.savedSearchesExplained }.distinctUntilChanged()

    /** What saved searches are has been explained, so it isn't again */
    suspend fun onExplained() = settings.setSavedSearchesExplained(true)

    /** Backs [lastDeleted] */
    private val _lastDeleted = MutableStateFlow<SavedSearch?>(null)

    /** The search that was just deleted, until the user has been told, which is when they can bring it back */
    val lastDeleted: StateFlow<SavedSearch?> = _lastDeleted.asStateFlow()

    /** Adds "Recently played" if this install never had it, in the background. One that was deleted isn't added again. */
    fun start() {
        if (!available) return
        scope.launch {
            // a full or failing disk: it's tried again on the next start
            try {
                if (settings.settings.first().recentlyPlayedAdded) return@launch
                dataAccess.insertIfNew(SavedSearch.recentlyPlayed(now()))
                settings.setRecentlyPlayedAdded(true)
            } catch (ex: SQLiteException) {
                ErrorReports.unexpected(TAG, "Couldn't add the first saved search: ${ex.message}", ex, "data.default_saved_search")
            }
        }
    }

    /** In the app's scope rather than the screen's, so it's saved even if the screen closes right away. A failure is reported, and [onFailed] called. */
    fun edit(onFailed: () -> Unit = {}, change: suspend SavedSearchRepository.() -> Unit) {
        scope.launch {
            try {
                change()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't save a change to the saved searches: ${ex.message}", ex, "saved_searches.edit")
                onFailed()
            }
        }
    }

    /** Saves [definition] as [name], and returns its ID; null if there's no name or room for it ([SavedSearch.MAX_SAVED_SEARCHES]) */
    suspend fun create(name: String, definition: SearchDefinition): Int? {
        val clean = SavedSearch.cleanName(name)
        if (clean.isEmpty() || dataAccess.countSavedSearches() >= SavedSearch.MAX_SAVED_SEARCHES) return null
        return dataAccess.insert(SavedSearch(name = clean, dateCreated = now()).looksFor(definition)).toInt()
    }

    /** Has the saved search look for [definition] from now on; does nothing if it was deleted */
    suspend fun update(id: Int, definition: SearchDefinition) {
        dataAccess.findSavedSearch(id)?.let { dataAccess.update(it.looksFor(definition).copy(dateModified = now())) }
    }

    /** Renames the saved search; does nothing for an empty name, or if it was deleted */
    suspend fun rename(id: Int, name: String) {
        val clean = SavedSearch.cleanName(name)
        if (clean.isNotEmpty()) dataAccess.findSavedSearch(id)?.let { dataAccess.update(it.copy(name = clean, dateModified = now())) }
    }

    /** Deletes the saved search, which is then [lastDeleted] */
    suspend fun delete(id: Int) {
        val search = dataAccess.findSavedSearch(id) ?: return
        dataAccess.deleteSavedSearch(id)
        _lastDeleted.value = search
    }

    /** The user was told about [lastDeleted] */
    fun onDeletedShown() {
        _lastDeleted.value = null
    }

    /** Brings back [search], as it was. Its sync ID is new, as the account may already have the old one as deleted, which would delete it again. */
    suspend fun restore(search: SavedSearch) {
        dataAccess.insertIfNew(search.copy(syncId = RemotePlaylists.newId(), dateModified = now()))
    }

    /** This search, looking for [definition] */
    private suspend fun SavedSearch.looksFor(definition: SearchDefinition): SavedSearch = copy(
        query = definition.query.trim().take(SavedSearch.MAX_QUERY_LENGTH),
        kinds = definition.kinds.orEmpty().sortedBy { it.ordinal }.map { it.name },
        tags = if (definition.tagIds.isEmpty()) emptyList() else dataAccess.getTags().filter { it.tagId in definition.tagIds }.map { it.syncId },
        recent = definition.recent,
    )

    /** Every saved search for a backup file, except a "Recently played" that's as it was at first, which every install has */
    suspend fun export(): List<SavedSearchBackup> {
        val tags = dataAccess.getTags()
        return dataAccess.getSavedSearches().filterNot { it.isUntouchedDefault }.map { search ->
            SavedSearchBackup(
                name = search.name,
                query = search.query,
                kinds = search.kinds,
                tags = search.tags.mapNotNull { id -> tags.firstOrNull { it.syncId == id }?.name },
                recent = search.recent?.name?.lowercase(),
            )
        }
    }

    /** Adds the searches of a backup file that the user doesn't have yet. Its tags must have been imported first. */
    suspend fun import(searches: List<SavedSearchBackup>) {
        val tags = dataAccess.getTags()
        val existing = dataAccess.getSavedSearches().mapTo(mutableSetOf()) { it.contents }
        for (backup in searches) {
            if (existing.size >= SavedSearch.MAX_SAVED_SEARCHES) return
            val search = SavedSearch(
                name = backup.name?.let(SavedSearch::cleanName)?.ifEmpty { null },
                query = backup.query.trim().take(SavedSearch.MAX_QUERY_LENGTH),
                kinds = TabType.entries.map { it.name }.filter { it in backup.kinds },
                tags = backup.tags.mapNotNull { name -> tags.firstOrNull { SongTag.key(it.name) == SongTag.key(name) }?.syncId },
                recent = Recent.entries.firstOrNull { it.name.equals(backup.recent, ignoreCase = true) },
                dateCreated = now(),
            )
            val looksForSomething = search.query.isNotEmpty() || search.tags.isNotEmpty() || search.recent != null
            // without a name it would show as "Recently played", which only a search of the history is
            if (!looksForSomething || (search.name == null && search.recent == null)) continue
            if (existing.add(search.contents)) dataAccess.insert(search)
        }
    }

    /** What makes two saved searches the same to the user */
    private val SavedSearch.contents: List<Any?> get() = listOf(name, query, kinds.toSet(), tags.toSet(), recent)

    /** The time, in milliseconds */
    private fun now(): Long = clock.now().toEpochMilliseconds()
}

/** Whether this is "Recently played" as every install starts with it */
val SavedSearch.isUntouchedDefault: Boolean
    get() = syncId == SavedSearch.RECENTLY_PLAYED_SYNC_ID && this == SavedSearch.recentlyPlayed(dateCreated).copy(id = id, dateModified = dateModified)
