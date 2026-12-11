package com.gbros.tabslite.ui.tab

import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_ENTER
import android.view.KeyEvent.KEYCODE_EQUALS
import android.view.KeyEvent.KEYCODE_MINUS
import android.view.KeyEvent.META_ALT_ON
import android.view.KeyEvent.META_CTRL_ON
import androidx.compose.ui.input.key.Key
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.KeyModifiers
import com.gbros.tabslite.utilities.ShortcutHelp
import com.gbros.tabslite.utilities.ShortcutHelpGroup

/**
 * Keyboard shortcuts on the tab screen, for tablets with a keyboard
 */
internal enum class TabShortcut {
    TextBigger,
    TextSmaller,
    TransposeUp,
    TransposeDown,
    ToggleAutoscroll,

    /** The next song in the playlist the tab was opened from (Tabs Lite Pro, with the page turner) */
    NextInPlaylist,

    /** The previous song in the playlist the tab was opened from (Tabs Lite Pro) */
    PreviousInPlaylist,
}

/**
 * Map a key press to a tab screen shortcut:
 * - Ctrl + / Ctrl − : bigger or smaller text (with or without Shift, and on the number pad)
 * - Alt ↑ / Alt ↓ : transpose up or down
 * - Ctrl Enter : start or pause autoscroll
 * - Ctrl → / Ctrl ← : next or previous song in the playlist
 *
 * Every shortcut holds Ctrl or Alt, so none of them is a page turner press.
 */
internal fun tabShortcut(key: Key, modifiers: KeyModifiers): TabShortcut? = when {
    modifiers.ctrlOnly -> when (key) {
        Key.Equals, Key.Plus, Key.NumPadAdd -> TabShortcut.TextBigger
        Key.Minus, Key.NumPadSubtract -> TabShortcut.TextSmaller
        Key.Enter, Key.NumPadEnter -> TabShortcut.ToggleAutoscroll.takeUnless { modifiers.shift }
        Key.DirectionRight -> TabShortcut.NextInPlaylist.takeUnless { modifiers.shift }
        Key.DirectionLeft -> TabShortcut.PreviousInPlaylist.takeUnless { modifiers.shift }
        else -> null
    }
    modifiers.altOnly -> when (key) {
        Key.DirectionUp -> TabShortcut.TransposeUp
        Key.DirectionDown -> TabShortcut.TransposeDown
        else -> null
    }
    else -> null
}

/**
 * How much Ctrl + / Ctrl − change the text size, like a small pinch
 */
internal const val KEYBOARD_ZOOM_FACTOR = 1.1f

/**
 * The tab screen's shortcuts for Android's keyboard shortcuts helper
 *
 * @param playlistNavigation Whether the previous / next song shortcuts work here
 */
internal fun tabShortcutHelp(playlistNavigation: Boolean) = ShortcutHelpGroup(
    title = R.string.shortcut_group_tab,
    shortcuts = listOfNotNull(
        ShortcutHelp(R.string.shortcut_text_bigger, KEYCODE_EQUALS, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_text_smaller, KEYCODE_MINUS, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_transpose_up, KEYCODE_DPAD_UP, META_ALT_ON),
        ShortcutHelp(R.string.shortcut_transpose_down, KEYCODE_DPAD_DOWN, META_ALT_ON),
        ShortcutHelp(R.string.shortcut_toggle_autoscroll, KEYCODE_ENTER, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_next_song, KEYCODE_DPAD_RIGHT, META_CTRL_ON).takeIf { playlistNavigation },
        ShortcutHelp(R.string.shortcut_previous_song, KEYCODE_DPAD_LEFT, META_CTRL_ON).takeIf { playlistNavigation },
    )
)
