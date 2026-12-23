package com.gbros.tabslite.ui.common

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The add to playlist dialog */
@RunWith(RobolectricTestRunner::class)
class AddToPlaylistDialogTest {
    /** Shows the dialog */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun oneTapPicksAPlaylist() {
        val picked = mutableListOf<String>()
        compose.setContent {
            AppTheme {
                AddToPlaylistDialog(
                    playlists = listOf("Sunday set", "Practice").mapIndexed { i, title -> Playlist(i + 1, true, title, 0, 0, "") },
                    onPlaylistPicked = { picked += it.title },
                    onCreatePlaylist = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("Practice").performClick()

        assertEquals(listOf("Practice"), picked)
    }
}
