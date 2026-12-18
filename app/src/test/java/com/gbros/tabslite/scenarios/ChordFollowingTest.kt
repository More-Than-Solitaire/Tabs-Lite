package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Autoscroll that follows the chords heard through the microphone instead of a timer. */
@RunWith(RobolectricTestRunner::class)
class ChordFollowingTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Tab content with four chords, enough for autoscroll to follow. */
    private val chordTab = "[Verse]\n[tab]{ch:C}Hey there {ch:G}Delilah[/tab]\n[tab]{ch:Am}What's it {ch:F}like[/tab]"

    @Test
    fun autoscrollStartsTimed() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
        assertEquals(true, tab.state.shown().autoscroll.canFollowChords)
        assertEquals(listOf("C", "G", "Am", "F"), tab.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun choosingToFollowChordsIsRememberedForEveryTab() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        assertEquals(AutoscrollMode.FollowChords, tab.state.shown().autoscroll.mode)

        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead", content = chordTab).tabId)
        assertEquals(AutoscrollMode.FollowChords, otherTab.state.shown().autoscroll.mode)
        assertEquals(AutoscrollMode.FollowChords, newAdvancedSettings().state.shown().autoscrollMode)
    }

    @Test
    fun followingListensOnlyWhilePlaying() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        assertEquals(false, tab.state.shown().wantsMicrophone)
        tab.tapAutoscroll()
        settle()
        assertEquals(true, tab.state.shown().wantsMicrophone)
        // not listening yet, so nothing is highlighted
        assertNull(tab.state.shown().currentChord)
        tab.tapAutoscroll()
        settle()
        assertEquals(false, tab.state.shown().wantsMicrophone)
    }

    @Test
    fun refusingTheMicrophoneFallsBackToTimedScrolling() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        tab.tapAutoscroll()
        tab.answerMicrophoneRequest(allow = false)
        settle()
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
        assertEquals(false, tab.state.shown().wantsMicrophone)
        assertEquals(true, tab.state.shown().userMessage != null)

        // picking it again tries again
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        assertEquals(AutoscrollMode.FollowChords, tab.state.shown().autoscroll.mode)
    }

    @Test
    fun tabsWithoutEnoughChordsCannotBeFollowed() = app.scenario {
        newAdvancedSettings().chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        val bassTab = newTabScreen(backend.addTab(songName = "Seven Nation Army", artistName = "The White Stripes", content = "[tab]G|-----------|\nD|-7-7-10-7-5-3-2-|[/tab]").tabId)
        assertEquals(false, bassTab.state.shown().autoscroll.canFollowChords)
        assertEquals(AutoscrollMode.Timed, bassTab.state.shown().autoscroll.mode)
    }
}
