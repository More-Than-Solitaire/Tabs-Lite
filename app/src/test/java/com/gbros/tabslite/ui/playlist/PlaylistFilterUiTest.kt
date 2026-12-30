package com.gbros.tabslite.ui.playlist

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.data.filter.FilterOption
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.ui.common.SongFilterActions
import com.gbros.tabslite.ui.common.SongFilterUiState
import com.gbros.tabslite.ui.common.SongListUiState
import com.gbros.tabslite.ui.common.SongSelectionActions
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sort, field and row that filter the songs on a playlist's screen, on a phone */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-port-xhdpi")
class PlaylistFilterUiTest {
    /** Shows the playlist */
    @get:Rule
    val compose = createComposeRule()

    /** What the playlist is filtered by */
    private var filter by mutableStateOf<SongFilterUiState?>(null)

    /** The order the user picked */
    private var sortBy by mutableStateOf(SortBy.PlaylistOrder)

    /** How often the screen was left */
    private var timesLeft = 0

    /** The system's Back */
    private lateinit var back: OnBackPressedDispatcher

    /** Recreates the screen, as coming back to it from a song does */
    private val restoration = StateRestorationTester(compose)

    /** Shows a playlist of [size] songs, called "Song 0" and so on */
    private fun showPlaylist(size: Int = 3) {
        val all = playlistSongsForPreview(size)
        val chords = FilterOption(FilterValue.OfKind(TabType.Chords), size, picked = false)
        restoration.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            val shown = all.filter { filter?.text.orEmpty() in it.tab.songName }
            AppTheme {
                PlaylistScreen(
                    state = PlaylistUiState(
                        title = "Campfire", description = "Easy ones",
                        list = SongListUiState(shown, sortBy, SortBy.forPlaylist(keepsPlayHistory = true), filter = filter?.copy(shownCount = shown.size, totalCount = size), allSongs = all),
                    ),
                    actions = PlaylistActions(
                        onSort = { sortBy = it },
                        filter = SongFilterActions(
                            onOpen = { filter = SongFilterUiState(options = mapOf(FilterGroup.Kind to listOf(chords))) },
                            onClose = { filter = null },
                            onTextChange = { filter = filter?.copy(text = it) },
                        ),
                    ),
                    sharingActions = PlaylistSharingActions(), selectionActions = SongSelectionActions(),
                    onNavigateToAccount = {}, onNavigateToPlaylistEntry = {}, onNavigateBack = { timesLeft++ },
                )
            }
        }
    }

    /** The field that finds songs */
    private fun field() = compose.onNodeWithContentDescription("Find in this playlist")

    @Test
    fun theFieldFindsSongsUntilBackShowsThemAll() {
        showPlaylist()
        compose.onNodeWithText("Filter").performClick()
        field().assertIsFocused()
        field().performTextInput("Song 1")
        compose.onNodeWithText("1 of 3 songs").assertIsDisplayed()
        compose.onNodeWithText("Song 0").assertDoesNotExist()
        compose.onNodeWithContentDescription("Drag to reorder, or tap for options").assertDoesNotExist()

        field().performTextInput("x")
        compose.onNodeWithText("No songs match").assertIsDisplayed()

        compose.runOnIdle { back.onBackPressed() }
        field().assertDoesNotExist()
        compose.onNodeWithText("Song 0").assertIsDisplayed()
        assertEquals(0, timesLeft)
        compose.runOnIdle { back.onBackPressed() }
        assertEquals(1, timesLeft)
    }

    @Test
    fun backClosesAGroupBeforeTheFilterAlsoAfterComingBackFromASong() {
        showPlaylist()
        compose.onNodeWithText("Filter").performClick()
        field().performTextInput("Song 1")
        compose.onNodeWithText("Kind").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Song 0").assertDoesNotExist()
        field().assertIsDisplayed()
        compose.onNodeWithText("Chords (3)").assertIsDisplayed()

        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("Kind").assertIsDisplayed()
        compose.runOnIdle { back.onBackPressed() }
        assertNull(filter)
        assertEquals(0, timesLeft)
    }

    @Test
    fun theSortStartsWithThePlaylistsOrder() {
        showPlaylist()
        compose.onNodeWithText("Sort by: Playlist Order").performClick()
        compose.onNodeWithText("Artist Name").performClick()
        assertEquals(SortBy.ArtistName, sortBy)
    }

    @Test
    fun anEmptyPlaylistHasNothingToSortOrFilter() {
        showPlaylist(size = 0)
        compose.onNodeWithText("Filter").assertDoesNotExist()
        compose.onNodeWithText("Sort by: Playlist Order").assertDoesNotExist()
        compose.onNodeWithText("Add songs to your playlist", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w832dp-h384dp-land-xhdpi")
    fun inLandscapeTheSortIsBesideTheDescriptionAndTheFieldTakesTheTitlesPlace() {
        showPlaylist()
        val sort = compose.onNodeWithText("Sort by: Playlist Order").getUnclippedBoundsInRoot()
        assertTrue(sort.left > compose.onNodeWithText("Easy ones").getUnclippedBoundsInRoot().left)
        assertTrue(sort.top < compose.onNodeWithText("Easy ones").getUnclippedBoundsInRoot().bottom)

        compose.onNodeWithText("Filter").performClick()
        field().assertIsDisplayed()
        compose.onNodeWithText("Campfire").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Campfire").assertIsDisplayed()
    }
}
