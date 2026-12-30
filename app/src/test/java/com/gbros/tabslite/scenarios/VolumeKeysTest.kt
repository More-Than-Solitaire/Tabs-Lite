package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The volume keys change the autoscroll speed while autoscroll runs, unless that's turned off. */
@RunWith(RobolectricTestRunner::class)
class VolumeKeysTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun theyChangeTheSpeedOnlyWhileAutoscrollRuns() = app.scenario {
        val tabId = backend.addTab(songName = "Wonderwall").tabId
        val tab = newTabScreen(tabId)
        assertEquals(false, tab.state.shown().volumeKeysActive)

        tab.onAutoscrollButtonClick()
        settle()
        tab.pressVolumeKey(up = true)
        tab.pressVolumeKey(up = true)
        tab.pressVolumeKey(up = false)
        settle()
        assertEquals(0.52f, tab.state.shown().autoscroll.sliderPosition)

        tab.onAutoscrollButtonClick()
        settle()
        assertEquals(false, tab.state.shown().volumeKeysActive)
        // saved with the tab, like the slider's
        assertEquals(0.52f, newTabScreen(tabId).state.shown().autoscroll.sliderPosition)
    }

    @Test
    fun theKeyboardChangesTheSpeedAnyTimeWithoutTheVolumeKeysTip() = app.scenario {
        val tabId = backend.addTab(songName = "Wonderwall").tabId
        val tab = newTabScreen(tabId)
        tab.onKeyboardSpeedStep(faster = true)
        tab.onKeyboardSpeedStep(faster = true)
        settle()
        assertEquals(0.54f, tab.state.shown().autoscroll.sliderPosition)
        assertNull(tab.state.shown().userMessage)
        assertEquals(0.54f, newTabScreen(tabId).state.shown().autoscroll.sliderPosition)
    }

    @Test
    fun theTextGoesBackToItsNormalSize() = app.scenario {
        val tabId = backend.addTab(songName = "Wonderwall").tabId
        val tab = newTabScreen(tabId)
        val normal = tab.state.shown().fontSizeSp
        tab.zoom(1.5f)
        settle()
        tab.onZoomReset()
        settle()
        assertEquals(normal, tab.state.shown().fontSizeSp)
        assertEquals(normal, newTabScreen(tabId).state.shown().fontSizeSp)
    }

    @Test
    fun theFirstPressSaysSoOnceAndCanTurnItOff() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall").tabId)
        val advanced = newAdvancedSettings()
        assertEquals(true, advanced.state.shown().volumeKeysSetSpeed)
        tab.onAutoscrollButtonClick()
        settle()
        assertNull(tab.state.shown().userMessage)

        tab.pressVolumeKey(up = true)
        settle()
        assertEquals(Message.VolumeKeysTip, tab.state.shown().userMessage?.message)
        tab.onUserMessageAction(UserMessage.Action.TurnOffVolumeKeys)
        tab.onUserMessageShown()
        settle()
        assertEquals(false, tab.state.shown().volumeKeysActive)
        assertEquals(false, advanced.state.shown().volumeKeysSetSpeed)

        // turned on again in the settings, it isn't explained again, on this screen or another
        advanced.setVolumeKeysSetSpeed(true)
        settle()
        tab.pressVolumeKey(up = true)
        settle()
        assertNull(tab.state.shown().userMessage)
        val other = newTabScreen(backend.addTab(songName = "Creep").tabId)
        other.onAutoscrollButtonClick()
        settle()
        other.pressVolumeKey(up = true)
        settle()
        assertNull(other.state.shown().userMessage)
    }
}
