package com.gbros.tabslite.ui.playlist

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.gbros.tabslite.ui.common.SongFilterActions
import com.gbros.tabslite.ui.common.SongFilterUiState
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sort, field and row that filter the songs of a shared playlist, on a phone */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-port-xhdpi")
class SharedPlaylistFilterUiTest {
    /** Shows the playlist */
    @get:Rule
    val compose = createComposeRule()

    /** What the screen shows */
    private var state by mutableStateOf(sharedPlaylistForPreview(listOf("Wonderwall" to "Oasis", "Creep" to "Radiohead")))

    /** How often the songs were asked to be downloaded */
    private var downloads = 0

    /** How often the screen was left */
    private var timesLeft = 0

    /** The system's Back */
    private lateinit var back: OnBackPressedDispatcher

    /** Shows the playlist, with [sideBar] px of navigation bar at the right */
    private fun showPlaylist(sideBar: Int = 0) {
        val all = state.list.songs
        fun filterBy(text: String) {
            val shown = all.filter { text in it.tab.songName }
            state = state.copy(list = state.list.copy(songs = shown, filter = SongFilterUiState(text, shownCount = shown.size, totalCount = all.size), allSongs = all))
        }
        val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, sideBar, 0)).build()
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
                AppTheme {
                    SharedPlaylistScreen(
                        state,
                        SharedPlaylistListActions(
                            onSort = { state = state.copy(list = state.list.copy(sortBy = it)) },
                            filter = SongFilterActions(
                                onOpen = { filterBy("") },
                                onClose = { state = state.copy(list = state.list.copy(songs = all, filter = null)) },
                                onTextChange = ::filterBy,
                            ),
                            onDownloadDetails = { downloads++ },
                        ),
                        onTabClick = {}, onSaveCopy = {}, onRetry = {}, onNavigateBack = { timesLeft++ },
                    )
                }
            }
        }
    }

    /** The field that finds songs */
    private fun field() = compose.onNodeWithContentDescription("Find in this playlist")

    @Test
    fun theFieldFindsSongsUntilBackShowsThemAll() {
        showPlaylist()
        compose.onNodeWithText("Save a copy").assertIsDisplayed()
        compose.onNodeWithText("Filter").performClick()
        field().assertIsFocused()
        compose.onNodeWithText("Save a copy").assertDoesNotExist()
        field().performTextInput("Creep")
        compose.onNodeWithText("1 of 2 songs").assertIsDisplayed()
        compose.onNodeWithText("Wonderwall").assertDoesNotExist()
        field().performTextInput("x")
        compose.onNodeWithText("No songs match").assertIsDisplayed()

        compose.runOnIdle { back.onBackPressed() }
        field().assertDoesNotExist()
        compose.onNodeWithText("Wonderwall").assertIsDisplayed()
        assertEquals(0, timesLeft)
        compose.runOnIdle { back.onBackPressed() }
        assertEquals(1, timesLeft)
    }

    @Test
    fun closingTheFilterShowsWhatThePlaylistSaysAgain() {
        // more than fit, so the list could stay below it
        state = sharedPlaylistForPreview((1..30).map { "Song $it" to "Artist" })
        showPlaylist()
        compose.onNodeWithText("Filter").performClick()
        compose.onNodeWithText("Song 1").assertIsDisplayed()
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("Save a copy").assertIsDisplayed()
    }

    @Test
    fun moreFiltersIsThereUntilTheSongsAreDownloaded() {
        showPlaylist()
        compose.onNodeWithText("Filter").performClick()
        compose.onNodeWithText("More filters").performClick()
        assertEquals(1, downloads)
        compose.runOnIdle { state = state.copy(songDetails = SongDetails.Downloaded) }
        compose.onNodeWithText("More filters").assertDoesNotExist()
    }

    @Test
    fun aFailedDownloadCanBeTriedAgain() {
        state = state.copy(songDetails = SongDetails.Failed)
        showPlaylist()
        compose.onNodeWithText("Couldn't download these songs", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, downloads)
    }

    @Test
    fun theSortStartsWithThePlaylistsOrder() {
        showPlaylist()
        compose.onNodeWithText("Sort by: Playlist Order").performClick()
        compose.onNodeWithText("Artist Name").performClick()
        assertEquals(SortBy.ArtistName, state.list.sortBy)
    }

    @Test
    fun anEmptyPlaylistHasNothingToSortOrFilter() {
        state = sharedPlaylistForPreview(emptyList())
        showPlaylist()
        compose.onNodeWithText("Filter").assertDoesNotExist()
        compose.onNodeWithText("Sort by: Playlist Order").assertDoesNotExist()
        compose.onNodeWithText("This playlist is empty.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w832dp-h384dp-land-xhdpi")
    fun inLandscapeTheFieldTakesTheTitlesPlaceBesideTheNavigationBar() {
        showPlaylist(sideBar = 96)
        val right = compose.onAllNodes(isRoot())[0].getUnclippedBoundsInRoot().right - 48.dp
        assertTrue(compose.onNodeWithText("Filter").getUnclippedBoundsInRoot().right <= right)
        compose.onNodeWithText("Campfire songs").assertIsDisplayed()

        compose.onNodeWithText("Filter").performClick()
        field().assertIsDisplayed()
        compose.onNodeWithText("Campfire songs").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Campfire songs").assertIsDisplayed()
    }
}
