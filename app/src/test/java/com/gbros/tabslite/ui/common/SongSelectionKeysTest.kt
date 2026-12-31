package com.gbros.tabslite.ui.common

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.HardwareKeyEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The keyboard shortcuts of a list with songs picked */
@RunWith(RobolectricTestRunner::class)
class SongSelectionKeysTest {
    /** Shows the bar */
    @get:Rule
    val compose = createComposeRule()

    /** What's picked */
    private var selection by mutableStateOf(SongSelectionUiState(selectedEntryIds = setOf(1), canRemove = true))

    /** The entries asked to be picked */
    private var asked = emptyList<Int>()

    /** How many times removing was asked for */
    private var removals = 0

    /** Presses [keyCode] and returns whether it was used */
    private fun press(keyCode: Int, meta: Int = 0): Boolean =
        compose.runOnIdle { HardwareKeyEvents.dispatch(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0, meta)) }

    @Test
    fun ctrlAPicksEverySongAndDeleteAsksToRemoveThem() {
        val songs = (1..3).map { PlaylistTab(Tab("$it"), PlaylistEntry(entryId = it, playlistId = 1, tabId = "$it", nextEntryId = null, prevEntryId = null, dateAdded = 0, transpose = 0)) }
        val actions = object : SongSelectionActions {
            override fun selectSongs(entryIds: Collection<Int>) {
                asked = entryIds.toList()
            }
        }
        compose.setContent {
            AppTheme {
                SongSelectionTopBar(
                    selection, songs, actions,
                    onOpenDialog = { if (it == SongSelectionDialog.Remove) removals++ }, removeLabel = "Remove",
                )
            }
        }
        assertTrue(press(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON))
        assertEquals(listOf(1, 2, 3), asked)
        assertTrue(press(KeyEvent.KEYCODE_FORWARD_DEL))
        assertEquals(1, removals)

        // Popular's songs can't be removed
        selection = selection.copy(canRemove = false)
        assertFalse(press(KeyEvent.KEYCODE_FORWARD_DEL))
        assertEquals(1, removals)
    }
}
