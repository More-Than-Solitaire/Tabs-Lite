package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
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
            val playlist = try {
                playlists.createPlaylist(title, description)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't create a playlist for the picked songs", ex, "playlist.create")
                return@launch
            }
            UsageMetrics.playlistCreated("selection", hasDescription = description.isNotBlank())
            chooseTarget(playlist)
        }
    }

    /**
     * Add the picked songs in [list] to [target], in the order [list] shows them, and stop picking.
     * Once they're saved, [onAdded] is called if any were added (none are if [target] was deleted
     * meanwhile).
     */
    fun addTo(target: Playlist, list: List<PlaylistTab>, onAdded: () -> Unit) {
        val songs = list.filter { it.entry.entryId in picked.value.entryIds }
        playlists.edit {
            val added = addAllToPlaylist(target.playlistId, songs)
            if (added > 0) {
                UsageMetrics.playlistTabsAdded("selection", added)
                onAdded()
            }
        }
        clear()
    }
}
