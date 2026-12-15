package com.gbros.tabslite.ui.tab

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvRemoteKeysTest {
    private val scrolls = mutableListOf<Float>()
    private var toggles = 0

    private fun press(keyCode: Int, atTop: Boolean = false, action: Int = AndroidKeyEvent.ACTION_DOWN, repeat: Int = 0): Boolean =
        handleTvRemoteKeyEvent(
            event = KeyEvent(AndroidKeyEvent(0, 0, action, keyCode, repeat)),
            atTop = atTop,
            viewportHeightPx = 1000,
            lineHeightPx = 10f,
            onToggleAutoscroll = { toggles++ },
            scrollBy = { scrolls += it },
        )

    @Test
    fun downAndUpScrollAFewLines() {
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_DOWN))
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_UP))
        assertEquals(listOf(30f, -30f), scrolls)
    }

    @Test
    fun rightScrollsAPage() {
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(listOf(900f), scrolls)
    }

    @Test
    fun upAtTheTopIsLeftForFocusToMoveToTheButtons() {
        assertFalse(press(AndroidKeyEvent.KEYCODE_DPAD_UP, atTop = true))
        assertFalse(press(AndroidKeyEvent.KEYCODE_DPAD_CENTER, atTop = true))
        assertTrue(scrolls.isEmpty() && toggles == 0)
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
}
