package com.gbros.tabslite.scenarios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Exporting and importing files the user picks, and listening to the microphone to follow chords
 */
@RunWith(RobolectricTestRunner::class)
class FilesAndMicrophoneTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Draws the snackbar with the microphone error. */
    @get:Rule
    val compose = createComposeRule()

    /** Tab content with two chords. */
    private val chordTab = "[Verse]\n[tab]{ch:C}Hey there {ch:G}Delilah[/tab]"

    @Test
    fun exportedPlaylistsCanBeImportedAgain() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newTabScreen(wonderwall.tabId).onFavoriteButtonClick()
        settle()
        val home = newHome()

        val file = home.exportPlaylists()

        assertEquals(Message.PlaylistExportSuccess, home.state.shown().userMessage?.message)
        assertTrue(documents.text(file).orEmpty().contains(wonderwall.tabId))

        // a fresh import of the same file finds a backup with something in it
        home.dismissMessage()
        home.importPlaylistsFrom(file)
        assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
    }

    @Test
    fun aBackupThatCantBeWrittenSaysSo() = app.scenario {
        val home = newHome()
        documents.unwritable.add("Tabs Lite backup.json")

        home.exportPlaylists()

        val message = home.state.shown().userMessage
        assertEquals(Message.PlaylistImportExportUnexpectedError, message?.message)
        assertEquals(true, message?.isError)
    }

    @Test
    fun aFileThatCantBeOpenedIsReportedAsEmpty() = app.scenario {
        val home = newHome()

        home.importPlaylistsFrom("missing.json")

        assertEquals(Message.PlaylistImportEmptyFile, home.state.shown().userMessage?.message)
    }

    @Test
    fun aFileThatIsntABackupSaysSo() = app.scenario {
        val home = newHome()

        home.importPlaylists("Shopping list: milk, eggs")

        assertEquals(Message.PlaylistImportNotABackup, home.state.shown().userMessage?.message)
    }

    @Test
    fun aTabIsExportedToPdfAsShown() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.onTransposeUpClick()
        settle()

        val file = tab.export(TabFileFormat.Pdf)

        assertEquals(Message.PdfExportSuccess, tab.state.shown().userMessage?.message)
        // the message offers to open it
        assertEquals(UserMessage.SavedFile(file, "application/pdf"), tab.state.shown().userMessage?.file)
        val pdf = documents.text(file).orEmpty()
        assertTrue(pdf, pdf.startsWith("PDF Hey There Delilah - Plain White T's"))
        assertTrue("the PDF has the transposed chords: $pdf", pdf.contains("{ch:C#}Hey there {ch:G#}Delilah"))
    }

    @Test
    fun aTabIsExportedToChordPro() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)

        val file = tab.export(TabFileFormat.ChordPro)

        assertEquals(Message.ExportSuccess, tab.state.shown().userMessage?.message)
        assertEquals(UserMessage.SavedFile(file, "text/plain"), tab.state.shown().userMessage?.file)
        val chordPro = documents.text(file).orEmpty()
        assertTrue(chordPro, chordPro.contains("{title: Hey There Delilah}"))
        assertTrue(chordPro, chordPro.contains("[C]Hey there [G]Delilah"))
    }

    @Test
    fun aFailedPdfExportLeavesNoFileBehind() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        pdfWriter.failing = true

        val file = tab.export(TabFileFormat.Pdf)

        val message = tab.state.shown().userMessage
        assertEquals(Message.PdfExportFailed, message?.message)
        assertEquals(true, message?.isError)
        assertFalse(documents.exists(file))
    }

    @Test
    fun aTabThatDidntLoadIsNotExportedAsAnEmptyFile() = app.scenario {
        val tab = newTabScreen("missing-tab")
        assertFalse(tab.state.shown().canExport)

        val file = tab.export(TabFileFormat.ChordPro)

        assertEquals(Message.ExportFailed, tab.state.shown().userMessage?.message)
        assertFalse(documents.exists(file))
    }

    @Test
    fun followingChordsListensToTheMicrophone() = app.scenario {
        signIn("player")
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        tab.onAutoscrollButtonClick()
        settle()

        tab.startListening()
        settle()

        assertEquals(1, microphone.timesOpened)
        // listening highlights the chord the player is at, starting from the first
        assertEquals("C", tab.state.shown().currentChord?.name)
    }

    @Test
    fun followingAgainStartsFromThePositionSetNotWhereItLastStopped() = app.scenario {
        signIn("player")
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = "[Verse]\n[tab]{ch:C}Hey {ch:G}there {ch:Am}Delilah {ch:F}what[/tab]").tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        tab.onAutoscrollButtonClick()
        settle()
        tab.startListening()
        settle()
        tab.onFollowPositionSet(3)
        assertEquals("F", tab.state.shown().currentChord?.name)
        tab.stopListening()
        settle()
        assertEquals(null, tab.state.shown().currentChord)

        // the player is back at the start; the tab shouldn't be sent to where it left off
        tab.onFollowPositionSet(0)
        tab.startListening()
        settle()

        assertEquals("C", tab.state.shown().currentChord?.name)
    }

    @Test
    fun aMicrophoneThatCantBeOpenedFallsBackToTimedScrolling() = app.scenario {
        signIn("player")
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        tab.onAutoscrollButtonClick()
        settle()
        microphone.failing = true

        tab.startListening()
        settle()

        val message = tab.state.shown().userMessage
        assertEquals(Message.ChordFollowMicrophoneError, message?.message)
        assertEquals(true, message?.isError)
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
    }

    @Test
    fun theMicrophoneErrorCanBeClosed() = app.scenario {
        signIn("player")
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        tab.onAutoscrollButtonClick()
        settle()
        microphone.failing = true
        tab.startListening()
        settle()
        val message = tab.state.shown().userMessage
        var closed = false
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppTheme { UserMessageSnackbarHost(message = message, onMessageShown = { closed = true }) }
        }
        compose.mainClock.advanceTimeBy(500)

        compose.onNodeWithContentDescription("Dismiss").performClick()
        compose.mainClock.advanceTimeBy(500)

        assertTrue(closed)
        // closing it doesn't bring chord following back until the user picks it again
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
    }
}
