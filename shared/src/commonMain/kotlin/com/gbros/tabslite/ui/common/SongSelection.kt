package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.playlist.lastChangedFirst
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The songs picked from a list, to add to a playlist or Favorites, or remove from their list, together */
data class SongSelectionUiState(
    /** The playlist entries of the picked songs */
    val selectedEntryIds: Set<Int> = emptySet(),
    /** The playlists the songs can be added to, last changed first */
    val playlists: List<Playlist> = emptyList(),
    /** The playlist they'd be added to: the one chosen, or else the first of [playlists]; null if there are none */
    val targetPlaylist: Playlist? = null,
    /** Whether any picked song isn't in Favorites yet */
    val canAddToFavorites: Boolean = false,
    /** Whether every picked song can be removed from the list it's in; Popular's can't */
    val canRemove: Boolean = false,
) {
    /** Whether any songs are picked */
    val isSelecting: Boolean get() = selectedEntryIds.isNotEmpty()

    /** This with what can be done with the songs picked from [songs], of which those in [removable] can be removed */
    fun withOptions(songs: List<PlaylistTab>, removable: List<PlaylistTab>, favoriteTabIds: Set<String>): SongSelectionUiState {
        if (!isSelecting) return this
        val removableIds = removable.mapTo(HashSet()) { it.entry.entryId }
        return copy(
            canAddToFavorites = songs.any { it.entry.entryId in selectedEntryIds && it.tab.tabId !in favoriteTabIds },
            canRemove = removableIds.containsAll(selectedEntryIds),
        )
    }
}

/** Picking songs from a list to add somewhere or remove together, as part of a screen's ViewModel */
class SongSelection(
    /** Where the playlists come from and the songs are added */
    private val playlists: PlaylistRepository,
    /** The ViewModel's scope, which its work runs in */
    private val scope: CoroutineScope,
    /** A playlist not offered as somewhere to add the songs (the one they're picked from) */
    excludedPlaylistId: Int? = null,
) {
    /** The picked playlist entries, and the ID of the playlist chosen to add them to */
    private data class Picked(val entryIds: Set<Int> = emptySet(), val targetPlaylistId: Int? = null)

    /** What's picked, before it's combined with the playlists */
    private val picked = MutableStateFlow(Picked())

    /** What's picked, with the playlists it can be added to */
    val state: Flow<SongSelectionUiState> = combine(picked, playlists.observePlaylists()) { picked, all ->
        val targets = all.filter { it.playlistId != excludedPlaylistId }.lastChangedFirst()
        SongSelectionUiState(
            selectedEntryIds = picked.entryIds,
            playlists = targets,
            targetPlaylist = targets.find { it.playlistId == picked.targetPlaylistId } ?: targets.firstOrNull(),
        )
    }

    /** Picks the song in playlist entry [entryId], or unpicks it if it's picked */
    fun toggle(entryId: Int) = picked.update {
        it.copy(entryIds = if (entryId in it.entryIds) it.entryIds - entryId else it.entryIds + entryId)
    }

    /** Picks the songs in playlist entries [entryIds] too */
    fun select(entryIds: Collection<Int>) = picked.update { it.copy(entryIds = it.entryIds + entryIds) }

    /** Unpicks every song, keeping the chosen playlist */
    fun clear() = picked.update { it.copy(entryIds = emptySet()) }

    /** Chooses the playlist to add the songs to */
    fun chooseTarget(playlist: Playlist) = picked.update { it.copy(targetPlaylistId = playlist.playlistId) }

    /** The playlist to add to of those in [shown], which may not have caught up with [chooseTarget] yet; null if there are none */
    fun targetIn(shown: SongSelectionUiState): Playlist? =
        shown.playlists.find { it.playlistId == picked.value.targetPlaylistId } ?: shown.targetPlaylist

    /** Creates a playlist and chooses it as the one to add the songs to */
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

    /** Adds the ones that aren't in Favorites yet, in the order [list] shows them. [onMessage] gets nothing if there are none. */
    fun addToFavorites(list: List<PlaylistTab>, onMessage: (UserMessage) -> Unit) {
        val songs = list.filter { it.entry.entryId in picked.value.entryIds }
        playlists.edit {
            val added = addAllToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, songs)
            repeat(added) { UsageMetrics.favoriteToggled(added = true) }
            if (added > 0) onMessage(UserMessage(Message.SongsAddedToFavorites))
        }
        clear()
    }

    /** Removes the picked songs that are in [list] from the playlist they're in */
    fun removeFrom(list: List<PlaylistTab>) {
        val entryIds = list.map { it.entry.entryId }.filter { it in picked.value.entryIds }
        playlists.edit { removeEntries(entryIds) }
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

    /** Unpicks the songs picked from [list] when they're removed from it */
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

    /** Swaps each picked entry that's in [old] but not [new] for [new]'s entry of the same tab, or unpicks it if there's none */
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
