package com.gbros.tabslite.utilities

import android.view.KeyEvent

/**
 * Whether the user is moving through the app with a keyboard, from the keys and touches [HardwareKeyInterceptingLayout]
 * gets. Page turners and foot pedals never send Tab, so Tab tells a keyboard from them.
 */
object KeyboardFocus {
    /** Whether Tab was pressed since the screen was last touched */
    var tabbing = false
        private set

    /** Whether something on screen has the focus, which the root of the app's content reports */
    var contentHasFocus = false

    /** Whether the user tabbed to a control, which then gets the arrows, Space and Enter rather than the screen */
    val onControl: Boolean get() = tabbing && contentHasFocus

    /** Whether the last thing the user did was press a key that moves the focus, rather than touch something or use a shortcut */
    var lastPressMovesFocus = false
        private set

    /** Records that [event] was pressed or let go */
    fun onKey(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN || KeyEvent.isModifierKey(event.keyCode)) return
        val shortcut = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed
        if (event.keyCode == KeyEvent.KEYCODE_TAB && !shortcut) tabbing = true
        lastPressMovesFocus = !shortcut && event.keyCode in FOCUS_KEYS
    }

    /** Records that the screen was touched, or clicked with a mouse */
    fun onTouch() {
        tabbing = false
        lastPressMovesFocus = false
    }

    /** The keys that move the focus */
    private val FOCUS_KEYS = setOf(
        KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    )
}
