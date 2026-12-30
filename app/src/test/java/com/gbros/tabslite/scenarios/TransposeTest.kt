package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Transposing a tab's chords. */
@RunWith(RobolectricTestRunner::class)
class TransposeTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Tab content with the chords A, Dm and G. */
    private val content = "[Verse]\n[tab]{ch:A}Today is {ch:Dm}gonna be {ch:G}the day[/tab]"

    @Test
    fun quickTapsShowTheLastTransposition() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        settle()

        // tapped faster than the tab is worked out again
        repeat(3) { screen.onTransposeUpClick() }

        val shown = screen.state.shown()
        assertEquals(3, shown.transpose)
        assertEquals(listOf("C", "Fm", "A#"), shown.chordSequence.events.map { it.name })
    }

    @Test
    fun pianoChordsFollowTheTransposition() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.onInstrumentSelected(Instrument.Piano)
        settle()

        screen.onTransposeUpClick()
        screen.onTransposeUpClick()

        assertEquals(listOf("B", "Em", "A"), screen.state.shown().chords.pinnedPianoChords.map { it.chordId })
    }

    @Test
    fun choosingAnEasierKeyTransposesToItAndSaysTheCapoForTheOriginal() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = "[tab]{ch:A#}Today is {ch:F}gonna {ch:Gm}be {ch:D#}the day[/tab]")
        val screen = newTabScreen(tab.tabId)
        settle()
        val easiest = screen.state.shown().keyChoices[1]
        assertEquals(listOf("G", "D", "Em", "C"), easiest.chords)

        screen.onKeyChosen(easiest.transpose)

        val shown = screen.state.shown()
        assertEquals(-3, shown.transpose)
        assertEquals(listOf("G", "D", "Em", "C"), shown.chordSequence.events.map { it.name })
        assertEquals(3, shown.keys?.current?.capo)

        screen.onTransposeResetClick()
        assertEquals(false, screen.state.shown().keys?.isTransposed)
    }

    @Test
    fun easierKeysAreOnlyForAGuitarsShapes() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = "[tab]{ch:A#}Today is {ch:F}gonna {ch:Gm}be the day[/tab]")
        val screen = newTabScreen(tab.tabId)
        screen.onInstrumentSelected(Instrument.Ukulele)
        settle()

        assertEquals(emptyList<Any>(), screen.state.shown().keyChoices)
        // not rated, rather than none being easier
        assertEquals(false, screen.state.shown().hasNoEasierKey)
    }

    @Test
    fun aTabWhoseKeyIsTheEasiestSaysSo() = app.scenario {
        val easy = newTabScreen(backend.addTab(songName = "Wonderwall", content = "[tab]{ch:G}Today is {ch:D}gonna be the day[/tab]").tabId)
        settle()
        assertEquals(true, easy.state.shown().hasNoEasierKey)

        val hard = newTabScreen(backend.addTab(songName = "Creep", content = "[tab]{ch:A#}When you were {ch:F}here before[/tab]").tabId)
        settle()
        assertEquals(false, hard.state.shown().hasNoEasierKey)
    }
}
