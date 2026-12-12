package com.gbros.tabslite.scenarios

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import com.gbros.tabslite.ui.search.SearchScreen
import com.gbros.tabslite.ui.search.SearchSuggestionsUiState
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Screens at tablet sizes. Robolectric sets the window size from the `@Config` qualifiers (on the
 * class, or on a test to override it), and [compose] draws the real screen composable from the
 * state a real ViewModel produced, so a test can check what fits on a tablet:
 *
 * - `w1280dp-h800dp-land`: a tablet held sideways (Pixel Tablet)
 * - `w800dp-h1280dp-port`: a tablet held upright
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = TABLET_LANDSCAPE)
class TabletLayoutTest {
    @get:Rule
    val app = TestApp()

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun searchResultsShowOnATabletInLandscape() = app.scenario {
        searchShowsItsResults(expectedWidthDp = 1280)
    }

    @Test
    @Config(qualifiers = TABLET_PORTRAIT)
    fun searchResultsShowOnATabletInPortrait() = app.scenario {
        searchShowsItsResults(expectedWidthDp = 800)
    }

    private fun TestApp.searchShowsItsResults(expectedWidthDp: Int) {
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.addTab(songName = "Wonderful Tonight", artistName = "Eric Clapton")
        val state = newSearch("Wonder").state.shown()

        var widthDp = 0
        compose.setContent {
            widthDp = LocalConfiguration.current.screenWidthDp
            AppTheme {
                SearchScreen(
                    state = state,
                    searchBarQuery = "Wonder",
                    searchBarSuggestions = SearchSuggestionsUiState(),
                    onMoreSearchResultsNeeded = {},
                    onRetry = {},
                    onTabSearchBarQueryChange = {},
                    onTurnOnNowPlaying = {},
                    onDismissNowPlayingBanner = {},
                    onNavigateToSongVersionsBySongId = { _, _ -> },
                    onNavigateBack = {},
                    onNavigateToSearch = {},
                )
            }
        }

        assertEquals(expectedWidthDp, widthDp)
        compose.onAllNodesWithText("Wonderwall").onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("Wonderful Tonight").onFirst().assertIsDisplayed()
    }
}

private const val TABLET_LANDSCAPE = "w1280dp-h800dp-land"
private const val TABLET_PORTRAIT = "w800dp-h1280dp-port"
