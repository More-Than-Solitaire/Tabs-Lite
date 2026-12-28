package com.gbros.tabslite.ui.tab

import androidx.compose.ui.input.key.Key
import com.gbros.tabslite.ui.common.shortcutKeys
import com.gbros.tabslite.utilities.AppShortcut
import com.gbros.tabslite.utilities.KeyModifiers
import com.gbros.tabslite.utilities.appShortcut
import com.gbros.tabslite.utilities.isSearchShortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which keys with which modifiers are the tab screen's keyboard shortcuts */
@RunWith(RobolectricTestRunner::class)
class TabKeyboardShortcutsTest {
    /** Ctrl held */
    private val ctrl = KeyModifiers(ctrl = true)

    /** Ctrl and Shift held */
    private val ctrlShift = KeyModifiers(ctrl = true, shift = true)

    /** Alt held */
    private val alt = KeyModifiers(alt = true)

    @Test
    fun ctrlPlusAndMinusChangeTheTextSize() {
        assertEquals(TabShortcut.TextBigger, tabShortcut(Key.Equals, ctrl))
        // "+" is Shift and = on most keyboards
        assertEquals(TabShortcut.TextBigger, tabShortcut(Key.Equals, ctrlShift))
        assertEquals(TabShortcut.TextBigger, tabShortcut(Key.Plus, ctrl))
        assertEquals(TabShortcut.TextBigger, tabShortcut(Key.NumPadAdd, ctrl))
        assertEquals(TabShortcut.TextSmaller, tabShortcut(Key.Minus, ctrl))
        assertEquals(TabShortcut.TextSmaller, tabShortcut(Key.NumPadSubtract, ctrl))
        assertEquals(TabShortcut.TextReset, tabShortcut(Key.Zero, ctrl))
        assertEquals(TabShortcut.TextReset, tabShortcut(Key.NumPad0, ctrl))
    }

    @Test
    fun altUpAndDownTranspose() {
        assertEquals(TabShortcut.TransposeUp, tabShortcut(Key.DirectionUp, alt))
        assertEquals(TabShortcut.TransposeDown, tabShortcut(Key.DirectionDown, alt))
        assertNull(tabShortcut(Key.DirectionUp, KeyModifiers(alt = true, shift = true)))
    }

    @Test
    fun ctrlEnterTogglesAutoscroll() {
        assertEquals(TabShortcut.ToggleAutoscroll, tabShortcut(Key.Enter, ctrl))
        assertEquals(TabShortcut.ToggleAutoscroll, tabShortcut(Key.NumPadEnter, ctrl))
    }

    @Test
    fun ctrlUpAndDownChangeTheAutoscrollSpeed() {
        assertEquals(TabShortcut.AutoscrollFaster, tabShortcut(Key.DirectionUp, ctrl))
        assertEquals(TabShortcut.AutoscrollSlower, tabShortcut(Key.DirectionDown, ctrl))
    }

    @Test
    fun theListNamesKeysAsTheyAreWrittenOnThem() {
        val keys = tabShortcutHelp(playlistNavigation = true).shortcuts.map { shortcutKeys(it) }
        assertEquals(listOf("Ctrl +", "Ctrl −", "Ctrl 0", "Alt ↑", "Alt ↓", "Ctrl Enter", "Ctrl ↑", "Ctrl ↓", "Ctrl D", "Ctrl →", "Ctrl ←"), keys)
    }

    @Test
    fun ctrlDIsForFavorites() {
        assertEquals(TabShortcut.ToggleFavorite, tabShortcut(Key.D, ctrl))
        assertNull(tabShortcut(Key.D, KeyModifiers.None))
    }

    @Test
    fun altLeftGoesBackAndCtrlSlashListsTheShortcuts() {
        assertEquals(AppShortcut.Back, appShortcut(Key.DirectionLeft, alt))
        assertNull(appShortcut(Key.DirectionLeft, ctrl))
        assertEquals(AppShortcut.ShowShortcuts, appShortcut(Key.Slash, ctrl))
        assertNull(appShortcut(Key.Slash, KeyModifiers.None))
    }

    @Test
    fun ctrlArrowsMoveThroughThePlaylist() {
        assertEquals(TabShortcut.NextInPlaylist, tabShortcut(Key.DirectionRight, ctrl))
        assertEquals(TabShortcut.PreviousInPlaylist, tabShortcut(Key.DirectionLeft, ctrl))
        assertNull(tabShortcut(Key.DirectionRight, ctrlShift))
    }

    @Test
    fun plainKeysAreLeftToThePageTurner() {
        for (key in listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.Enter, Key.Spacebar, Key.Equals, Key.Minus)) {
            assertNull("$key", tabShortcut(key, KeyModifiers.None))
            assertNull("Shift $key", tabShortcut(key, KeyModifiers(shift = true)))
        }
    }

    @Test
    fun otherModifierCombinationsAreNotShortcuts() {
        // Meta combinations are the system's (e.g. Meta+Left is back on some devices)
        assertNull(tabShortcut(Key.DirectionLeft, KeyModifiers(meta = true)))
        assertNull(tabShortcut(Key.Equals, KeyModifiers(ctrl = true, alt = true)))
        assertNull(tabShortcut(Key.DirectionUp, ctrlShift))
        assertNull(tabShortcut(Key.Enter, alt))
    }

    @Test
    fun ctrlFAndCtrlKSearch() {
        assertTrue(isSearchShortcut(Key.F, ctrl))
        assertTrue(isSearchShortcut(Key.K, ctrl))
        assertFalse(isSearchShortcut(Key.K, KeyModifiers.None))
        assertFalse(isSearchShortcut(Key.F, KeyModifiers.None))
        assertFalse(isSearchShortcut(Key.F, ctrlShift))
        assertFalse(isSearchShortcut(Key.F, KeyModifiers(ctrl = true, alt = true)))
        assertFalse(isSearchShortcut(Key.G, ctrl))
    }

    @Test
    fun helpListsPlaylistShortcutsOnlyWhenTheyWork() {
        assertEquals(9, tabShortcutHelp(playlistNavigation = false).shortcuts.size)
        assertEquals(11, tabShortcutHelp(playlistNavigation = true).shortcuts.size)
    }
}
