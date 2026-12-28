package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Reloading a tab puts its zoom, autoscroll speed and transposition back to their defaults, with an Undo. */
@RunWith(RobolectricTestRunner::class)
class ReloadResetTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Tab content with the chords A, Dm and G. */
    private val content = "[Verse]\n[tab]{ch:A}Today is {ch:Dm}gonna be {ch:G}the day[/tab]"

    @Test
    fun reloadingAnUnchangedTabOnlySaysItReloaded() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)

        screen.reload()

        val message = screen.state.shown().userMessage
        assertEquals(Message.TabReloaded, message?.message)
        assertEquals(null, message?.action)
    }

    @Test
    fun reloadingResetsWhatChangedAndSaysWhich() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        // transpositions are saved for tabs in Favorites
        screen.tapFavorite()
        val defaults = screen.state.shown()
        screen.zoom(1.5f)
        screen.transposeUp()
        settle()

        screen.reload()

        val shown = screen.state.shown()
        assertEquals(Message.TabReloadedResetZoomTranspose, shown.userMessage?.message)
        assertEquals(UserMessage.Action.UndoReloadReset, shown.userMessage?.action)
        assertEquals(defaults.fontSizeSp, shown.fontSizeSp)
        assertEquals(0, shown.transpose)
        assertEquals(listOf("A", "Dm", "G"), shown.chordSequence.events.map { it.name })
        assertEquals(defaults.autoscroll.sliderPosition, shown.autoscroll.sliderPosition)

        // the reset values are what the tab opens with next time
        val reopened = newTabScreen(tab.tabId).state.shown()
        assertEquals(defaults.fontSizeSp, reopened.fontSizeSp)
        assertEquals(0, reopened.transpose)
    }

    @Test
    fun undoPutsEverythingBack() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.tapFavorite()
        screen.zoom(1.5f)
        screen.setAutoscrollSpeed(0.8f)
        screen.transposeUp()
        screen.transposeUp()
        settle()
        val before = screen.state.shown()

        screen.reload()
        assertEquals(Message.TabReloadedResetAll, screen.state.shown().userMessage?.message)
        screen.tapMessageAction(UserMessage.Action.UndoReloadReset)
        screen.dismissMessage()

        val shown = screen.state.shown()
        assertEquals(before.fontSizeSp, shown.fontSizeSp)
        assertEquals(0.8f, shown.autoscroll.sliderPosition)
        assertEquals(2, shown.transpose)
        assertEquals(listOf("B", "Em", "A"), shown.chordSequence.events.map { it.name })

        // and saves it again
        val reopened = newTabScreen(tab.tabId).state.shown()
        assertEquals(before.fontSizeSp, reopened.fontSizeSp)
        assertEquals(0.8f, reopened.autoscroll.sliderPosition)
        assertEquals(2, reopened.transpose)
    }

    @Test
    fun onlyTheSpeedIsMentionedWhenOnlyItChanged() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        screen.setAutoscrollSpeed(0.2f)

        screen.reload()

        assertEquals(Message.TabReloadedResetSpeed, screen.state.shown().userMessage?.message)
        assertEquals(0.5f, screen.state.shown().autoscroll.sliderPosition)
    }

    @Test
    fun fittingTheTextIsSavedAndCanBeUndone() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        val before = screen.state.shown().fontSizeSp

        screen.fitText(9f)
        settle()
        assertEquals(9f, screen.state.shown().fontSizeSp)
        assertEquals(Message.TabTextFitted, screen.state.shown().userMessage?.message)
        assertEquals(9f, newTabScreen(tab.tabId).state.shown().fontSizeSp)

        screen.tapMessageAction(UserMessage.Action.UndoReloadReset)
        settle()
        assertEquals(before, screen.state.shown().fontSizeSp)
        assertEquals(before, newTabScreen(tab.tabId).state.shown().fontSizeSp)
    }

    @Test
    fun aSongTooLongToFitKeepsItsTextSize() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = content)
        val screen = newTabScreen(tab.tabId)
        val before = screen.state.shown().fontSizeSp

        screen.fitText(null)

        assertEquals(before, screen.state.shown().fontSizeSp)
        assertEquals(Message.TabTooLongToFit, screen.state.shown().userMessage?.message)
    }
}
