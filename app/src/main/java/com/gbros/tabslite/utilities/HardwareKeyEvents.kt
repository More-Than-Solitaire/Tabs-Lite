@file:OptIn(ExperimentalAtomicApi::class)

package com.gbros.tabslite.utilities

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.key.KeyEvent
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Routes hardware key presses (e.g. from a Bluetooth page turner or foot pedal) to the screen
 * that's showing, before Compose's focus system sees them.
 *
 * Compose only delivers key events to the focused element, and the first arrow key press on a
 * touch screen moves focus to the first button on the screen instead of reaching the content.
 * [HardwareKeyInterceptingLayout] forwards every key event here first so screens can handle them
 * regardless of focus.
 */
object HardwareKeyEvents {
    /** The registered handlers, replaced as a whole on each change so dispatch never sees a half-made list */
    private val handlers = AtomicReference<List<(KeyEvent) -> Boolean>>(emptyList())

    /**
     * Offer a key event to the registered handlers, most recently registered first.
     *
     * @return true if a handler consumed the event
     */
    fun dispatch(event: android.view.KeyEvent): Boolean {
        val composeEvent = KeyEvent(event)
        return handlers.load().reversed().any { handler -> handler(composeEvent) }
    }

    internal fun register(handler: (KeyEvent) -> Boolean) = updateHandlers { it + handler }

    internal fun unregister(handler: (KeyEvent) -> Boolean) = updateHandlers { it - handler }

    private inline fun updateHandlers(change: (List<(KeyEvent) -> Boolean>) -> List<(KeyEvent) -> Boolean>) {
        while (true) {
            val current = handlers.load()
            if (handlers.compareAndSet(current, change(current))) return
        }
    }
}

/**
 * Root container for the app's content that offers key events to [HardwareKeyEvents] as early as
 * possible.
 *
 * When the screen was last touched, Android uses the first arrow / page / space / enter key press
 * only to leave touch mode and consumes it before the activity sees it. Pre-IME dispatch runs before
 * that step, so intercepting here means the first page turner press isn't lost.
 *
 * Pre-IME events only reach views in the focus chain, and in touch mode nothing else holds view
 * focus, so this layout is focusable in touch mode. Compose takes focus from it whenever it needs
 * to (e.g. for a text field), and this layout is still its parent, so events keep flowing through.
 *
 * Holding focus here also keeps the search bar from opening by itself on Android 8.1 and older
 * (#170). Those versions give focus to the first focusable view when the window opens and whenever
 * a view clears its focus, and Compose passes focus it receives that way on to its first focusable
 * composable, which is the search field (and focusing it expands the search bar). Because this
 * layout is focusable in touch mode and takes focus before its children, it gets that focus and
 * keeps it. Check on an API 26/27 emulator before changing how this layout takes focus.
 */
class HardwareKeyInterceptingLayout(context: Context) : FrameLayout(context) {
    init {
        isFocusableInTouchMode = true
    }

    override fun dispatchKeyEventPreIme(event: android.view.KeyEvent): Boolean {
        return HardwareKeyEvents.dispatch(event) || super.dispatchKeyEventPreIme(event)
    }
}

/**
 * Handle hardware key presses while this composable is on screen.
 *
 * @param onKeyEvent Return true to consume the event
 */
@Composable
fun OnHardwareKeyEvent(onKeyEvent: (KeyEvent) -> Boolean) {
    val currentOnKeyEvent by rememberUpdatedState(onKeyEvent)
    DisposableEffect(Unit) {
        val handler: (KeyEvent) -> Boolean = { event -> currentOnKeyEvent(event) }
        HardwareKeyEvents.register(handler)
        onDispose { HardwareKeyEvents.unregister(handler) }
    }
}
