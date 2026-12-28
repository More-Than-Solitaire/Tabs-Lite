package com.gbros.tabslite.utilities

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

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

    /** Called when a key is typed on a keyboard, while [OnKeyboardTyping] is on screen */
    internal var onTyping: (() -> Unit)? = null

    /** Records that [event] was pressed or let go */
    fun onKey(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN || KeyEvent.isModifierKey(event.keyCode)) return
        // the on-screen keyboard sends a few keys too, such as Backspace
        val onScreen = event.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0
        if (!onScreen && !event.isSystem && event.keyCode !in REMOTE_KEYS) onTyping?.invoke()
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

    /** The keys that TV remotes, page turners and foot pedals send too, so they don't tell of a keyboard */
    private val REMOTE_KEYS = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE,
    )
}

/** Calls [onTyping] for each key typed on a hardware keyboard while this is on screen, in a text field or not */
@Composable
fun OnKeyboardTyping(onTyping: () -> Unit) {
    val currentOnTyping by rememberUpdatedState(onTyping)
    DisposableEffect(Unit) {
        val listener = { currentOnTyping() }
        KeyboardFocus.onTyping = listener
        // another screen's may have replaced it already, as one fades into the other
        onDispose { if (KeyboardFocus.onTyping === listener) KeyboardFocus.onTyping = null }
    }
}
