package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChordFollowingTest {
    @get:Rule
    val app = TestApp()

    private val chordTab = "[Verse]\n[tab]{ch:C}Hey there {ch:G}Delilah[/tab]\n[tab]{ch:Am}What's it {ch:F}like[/tab]"

    @Test
    fun autoscrollStartsTimed() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        assertEquals(AutoscrollMode.Timed, tab.autoscrollMode.shown())
        assertEquals(true, tab.canFollowChords.shown())
        assertEquals(listOf("C", "G", "Am", "F"), tab.chordSequence.shown()!!.events.map { it.name })
    }

    @Test
    fun choosingToFollowChordsIsRememberedForEveryTab() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        assertEquals(AutoscrollMode.FollowChords, tab.autoscrollMode.shown())

        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead", content = chordTab).tabId)
        assertEquals(AutoscrollMode.FollowChords, otherTab.autoscrollMode.shown())
        assertEquals(AutoscrollMode.FollowChords, newHome().selectedAutoscrollMode.shown())
    }

    @Test
    fun followingListensOnlyWhilePlaying() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        assertEquals(false, tab.wantsMicrophone.shown())
        tab.tapAutoscroll()
        settle()
        assertEquals(true, tab.wantsMicrophone.shown())
        // not listening yet, so nothing is highlighted
        assertNull(tab.currentChord.shown())
        tab.tapAutoscroll()
        settle()
        assertEquals(false, tab.wantsMicrophone.shown())
    }

    @Test
    fun refusingTheMicrophoneFallsBackToTimedScrolling() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        tab.tapAutoscroll()
        tab.answerMicrophoneRequest(allow = false)
        settle()
        assertEquals(AutoscrollMode.Timed, tab.autoscrollMode.shown())
        assertEquals(false, tab.wantsMicrophone.shown())
        assertEquals(true, tab.userMessage.shown() != null)

        // picking it again tries again
        tab.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        assertEquals(AutoscrollMode.FollowChords, tab.autoscrollMode.shown())
    }

    @Test
    fun tabsWithoutEnoughChordsCannotBeFollowed() = app.scenario {
        newHome().chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        val bassTab = newTabScreen(backend.addTab(songName = "Seven Nation Army", artistName = "The White Stripes", content = "[tab]G|-----------|\nD|-7-7-10-7-5-3-2-|[/tab]").tabId)
        assertEquals(false, bassTab.canFollowChords.shown())
        assertEquals(AutoscrollMode.Timed, bassTab.autoscrollMode.shown())
    }
}
