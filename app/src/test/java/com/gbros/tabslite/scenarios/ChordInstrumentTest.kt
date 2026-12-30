package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The chord shapes shown for each instrument and tuning, and which of those need Pro. */
@RunWith(RobolectricTestRunner::class)
class ChordInstrumentTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Standard guitar tuning. */
    private val guitar = ChordTuning.standard(Instrument.Guitar)!!
    /** DADGAD guitar tuning, a Pro one. */
    private val dadgad = ChordTuning.find(Instrument.Guitar, "D A D G A D")!!
    /** Standard bass tuning. */
    private val bass = ChordTuning.standard(Instrument.Bass)!!
    /** Standard five-string banjo tuning. */
    private val banjo = ChordTuning.standard(Instrument.Banjo)!!
    /** Standard tenor banjo tuning. */
    private val tenorBanjo = ChordTuning.standard(Instrument.TenorBanjo)!!
    /** Standard seven-string guitar tuning. */
    private val sevenString = ChordTuning.standard(Instrument.SevenStringGuitar)!!

    private companion object {
        /** Song content whose only chord is G. */
        const val G_SONG = "{ch:G}Some lyrics"
    }

    /** Adds a G shape for standard guitar, DADGAD, banjo and tenor banjo to the backend. */
    private fun TestApp.addGChords() {
        backend.addChord("G", listOf(3, 0, 0, 0, 2, 3), guitar)
        backend.addChord("G", listOf(0, 0, 0, 0, 5, 5), dadgad)
        backend.addChord("G", listOf(0, 0, 0, 0, 0), banjo)
        backend.addChord("G", listOf(2, 0, 0, 0), tenorBanjo)
    }

    @Test
    fun pinnedChordsAreInTheOrderTheSongPlaysThem() = app.scenario {
        backend.addChord("G", listOf(3, 0, 0, 0, 2, 3), guitar)
        backend.addChord("B", listOf(2, 4, 4, 4, 2, -1), guitar)
        backend.addChord("C", listOf(0, 1, 0, 2, 3, -1), guitar)
        backend.addChord("Am", listOf(0, 1, 2, 2, 0, -1), guitar)
        val tab = newTabScreen(backend.addTab(songName = "Creep", content = "{ch:G}When you {ch:B}were here {ch:C}before {ch:G}again {ch:Am}eyes").tabId)

        assertEquals(listOf("G", "B", "C", "Am"), tab.state.shown().chords.pinnedVariations.map { it.chordId })
    }

    @Test
    fun banjoShowsFiveStringShapes() = app.scenario {
        addGChords()
        val tab = newTabScreen(backend.addTab(songName = "Foggy Mountain Breakdown", content = G_SONG).tabId)
        assertEquals(guitar, tab.state.shown().chords.tuning)

        tab.onInstrumentSelected(Instrument.Banjo)
        settle()

        val chords = tab.state.shown().chords
        assertEquals(Instrument.Banjo, chords.instrument)
        assertEquals(banjo, chords.tuning)
        assertEquals(listOf("G D G B D"), chords.pinnedVariations.map { it.tuning })
        assertEquals(5, chords.pinnedVariations.single().openChordMarkers.size)
    }

    @Test
    fun bassShowsFourStringShapesWithoutPro() = app.scenario {
        addGChords()
        // string 1 (G) first, so the low E is last
        backend.addChord("C", listOf(0, 2, 3, -1), bass)
        val tab = newTabScreen(backend.addTab(songName = "Stand By Me", content = "{ch:C}Some lyrics").tabId)

        tab.onInstrumentSelected(Instrument.Bass)
        settle()

        val chords = tab.state.shown().chords
        assertEquals(Instrument.Bass, chords.instrument)
        assertEquals(bass, chords.tuning)
        val shape = chords.pinnedVariations.single()
        assertEquals("E A D G", shape.tuning)
        assertEquals(listOf(2 to 2, 3 to 3), shape.noteChordMarkers.map { it.string to it.fret }.sortedBy { it.first })
        assertEquals(listOf(1), shape.openChordMarkers.map { it.string })
        assertEquals(listOf(4), shape.mutedChordMarkers.map { it.string })
    }

    @Test
    fun sevenStringGuitarShowsSevenStringShapesOnEveryTab() = app.scenario {
        addGChords()
        // string 1 (high e) first, so the low B is last
        backend.addChord("G", listOf(3, 0, 0, 0, 2, 3, -1), sevenString)
        signInWithPro("user-1")
        newTabScreen(backend.addTab(songName = "Danny Boy", content = G_SONG).tabId)
            .onInstrumentSelected(Instrument.SevenStringGuitar)
        settle()

        val otherTab = newTabScreen(backend.addTab(songName = "Scarborough Fair", content = G_SONG).tabId)
        val chords = otherTab.state.shown().chords
        assertEquals(Instrument.SevenStringGuitar, chords.instrument)
        assertEquals(sevenString, chords.tuning)
        assertEquals(listOf("B E A D G B E"), chords.pinnedVariations.map { it.tuning })
        assertEquals(listOf(7), chords.pinnedVariations.single().mutedChordMarkers.map { it.string })
    }

    @Test
    fun guitarDoesNotDownloadSevenStringShapes() = app.scenario {
        addGChords()
        backend.addChord("G", listOf(3, 0, 0, 0, 2, 3, -1), sevenString)
        signInWithPro("user-1")
        val tab = newTabScreen(backend.addTab(songName = "Danny Boy", content = G_SONG).tabId)
        assertEquals(listOf("E A D G B E"), tab.state.shown().chords.pinnedVariations.map { it.tuning })

        // only the guitar shapes were downloaded, so offline there are no 7-string ones to show
        backend.failure = FakeTabsBackend.Failure.Offline
        tab.onInstrumentSelected(Instrument.SevenStringGuitar)
        settle()
        assertEquals(sevenString, tab.state.shown().chords.tuning)
        assertEquals(emptyList<Any>(), tab.state.shown().chords.pinnedVariations)
    }

    @Test
    fun sevenStringGuitarNeedsPro() = app.scenario {
        addGChords()
        backend.addChord("G", listOf(3, 0, 0, 0, 2, 3, -1), sevenString)
        signIn("user-1")
        val tab = newTabScreen(backend.addTab(songName = "Danny Boy", content = G_SONG).tabId)

        tab.onInstrumentSelected(Instrument.SevenStringGuitar)
        settle()
        assertEquals(Instrument.Guitar, tab.state.shown().chords.instrument)
        assertEquals(listOf("E A D G B E"), tab.state.shown().chords.pinnedVariations.map { it.tuning })
    }

    @Test
    fun proInstrumentsAndTuningsNeedPro() = app.scenario {
        addGChords()
        signIn("user-1")
        val tab = newTabScreen(backend.addTab(songName = "Danny Boy", content = G_SONG).tabId)

        // the chord sheet sends someone without Pro to the account screen instead, but a choice
        // saved while they had Pro falls back to the free ones
        tab.onTuningSelected(dadgad)
        settle()
        assertEquals(guitar, tab.state.shown().chords.tuning)
        assertEquals(listOf("E A D G B E"), tab.state.shown().chords.pinnedVariations.map { it.tuning })

        tab.onInstrumentSelected(Instrument.TenorBanjo)
        settle()
        assertEquals(Instrument.Guitar, tab.state.shown().chords.instrument)
    }

    @Test
    fun proTuningsShowTheirShapesAndApplyToEveryTab() = app.scenario {
        addGChords()
        signInWithPro("user-1")
        newTabScreen(backend.addTab(songName = "Danny Boy", content = G_SONG).tabId).onTuningSelected(dadgad)
        settle()

        val otherTab = newTabScreen(backend.addTab(songName = "Scarborough Fair", content = G_SONG).tabId)
        assertEquals(dadgad, otherTab.state.shown().chords.tuning)
        assertEquals(listOf("D A D G A D"), otherTab.state.shown().chords.pinnedVariations.map { it.tuning })

        // switching instrument and back keeps the guitar's tuning
        otherTab.onInstrumentSelected(Instrument.TenorBanjo)
        settle()
        assertEquals(tenorBanjo, otherTab.state.shown().chords.tuning)
        otherTab.onInstrumentSelected(Instrument.Guitar)
        settle()
        assertEquals(dadgad, otherTab.state.shown().chords.tuning)

        losePro()
        assertEquals(guitar, otherTab.state.shown().chords.tuning)
    }
}
