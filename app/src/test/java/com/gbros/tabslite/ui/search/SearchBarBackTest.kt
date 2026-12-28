package com.gbros.tabslite.ui.search

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.HardwareKeyInterceptingLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Back on the search results and song versions, which closes an open search bar before it leaves the screen */
@RunWith(RobolectricTestRunner::class)
class SearchBarBackTest {
    /** Shows the screens in an activity, for its Back button */
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Whether the search bar is open */
    private var expanded by mutableStateOf(false)

    /** How many times the screen was left */
    private var timesLeft = 0

    /** A search bar for a screen, whose state is [expanded] */
    @Composable
    private fun searchBar(): TabsSearchBarState {
        var query by remember { mutableStateOf("Wonderwall") }
        return TabsSearchBarState(query = query, onQueryChange = { query = it }, expanded = expanded, onExpandedChange = { expanded = it })
    }

    /** Shows [content] as HomeActivity does, in the layout that takes the focus the search field lets go of */
    private fun show(content: @Composable () -> Unit) = compose.runOnUiThread {
        val composeView = ComposeView(compose.activity).apply { setContent { AppTheme(content = content) } }
        val root = HardwareKeyInterceptingLayout(compose.activity).apply { addView(composeView) }
        compose.activity.setContentView(root)
        root.requestFocus()
    }

    /** Shows the search results */
    private fun showResults() = show {
        SearchScreen(
            state = SearchUiState(query = "Wonderwall"),
            searchBar = searchBar(),
            onMoreSearchResultsNeeded = {},
            onRetry = {},
            onNavigateToSongVersions = { _, _ -> },
            onNavigateBack = { timesLeft++ },
            onNavigateToSearch = { _, _ -> },
            onNavigateToTab = {},
            onNavigateToPlaylistEntry = {},
        )
    }

    /** Shows a song's versions */
    private fun showVersions() = show {
        SongVersionScreen(
            state = SongVersionUiState(),
            searchBar = searchBar(),
            onTypeSelected = {},
            onRetry = {},
            onNavigateToTab = {},
            onNavigateBack = { timesLeft++ },
            onNavigateToSearch = { _, _ -> },
            onNavigateToPlaylistEntry = {},
        )
    }

    /** Opens the search bar, then goes back twice with [goBack]: the first closes the bar, the second leaves the screen */
    private fun assertBackClosesTheBarFirst(goBack: () -> Unit) {
        compose.onNode(hasSetTextAction()).performClick()
        compose.waitForIdle()
        assertTrue("tapping the search field should open the bar", expanded)

        goBack()
        compose.waitForIdle()
        assertFalse(expanded)
        assertEquals(0, timesLeft)

        goBack()
        compose.waitForIdle()
        assertEquals(1, timesLeft)
    }

    /** Presses the device's Back button */
    private fun pressBack() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    /** Taps the arrow in the search bar */
    private fun tapArrow() {
        compose.onNodeWithContentDescription("Back").performClick()
    }

    @Test
    fun backOnTheResultsClosesTheSearchBarFirst() {
        showResults()
        assertBackClosesTheBarFirst(::pressBack)
    }

    @Test
    fun theArrowOnTheResultsClosesTheSearchBarFirst() {
        showResults()
        assertBackClosesTheBarFirst(::tapArrow)
    }

    @Test
    fun backOnTheVersionsClosesTheSearchBarFirst() {
        showVersions()
        assertBackClosesTheBarFirst(::pressBack)
    }

    @Test
    fun theArrowOnTheVersionsClosesTheSearchBarFirst() {
        showVersions()
        assertBackClosesTheBarFirst(::tapArrow)
    }
}
