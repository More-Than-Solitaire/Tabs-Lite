package com.gbros.tabslite.ui.playlist

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performTouchInput
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [PlaylistSongList] showing changes to its songs, and moving and removing them */
@RunWith(RobolectricTestRunner::class)
class PlaylistSongListTest {
    /** Shows the list */
    @get:Rule
    val compose = createComposeRule()

    /** A one-song playlist entry for a song named [songName] */
    private fun playlistTab(songName: String) = PlaylistTab(
        tab = Tab(tabId = "1", songId = "1", songName = songName, artistName = "Artist", type = "Chords"),
        entry = PlaylistEntry(entryId = 1, playlistId = 1, tabId = "1", nextEntryId = null, prevEntryId = null, dateAdded = 0, transpose = 0),
    )

    @Test
    fun aChangeToATabInThePlaylistIsShownWithoutReopeningIt() {
        val songs = mutableStateOf(listOf(playlistTab("Old name")))
        compose.setContent {
            AppTheme {
                PlaylistSongList(songs = songs.value, onNavigateToPlaylistEntry = {}, onReorder = { _, _, _ -> }, onRemove = {})
            }
        }
        compose.onNodeWithText("Old name").assertIsDisplayed()

        songs.value = listOf(playlistTab("New name"))
        compose.waitForIdle()

        compose.onNodeWithText("New name").assertIsDisplayed()
    }

    /** A linked playlist of songs named [names], in order, each entry's ID the code of its name's first letter */
    private fun playlistOf(vararg names: String) = names.mapIndexed { index, name ->
        // the same song always has the same entry, whatever its place
        val entryId = name.first().code
        PlaylistTab(
            tab = Tab(tabId = name, songId = name, songName = name, artistName = "Artist", type = "Chords"),
            entry = PlaylistEntry(entryId, 1, name, names.getOrNull(index + 1)?.first()?.code, names.getOrNull(index - 1)?.first()?.code, dateAdded = 0, transpose = 0),
        )
    }

    /** Asserts the songs named [names] are shown from top to bottom in that order */
    private fun assertShownInOrder(vararg names: String) {
        val tops = names.map { compose.onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
    }

    @Test
    fun aNewOrderFromAnotherDeviceIsShown() {
        val songs = mutableStateOf(playlistOf("Alpha", "Bravo", "Charlie"))
        compose.setContent {
            AppTheme {
                PlaylistSongList(songs = songs.value, onNavigateToPlaylistEntry = {}, onReorder = { _, _, _ -> }, onRemove = {})
            }
        }
        assertShownInOrder("Alpha", "Bravo", "Charlie")

        songs.value = playlistOf("Charlie", "Alpha", "Bravo")
        compose.waitForIdle()

        assertShownInOrder("Charlie", "Alpha", "Bravo")
    }

    @Test
    fun draggingASongSavesWhereItWasDroppedAndKeepsItThere() {
        val songs = mutableStateOf(playlistOf("Alpha", "Bravo", "Charlie"))
        val moves = mutableListOf<Triple<Int, Int, Boolean>>()
        compose.setContent {
            AppTheme {
                PlaylistSongList(
                    songs = songs.value,
                    onNavigateToPlaylistEntry = {},
                    onReorder = { entryId, target, after -> moves += Triple(entryId, target, after) },
                    onRemove = {},
                )
            }
        }

        val rowHeight = compose.onNodeWithText("Bravo").getUnclippedBoundsInRoot().top - compose.onNodeWithText("Alpha").getUnclippedBoundsInRoot().top
        val handle = compose.onAllNodesWithContentDescription("Drag to reorder, or tap for options", useUnmergedTree = true)[0]
        handle.performTouchInput {
            down(center)
            repeat(12) { moveBy(Offset(0f, rowHeight.toPx() * 1.1f / 12), delayMillis = 50) }
        }
        compose.waitForIdle()
        // while it's dragged, a change from elsewhere waits
        songs.value = playlistOf("Alpha", "Bravo", "Charlie", "Delta")
        compose.waitForIdle()
        handle.performTouchInput { up() }
        compose.waitForIdle()

        assertEquals(listOf(Triple('A'.code, 'B'.code, true)), moves)
        assertShownInOrder("Bravo", "Alpha", "Charlie", "Delta")
    }

    @Test
    fun theHandlesMenuMovesAndRemovesASongWithoutDragging() {
        val moves = mutableListOf<Triple<Int, Int, Boolean>>()
        val removed = mutableListOf<String>()
        compose.setContent {
            AppTheme {
                PlaylistSongList(
                    songs = playlistOf("Alpha", "Bravo", "Charlie"),
                    onNavigateToPlaylistEntry = {},
                    onReorder = { entryId, target, after -> moves += Triple(entryId, target, after) },
                    onRemove = { removed += it.tab.songName },
                )
            }
        }
        fun openMenu(index: Int) = compose.onAllNodesWithContentDescription("Drag to reorder, or tap for options")[index].performClick()

        openMenu(1)
        compose.onNodeWithText("Move up").performClick()
        openMenu(1)
        compose.onNodeWithText("Move down").performClick()
        assertEquals(listOf(Triple('B'.code, 'A'.code, false), Triple('B'.code, 'C'.code, true)), moves)

        // the first can't go up
        openMenu(0)
        compose.onNodeWithText("Move up").assertDoesNotExist()
        compose.onNodeWithText("Remove from playlist").performClick()
        assertEquals(emptyList<String>(), removed)  // asks first
        compose.onNodeWithText("Delete").performClick()
        assertEquals(listOf("Alpha"), removed)
    }

    @Test
    fun songsThatCannotBeMovedCanStillBeRemoved() {
        val removed = mutableListOf<String>()
        compose.setContent {
            AppTheme {
                PlaylistSongList(songs = playlistOf("Alpha", "Bravo"), onNavigateToPlaylistEntry = {}, onReorder = { _, _, _ -> }, onRemove = { removed += it.tab.songName }, canReorder = false)
            }
        }
        compose.onAllNodesWithContentDescription("Drag to reorder, or tap for options").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("More options")[1].performClick()
        compose.onNodeWithText("Move up").assertDoesNotExist()
        compose.onNodeWithText("Remove from playlist").performClick()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(listOf("Bravo"), removed)
    }

    @Test
    fun aListAtTheTopStaysThereWhenItIsSortedOrGetsAHeader() {
        val names = ('A'..'Z').map { "$it song" }.toTypedArray()
        val songs = mutableStateOf(playlistOf(*names))
        val header = mutableStateOf<String?>(null)
        compose.setContent {
            AppTheme {
                PlaylistSongList(
                    songs = songs.value, onNavigateToPlaylistEntry = {}, onReorder = { _, _, _ -> }, onRemove = {},
                    header = header.value?.let { { Text(it) } },
                )
            }
        }
        songs.value = playlistOf(*names.reversedArray())
        compose.waitForIdle()
        compose.onNodeWithText("Z song").assertIsDisplayed()

        header.value = "26 songs"
        compose.waitForIdle()
        compose.onNodeWithText("26 songs").assertIsDisplayed()
    }
}
