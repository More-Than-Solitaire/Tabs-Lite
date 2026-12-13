package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException

/**
 * Create a playlist for the user, counted in the usage metrics as created from [from]. A failure is
 * reported rather than thrown.
 *
 * @return the new playlist, or null if it couldn't be created
 */
internal suspend fun PlaylistRepository.createUserPlaylist(title: String, description: String, from: String, logTag: String): Playlist? = try {
    val playlist = createPlaylist(title, description)
    UsageMetrics.playlistCreated(from, hasDescription = description.isNotBlank())
    playlist
} catch (ex: CancellationException) {
    throw ex
} catch (ex: Exception) {
    ErrorReports.unexpected(logTag, "Couldn't create a playlist", ex, "playlist.create")
    null
}
