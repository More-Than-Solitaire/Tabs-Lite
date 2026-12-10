package com.gbros.tabslite.scenarios

import com.gbros.tabslite.R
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
    @get:Rule
    val app = TestApp()

    private val chordTab = "[Verse]\n[tab]{ch:C}Hey there {ch:G}Delilah[/tab]"

    //#region playlist backups

    @Test
    fun exportedPlaylistsCanBeImportedAgain() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newTabScreen(wonderwall.tabId).tapFavorite()
        settle()
        val home = newHome()

        val file = home.exportPlaylists()

        assertEquals(R.string.message_playlist_export_success, home.state.shown().userMessage?.messageStringRef)
        assertTrue(documents.text(file).orEmpty().contains(wonderwall.tabId))

        // a fresh import of the same file finds a backup with something in it
        home.dismissMessage()
        home.importPlaylistsFrom(file)
        assertEquals(R.string.message_playlist_import_success, home.state.shown().userMessage?.messageStringRef)
    }

    @Test
    fun aBackupThatCantBeWrittenSaysSo() = app.scenario {
        val home = newHome()
        documents.unwritable.add("Tabs Lite backup.json")

        home.exportPlaylists()

        val message = home.state.shown().userMessage
        assertEquals(R.string.message_playlist_import_export_unexpected_error, message?.messageStringRef)
        assertEquals(true, message?.isError)
    }

    @Test
    fun aFileThatCantBeOpenedIsReportedAsEmpty() = app.scenario {
        val home = newHome()

        home.importPlaylistsFrom("missing.json")

        assertEquals(R.string.message_playlist_import_empty_file, home.state.shown().userMessage?.messageStringRef)
    }

    @Test
    fun aFileThatIsntABackupSaysSo() = app.scenario {
        val home = newHome()

        home.importPlaylists("Shopping list: milk, eggs")

        assertEquals(R.string.message_playlist_import_not_a_backup, home.state.shown().userMessage?.messageStringRef)
    }

    //#endregion

    //#region tab export

    @Test
    fun aTabIsExportedToPdfAsShown() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.transposeUp()
        settle()

        val file = tab.export(TabFileFormat.Pdf)

        assertEquals(R.string.message_pdf_export_success, tab.state.shown().userMessage?.messageStringRef)
        val pdf = documents.text(file).orEmpty()
        assertTrue(pdf, pdf.startsWith("PDF Hey There Delilah - Plain White T's"))
        assertTrue("the PDF has the transposed chords: $pdf", pdf.contains("{ch:C#}Hey there {ch:G#}Delilah"))
    }

    @Test
    fun aTabIsExportedToChordPro() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)

        val file = tab.export(TabFileFormat.ChordPro)

        assertEquals(R.string.message_export_success, tab.state.shown().userMessage?.messageStringRef)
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
        assertEquals(R.string.message_pdf_export_failed, message?.messageStringRef)
        assertEquals(true, message?.isError)
        assertFalse(documents.exists(file))
    }

    //#endregion

    //#region microphone

    @Test
    fun followingChordsListensToTheMicrophone() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        tab.tapAutoscroll()
        settle()

        tab.startListening()
        settle()

        assertEquals(1, microphone.timesOpened)
        // listening highlights the chord the player is at, starting from the first
        assertEquals("C", tab.state.shown().currentChord?.name)
    }

    @Test
    fun aMicrophoneThatCantBeOpenedFallsBackToTimedScrolling() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        tab.tapAutoscroll()
        settle()
        microphone.failing = true

        tab.startListening()
        settle()

        val message = tab.state.shown().userMessage
        assertEquals(R.string.message_chord_follow_microphone_error, message?.messageStringRef)
        assertEquals(true, message?.isError)
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
    }

    //#endregion
}
