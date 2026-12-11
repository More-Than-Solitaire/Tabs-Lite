package com.gbros.tabslite.ui.tab

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.utilities.modifiers

/**
 * How much of the visible tab to scroll for one "page", leaving a little overlap so the reader
 * doesn't lose their place
 */
private const val PAGE_SCROLL_FRACTION = 0.9f

/**
 * How many lines the back button scrolls up while in [PageTurnerMode.Autoscroll]
 */
private const val AUTOSCROLL_BACK_LINES = 2f

/**
 * The two buttons found on most Bluetooth page turners and foot pedals
 */
internal enum class PageTurnerDirection { Forward, Back }

/**
 * Map a hardware key to a page turner button. Page turners and foot pedals act as Bluetooth
 * keyboards, and different models send different keys, so accept all the common ones.
 */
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

/**
 * Handle a key event from a page turner or foot pedal according to the user's [PageTurnerMode].
 *
 * @param event The key event to handle
 * @param mode The user's selected page turner behavior
 * @param viewportHeightPx The visible height of the tab, used for page scrolls
 * @param lineHeightPx The approximate height of one line of tab text, used for line scrolls
 * @param onToggleAutoscroll Start or pause autoscroll
 * @param scrollBy Scroll the tab by this many pixels (negative scrolls up)
 * @param pageTurnPx How far to scroll to the next (true) or previous page, when the tab is shown in
 * pages of columns; null to scroll by a screen
 *
 * @return true if the event was consumed
 */
internal fun handlePageTurnerKeyEvent(
    event: KeyEvent,
    mode: PageTurnerMode,
    viewportHeightPx: Int,
    lineHeightPx: Float,
    onToggleAutoscroll: () -> Unit,
    scrollBy: (Float) -> Unit,
    pageTurnPx: (forward: Boolean) -> Float? = { null },
): Boolean {
    if (mode == PageTurnerMode.Off) return false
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
        PageTurnerMode.PageDown -> scrollBy(
            pageTurnPx(direction == PageTurnerDirection.Forward) ?: (sign * viewportHeightPx * PAGE_SCROLL_FRACTION)
        )
        PageTurnerMode.LineDown -> scrollBy(sign * lineHeightPx)
        PageTurnerMode.Off -> return false
    }
    return true
}
