package com.gbros.tabslite.ui.home

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.gbros.tabslite.ui.home.NoHomeActions
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Filter button and field above Playlists, on a phone */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-port-xhdpi")
class PlaylistsFilterUiTest {
    /** Shows Home */
    @get:Rule
    val compose = createComposeRule()

    /** What Home asked its ViewModel to find */
    private var query by mutableStateOf("")

    /** The system's Back */
    private lateinit var back: OnBackPressedDispatcher

    /** Finds what's typed in the filter's field */
    private val actions = object : HomeActions {
        override fun searchPlaylists(query: String) {
            this@PlaylistsFilterUiTest.query = query
        }
    }

    /** Shows the Playlists page with [playlists] */
    private fun showPlaylists(playlists: List<Playlist>) {
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            AppTheme {
                val items = playlists.filter { query in it.title }.map(PlaylistsItem::OfPlaylist)
                HomeScreen(
                    HomeUiState(playlists = playlists, playlistItems = items, playlistCount = playlists.size, playlistQuery = query),
                    TabsSearchBarState(query = ""), actions, NoHomeActions, HomeNavigation(),
                )
            }
        }
        compose.onNode(hasText("Playlists") and hasClickAction()).performClick()
    }

    /** A playlist called [title] */
    private fun playlist(id: Int, title: String) = Playlist(id, true, title, 0, 0, "")

    @Test
    fun theFieldTakesTheSortsPlaceUntilBackShowsEverything() {
        showPlaylists(listOf(playlist(1, "Campfire"), playlist(2, "Wedding")))
        compose.onNodeWithText("Filter").performClick()
        val field = compose.onNodeWithContentDescription("Search playlists")
        field.assertIsFocused()
        field.performTextInput("Camp")
        compose.onNodeWithText("Campfire").assertIsDisplayed()
        compose.onNodeWithText("Wedding").assertDoesNotExist()

        field.performTextInput("s")
        compose.onNodeWithText("No playlists match your search.").assertIsDisplayed()

        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals("", query)
        compose.onNodeWithText("Wedding").assertIsDisplayed()
        compose.onNodeWithText("Filter").assertIsDisplayed()
    }

    @Test
    fun theSystemsBackClosesTheField() {
        showPlaylists(listOf(playlist(1, "Campfire")))
        compose.onNodeWithText("Filter").performClick()
        compose.onNodeWithContentDescription("Search playlists").performTextInput("x")
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithContentDescription("Search playlists").assertDoesNotExist()
        assertEquals("", query)
    }

    @Test
    fun thereIsNoFilterWithNothingToFind() {
        showPlaylists(emptyList())
        compose.onNodeWithText("Filter").assertDoesNotExist()
    }
}
