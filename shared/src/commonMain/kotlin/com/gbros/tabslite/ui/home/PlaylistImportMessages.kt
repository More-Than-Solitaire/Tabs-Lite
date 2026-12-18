package com.gbros.tabslite.ui.home

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.PlaylistRepository.ImportResult
import com.gbros.tabslite.data.playlist.PlaylistBackup
import com.gbros.tabslite.ui.common.UserMessage

internal fun nothingImportedMessage(result: PlaylistBackup.ReadResult): UserMessage {
    val message = when (result) {
        PlaylistBackup.ReadResult.Empty -> Message.PlaylistImportEmptyFile
        PlaylistBackup.ReadResult.NotABackup -> Message.PlaylistImportNotABackup
        PlaylistBackup.ReadResult.Unreadable -> Message.PlaylistImportUnreadable
        is PlaylistBackup.ReadResult.Success -> Message.PlaylistImportNothingFound
    }
    return UserMessage(message, isError = true)
}

internal fun ImportResult.toUserMessage(): UserMessage = when {
    failedPlaylists > 0 -> UserMessage(Message.PlaylistImportPartialFailure, isError = true)
    waitingForInternet -> UserMessage(Message.PlaylistImportDelayedInternetAccess)
    else -> UserMessage(Message.PlaylistImportSuccess)
}
