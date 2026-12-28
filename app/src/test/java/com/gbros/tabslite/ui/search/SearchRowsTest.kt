package com.gbros.tabslite.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.ui.tab.RatingPicker
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The rows of the search suggestions and of a song's versions */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchRowsTest {
    /** Shows the rows */
    @get:Rule
    val compose = createComposeRule()

    /** Shows a suggested tab [WIDTH] wide */
    private fun showSuggestion(songName: String, artistName: String) = compose.setContent {
        AppTheme {
            Box(Modifier.width(WIDTH)) {
                SuggestedTab(suggestion = TabSuggestion(Tab(tabId = "1", songName = songName, artistName = artistName), entryId = null, playlistId = null), onClick = {})
            }
        }
    }

    /** The width [text] is shown at */
    private fun widthOf(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().let { it.right - it.left }

    @Test
    fun aLongTitleLeavesRoomForTheArtist() {
        showSuggestion(LONG, "Jeff Buckley")
        assertTrue("the artist got ${widthOf("Jeff Buckley")}", widthOf("Jeff Buckley") > 60.dp)
        assertTrue("the title got ${widthOf(LONG)}", widthOf(LONG) > 150.dp)
    }

    @Test
    fun aLongArtistLeavesRoomForTheTitle() {
        showSuggestion("Hallelujah", LONG)
        assertTrue("the title got ${widthOf("Hallelujah")}", widthOf("Hallelujah") > 60.dp)
        assertTrue("the artist got ${widthOf(LONG)}", widthOf(LONG) > 150.dp)
    }

    @Test
    fun suggestionsAreTallEnoughToTap() {
        compose.setContent {
            AppTheme { SearchSuggestion(suggestionText = "wonderwall", onClick = {}) }
        }
        compose.onNode(hasClickAction()).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun suggestedTabsAreTallEnoughToTap() {
        showSuggestion("Wonderwall", "Oasis")
        compose.onNode(hasClickAction()).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun aVersionsStarsAndVotesAreReadAsOneRating() {
        val version = Tab(tabId = "1", songName = "Wonderwall", type = "Chords", version = 1, rating = 3.5, votes = 120)
        compose.setContent {
            AppTheme {
                SongVersionScreen(
                    state = SongVersionUiState(typeCounts = mapOf(TabType.Chords to 3), selectedType = TabType.Chords, versions = listOf(
                        version,
                        version.copy(tabId = "2", version = 2, rating = 5.0, votes = 1),
                        version.copy(tabId = "3", version = 3, rating = 0.0, votes = 0),
                    )),
                    searchBar = TabsSearchBarState(query = ""),
                    onTypeSelected = {}, onRetry = {}, onNavigateToTab = {}, onNavigateBack = {}, onNavigateToSearch = { _, _ -> }, onNavigateToPlaylistEntry = {},
                )
            }
        }
        compose.onNodeWithContentDescription("Rated 3.5 out of 5, 120 votes").assertTextContains("Version 1")
        compose.onNodeWithContentDescription("Rated 5.0 out of 5, 1 vote").assertTextContains("Version 2")
        compose.onNodeWithContentDescription("Not rated yet").assertTextContains("Version 3")
        // the number isn't read a second time
        compose.onNodeWithText("120").assertDoesNotExist()
    }

    @Test
    fun theFirstStarToRateWithIsSingular() {
        compose.setContent { AppTheme { RatingPicker(stars = null, onRate = {}) } }
        compose.onNodeWithContentDescription("Rate 1 star").assertExists()
        compose.onNodeWithContentDescription("Rate 2 stars").assertExists()
    }
}

/** How wide the suggestions are drawn */
private val WIDTH = 360.dp

/** A title or artist too long for its row */
private const val LONG = "Elvis Presley - Cant Help Falling In Love - Jeff Buckley - Hallelujah"
