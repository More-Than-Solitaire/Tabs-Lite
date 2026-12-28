package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The songs picked from a list, to add to a playlist or Favorites, or remove from their list, together */
data class SongSelectionUiState(
    /** The playlist entries of the picked songs */
    val selectedEntryIds: Set<Int> = emptySet(),
    /** The playlists the songs can go in, with which have them */
    val checklist: PlaylistChecklistUiState = PlaylistChecklistUiState(),
    /** The user's tags, with which of them the songs have */
    val tagChecklist: TagChecklistUiState = TagChecklistUiState(),
    /** Whether any picked song isn't in Favorites yet */
    val canAddToFavorites: Boolean = false,
    /** Whether every picked song can be removed from the list it's in; Popular's can't */
    val canRemove: Boolean = false,
) {
    /** Whether any songs are picked */
    val isSelecting: Boolean get() = selectedEntryIds.isNotEmpty()
}

/** Picking songs from a list to add somewhere or remove together, as part of a screen's ViewModel */
class SongSelection(
    /** Where the playlists come from and the songs are added */
    private val playlists: PlaylistRepository,
    /** The user's tags, to add to the songs */
    private val tags: TagRepository,
    /** The ViewModel's scope, which its work runs in */
    private val scope: CoroutineScope,
    /** A playlist not in the checklist (the one they're picked from) */
    excludedPlaylistId: Int? = null,
) {
    /** The picked playlist entries, before they're combined with the playlists */
    private val picked = MutableStateFlow(emptySet<Int>())

    /** What's picked and the playlists it can go in, for a screen to combine with its songs */
    class Picks internal constructor(
        /** The picked playlist entries */
        private val entryIds: Set<Int>,
        /** The playlists the songs can go in */
        private val playlists: List<Playlist>,
        /** The IDs of the tabs in each playlist, by its ID; empty while nothing is picked */
        private val tabsInPlaylists: Map<Int, Set<String>>,
        /** The user's tags */
        private val tags: List<SongTag>,
        /** The IDs of the tabs with each tag, by its ID */
        private val tabsByTag: Map<Int, Set<String>>,
    ) {
        /** What the screen shows about the songs picked from [songs], of which those in [removable] can be removed */
        fun uiState(songs: List<PlaylistTab>, removable: List<PlaylistTab>, favoriteTabIds: Set<String>): SongSelectionUiState {
            val tabIds = if (entryIds.isEmpty()) emptySet() else songs.filter { it.entry.entryId in entryIds }.mapTo(HashSet()) { it.tab.tabId }
            return SongSelectionUiState(
                selectedEntryIds = entryIds,
                checklist = PlaylistChecklistUiState.of(playlists, tabIds, tabsInPlaylists),
                tagChecklist = TagChecklistUiState.of(tags, tabIds, tabsByTag),
                canAddToFavorites = tabIds.any { it !in favoriteTabIds },
                canRemove = entryIds.isNotEmpty() && removable.mapTo(HashSet()) { it.entry.entryId }.containsAll(entryIds),
            )
        }
    }

    /** What's picked, with the playlists it can go in */
    @OptIn(ExperimentalCoroutinesApi::class)
    val picks: Flow<Picks> = combine(
        picked,
        playlists.observePlaylists(),
        // every playlist's tabs are only needed while the checklist can be opened
        picked.map { it.isNotEmpty() }.distinctUntilChanged().flatMapLatest { if (it) playlists.observeTabsInUserPlaylists() else flowOf(emptyMap()) },
        tags.tags,
        tags.tabsByTag,
    ) { entryIds, all, tabsInPlaylists, tags, tabsByTag -> Picks(entryIds, all.filter { it.playlistId != excludedPlaylistId }, tabsInPlaylists, tags, tabsByTag) }

    /** Picks the song in playlist entry [entryId], or unpicks it if it's picked */
    fun toggle(entryId: Int) = picked.update { if (entryId in it) it - entryId else it + entryId }

    /** Picks the songs in playlist entries [entryIds] too */
    fun select(entryIds: Collection<Int>) = picked.update { it + entryIds }

    /** Unpicks every song */
    fun clear() = picked.update { emptySet() }

    /** Creates a playlist, which then shows in the checklist */
    fun createPlaylist(title: String, description: String) {
        scope.launch { playlists.createUserPlaylist(title, description, from = "selection", logTag = TAG) }
    }

    /**
     * Adds the picked songs to the playlists [add], in the order [list] shows them and only where they're missing, and removes
     * them from the playlists [remove]. [onMessage] gets nothing if all of those were deleted meanwhile.
     */
    fun changePlaylists(add: List<Playlist>, remove: List<Playlist>, list: List<PlaylistTab>, onMessage: (UserMessage) -> Unit) {
        val songs = list.filter { it.entry.entryId in picked.value }.map { it.tab to it.entry.transpose }
        if (songs.isNotEmpty() && (add.isNotEmpty() || remove.isNotEmpty())) {
            playlists.edit {
                val change = changePlaylists(songs, add, remove)
                if (change.addedCount > 0) UsageMetrics.playlistTabsAdded("selection", change.addedCount)
                val addedTo = add.filter { it.playlistId in change.added }
                if (change.leftPrivateOut) {
                    onMessage(UserMessage(Message.PrivateTabInSharedPlaylist, isError = true))
                } else if (addedTo.isNotEmpty() || remove.isNotEmpty()) {
                    onMessage(playlistsChangedMessage(addedTo, remove))
                }
            }
        }
        clear()
    }

    /** Makes [change] to the tags of the picked songs, which are in [list] */
    fun changeTags(change: TagRepository.Change, list: List<PlaylistTab>, onMessage: (UserMessage) -> Unit) {
        val tabIds = list.filter { it.entry.entryId in picked.value }.mapTo(LinkedHashSet()) { it.tab.tabId }
        if (tabIds.isNotEmpty()) tags.changeTagsAndSay(tabIds, change, from = "selection", onMessage)
        clear()
    }

    /** Adds the ones that aren't in Favorites yet, in the order [list] shows them. [onMessage] gets nothing if there are none. */
    fun addToFavorites(list: List<PlaylistTab>, onMessage: (UserMessage) -> Unit) {
        val songs = list.filter { it.entry.entryId in picked.value }
        playlists.edit {
            val added = addAllToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, songs)
            repeat(added) { UsageMetrics.favoriteToggled(added = true) }
            if (added > 0) onMessage(UserMessage(Message.SongsAddedToFavorites))
        }
        clear()
    }

    /** Removes the picked songs that are in [list] from the playlist they're in */
    fun removeFrom(list: List<PlaylistTab>) {
        val entryIds = list.map { it.entry.entryId }.filter { it in picked.value }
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
                if (removed.isNotEmpty()) picked.update { it - removed }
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
            if (picked.none { it in gone }) return@update picked
            val entryIds = picked.filterNotTo(LinkedHashSet()) { it in gone }
            for (entryId in picked) {
                val tabId = gone[entryId]?.tab?.tabId ?: continue
                new.firstOrNull { it.tab.tabId == tabId && it.entry.entryId !in entryIds }?.let { entryIds += it.entry.entryId }
            }
            entryIds
        }
    }
}
