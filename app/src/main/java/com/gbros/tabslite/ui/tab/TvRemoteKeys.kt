package com.gbros.tabslite.ui.tab

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * One viewport's worth of scroll for a page press, less a little overlap so the reader doesn't lose their place
 */
private const val PAGE_FRACTION = 0.9f

/**
 * How many lines Up and Down scroll
 */
private const val LINES_PER_PRESS = 3f

private val PLAY_KEYS = setOf(Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause)

/**
 * Handle a TV remote's keys on the tab screen: Up and Down scroll a few lines, Left and Right (and
 * the channel / page keys) a page, and Select or Play/Pause toggles autoscroll. At the top of the
 * tab, Up, Left and Select aren't handled, so the D-pad can move to and press the buttons.
 *
 * @return true if the event was consumed
 */
internal fun handleTvRemoteKeyEvent(
    event: KeyEvent,
    atTop: Boolean,
    viewportHeightPx: Int,
    lineHeightPx: Float,
    onToggleAutoscroll: () -> Unit,
    scrollBy: (Float) -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when (event.key) {
        Key.DirectionDown -> { scrollBy(LINES_PER_PRESS * lineHeightPx); true }
        Key.DirectionUp -> if (atTop) false else { scrollBy(-LINES_PER_PRESS * lineHeightPx); true }
        Key.DirectionRight, Key.PageDown, Key.ChannelDown -> { scrollBy(viewportHeightPx * PAGE_FRACTION); true }
        Key.DirectionLeft, Key.PageUp, Key.ChannelUp -> if (atTop) false else { scrollBy(-viewportHeightPx * PAGE_FRACTION); true }
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
            // at the top Select is left to the focused button; Play and Pause always work
            if (atTop && event.key !in PLAY_KEYS) return false
            // a held key repeats; toggling on every repeat would flicker autoscroll on and off
            if (event.nativeKeyEvent.repeatCount == 0) onToggleAutoscroll()
            true
        }
        else -> false
    }
}
