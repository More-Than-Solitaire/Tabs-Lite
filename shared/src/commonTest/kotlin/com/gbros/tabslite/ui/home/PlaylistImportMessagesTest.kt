package com.gbros.tabslite.ui.home

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.PlaylistRepository.ImportResult
import com.gbros.tabslite.data.playlist.PlaylistBackup
import com.gbros.tabslite.ui.common.UserMessage
import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of the messages a playlist import shows ([nothingImportedMessage] and [toUserMessage]) */
class PlaylistImportMessagesTest {

    /** This message's text, format arguments and whether it's an error */
    private fun UserMessage.shown() = Triple(message, formatArgs, isError)

    @Test
    fun nothingImportedMessagesAreErrors() {
        assertEquals(
            Triple(Message.PlaylistImportEmptyFile, emptyList<Any>(), true),
            nothingImportedMessage(PlaylistBackup.ReadResult.Empty).shown()
        )
        assertEquals(
            Triple(Message.PlaylistImportNotABackup, emptyList<Any>(), true),
            nothingImportedMessage(PlaylistBackup.ReadResult.NotABackup).shown()
        )
        assertEquals(
            Triple(Message.PlaylistImportUnreadable, emptyList<Any>(), true),
            nothingImportedMessage(PlaylistBackup.ReadResult.Unreadable).shown()
        )
        assertEquals(
            Triple(Message.PlaylistImportNothingFound, emptyList<Any>(), true),
            nothingImportedMessage(PlaylistBackup.ReadResult.Success(emptyList())).shown()
        )
    }

    @Test
    fun success() {
        assertEquals(
            Triple(Message.PlaylistImportSuccess, emptyList<Any>(), false),
            ImportResult(failedPlaylists = 0, waitingForInternet = false).toUserMessage().shown()
        )
    }

    @Test
    fun aNewerBackupAndSettingsThatNeedProSaySo() {
        assertEquals(Triple(Message.BackupNewerVersion, emptyList<Any>(), true), nothingImportedMessage(PlaylistBackup.ReadResult.NewerVersion).shown())
        assertEquals(
            Triple(Message.BackupSettingsNeedPro, emptyList<Any>(), false),
            ImportResult(failedPlaylists = 0, waitingForInternet = false, settingsNeedPro = true).toUserMessage().shown()
        )
    }

    @Test
    fun waitingForInternet() {
        assertEquals(
            Triple(Message.PlaylistImportDelayedInternetAccess, emptyList<Any>(), false),
            ImportResult(failedPlaylists = 0, waitingForInternet = true).toUserMessage().shown()
        )
    }

    @Test
    fun failuresOutrankWaitingForInternet() {
        assertEquals(
            Triple(Message.PlaylistImportPartialFailure, emptyList<Any>(), true),
            ImportResult(failedPlaylists = 1, waitingForInternet = true).toUserMessage().shown()
        )
    }
}
