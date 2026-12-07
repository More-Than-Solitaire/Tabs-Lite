package com.gbros.tabslite.viewmodel

import com.gbros.tabslite.R
import com.gbros.tabslite.data.PlaylistRepository.ImportResult
import com.gbros.tabslite.data.playlist.PlaylistBackup
import com.gbros.tabslite.view.usermessage.UserMessage

/**
 * The message for a backup that has nothing to import: the file couldn't be read, isn't a backup, or is empty
 */
internal fun nothingImportedMessage(result: PlaylistBackup.ReadResult): UserMessage {
    val message = when (result) {
        PlaylistBackup.ReadResult.Empty -> R.string.message_playlist_import_empty_file
        PlaylistBackup.ReadResult.NotABackup -> R.string.message_playlist_import_not_a_backup
        PlaylistBackup.ReadResult.Unreadable -> R.string.message_playlist_import_unreadable
        is PlaylistBackup.ReadResult.Success -> R.string.message_playlist_import_nothing_found
    }
    return UserMessage(message, isError = true)
}

/**
 * The message telling the user how an import went
 */
internal fun ImportResult.toUserMessage(): UserMessage = when {
    failedPlaylists > 0 -> UserMessage(R.string.message_playlist_import_partial_failure, isError = true)
    waitingForInternet -> UserMessage(R.string.message_playlist_import_delayed_internet_access)
    else -> UserMessage(R.string.message_playlist_import_success)
}
