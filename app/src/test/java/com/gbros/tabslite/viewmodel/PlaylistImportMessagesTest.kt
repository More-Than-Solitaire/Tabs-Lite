package com.gbros.tabslite.viewmodel

import com.gbros.tabslite.R
import com.gbros.tabslite.data.PlaylistRepository.ImportResult
import com.gbros.tabslite.data.playlist.PlaylistBackup
import com.gbros.tabslite.view.usermessage.UserMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistImportMessagesTest {

    /** The parts of a message the user sees */
    private fun UserMessage.shown() = Triple(messageStringRef, formatArgs, isError)

    @Test
    fun nothingImportedMessagesAreErrors() {
        assertEquals(
            Triple(R.string.message_playlist_import_empty_file, emptyList<Any>(), true),
            nothingImportedMessage(PlaylistBackup.ReadResult.Empty).shown()
        )
        assertEquals(
            Triple(R.string.message_playlist_import_not_a_backup, emptyList<Any>(), true),
            nothingImportedMessage(PlaylistBackup.ReadResult.NotABackup).shown()
        )
        assertEquals(
            Triple(R.string.message_playlist_import_unreadable, emptyList<Any>(), true),
            nothingImportedMessage(PlaylistBackup.ReadResult.Unreadable).shown()
        )
        assertEquals(
            Triple(R.string.message_playlist_import_nothing_found, emptyList<Any>(), true),
            nothingImportedMessage(PlaylistBackup.ReadResult.Success(emptyList())).shown()
        )
    }

    @Test
    fun success() {
        assertEquals(
            Triple(R.string.message_playlist_import_success, emptyList<Any>(), false),
            ImportResult(failedPlaylists = 0, waitingForInternet = false).toUserMessage().shown()
        )
    }

    @Test
    fun waitingForInternet() {
        assertEquals(
            Triple(R.string.message_playlist_import_delayed_internet_access, emptyList<Any>(), false),
            ImportResult(failedPlaylists = 0, waitingForInternet = true).toUserMessage().shown()
        )
    }

    @Test
    fun failuresOutrankWaitingForInternet() {
        assertEquals(
            Triple(R.string.message_playlist_import_partial_failure, emptyList<Any>(), true),
            ImportResult(failedPlaylists = 1, waitingForInternet = true).toUserMessage().shown()
        )
    }
}
