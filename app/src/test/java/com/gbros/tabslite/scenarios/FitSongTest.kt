package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Fitting songs on the page is one setting for every tab, which zooming turns off; each tab keeps the zoom saved for it. */
@RunWith(RobolectricTestRunner::class)
class FitSongTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun fittingAppliesToEveryTabAndLeavesTheirSavedZoomAlone() = app.scenario {
        val first = newTabScreen(backend.addTab(songName = "Wonderwall").tabId)
        val normal = first.state.shown().fontSizeSp
        first.zoom(1.5f)
        settle()

        first.onFitSongOnPageChange(true)
        settle()
        first.onFitTextSize(9f)
        assertEquals(9f, first.state.shown().fontSizeSp)

        val other = newTabScreen(backend.addTab(songName = "Creep").tabId)
        settle()
        assertTrue(other.state.shown().fitSongOnPage)
        other.onFitTextSize(11f)
        assertEquals(11f, other.state.shown().fontSizeSp)

        other.onFitSongOnPageChange(false)
        settle()
        assertEquals(normal, other.state.shown().fontSizeSp)
        assertFalse(first.state.shown().fitSongOnPage)
        assertEquals(normal * 1.5f, first.state.shown().fontSizeSp)
    }

    @Test
    fun zoomingStartsFromTheFittedSizeAndPutsOtherTabsBackToTheirOwn() = app.scenario {
        val zoomedTab = backend.addTab(songName = "Wonderwall").tabId
        val zoomed = newTabScreen(zoomedTab)
        zoomed.zoom(1.5f)
        settle()
        val savedZoom = zoomed.state.shown().fontSizeSp
        val tab = backend.addTab(songName = "Creep").tabId
        val screen = newTabScreen(tab)
        screen.onFitSongOnPageChange(true)
        settle()
        zoomed.onFitTextSize(8f)
        screen.onFitTextSize(10f)

        screen.zoom(1.2f)
        assertEquals(12f, screen.state.shown().fontSizeSp, 0.01f)
        // one still being worked out when the user zoomed comes too late
        screen.onFitTextSize(10f)
        settle()

        assertFalse(screen.state.shown().fitSongOnPage)
        assertEquals(12f, screen.state.shown().fontSizeSp, 0.01f)
        assertEquals(12f, newTabScreen(tab).state.shown().fontSizeSp, 0.01f)
        assertEquals(savedZoom, zoomed.state.shown().fontSizeSp)
        assertEquals(savedZoom, newTabScreen(zoomedTab).state.shown().fontSizeSp)
    }

    @Test
    fun resettingTheZoomStopsFitting() = app.scenario {
        val screen = newTabScreen(backend.addTab(songName = "Creep").tabId)
        val normal = screen.state.shown().fontSizeSp
        screen.onFitSongOnPageChange(true)
        settle()
        screen.onFitTextSize(10f)

        screen.onZoomReset()
        settle()

        assertFalse(screen.state.shown().fitSongOnPage)
        assertEquals(normal, screen.state.shown().fontSizeSp)
    }

    @Test
    fun aSongTooLongToFitHasItsSavedZoomAndSaysSo() = app.scenario {
        val screen = newTabScreen(backend.addTab(songName = "Creep").tabId)
        screen.zoom(1.5f)
        settle()
        val saved = screen.state.shown().fontSizeSp
        screen.onFitSongOnPageChange(true)
        settle()

        screen.onFitTextSize(null)
        assertTrue(screen.state.shown().songTooLongToFit)
        assertEquals(saved, screen.state.shown().fontSizeSp)

        // it can fit once there's more room, such as after turning the phone
        screen.onFitTextSize(TabSettings.FONT_SIZES_SP.start)
        assertFalse(screen.state.shown().songTooLongToFit)
        assertEquals(TabSettings.FONT_SIZES_SP.start, screen.state.shown().fontSizeSp)
    }
}
