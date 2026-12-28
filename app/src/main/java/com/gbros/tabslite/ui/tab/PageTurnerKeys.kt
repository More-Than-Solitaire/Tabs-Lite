package com.gbros.tabslite.ui.tab

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.utilities.modifiers

/** How much of the visible tab to scroll for one "page", leaving a little overlap so the reader doesn't lose their place */
private const val PAGE_SCROLL_FRACTION = 0.9f

/** How many lines the back button scrolls up while in [PageTurnerMode.Autoscroll] */
private const val AUTOSCROLL_BACK_LINES = 2f

/** The two buttons of a page turner or foot pedal */
internal enum class PageTurnerDirection { Forward, Back }

/** The page turner button a hardware key counts as, or null if it isn't one */
internal fun pageTurnerDirection(key: Key): PageTurnerDirection? = when (key) {
    Key.PageDown,
    Key.DirectionDown,
    Key.DirectionRight,
    Key.Spacebar,
    Key.Enter,
    Key.NumPadEnter,
    Key.MediaNext,
    Key.MediaPlayPause -> PageTurnerDirection.Forward

    Key.PageUp,
    Key.DirectionUp,
    Key.DirectionLeft,
    Key.MediaPrevious -> PageTurnerDirection.Back

    else -> null
}

/** Scrolls a page with [scrollBy] if [event] is Page Up or Page Down, as anyone's keyboard does without Pro; true if consumed */
internal fun handlePageKeyEvent(event: KeyEvent, viewportHeightPx: Int, scrollBy: (Float) -> Unit): Boolean {
    if (event.modifiers.any) return false
    val sign = when (event.key) {
        Key.PageDown -> 1
        Key.PageUp -> -1
        else -> return false
    }
    if (event.type == KeyEventType.KeyDown) scrollBy(sign * viewportHeightPx * PAGE_SCROLL_FRACTION)
    return true
}

/** Whether [event] is a new press of a page turner key, rather than one held down, let go or part of a keyboard shortcut */
internal fun isPageTurnerPress(event: KeyEvent): Boolean =
    event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 && !event.modifiers.any && pageTurnerDirection(event.key) != null

/**
 * Handles a page turner key as [mode] says, scrolling with [scrollBy] (pixels, negative is up); true if consumed.
 * Ignored while [onControl] (a TV's remote or Tab moved the focus to a button, so the arrows and Enter are its own).
 */
internal fun handlePageTurnerKeyEvent(
    event: KeyEvent,
    mode: PageTurnerMode,
    onControl: Boolean,
    viewportHeightPx: Int,
    lineHeightPx: Float,
    onToggleAutoscroll: () -> Unit,
    scrollBy: (Float) -> Unit
): Boolean {
    if (mode == PageTurnerMode.Off || onControl) return false
    // Ctrl / Alt / Meta with an arrow or Enter is a keyboard shortcut, not a page turner press
    if (event.modifiers.any) return false
    val direction = pageTurnerDirection(event.key) ?: return false

    // act on key down only, but consume the matching key up too so it isn't handled elsewhere
    if (event.type != KeyEventType.KeyDown) return true

    val sign = if (direction == PageTurnerDirection.Forward) 1f else -1f
    when (mode) {
        PageTurnerMode.Autoscroll -> {
            if (direction == PageTurnerDirection.Forward) {
                // ignore auto-repeat from a held key so autoscroll doesn't flicker on and off
                if (event.nativeKeyEvent.repeatCount == 0) {
                    onToggleAutoscroll()
                }
            } else {
                scrollBy(-AUTOSCROLL_BACK_LINES * lineHeightPx)
            }
        }
        PageTurnerMode.PageDown -> scrollBy(sign * viewportHeightPx * PAGE_SCROLL_FRACTION)
        PageTurnerMode.LineDown -> scrollBy(sign * lineHeightPx)
        PageTurnerMode.Off -> return false
    }
    return true
}
