package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.tab.SimplifiedChordUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Simplifying the chords a tab shows, by level or, with Pro, by kind of chord. */
@RunWith(RobolectricTestRunner::class)
class ChordSimplifyTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Tab content with slash, seventh and ninth chords to simplify. */
    private val content = "[Verse]\n[tab]{ch:D7/G}Today is {ch:Am7}gonna be {ch:A}the day[/tab]\n[tab]{ch:G9}That they're gonna[/tab]"

    @Test
    fun chordsAreShownAsWrittenByDefault() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        assertEquals(listOf("D7/G", "Am7", "A", "G9"), screen.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun aBeginnerSeesSimplerChordsWithoutRepeats() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(0)

        // Am7 becomes A, the same as the chord after it, so that one is dropped
        assertEquals(listOf("D", "A", "G"), screen.state.shown().chordSequence.events.map { it.name })
        assertEquals(0, screen.state.shown().chords.simplify.level)
    }

    @Test
    fun openingSimplifyLeavesTheChordsAsWritten() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyOpened()
        settle()

        assertFalse(screen.state.shown().chords.simplify.active)
        assertEquals(listOf("D7/G", "Am7", "A", "G9"), screen.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun aSimplifiedChordCanBeSwitchedToTheOneTheTabHas() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(1)
        settle()

        screen.tapChord("Am")
        settle()
        assertEquals("Am", screen.state.shown().chordDetails?.chord)
        assertEquals(SimplifiedChordUiState("Am", "Am7", showsOriginal = false), screen.state.shown().chordDetails?.simplified)

        screen.onChordDetailsOriginalChange(true)
        settle()
        assertEquals("Am7", screen.state.shown().chordDetails?.chord)
        // only the sheet changes
        assertEquals(listOf("D", "Am", "A", "G"), screen.state.shown().chordSequence.events.map { it.name })

        screen.onChordDetailsOriginalChange(false)
        settle()
        assertEquals("Am", screen.state.shown().chordDetails?.chord)
    }

    @Test
    fun aChordShownAsWrittenHasNothingToSwitchTo() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(1)
        settle()
        screen.tapChord("A")
        settle()
        assertEquals("A", screen.state.shown().chordDetails?.chord)
        assertNull(screen.state.shown().chordDetails?.simplified)
    }

    @Test
    fun theOpenChordFollowsTheSlider() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(1)
        settle()
        screen.tapChord("Am")
        settle()

        screen.onSimplifyLevelChange(0)
        settle()
        assertEquals("A", screen.state.shown().chordDetails?.chord)

        screen.onSimplifyLevelChange(ChordProfile.ORIGINAL_LEVEL)
        settle()
        assertEquals("Am7", screen.state.shown().chordDetails?.chord)
        assertNull(screen.state.shown().chordDetails?.simplified)
    }

    @Test
    fun openingSimplifyAgainKeepsTheChosenLevel() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(2)
        settle()
        screen.onSimplifyOpened()
        settle()

        assertEquals(2, screen.state.shown().chords.simplify.level)
    }

    @Test
    fun openingSimplifyKeepsCustomizedChords() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        signInWithPro("pro-user")
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyCustomizeToggled(true)
        settle()
        screen.onSimplifyQualityToggled(ChordQuality.MAJ7, keep = false)
        settle()
        val customized = screen.state.shown().chords.simplify
        screen.onSimplifyOpened()
        settle()

        assertEquals(customized, screen.state.shown().chords.simplify)
        assertEquals(true, customized.isCustom)
    }

    @Test
    fun openingSimplifyTurnsOffCustomizeWhenItMatchesALevel() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        signInWithPro("pro-user")
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(2)
        screen.onSimplifyCustomizeToggled(true)
        settle()
        // changed and changed back
        screen.onSimplifyQualityToggled(ChordQuality.MINOR, keep = false)
        settle()
        screen.onSimplifyQualityToggled(ChordQuality.MINOR, keep = true)
        settle()
        screen.onSimplifyOpened()
        settle()

        assertEquals(false, screen.state.shown().chords.simplify.customize)
        assertEquals(2, screen.state.shown().chords.simplify.level)
    }

    @Test
    fun everyChordKeepsRepeatedChordsWhileCustomizing() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = "[tab]{ch:A}one {ch:A}two {ch:Cmaj7}three[/tab]")
        signInWithPro("pro-user")
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyCustomizeToggled(true)
        settle()
        assertEquals(false, screen.state.shown().chords.simplify.customProfile.removeRepeats)
        assertEquals(listOf("A", "A", "Cmaj7"), screen.state.shown().chordSequence.events.map { it.name })

        // simplifying one kind of chord leaves the repeats alone
        screen.onSimplifyQualityToggled(ChordQuality.MAJ7, keep = false)
        settle()
        assertEquals(listOf("A", "A", "C"), screen.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun theLevelIsRememberedForOtherTabs() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        newTabScreen(tab.tabId).onSimplifyLevelChange(2)
        settle()

        val other = newTabScreen(tab.tabId)
        assertEquals(listOf("D7", "Am7", "A", "G7"), other.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun customizingNeedsPro() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        signIn("free-user")
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(1)
        screen.onSimplifyCustomizeToggled(true)
        settle()
        screen.onSimplifyQualityToggled(ChordQuality.DOM7, keep = true)

        // the switch is on, but only the slider's level applies
        assertEquals(true, screen.state.shown().chords.simplify.customize)
        assertEquals(listOf("D", "Am", "A", "G"), screen.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun aProUserCanPickTheChordsToKeep() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        signInWithPro("pro-user")
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(1)
        screen.onSimplifyCustomizeToggled(true)
        settle()
        screen.onSimplifyQualityToggled(ChordQuality.DOM7, keep = true)
        settle()
        screen.onSimplifyQualityToggled(ChordQuality.MINOR, keep = false)

        assertEquals(listOf("D7", "A", "G7"), screen.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun movingTheSliderClearsCustomChanges() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        signInWithPro("pro-user")
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(0)
        screen.onSimplifyCustomizeToggled(true)
        settle()
        screen.onSimplifyQualityToggled(ChordQuality.DOM7, keep = true)
        settle()
        assertEquals(listOf("D7", "A", "G7"), screen.state.shown().chordSequence.events.map { it.name })
        assertEquals(true, screen.state.shown().chords.simplify.isCustom)

        screen.onSimplifyLevelChange(1)
        settle()
        assertEquals(listOf("D", "Am", "A", "G"), screen.state.shown().chordSequence.events.map { it.name })
        assertEquals(false, screen.state.shown().chords.simplify.isCustom)
    }

    @Test
    fun keepingMinorChordsMovesTheSliderUpToMajorsAndMinors() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        signInWithPro("pro-user")
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(0)
        screen.onSimplifyCustomizeToggled(true)
        settle()
        screen.onSimplifyQualityToggled(ChordQuality.MINOR, keep = true)
        settle()

        assertEquals(1, screen.state.shown().chords.simplify.level)
        assertEquals(false, screen.state.shown().chords.simplify.isCustom)
        assertEquals(listOf("D", "Am", "A", "G"), screen.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun droppingMinorChordsMovesTheSliderDownAndShowsItsCustom() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        signInWithPro("pro-user")
        val screen = newTabScreen(tab.tabId)
        screen.onSimplifyLevelChange(2)
        screen.onSimplifyCustomizeToggled(true)
        settle()
        screen.onSimplifyQualityToggled(ChordQuality.MINOR, keep = false)
        settle()

        // 7, m7 and sus4 are still kept on top of majors only
        assertEquals(0, screen.state.shown().chords.simplify.level)
        assertEquals(true, screen.state.shown().chords.simplify.isCustom)
        assertEquals(listOf("D7", "Am7", "A", "G7"), screen.state.shown().chordSequence.events.map { it.name })
    }
}
