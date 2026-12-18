package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SongSelectionUiState(
    val selectedEntryIds: Set<Int> = emptySet(),
    val playlists: List<Playlist> = emptyList(),
    val targetPlaylist: Playlist? = null,
) {
    val isSelecting: Boolean get() = selectedEntryIds.isNotEmpty()
}

class SongSelection(
    private val playlists: PlaylistRepository,
    private val scope: CoroutineScope,
    excludedPlaylistId: Int? = null,
) {
    private data class Picked(val entryIds: Set<Int> = emptySet(), val targetPlaylistId: Int? = null)

    private val picked = MutableStateFlow(Picked())

    val state: Flow<SongSelectionUiState> = combine(picked, playlists.observePlaylists()) { picked, all ->
        val targets = all.filter { it.playlistId != excludedPlaylistId }
        SongSelectionUiState(
            selectedEntryIds = picked.entryIds,
            playlists = targets,
            targetPlaylist = targets.find { it.playlistId == picked.targetPlaylistId } ?: targets.firstOrNull(),
        )
    }

    fun toggle(entryId: Int) = picked.update {
        it.copy(entryIds = if (entryId in it.entryIds) it.entryIds - entryId else it.entryIds + entryId)
    }

    fun clear() = picked.update { it.copy(entryIds = emptySet()) }

    fun chooseTarget(playlist: Playlist) = picked.update { it.copy(targetPlaylistId = playlist.playlistId) }

    fun createTarget(title: String, description: String) {
        scope.launch {
            playlists.createUserPlaylist(title, description, from = "selection", logTag = TAG)?.let(::chooseTarget)
        }
    }

    /** Adds in the order [list] shows them. [onMessage] gets nothing if [target] was deleted meanwhile. */
    fun addTo(target: Playlist, list: List<PlaylistTab>, onMessage: (UserMessage) -> Unit) {
        val songs = list.filter { it.entry.entryId in picked.value.entryIds }
        playlists.edit {
            val leavesSomeOut = songs.any { !canAdd(target.playlistId, it.tab) }
            val added = addAllToPlaylist(target.playlistId, songs)
            if (added > 0) UsageMetrics.playlistTabsAdded("selection", added)
            if (leavesSomeOut) {
                onMessage(UserMessage(Message.PrivateTabInSharedPlaylist, isError = true))
            } else if (added > 0) {
                onMessage(UserMessage(Message.SongsAddedToPlaylist, listOf(target.title)))
            }
        }
        clear()
    }

    /**
     * Keeps the songs picked from [list] picked when its entries are replaced by new ones for the
     * same tabs, as Popular's are each time it refreshes.
     */
    fun follow(list: Flow<List<PlaylistTab>>) {
        scope.launch {
            var previous: List<PlaylistTab>? = null
            list.collect { songs ->
                previous?.let { followReplacedEntries(it, songs) }
                previous = songs
            }
        }
    }

    fun unpickRemovedFrom(list: Flow<List<PlaylistTab>>) {
        scope.launch {
            var previous = emptySet<Int>()
            list.collect { songs ->
                val entryIds = songs.mapTo(HashSet()) { it.entry.entryId }
                val removed = previous - entryIds
                if (removed.isNotEmpty()) picked.update { it.copy(entryIds = it.entryIds - removed) }
                previous = entryIds
            }
        }
    }

    private fun followReplacedEntries(old: List<PlaylistTab>, new: List<PlaylistTab>) {
        val newEntryIds = new.mapTo(HashSet()) { it.entry.entryId }
        val gone = old.filter { it.entry.entryId !in newEntryIds }.associateBy { it.entry.entryId }
        if (gone.isEmpty()) return
        picked.update { picked ->
            if (picked.entryIds.none { it in gone }) return@update picked
            val entryIds = picked.entryIds.filterNotTo(LinkedHashSet()) { it in gone }
            for (entryId in picked.entryIds) {
                val tabId = gone[entryId]?.tab?.tabId ?: continue
                new.firstOrNull { it.tab.tabId == tabId && it.entry.entryId !in entryIds }?.let { entryIds += it.entry.entryId }
            }
            picked.copy(entryIds = entryIds)
        }
    }
}
