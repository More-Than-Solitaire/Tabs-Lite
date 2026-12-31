package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.PlaylistExportFormat
import com.gbros.tabslite.data.PlaylistExportState.Stage
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestPlaylistScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Exporting a playlist's songs, in the edition without accounts, which has it too */
@RunWith(RobolectricTestRunner::class)
class PlaylistExportTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp(Edition.FOSS)

    /** Makes a playlist titled [title] of tabs of [songs] (song to artist), and opens it */
    private fun TestApp.openPlaylist(title: String, vararg songs: Pair<String, String>, transpose: Int = 0): TestPlaylistScreen {
        val home = newHome()
        home.createPlaylist(title)
        val playlist = home.state.shown().playlists.single { it.title == title }
        for ((song, artist) in songs) {
            val tab = newTabScreen(backend.addTab(song, artist, content = "{ch:G}Some lyrics").tabId)
            tab.state.shown()
            repeat(transpose) { tab.onTransposeUpClick() }
            tab.state.shown()
            tab.addToPlaylist(playlist)
            settle()
        }
        return newPlaylistScreen(playlist.playlistId).also { it.state.shown() }
    }

    @Test
    fun eachSongBecomesANumberedFileInAFolderNamedAfterThePlaylist() = app.scenario {
        val playlist = openPlaylist("Gig", "Wonderwall" to "Oasis", "Back in Black" to "AC/DC")

        playlist.exportTo(PlaylistExportFormat.ChordPro, "Out")

        val result = playlist.state.shown().songExport
        assertEquals(Stage.Finished, result.stage)
        assertEquals(2, result.exportedCount)
        assertEquals(listOf("Out/Gig/01 - Wonderwall - Oasis.cho", "Out/Gig/02 - Back in Black - AC_DC.cho"), documents.filesIn("Out"))
        assertTrue(documents.text("Out/Gig/01 - Wonderwall - Oasis.cho")!!.contains("{title: Wonderwall}"))
        playlist.onExportClosed()
        assertEquals(Stage.Idle, playlist.state.shown().songExport.stage)
    }

    @Test
    fun everyFormatWritesAFile() = app.scenario {
        val playlist = openPlaylist("Gig", "Wonderwall" to "Oasis")

        for (format in PlaylistExportFormat.entries.filter { it.tabFormat != null }) {
            playlist.exportTo(format, format.name)
            assertEquals(1, playlist.state.shown().songExport.exportedCount)
            val file = documents.filesIn(format.name).single()
            assertTrue(file, file.endsWith(".${format.tabFormat!!.extension}"))
            assertTrue(file, documents.text(file)!!.contains("Some lyrics"))
        }
    }

    @Test
    fun theSongListHasTitlesAndArtistsInOrder() = app.scenario {
        val playlist = openPlaylist("Gig", "Wonderwall" to "Oasis", "Creep" to "Radiohead", "Traditional" to "")

        val file = playlist.exportSongList()

        assertEquals(3, playlist.state.shown().songExport.exportedCount)
        assertEquals("Wonderwall - Oasis\nCreep - Radiohead\nTraditional\n", documents.text(file))
    }

    @Test
    fun songsAreTransposedAsInThePlaylist() = app.scenario {
        val playlist = openPlaylist("Gig", "Wonderwall" to "Oasis", transpose = 2)
        assertEquals(2, playlist.state.shown().songs.single().entry.transpose)

        playlist.exportTo(PlaylistExportFormat.UltimateGuitar, "Out")
        settle()

        val text = documents.text(documents.filesIn("Out").single())!!
        assertTrue(text, text.contains("[ch]A[/ch]"))
    }

    @Test
    fun aFolderWithThePlaylistsNameIsKept() = app.scenario {
        val playlist = openPlaylist("Gig", "Wonderwall" to "Oasis")
        documents.addFolder("Out/Gig")

        playlist.exportTo(PlaylistExportFormat.Pdf, "Out")
        settle()

        assertEquals(listOf("Out/Gig (1)/01 - Wonderwall - Oasis.pdf"), documents.filesIn("Out"))
    }

    @Test
    fun anExportThatCantBeSavedSaysSo() = app.scenario {
        val playlist = openPlaylist("Gig", "Wonderwall" to "Oasis")
        documents.lockedFolders += "Out"

        playlist.exportTo(PlaylistExportFormat.PlainText, "Out")

        val result = playlist.state.shown().songExport
        assertTrue(result.couldNotWrite)
        assertEquals(0, result.exportedCount)
        playlist.onExportClosed()

        documents.unwritable += "List.txt"
        playlist.exportSongList("List.txt")

        assertTrue(playlist.state.shown().songExport.couldNotWrite)
        assertFalse("an empty file shouldn't be left", documents.exists("List.txt"))
    }

    @Test
    fun downloadedSongsExportOffline() = app.scenario {
        val playlist = openPlaylist("Gig", "Wonderwall" to "Oasis")
        disconnect()

        playlist.exportTo(PlaylistExportFormat.PlainText, "Out")

        assertEquals(1, playlist.state.shown().songExport.exportedCount)
    }
}
