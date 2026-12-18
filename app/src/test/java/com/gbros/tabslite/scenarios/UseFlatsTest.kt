package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Writing chords with flats instead of sharps. */
@RunWith(RobolectricTestRunner::class)
class UseFlatsTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Tab content with sharp chords (A#, D#m) and a natural one (G). */
    private val content = "[Verse]\n[tab]{ch:A#}Today is {ch:D#m}gonna be {ch:G}the day[/tab]"

    @Test
    fun chordsAreWrittenWithFlatsFromTheMenu() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        assertEquals(listOf("A#", "D#m", "G"), screen.state.shown().chordSequence.events.map { it.name })

        screen.setUseFlats(true)

        assertEquals(true, screen.state.shown().chords.useFlats)
        assertEquals(listOf("Bb", "Ebm", "G"), screen.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun flatsAreRememberedForOtherTabs() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        newTabScreen(tab.tabId).setUseFlats(true)
        settle()

        val other = newTabScreen(tab.tabId)
        assertEquals(listOf("Bb", "Ebm", "G"), other.state.shown().chordSequence.events.map { it.name })

        other.setUseFlats(false)
        assertEquals(listOf("A#", "D#m", "G"), other.state.shown().chordSequence.events.map { it.name })
    }
}
