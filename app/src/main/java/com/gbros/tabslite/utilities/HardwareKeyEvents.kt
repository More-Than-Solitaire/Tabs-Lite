package com.gbros.tabslite.utilities

import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.key.KeyEvent

/**
 * Routes hardware key presses (page turners, foot pedals, keyboards) to the screen that's showing, whatever
 * has focus: Compose only delivers them to the focused element. [HardwareKeyInterceptingLayout] sends them here.
 */
object HardwareKeyEvents {
    /** A screen's key handler; [onKeyEvent] returns true to consume an event */
    internal class Handler(val onKeyEvent: (KeyEvent) -> Boolean)

    /** Only the main thread registers handlers and dispatches keys */
    private var handlers = emptyList<Handler>()

    /**
     * Offers [event] to the handlers, most recently registered first, and returns true if one consumed it.
     * None is offered it while [typing] in a text field, so they never take a key the user meant to type.
     */
    fun dispatch(event: android.view.KeyEvent, typing: Boolean = false): Boolean {
        if (typing) return false
        val composeEvent = KeyEvent(event)
        return handlers.reversed().any { handler -> handler.onKeyEvent(composeEvent) }
    }

    /** Offers keys to [handler], before the handlers registered earlier */
    internal fun register(handler: Handler) {
        handlers += handler
    }

    /** Stops offering keys to [handler] */
    internal fun unregister(handler: Handler) {
        handlers -= handler
    }
}

/**
 * Root layout that offers keys to [HardwareKeyEvents] before the first press is used up leaving touch mode. With
 * [holdsFocus] (false on a TV, where the content needs focus) it stops Android 8.1 and older opening search (#170).
 * Escape calls [onEscape].
 */
class HardwareKeyInterceptingLayout(context: Context, holdsFocus: Boolean = true, private val onEscape: () -> Unit = {}) : FrameLayout(context) {
    /** Tells whether a text field is taking typed text */
    private val inputMethodManager = context.getSystemService(InputMethodManager::class.java)

    /** Whether a text field has the focus: Compose opens an input connection only then */
    private val isTyping: Boolean get() = inputMethodManager?.isAcceptingText == true

    init {
        if (holdsFocus) isFocusableInTouchMode = true
        // it fills the screen, so Android's focus highlight would wash out the whole app after a key press
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) defaultFocusHighlightEnabled = false
    }

    override fun dispatchKeyEventPreIme(event: android.view.KeyEvent): Boolean {
        KeyboardFocus.onKey(event)
        return HardwareKeyEvents.dispatch(event, isTyping) || super.dispatchKeyEventPreIme(event)
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        // here rather than before the input method, which uses Escape to cancel what it's composing; and before
        // Compose, which would move the focus out of a group of controls first
        if (event.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE && event.hasNoModifiers()) {
            if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) onEscape()
            return true
        }
        // the shortcuts a text field has no use for (Ctrl+S, but not Ctrl+C) still work in it
        val typing = isTyping
        return super.dispatchKeyEvent(event) || typing && event.isCtrlPressed && !event.isAltPressed && HardwareKeyEvents.dispatch(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        KeyboardFocus.onTouch()
        return super.dispatchTouchEvent(event)
    }
}

/**
 * Handles hardware key presses (keyboard shortcuts, page turners, a TV's remote) while this is on screen; [onKeyEvent]
 * returns true to consume one. While a text field has focus, it only gets the Ctrl shortcuts the field doesn't use.
 */
@Composable
fun OnKeyboardShortcut(onKeyEvent: (KeyEvent) -> Boolean) {
    val currentOnKeyEvent by rememberUpdatedState(onKeyEvent)
    DisposableEffect(Unit) {
        val handler = HardwareKeyEvents.Handler { event -> currentOnKeyEvent(event) }
        HardwareKeyEvents.register(handler)
        onDispose { HardwareKeyEvents.unregister(handler) }
    }
}
