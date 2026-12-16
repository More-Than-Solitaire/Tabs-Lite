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
 * Handle a TV remote's keys on the tab screen. While reading, the remote scrolls the tab: Up and Down a
 * few lines, Left and Right (and the channel / page keys) a page, and Select toggles autoscroll. Up at
 * the top of the tab goes to the buttons above it, and Down at the end to the ones below it. While one of
 * those has focus ([onControl]) the D-pad and Select are its own, until moving back over the tab. Play and
 * Pause toggle autoscroll either way.
 *
 * @param goToTopControls Give focus to the buttons above the tab
 * @param goToEndControls Give focus to the buttons below the tab, if it has any
 * @return true if the event was consumed
 */
internal fun handleTvRemoteKeyEvent(
    event: KeyEvent,
    onControl: Boolean,
    atTop: Boolean,
    atEnd: Boolean,
    viewportHeightPx: Int,
    lineHeightPx: Float,
    onToggleAutoscroll: () -> Unit,
    scrollBy: (Float) -> Unit,
    goToTopControls: () -> Unit,
    goToEndControls: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    // a held key repeats: it scrolls on, but doesn't run into the buttons or flicker autoscroll on and off
    val firstPress = event.nativeKeyEvent.repeatCount == 0
    if (event.key in PLAY_KEYS) {
        if (firstPress) onToggleAutoscroll()
        return true
    }
    if (onControl) return false
    when (event.key) {
        Key.DirectionDown -> if (atEnd) { if (firstPress) goToEndControls() } else scrollBy(LINES_PER_PRESS * lineHeightPx)
        Key.DirectionUp -> if (atTop) { if (firstPress) goToTopControls() } else scrollBy(-LINES_PER_PRESS * lineHeightPx)
        Key.DirectionRight, Key.PageDown, Key.ChannelDown -> scrollBy(viewportHeightPx * PAGE_FRACTION)
        Key.DirectionLeft, Key.PageUp, Key.ChannelUp -> scrollBy(-viewportHeightPx * PAGE_FRACTION)
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (firstPress) onToggleAutoscroll()
        else -> return false
    }
    return true
}
