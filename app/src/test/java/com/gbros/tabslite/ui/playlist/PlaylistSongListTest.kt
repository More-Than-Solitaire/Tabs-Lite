package com.gbros.tabslite.ui.playlist

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistSongListTest {
    @get:Rule
    val compose = createComposeRule()

    private fun playlistTab(songName: String) = PlaylistTab(
        tab = Tab(tabId = "1", songId = "1", songName = songName, artistName = "Artist", type = "Chords"),
        entry = PlaylistEntry(entryId = 1, playlistId = 1, tabId = "1", nextEntryId = null, prevEntryId = null, dateAdded = 0, transpose = 0),
    )

    @Test
    fun aChangeToATabInThePlaylistIsShownWithoutReopeningIt() {
        val songs = mutableStateOf(listOf(playlistTab("Old name")))
        compose.setContent {
            AppTheme {
                PlaylistSongList(songs = songs.value, navigateToTabByPlaylistEntryId = {}, onReorder = { _, _, _ -> }, onRemove = {})
            }
        }
        compose.onNodeWithText("Old name").assertIsDisplayed()

        songs.value = listOf(playlistTab("New name"))
        compose.waitForIdle()

        compose.onNodeWithText("New name").assertIsDisplayed()
    }
}
