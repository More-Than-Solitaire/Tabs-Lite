package com.gbros.tabslite.ui.tab

import android.view.KeyEvent.KEYCODE_0
import android.view.KeyEvent.KEYCODE_D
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

/** Keyboard shortcuts on the tab screen */
internal enum class TabShortcut {
    TextBigger,
    TextSmaller,
    TextReset,
    TransposeUp,
    TransposeDown,
    ToggleAutoscroll,
    AutoscrollFaster,
    AutoscrollSlower,
    ToggleFavorite,

    /** The next song in the playlist the tab was opened from (Tabs Lite Pro) */
    NextInPlaylist,

    /** The previous song in the playlist the tab was opened from (Tabs Lite Pro) */
    PreviousInPlaylist,
}

/**
 * The shortcut a key press is, or null: Ctrl +/−/0 text size, Alt ↑/↓ transpose, Ctrl Enter autoscroll and Ctrl ↑/↓ its
 * speed, Ctrl D favorite, Ctrl →/← playlist song. Every one holds Ctrl or Alt, so none is a page turner press.
 */
internal fun tabShortcut(key: Key, modifiers: KeyModifiers): TabShortcut? = when {
    modifiers.ctrlOnly -> when (key) {
        Key.Equals, Key.Plus, Key.NumPadAdd -> TabShortcut.TextBigger
        Key.Minus, Key.NumPadSubtract -> TabShortcut.TextSmaller
        Key.Zero, Key.NumPad0 -> TabShortcut.TextReset.takeUnless { modifiers.shift }
        Key.DirectionUp -> TabShortcut.AutoscrollFaster.takeUnless { modifiers.shift }
        Key.DirectionDown -> TabShortcut.AutoscrollSlower.takeUnless { modifiers.shift }
        Key.D -> TabShortcut.ToggleFavorite.takeUnless { modifiers.shift }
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

/** The factor Ctrl + / Ctrl − scale the text size by, like a small pinch */
internal const val KEYBOARD_ZOOM_FACTOR = 1.1f

/** The tab screen's shortcuts for Android's keyboard shortcuts helper, with the playlist ones if [playlistNavigation] */
internal fun tabShortcutHelp(playlistNavigation: Boolean) = ShortcutHelpGroup(
    title = R.string.shortcut_group_tab,
    shortcuts = listOfNotNull(
        ShortcutHelp(R.string.shortcut_text_bigger, KEYCODE_EQUALS, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_text_smaller, KEYCODE_MINUS, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_text_reset, KEYCODE_0, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_transpose_up, KEYCODE_DPAD_UP, META_ALT_ON),
        ShortcutHelp(R.string.shortcut_transpose_down, KEYCODE_DPAD_DOWN, META_ALT_ON),
        ShortcutHelp(R.string.shortcut_toggle_autoscroll, KEYCODE_ENTER, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_autoscroll_faster, KEYCODE_DPAD_UP, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_autoscroll_slower, KEYCODE_DPAD_DOWN, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_favorite, KEYCODE_D, META_CTRL_ON),
        ShortcutHelp(R.string.shortcut_next_song, KEYCODE_DPAD_RIGHT, META_CTRL_ON).takeIf { playlistNavigation },
        ShortcutHelp(R.string.shortcut_previous_song, KEYCODE_DPAD_LEFT, META_CTRL_ON).takeIf { playlistNavigation },
    )
)
