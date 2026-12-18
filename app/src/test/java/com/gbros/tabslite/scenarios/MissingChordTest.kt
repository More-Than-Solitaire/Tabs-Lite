package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Chords the server has no shapes for: a simpler chord's shapes are shown when there is one, and it's reported once. */
@RunWith(RobolectricTestRunner::class)
class MissingChordTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** The `chord` tag of each warning reported since [reportChords]. */
    private val reported = mutableListOf<String?>()

    /** Sets an error reporter that records each warning's chord in [reported]. */
    private fun reportChords() {
        ErrorReports.reporter = object : ErrorReporter {
            override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) = Unit

            override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) {
                reported += tags["chord"]
            }
        }
    }

    /** Removes the reporter [reportChords] set, which is global, so later tests don't use it. */
    @After
    fun stopReporting() {
        ErrorReports.reporter = ErrorReporter.None
    }

    /** Opens a new tab with [content] on the tab screen. */
    private fun TestApp.openSong(content: String) = newTabScreen(backend.addTab(songName = "Clocks", content = content).tabId)

    @Test
    fun aMissingChordShowsASimplerOneAndIsReportedOnce() = app.scenario {
        reportChords()
        backend.addChord("Asus2", listOf(0, 0, 2, 2, 0, -1))
        val tab = openSong("{ch:Amaj7sus2}Some lyrics")

        tab.tapChord("Amaj7sus2")
        settle()

        val details = tab.state.shown().chordDetails!!
        assertEquals("Amaj7sus2", details.chord)
        assertEquals("Asus2", details.simplerChord)
        assertEquals(listOf("Asus2"), details.variations.map { it.chordId })
        assertEquals(LoadingState.Success, details.loadingState)
        assertTrue(details.missingReported)
        assertEquals(emptyList<Any>(), tab.state.shown().chords.pinnedVariations)

        // opening it again, or another tab with it, asks for nothing and reports nothing
        val requests = backend.chordRequests.size
        tab.closeChord()
        settle()
        tab.tapChord("Amaj7sus2")
        settle()
        openSong("{ch:Amaj7sus2}Other lyrics")
        assertEquals("Asus2", tab.state.shown().chordDetails?.simplerChord)
        assertEquals(listOf<String?>("Amaj7sus2"), reported)
        assertEquals(requests, backend.chordRequests.size)
    }

    @Test
    fun withoutAnErrorReporterNothingSaysItWasReported() = app.scenario {
        backend.addChord("Asus2", listOf(0, 0, 2, 2, 0, -1))
        val tab = openSong("{ch:Amaj7sus2}Some lyrics")

        tab.tapChord("Amaj7sus2")
        settle()

        assertEquals("Asus2", tab.state.shown().chordDetails?.simplerChord)
        assertFalse(tab.state.shown().chordDetails!!.missingReported)
    }

    @Test
    fun aMissingChordWithNoSimplerOneHasNoShapes() = app.scenario {
        val tab = openSong("{ch:Amaj7sus2}Some lyrics")

        tab.tapChord("Amaj7sus2")
        settle()

        val details = tab.state.shown().chordDetails!!
        assertEquals(LoadingState.Success, details.loadingState)
        assertNull(details.simplerChord)
        assertEquals(emptyList<Any>(), details.variations)
    }

    @Test
    fun anotherSpellingShowsTheChordsOwnShapes() = app.scenario {
        reportChords()
        backend.addChord("E7sus4", listOf(0, 0, 2, 0, 2, 0))
        val tab = openSong("{ch:E7sus}Some {ch:E7sus4}lyrics")

        tab.tapChord("E7sus")
        settle()

        val details = tab.state.shown().chordDetails!!
        assertEquals("E7sus", details.chord)
        assertNull(details.simplerChord)
        assertEquals(1, details.variations.size)
        val pinned = tab.state.shown().chords.pinnedVariations
        assertEquals(listOf("E7sus", "E7sus4"), pinned.map { it.chordId })
        assertEquals(2, pinned.map { it.varId }.distinct().size)
        assertEquals(emptyList<String?>(), reported)
    }

    @Test
    fun offlineAChordThatIsntStoredIsntCalledMissing() = app.scenario {
        reportChords()
        backend.addChord("Asus2", listOf(0, 0, 2, 2, 0, -1))
        backend.addChord("C#7", listOf(-1, 2, 4, 3, 4, -1))
        val tab = openSong("{ch:Asus2}Some lyrics")
        backend.failure = FakeTabsBackend.Failure.Offline

        tab.tapChord("C#7")
        settle()
        assertEquals(LoadingState.Error(Message.ChordLoadFailed, "C#7"), tab.state.shown().chordDetails?.loadingState)
        assertEquals(emptyList<String?>(), reported)

        tab.closeChord()
        settle()
        backend.failure = null
        tab.tapChord("C#7")
        settle()
        assertEquals(LoadingState.Success, tab.state.shown().chordDetails?.loadingState)
        assertEquals(listOf("C#7"), tab.state.shown().chordDetails?.variations?.map { it.chordId })
    }
}
