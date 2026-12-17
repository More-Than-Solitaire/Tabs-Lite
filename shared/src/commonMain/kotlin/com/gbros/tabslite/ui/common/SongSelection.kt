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

/**
 * The songs picked from a list (a long press starts picking, then taps add or remove songs), to
 * add to a playlist together
 */
data class SongSelectionUiState(
    /**
     * The playlist entries of the picked songs
     */
    val selectedEntryIds: Set<Int> = emptySet(),

    /**
     * The playlists the songs can be added to
     */
    val playlists: List<Playlist> = emptyList(),

    /**
     * The playlist picked in the add to playlist dialog
     */
    val targetPlaylist: Playlist? = null,
) {
    /**
     * Whether songs are being picked, so a tap picks a song instead of opening it
     */
    val isSelecting: Boolean get() = selectedEntryIds.isNotEmpty()
}

/**
 * Picking songs from a list to add to a playlist. Part of the screen's view model, running in its
 * [scope].
 */
class SongSelection(
    private val playlists: PlaylistRepository,
    private val scope: CoroutineScope,
    /**
     * The playlist the songs are picked from, which isn't offered as somewhere to add them
     */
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

    /**
     * Pick the song in playlist entry [entryId], or unpick it if it's picked
     */
    fun toggle(entryId: Int) = picked.update {
        it.copy(entryIds = if (entryId in it.entryIds) it.entryIds - entryId else it.entryIds + entryId)
    }

    /**
     * Stop picking songs
     */
    fun clear() = picked.update { it.copy(entryIds = emptySet()) }

    /**
     * Choose the playlist to add the songs to
     */
    fun chooseTarget(playlist: Playlist) = picked.update { it.copy(targetPlaylistId = playlist.playlistId) }

    /**
     * Create a playlist and choose it as the one to add the songs to
     */
    fun createTarget(title: String, description: String) {
        scope.launch {
            playlists.createUserPlaylist(title, description, from = "selection", logTag = TAG)?.let(::chooseTarget)
        }
    }

    /**
     * Add the picked songs in [list] to [target], in the order [list] shows them, and stop picking.
     * Once they're saved, [onMessage] is given what to tell the user: that they were added, or that
     * private tabs among them were left out because [target] is shared with a link. Nothing if none
     * were because [target] was deleted meanwhile.
     */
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
     * Keep the songs picked from [list] picked when its entries are replaced by new ones for the
     * same tabs, as Popular's are each time it refreshes. A picked song that's no longer in the list
     * is unpicked.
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

    /**
     * Unpick the songs picked from [list] when they're removed from it
     */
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
