package com.gbros.tabslite.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The checklist of which playlists have a song */
@RunWith(RobolectricTestRunner::class)
class PlaylistChecklistDialogTest {
    /** Shows the dialog */
    @get:Rule
    val compose = createComposeRule()

    /** What the dialog shows: the songs are all in Sunday set, some are in Campfire and none in Practice */
    private var checklist by mutableStateOf(
        PlaylistChecklistUiState(
            listOf("Sunday set", "Campfire", "Practice").mapIndexed { i, title -> playlist(i + 1, title) },
            withAll = setOf(1),
            withSome = setOf(2),
        )
    )

    /** The titles added to and removed from, each time Done changed something */
    private val changes = mutableListOf<Pair<List<String>, List<String>>>()

    /** How often the dialog asked to close */
    private var dismissed = 0

    /** An empty playlist */
    private fun playlist(id: Int, title: String) = Playlist(id, true, title, 0, 0, "")

    /** Shows the dialog, storing a playlist made in it as the app does */
    private fun show() = compose.setContent {
        AppTheme {
            PlaylistChecklistDialog(
                checklist = checklist,
                onChange = { add, remove -> changes += add.map { it.title } to remove.map { it.title } },
                onCreatePlaylist = { title, _ -> checklist = checklist.copy(playlists = listOf(playlist(9, title)) + checklist.playlists) },
                onDismiss = { dismissed++ },
            )
        }
    }

    @Test
    fun doneAddsToTheTickedAndRemovesFromTheUnticked() {
        show()
        compose.onNodeWithText("Sunday set").assertIsOn().performClick()
        compose.onNodeWithText("Practice").assertIsOff().performClick()

        compose.onNodeWithText("Done").performClick()

        assertEquals(listOf(listOf("Practice") to listOf("Sunday set")), changes)
        assertEquals(1, dismissed)
    }

    @Test
    fun aDashGoesToTickedThenUntickedThenBack() {
        show()
        repeat(3) { compose.onNodeWithText("Campfire").performClick() }
        // ticked and put back as it was
        repeat(2) { compose.onNodeWithText("Practice").performClick() }
        compose.onNodeWithText("Done").performClick()
        assertEquals(emptyList<Any>(), changes)

        compose.onNodeWithText("Campfire").performClick()
        compose.onNodeWithText("Campfire").assertIsOn().performClick()
        compose.onNodeWithText("Done").performClick()
        assertEquals(listOf(emptyList<String>() to listOf("Campfire")), changes)
    }

    @Test
    fun cancelChangesNothing() {
        show()
        compose.onNodeWithText("Practice").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<Any>(), changes)
        assertEquals(1, dismissed)
    }

    @Test
    fun aPlaylistMadeHereIsTicked() {
        show()
        compose.onNodeWithText("New playlist").performClick()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Encore")
        compose.onAllNodesWithText("Confirm", ignoreCase = true).onLast().performClick()

        compose.onNodeWithText("Encore").assertIsOn()
        compose.onNodeWithText("Done").performClick()
        assertEquals(listOf(listOf("Encore") to emptyList<String>()), changes)
    }
}
