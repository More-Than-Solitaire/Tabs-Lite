package com.gbros.tabslite.ui.home

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.PlaylistRepository.ImportResult
import com.gbros.tabslite.data.playlist.PlaylistBackup
import com.gbros.tabslite.ui.common.UserMessage

/** The error for a backup with nothing to import: the file couldn't be read, isn't a backup, or is empty */
internal fun nothingImportedMessage(result: PlaylistBackup.ReadResult): UserMessage {
    val message = when (result) {
        PlaylistBackup.ReadResult.Empty -> Message.PlaylistImportEmptyFile
        PlaylistBackup.ReadResult.NotABackup -> Message.PlaylistImportNotABackup
        PlaylistBackup.ReadResult.Unreadable -> Message.PlaylistImportUnreadable
        PlaylistBackup.ReadResult.NewerVersion -> Message.BackupNewerVersion
        is PlaylistBackup.ReadResult.Success -> Message.PlaylistImportNothingFound
    }
    return UserMessage(message, isError = true)
}

/** The message telling the user how an import went */
internal fun ImportResult.toUserMessage(): UserMessage = when {
    failedPlaylists > 0 -> UserMessage(Message.PlaylistImportPartialFailure, isError = true)
    waitingForInternet -> UserMessage(Message.PlaylistImportDelayedInternetAccess)
    settingsNeedPro -> UserMessage(Message.BackupSettingsNeedPro)
    else -> UserMessage(Message.PlaylistImportSuccess)
}
