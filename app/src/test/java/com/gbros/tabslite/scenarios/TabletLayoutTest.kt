package com.gbros.tabslite.scenarios

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import com.gbros.tabslite.ui.search.SearchScreen
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Screens at tablet sizes (from the `@Config` qualifiers on the class, or on a test to override it),
 * drawn from the state a real ViewModel produced.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = TABLET_LANDSCAPE)
class TabletLayoutTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Draws the screens at the window size the qualifiers set. */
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

    /** Draws search results for two songs and checks the screen is [expectedWidthDp] wide and shows both. */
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
                    searchBar = TabsSearchBarState(query = "Wonder"),
                    onMoreSearchResultsNeeded = {},
                    onRetry = {},
                    onNavigateToSongVersions = { _, _ -> },
                    onNavigateBack = {},
                    onNavigateToSearch = { _, _ -> },
                    onNavigateToTab = {},
                    onNavigateToPlaylistEntry = {},
                )
            }
        }

        assertEquals(expectedWidthDp, widthDp)
        compose.onAllNodesWithText("Wonderwall").onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("Wonderful Tonight").onFirst().assertIsDisplayed()
    }
}

/** Robolectric qualifiers for a tablet held sideways, 1280 by 800 dp. */
private const val TABLET_LANDSCAPE = "w1280dp-h800dp-land"
/** Robolectric qualifiers for a tablet held upright, 800 by 1280 dp. */
private const val TABLET_PORTRAIT = "w800dp-h1280dp-port"
