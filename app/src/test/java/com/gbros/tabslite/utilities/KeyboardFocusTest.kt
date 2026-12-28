package com.gbros.tabslite.utilities

import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What [HardwareKeyInterceptingLayout] makes of Tab, touches and Escape */
@RunWith(RobolectricTestRunner::class)
class KeyboardFocusTest {
    /** How many times Escape was reported */
    private var escapes = 0

    /** The layout the keys are sent to */
    private val layout = HardwareKeyInterceptingLayout(ApplicationProvider.getApplicationContext(), onEscape = { escapes++ })

    /** Sends the layout a press of [keyCode], as the system does before and after the input method */
    private fun press(keyCode: Int, meta: Int = 0, repeat: Int = 0) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val event = KeyEvent(0, 0, action, keyCode, if (action == KeyEvent.ACTION_DOWN) repeat else 0, meta)
            if (!layout.dispatchKeyEventPreIme(event)) layout.dispatchKeyEvent(event)
        }
    }

    /** Taps the layout */
    private fun tap() {
        layout.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 1f, 1f, 0))
    }

    @After
    fun forgetKeys() = KeyboardFocus.onTouch()

    @Test
    fun tabTellsAKeyboardFromAPageTurnerUntilTheNextTouch() {
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertFalse(KeyboardFocus.tabbing)
        press(KeyEvent.KEYCODE_TAB, KeyEvent.META_ALT_ON)
        assertFalse(KeyboardFocus.tabbing)
        press(KeyEvent.KEYCODE_TAB)
        press(KeyEvent.KEYCODE_PAGE_DOWN)
        assertTrue(KeyboardFocus.tabbing)
        tap()
        assertFalse(KeyboardFocus.tabbing)
    }

    @Test
    fun onlyKeysThatMoveTheFocusCountAsMovingIt() {
        press(KeyEvent.KEYCODE_TAB)
        assertTrue(KeyboardFocus.lastPressMovesFocus)
        press(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)
        assertFalse(KeyboardFocus.lastPressMovesFocus)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(KeyboardFocus.lastPressMovesFocus)
        tap()
        assertFalse(KeyboardFocus.lastPressMovesFocus)
    }

    @Test
    fun onlyAKeyboardCountsAsTyping() {
        var typed = 0
        KeyboardFocus.onTyping = { typed++ }
        try {
            for (key in listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_SHIFT_LEFT)) press(key)
            KeyboardFocus.onKey(KeyEvent.changeFlags(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL), KeyEvent.FLAG_SOFT_KEYBOARD))
            assertEquals(0, typed)
            press(KeyEvent.KEYCODE_7)
            assertEquals(1, typed)
        } finally {
            KeyboardFocus.onTyping = null
        }
    }

    @Test
    fun escapeGoesBackOncePerPress() {
        press(KeyEvent.KEYCODE_ESCAPE)
        press(KeyEvent.KEYCODE_ESCAPE, repeat = 1)
        assertEquals(1, escapes)
        // Meta+Escape is the system's
        press(KeyEvent.KEYCODE_ESCAPE, KeyEvent.META_META_ON)
        assertEquals(1, escapes)
    }

    @Test
    fun goingBackNeverLeavesTheApp() {
        var left = 0
        var closed = 0
        val dispatcher = OnBackPressedDispatcher { left++ }
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                closed++
            }
        }
        dispatcher.addCallback(callback)
        dispatcher.goBackInApp()
        assertEquals(1 to 0, closed to left)

        callback.isEnabled = false
        dispatcher.goBackInApp()
        assertEquals(1 to 0, closed to left)
    }
}
