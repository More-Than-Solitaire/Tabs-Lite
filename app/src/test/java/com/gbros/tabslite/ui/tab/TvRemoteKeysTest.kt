package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.PageTurnerMode
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the tab screen does with a TV remote's and a page turner's keys */
@RunWith(RobolectricTestRunner::class)
class TvRemoteKeysTest {
    /** Every scroll asked for, in pixels, oldest first */
    private val scrolls = mutableListOf<Float>()

    /** How many times autoscroll was toggled */
    private var toggles = 0

    /** How many times focus went to the buttons above the tab */
    private var wentToTop = 0

    /** How many times focus went to the buttons below the tab */
    private var wentToEnd = 0

    /** How many times focus went to Back */
    private var wentToBack = 0

    /** How many times focus went to the buttons at the end of the top bar */
    private var wentToActions = 0

    /** Handles a press of [keyCode] in a 1000 px tall viewport with 10 px lines; returns whether it was consumed */
    private fun press(keyCode: Int, atTop: Boolean = false, atEnd: Boolean = false, onControl: Boolean = false, action: Int = AndroidKeyEvent.ACTION_DOWN, repeat: Int = 0): Boolean =
        handleTvRemoteKeyEvent(
            event = KeyEvent(AndroidKeyEvent(0, 0, action, keyCode, repeat)),
            onControl = onControl,
            atTop = atTop,
            atEnd = atEnd,
            viewportHeightPx = 1000,
            lineHeightPx = 10f,
            onToggleAutoscroll = { toggles++ },
            scrollBy = { scrolls += it },
            goToTopControls = { wentToTop++ },
            goToEndControls = { wentToEnd++ },
            goToBack = { wentToBack++ },
            goToTopActions = { wentToActions++ },
        )

    @Test
    fun downAndUpScrollAFewLines() {
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_DOWN))
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_UP))
        assertEquals(listOf(30f, -30f), scrolls)
    }

    @Test
    fun leftGoesToBackAndRightToTheTopBarsOtherButtons() {
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_LEFT))
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(1 to 1, wentToBack to wentToActions)
        assertTrue(scrolls.isEmpty())
    }

    @Test
    fun pageAndChannelKeysScrollAPage() {
        assertTrue(press(AndroidKeyEvent.KEYCODE_PAGE_DOWN))
        assertTrue(press(AndroidKeyEvent.KEYCODE_CHANNEL_UP))
        assertEquals(listOf(900f, -900f), scrolls)
    }

    @Test
    fun upAtTheTopAndDownAtTheEndGoToTheButtonsThere() {
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_UP, atTop = true))
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_DOWN, atEnd = true))
        assertEquals(1 to 1, wentToTop to wentToEnd)
        assertTrue(scrolls.isEmpty())
    }

    @Test
    fun holdingUpStopsAtTheTopOfTheTab() {
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_UP, atTop = true, repeat = 5))
        assertEquals(0, wentToTop)
    }

    @Test
    fun aFocusedButtonKeepsTheDpadAndSelect() {
        for (key in listOf(AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN, AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT, AndroidKeyEvent.KEYCODE_DPAD_CENTER)) {
            assertFalse(press(key, onControl = true))
        }
        assertTrue(press(AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, onControl = true))
        assertTrue(scrolls.isEmpty())
        assertEquals(1, toggles)
    }

    @Test
    fun selectTogglesAutoscrollOncePerPressAndPlayAlwaysDoes() {
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_CENTER))
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_CENTER, repeat = 1))
        assertTrue(press(AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, atTop = true))
        assertEquals(2, toggles)
    }

    @Test
    fun keyUpIsNotHandled() {
        assertFalse(press(AndroidKeyEvent.KEYCODE_DPAD_DOWN, action = AndroidKeyEvent.ACTION_UP))
    }

    @Test
    fun pageTurnerKeysLeaveAFocusedButtonItsArrows() {
        fun turn(onControl: Boolean) = handlePageTurnerKeyEvent(
            event = KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_RIGHT)),
            mode = PageTurnerMode.Autoscroll,
            onControl = onControl,
            viewportHeightPx = 1000,
            lineHeightPx = 10f,
            onToggleAutoscroll = { toggles++ },
            scrollBy = { scrolls += it },
        )
        assertFalse(turn(onControl = true))
        assertEquals(0, toggles)
        assertTrue(turn(onControl = false))
        assertEquals(1, toggles)
    }
}
