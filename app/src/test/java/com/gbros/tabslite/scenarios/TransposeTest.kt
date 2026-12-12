package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TransposeTest {
    @get:Rule
    val app = TestApp()

    private val content = "[Verse]\n[tab]{ch:A}Today is {ch:Dm}gonna be {ch:G}the day[/tab]"

    @Test
    fun quickTapsShowTheLastTransposition() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        settle()

        // tapped faster than the tab is worked out again
        repeat(3) { screen.transposeUp() }

        val shown = screen.state.shown()
        assertEquals(3, shown.transpose)
        assertEquals(listOf("C", "Fm", "A#"), shown.chordSequence.events.map { it.name })
    }

    @Test
    fun pianoChordsFollowTheTransposition() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.chooseInstrument(Instrument.Piano)
        settle()

        screen.transposeUp()
        screen.transposeUp()

        assertEquals(listOf("B", "Em", "A"), screen.state.shown().chords.pinnedPianoChords.map { it.chordId })
    }
}
