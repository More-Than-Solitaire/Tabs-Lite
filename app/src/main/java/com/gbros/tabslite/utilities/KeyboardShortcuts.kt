package com.gbros.tabslite.utilities

import android.content.Context
import android.content.res.Configuration
import android.view.KeyEvent.KEYCODE_ESCAPE
import android.view.KeyEvent.KEYCODE_F
import android.view.KeyEvent.KEYCODE_SLASH
import android.view.KeyEvent.META_CTRL_ON
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.activity.OnBackPressedDispatcher
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import com.gbros.tabslite.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The modifier keys held with a key, for matching keyboard shortcuts without a [KeyEvent]
 */
internal data class KeyModifiers(
    /** Ctrl is held */
    val ctrl: Boolean = false,
    /** Alt is held */
    val alt: Boolean = false,
    /** Shift is held */
    val shift: Boolean = false,
    /** Meta is held */
    val meta: Boolean = false,
) {
    /** Only Ctrl (and maybe Shift) is held */
    val ctrlOnly: Boolean get() = ctrl && !alt && !meta

    /** Only Alt is held */
    val altOnly: Boolean get() = alt && !ctrl && !meta && !shift

    /** Any of Ctrl, Alt or Meta is held, so the key is a shortcut rather than a plain press */
    val any: Boolean get() = ctrl || alt || meta

    companion object {
        /** No modifier keys held */
        val None = KeyModifiers()
    }
}

/** The modifier keys held with this key */
internal val KeyEvent.modifiers: KeyModifiers
    get() = KeyModifiers(ctrl = isCtrlPressed, alt = isAltPressed, shift = isShiftPressed, meta = isMetaPressed)

/**
 * Whether this key opens search: Ctrl+F as in browsers, or Ctrl+K as in many other apps
 */
internal fun isSearchShortcut(key: Key, modifiers: KeyModifiers): Boolean =
    (key == Key.F || key == Key.K) && modifiers.ctrlOnly && !modifiers.shift

/** Keyboard shortcuts on every screen, apart from search */
internal enum class AppShortcut {
    /** Goes back a screen, as Escape does (HardwareKeyInterceptingLayout) */
    Back,

    /** Shows the list of keyboard shortcuts */
    ShowShortcuts,
}

/** The app-wide shortcut a key press is, or null: Alt ← back, Ctrl / the list of shortcuts */
internal fun appShortcut(key: Key, modifiers: KeyModifiers): AppShortcut? = when {
    key == Key.DirectionLeft && modifiers.altOnly -> AppShortcut.Back
    key == Key.Slash && modifiers.ctrlOnly && !modifiers.shift -> AppShortcut.ShowShortcuts
    else -> null
}

/** Closes what's open or goes back a screen, as Back does, but never leaves the app */
internal fun OnBackPressedDispatcher.goBackInApp() {
    if (hasEnabledCallbacks()) onBackPressed()
}

/** Whether a keyboard is connected, so its shortcuts are worth showing */
@Composable
internal fun hasHardwareKeyboard(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.keyboard == Configuration.KEYBOARD_QWERTY && configuration.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES
}

/**
 * Handles [event] as [shortcut] if it's not null: [act] on key down, and consume the key up too so it isn't
 * handled elsewhere. Returns what [act] returns on key down, true for any other event, and false if [shortcut] is null.
 */
internal inline fun <T : Any> handleShortcut(event: KeyEvent, shortcut: T?, act: (T) -> Boolean): Boolean {
    if (shortcut == null) return false
    return if (event.type == KeyEventType.KeyDown) act(shortcut) else true
}

/**
 * Asks the search bar to open, from Ctrl+F on a screen without one: a screen with one opens over it, and its search
 * bar opens once it's shown
 */
object SearchShortcut {
    /** Whether the search bar should open */
    private val _requested = MutableStateFlow(false)
    /** Whether the search bar should open, until [consume] */
    val requested: StateFlow<Boolean> = _requested.asStateFlow()

    /** Asks the search bar to open */
    fun request() {
        _requested.value = true
    }

    /** Marks the request handled */
    fun consume() {
        _requested.value = false
    }
}

/**
 * A keyboard shortcut to list (see [KeyboardShortcutHelp])
 */
data class ShortcutHelp(@param:StringRes val label: Int, val keyCode: Int, val modifiers: Int)

/**
 * A group of shortcuts to list (see [KeyboardShortcutHelp])
 */
data class ShortcutHelpGroup(@param:StringRes val title: Int, val shortcuts: List<ShortcutHelp>)

/**
 * The shortcuts the screens showing now offer, for the app's list (Ctrl+/) and Android's keyboard shortcuts helper
 * (Meta+/)
 */
object KeyboardShortcutHelp {
    /** The app-wide shortcuts */
    private val app = ShortcutHelpGroup(
        title = R.string.app_name,
        shortcuts = listOf(
            ShortcutHelp(R.string.app_action_description_search, KEYCODE_F, META_CTRL_ON),
            ShortcutHelp(R.string.shortcut_back, KEYCODE_ESCAPE, 0),
            ShortcutHelp(R.string.shortcut_list, KEYCODE_SLASH, META_CTRL_ON),
        )
    )

    /** Whether search has a shortcut on the screen showing, which [NoSearchShortcut] turns off */
    internal var listsSearch = true

    /** The app-wide shortcuts that work on the screen showing */
    private val appHere get() = if (listsSearch) app else app.copy(shortcuts = app.shortcuts.filterNot { it.label == R.string.app_action_description_search })

    /** The groups the app's list shows, or null while it's closed */
    var shownList by mutableStateOf<List<ShortcutHelpGroup>?>(null)
        private set

    /** Opens the app's list */
    fun showList() {
        shownList = listOf(appHere) + screenGroups
    }

    /** Closes the app's list */
    fun closeList() {
        shownList = null
    }

    /** Only used on the main thread: by the screens' compositions and by the activity when the helper opens */
    private var screenGroups = emptyList<ShortcutHelpGroup>()

    /**
     * The groups to show: the app-wide shortcuts, then those of the screens showing
     */
    fun groups(context: Context): List<KeyboardShortcutGroup> = (listOf(appHere) + screenGroups).map { group ->
        KeyboardShortcutGroup(
            context.getString(group.title),
            group.shortcuts.map { KeyboardShortcutInfo(context.getString(it.label), it.keyCode, it.modifiers) }
        )
    }

    /** Lists [group] after those already listed */
    internal fun add(group: ShortcutHelpGroup) {
        screenGroups += group
    }

    /** Stops listing [group] */
    internal fun remove(group: ShortcutHelpGroup) {
        screenGroups -= group
    }
}

/** Turns the search shortcuts off while this is on screen, for a screen where they'd interrupt writing */
@Composable
fun NoSearchShortcut() {
    OnKeyboardShortcut { event -> isSearchShortcut(event.key, event.modifiers) }
    DisposableEffect(Unit) {
        KeyboardShortcutHelp.listsSearch = false
        onDispose { KeyboardShortcutHelp.listsSearch = true }
    }
}

/**
 * List [group] with the keyboard shortcuts while this composable is on screen
 */
@Composable
fun ProvideKeyboardShortcutHelp(group: ShortcutHelpGroup) {
    DisposableEffect(group) {
        KeyboardShortcutHelp.add(group)
        onDispose { KeyboardShortcutHelp.remove(group) }
    }
}
