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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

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

    /** The keys that move the focus from one control to the next */
    private val focusMoveKeys = setOf(Key.Tab, Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

    /** Whether the user's last key press or touch was a key that moves the focus, so a control that just got it may only be on the way */
    var lastInputMovedFocus = false
        private set

    /** Notes a key press, whether or not a text field or a handler takes it */
    fun onKeyInput(event: KeyEvent) {
        if (event.type == KeyEventType.KeyDown) lastInputMovedFocus = event.key in focusMoveKeys
    }

    /** Notes a touch or a mouse click */
    fun onPointerInput() {
        lastInputMovedFocus = false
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
 */
class HardwareKeyInterceptingLayout(context: Context, holdsFocus: Boolean = true) : FrameLayout(context) {
    /** Tells whether a text field is taking typed text */
    private val inputMethodManager = context.getSystemService(InputMethodManager::class.java)

    init {
        if (holdsFocus) isFocusableInTouchMode = true
        // it fills the screen, so Android's focus highlight would wash out the whole app after a key press
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) defaultFocusHighlightEnabled = false
    }

    override fun dispatchKeyEventPreIme(event: android.view.KeyEvent): Boolean {
        HardwareKeyEvents.onKeyInput(KeyEvent(event))
        // Compose opens an input connection only while one of its text fields has focus
        val typing = inputMethodManager?.isAcceptingText == true
        return HardwareKeyEvents.dispatch(event, typing) || super.dispatchKeyEventPreIme(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        HardwareKeyEvents.onPointerInput()
        return super.dispatchTouchEvent(event)
    }
}

/**
 * Handles hardware key presses (keyboard shortcuts, page turners, a TV's remote) while this is on screen,
 * except while a text field has focus; [onKeyEvent] returns true to consume one.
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
