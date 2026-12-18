package com.gbros.tabslite.ui.common

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A list of songs with the tab beside it on a wide window ([TabListDetail]); on narrower windows,
 * picking a song navigates to the tab screen
 */
@RunWith(RobolectricTestRunner::class)
class TabListDetailTest {
    /** Shows the list in an activity, at the window size each test's qualifiers give */
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** The tabs the list navigated to (on a window too narrow for both) */
    private val navigatedTo = mutableListOf<TabTarget>()

    /** The tabs whose ViewModel was cleared */
    private val cleared = mutableListOf<TabTarget>()

    /** Stands in for the tab screen's ViewModel, reporting to [onCleared] when it's cleared */
    @Suppress("unused") // a SavedStateHandle as the tab screen's ViewModel takes, which a pane's store can't save
    private class PaneTabViewModel(val target: TabTarget, val onCleared: (TabTarget) -> Unit, val savedState: SavedStateHandle) : ViewModel() {
        override fun onCleared() = onCleared(target)
    }

    /** Shows which tab it has, with the controls the real tab screen has */
    private val tabPane = TabPane { target, controls ->
        val viewModel = viewModel { PaneTabViewModel(target, cleared::add, savedStateHandleIfKept()) }
        Column {
            Text("Showing ${viewModel.target.name()}")
            Button(onClick = { controls.onOpen(TabTarget.PlaylistEntry(2, TabSource.PLAYLIST_NAVIGATION)) }) { Text("Next song") }
            val onToggleList = controls.onToggleList
            if (onToggleList != null) {
                Button(onClick = onToggleList) { Text(if (controls.listShown) "Hide the list" else "Show the list") }
            }
        }
    }

    /** How the pane names this tab or playlist entry */
    private fun TabTarget.name() = when (this) {
        is TabTarget.Tab -> "tab $tabId"
        is TabTarget.PlaylistEntry -> "entry $entryId"
    }

    /** Favorites with three songs, each opened with [openTab], whose navigation adds it to [navigatedTo] */
    @Composable
    private fun SongList(openTab: (TabTarget, () -> Unit) -> Unit) {
        Column {
            Text("Favorites")
            for (entryId in 1..3) {
                val target = TabTarget.PlaylistEntry(entryId, TabSource.FAVORITES)
                Button(onClick = { openTab(target) { navigatedTo.add(target) } }) { Text("Song $entryId") }
            }
        }
    }

    /** Shows [SongList] with [tabPane] beside it where the window is wide enough */
    private fun showList() {
        compose.setContent {
            TabListDetail(tabPane) { openTab -> SongList(openTab) }
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun wideWindowShowsTheListAndThePickedTabSideBySide() {
        showList()
        compose.onNodeWithTag(LIST_PANE_TAG).assertIsDisplayed()
        compose.onNodeWithTag(TAB_PANE_TAG).assertIsDisplayed()
        compose.onNodeWithText("Pick a song to see its tab here").assertIsDisplayed()

        compose.onNodeWithText("Song 1").performClick()

        compose.onNodeWithText("Showing entry 1").assertIsDisplayed()
        compose.onNodeWithText("Favorites").assertIsDisplayed()
        assertTrue("picking a song beside the list doesn't navigate", navigatedTo.isEmpty())
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun pickingAnotherSongReplacesTheTabAndClearsItsViewModel() {
        showList()
        compose.onNodeWithText("Song 1").performClick()
        compose.onNodeWithText("Song 3").performClick()

        compose.onNodeWithText("Showing entry 3").assertIsDisplayed()
        compose.onNodeWithText("Showing entry 1").assertDoesNotExist()
        compose.waitForIdle()
        assertEquals(listOf<TabTarget>(TabTarget.PlaylistEntry(1, TabSource.FAVORITES)), cleared)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun nextSongInAPlaylistStaysBesideTheList() {
        showList()
        compose.onNodeWithText("Song 1").performClick()
        compose.onNodeWithText("Next song").performClick()

        compose.onNodeWithText("Showing entry 2").assertIsDisplayed()
        compose.onNodeWithText("Favorites").assertIsDisplayed()
        assertTrue(navigatedTo.isEmpty())
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun hidingTheListToPlayShowsOnlyTheTabUntilBack() {
        showList()
        compose.onNodeWithText("Song 1").performClick()

        compose.onNodeWithText("Hide the list").performClick()
        compose.onNodeWithTag(LIST_PANE_TAG).assertDoesNotExist()
        compose.onNodeWithText("Showing entry 1").assertIsDisplayed()

        compose.onNodeWithText("Show the list").performClick()
        compose.onNodeWithTag(LIST_PANE_TAG).assertIsDisplayed()

        // Back shows the list again too
        compose.onNodeWithText("Hide the list").performClick()
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag(LIST_PANE_TAG).assertIsDisplayed()
        compose.onNodeWithText("Showing entry 1").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun phoneNavigatesToTheTabAsBefore() {
        showList()
        compose.onNodeWithText("Song 2").performClick()

        assertEquals(listOf<TabTarget>(TabTarget.PlaylistEntry(2, TabSource.FAVORITES)), navigatedTo)
        compose.onNodeWithTag(TAB_PANE_TAG).assertDoesNotExist()
        compose.onNodeWithText("Showing entry 2").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun theTabsFloatingButtonsShowOnItsContent() {
        // like the tab screen: its content, then the autoscroll button's full-size layer, as siblings
        val layeredPane = TabPane { _, _ ->
            Column(modifier = Modifier.fillMaxSize()) { Text("Tab content") }
            Box(modifier = Modifier.fillMaxSize()) {
                Text("Autoscroll", modifier = Modifier.align(Alignment.BottomEnd))
            }
        }
        compose.setContent {
            TabListDetail(layeredPane) { openTab -> SongList(openTab) }
        }
        compose.onNodeWithText("Song 1").performClick()

        compose.onNodeWithText("Tab content").assertIsDisplayed()
        compose.onNodeWithText("Autoscroll").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun phoneInLandscapeNavigatesToTheTabAsBefore() {
        showList()
        compose.onNodeWithText("Song 2").performClick()

        assertEquals(1, navigatedTo.size)
        compose.onNodeWithTag(TAB_PANE_TAG).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w700dp-h1000dp")
    fun mediumWidthNavigatesToTheTab() {
        showList()
        compose.onNodeWithText("Song 2").performClick()

        assertEquals(1, navigatedTo.size)
        compose.onNodeWithTag(TAB_PANE_TAG).assertDoesNotExist()
    }
}
