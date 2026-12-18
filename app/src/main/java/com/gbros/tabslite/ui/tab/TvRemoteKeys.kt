package com.gbros.tabslite.ui.tab

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/** The fraction of the viewport a page press scrolls, leaving a little overlap so the reader doesn't lose their place */
private const val PAGE_FRACTION = 0.9f

/** How many lines Up and Down scroll */
private const val LINES_PER_PRESS = 3f

/** The keys that toggle autoscroll, even while a button has focus */
private val PLAY_KEYS = setOf(Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause)

/**
 * Handles a TV remote key on the tab screen, true if consumed: Up/Down scroll lines (or at [atTop]/[atEnd] go to the
 * buttons), Left goes to Back and Right to the buttons at the other end of the top bar, Page Up/Down and Channel
 * Up/Down scroll a page, Select and Play toggle autoscroll; only Play while [onControl].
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
    goToBack: () -> Unit,
    goToTopActions: () -> Unit,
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
        // the buttons are where a TV app's are, a press to the side of what's read; Down scrolls on when held
        Key.DirectionLeft -> if (firstPress) goToBack()
        Key.DirectionRight -> if (firstPress) goToTopActions()
        Key.PageDown, Key.ChannelDown -> scrollBy(viewportHeightPx * PAGE_FRACTION)
        Key.PageUp, Key.ChannelUp -> scrollBy(-viewportHeightPx * PAGE_FRACTION)
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (firstPress) onToggleAutoscroll()
        else -> return false
    }
    return true
}
