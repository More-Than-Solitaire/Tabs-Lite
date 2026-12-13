package com.gbros.tabslite.utilities

import android.content.Context
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.type
import com.gbros.tabslite.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The modifier keys held with a key, for matching keyboard shortcuts without a [KeyEvent]
 */
internal data class KeyModifiers(
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val meta: Boolean = false,
) {
    /** Only Ctrl (and maybe Shift) is held */
    val ctrlOnly: Boolean get() = ctrl && !alt && !meta

    /** Only Alt is held */
    val altOnly: Boolean get() = alt && !ctrl && !meta && !shift

    /** Any of Ctrl, Alt or Meta is held, so the key is a shortcut rather than a plain press */
    val any: Boolean get() = ctrl || alt || meta

    companion object {
        val None = KeyModifiers()
    }
}

internal val KeyEvent.modifiers: KeyModifiers
    get() = KeyModifiers(ctrl = isCtrlPressed, alt = isAltPressed, shift = isShiftPressed, meta = isMetaPressed)

/** The key that opens search with Ctrl, as in browsers */
private val SEARCH_SHORTCUT_KEY = Key.F

/**
 * Whether this key opens search: Ctrl+F
 */
internal fun isSearchShortcut(key: Key, modifiers: KeyModifiers): Boolean =
    key == SEARCH_SHORTCUT_KEY && modifiers.ctrlOnly && !modifiers.shift

/**
 * Handle [event] as [shortcut] if it matches: act on key down, and consume the key up too so it
 * isn't handled elsewhere.
 *
 * @return true if the event was a press or release of a matching shortcut
 */
internal inline fun <T : Any> handleShortcut(event: KeyEvent, shortcut: T?, act: (T) -> Boolean): Boolean {
    if (shortcut == null) return false
    return if (event.type == KeyEventType.KeyDown) act(shortcut) else true
}

/**
 * Asks the search bar to open, from Ctrl+F on a screen without one: the app goes to the home screen,
 * and its search bar opens once it's shown
 */
object SearchShortcut {
    private val _requested = MutableStateFlow(false)
    val requested: StateFlow<Boolean> = _requested.asStateFlow()

    fun request() {
        _requested.value = true
    }

    fun consume() {
        _requested.value = false
    }
}

/**
 * A keyboard shortcut to list in Android's keyboard shortcuts helper (Meta+/)
 */
data class ShortcutHelp(@param:StringRes val label: Int, val keyCode: Int, val modifiers: Int)

/**
 * A group of shortcuts in Android's keyboard shortcuts helper
 */
data class ShortcutHelpGroup(@param:StringRes val title: Int, val shortcuts: List<ShortcutHelp>)

/**
 * The shortcuts the screens showing now offer, for Android's keyboard shortcuts helper (Meta+/)
 */
object KeyboardShortcutHelp {
    private val app = ShortcutHelpGroup(
        title = R.string.app_name,
        shortcuts = listOf(
            ShortcutHelp(R.string.app_action_description_search, SEARCH_SHORTCUT_KEY.nativeKeyCode, android.view.KeyEvent.META_CTRL_ON),
        )
    )

    /** Only used on the main thread: by the screens' compositions and by the activity when the helper opens */
    private var screenGroups = emptyList<ShortcutHelpGroup>()

    /**
     * The groups to show: the app-wide shortcuts, then those of the screens showing
     */
    fun groups(context: Context): List<KeyboardShortcutGroup> = (listOf(app) + screenGroups).map { group ->
        KeyboardShortcutGroup(
            context.getString(group.title),
            group.shortcuts.map { KeyboardShortcutInfo(context.getString(it.label), it.keyCode, it.modifiers) }
        )
    }

    internal fun add(group: ShortcutHelpGroup) {
        screenGroups += group
    }

    internal fun remove(group: ShortcutHelpGroup) {
        screenGroups -= group
    }
}

/**
 * List [group] in Android's keyboard shortcuts helper while this composable is on screen
 */
@Composable
fun ProvideKeyboardShortcutHelp(group: ShortcutHelpGroup) {
    DisposableEffect(group) {
        KeyboardShortcutHelp.add(group)
        onDispose { KeyboardShortcutHelp.remove(group) }
    }
}
