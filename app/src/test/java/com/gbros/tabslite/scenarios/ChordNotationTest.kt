package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Showing chord names in German (H) or solfège (Do Re Mi) notation, for #124
 */
@RunWith(RobolectricTestRunner::class)
class ChordNotationTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun chordsAreShownInEnglishByDefault() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = "[tab]{ch:Bm}Today is {ch:G}gonna be[/tab]")
        assertEquals(ChordNotation.English, newTabScreen(tab.tabId).state.shown().chords.chordNotation)
        assertEquals(ChordNotation.English, newAdvancedSettings().state.shown().chordNotation)
    }

    @Test
    fun theChosenNotationIsUsedOnEveryTab() = app.scenario {
        newAdvancedSettings().setChordNotation(ChordNotation.German)
        settle()

        val tab = backend.addTab(songName = "Wonderwall", content = "[tab]{ch:Bm}Today is {ch:G}gonna be[/tab]")
        val screen = newTabScreen(tab.tabId)
        assertEquals(ChordNotation.German, screen.state.shown().chords.chordNotation)
        assertEquals(ChordNotation.German, screen.state.shown().chords.simplify.notation)
    }

    @Test
    fun chordsStayEnglishBehindTheScenes() = app.scenario {
        newAdvancedSettings().setChordNotation(ChordNotation.Solfege)
        settle()

        val tab = backend.addTab(songName = "Wonderwall", content = "[tab]{ch:Bm}Today is {ch:G}gonna be[/tab]")
        val screen = newTabScreen(tab.tabId)
        // chord following and shape lookups use the English names
        assertEquals(listOf("Bm", "G"), screen.state.shown().chordSequence.events.map { it.name })

        screen.tapChord("Bm")
        assertEquals("Bm", screen.state.shown().chordDetails?.chord)
    }

    @Test
    fun chordsWrittenWithHAreReadAsB() = app.scenario {
        val tab = backend.addTab(songName = "Ein Lied", content = "[tab]{ch:Hm}Heute {ch:G/H}ist[/tab]")
        val screen = newTabScreen(tab.tabId)
        assertEquals(listOf("Bm", "G/B"), screen.state.shown().chordSequence.events.map { it.name })

        screen.onTransposeUpClick()
        assertEquals(listOf("Cm", "G#/C"), screen.state.shown().chordSequence.events.map { it.name })
    }
}
