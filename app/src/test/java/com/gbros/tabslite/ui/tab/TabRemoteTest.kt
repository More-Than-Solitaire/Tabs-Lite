package com.gbros.tabslite.ui.tab

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The phone's remote for a tab on the TV ([TabRemoteSheet]), pulled up over the tab or collapsed to its bar */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port")
class TabRemoteTest {
    /** Shows the remote */
    @get:Rule
    val compose = createComposeRule()

    /** What the remote asked for, in words, oldest first */
    private val asked = mutableListOf<String>()

    /** Writes what's asked for in [asked] */
    private val actions = object : TabRemoteActions, TabActions, TabChordActions {
        override fun onCastAutoscroll(running: Boolean) {
            asked += "play $running"
        }

        override fun onCastScrollPage(forward: Boolean) {
            asked += "page $forward"
        }

        override fun onUseFlatsToggled(useFlats: Boolean, from: UseFlatsToggleLocation) {
            asked += "flats $useFlats"
        }

        override fun onFavoriteButtonClick() {
            asked += "favorite"
        }
    }

    /**
     * Shows the remote for [tab], in a playlist with a next song, with the TV showing [tv] (null while waiting for
     * it), pulled up if [expanded]
     */
    private fun show(
        tv: CastTvMessage.State? = CastTvMessage.State(tabId = "1", title = "Wonderwall", transpose = 2, useFlats = true, chords = listOf("G", "C"), autoscrollSpeed = 0.5f),
        tab: Tab = Tab("1", songName = "Wonderwall"),
        expanded: Boolean = true,
        chords: TabChordsUiState = TabChordsUiState(),
        songColumns: SongColumns = SongColumns.One,
    ) {
        compose.setContent {
            var open by remember { mutableStateOf(expanded) }
            AppTheme {
                TabRemoteSheet(
                    state = TabUiState(tab = tab, playlist = TabPlaylistUiState(title = "Campfire", nextEntryId = 2), chords = chords, songColumns = songColumns),
                    remote = TabRemoteUiState(tvName = "Den", tv = tv),
                    actions = actions,
                    expanded = open,
                    onExpandedChange = { open = it },
                    tabActions = actions,
                    chordActions = actions,
                )
            }
        }
    }

    @Test
    fun theBarSaysWhatTheTvShowsAndPlaysIt() {
        show(expanded = false)
        compose.onNodeWithText("Wonderwall").assertIsDisplayed()
        compose.onNodeWithText("Showing on Den").assertIsDisplayed()
        compose.onNodeWithContentDescription("Start autoscroll").performClick()
        assertEquals(listOf("play true"), asked)
        // the rest waits below the screen, out of TalkBack's way, until the sheet is pulled up
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        assertTrue(compose.onNodeWithContentDescription("Page down", useUnmergedTree = true).getUnclippedBoundsInRoot().top >= screen.bottom)
        compose.onNodeWithContentDescription("Page down").assertDoesNotExist()
    }

    @Test
    fun tappingTheBarPullsUpTheControls() {
        show(expanded = false)
        compose.onNodeWithText("Showing on Den").performClick()
        compose.onNodeWithContentDescription("Page down").assertIsDisplayed().performClick()
        assertEquals(listOf("page true"), asked)
    }

    @Test
    fun pagingAndAutoscrollAreAtTheBottom() {
        show()
        val transpose = compose.onNodeWithText("Transpose").getUnclippedBoundsInRoot()
        val speed = compose.onNodeWithContentDescription("Autoscroll speed on the TV").getUnclippedBoundsInRoot()
        val page = compose.onNodeWithContentDescription("Page down").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(transpose.bottom < speed.top)
        assertTrue(speed.bottom < page.top)
    }

    @Test
    fun theProgressLineCantBeDragged() {
        show()
        compose.onNodeWithContentDescription("Position in the tab").assertIsDisplayed()
        // a progress indicator, not a slider: nothing to set
        assertEquals(1, compose.onAllNodesWithContentDescription("Position in the tab").fetchSemanticsNodes().size)
    }

    @Test
    fun theChordButtonsDoWhatTheySay() {
        show()
        compose.onNodeWithText("Use flats").performClick()
        compose.onNodeWithText("Chords").assertDoesNotExist()
        assertEquals(listOf("flats false"), asked)
    }

    @Test
    fun theTabCanBeShared() {
        show()
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Share").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun favoritesAndPlaylistsAreInTheMenu() {
        show()
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Playlists").assertIsDisplayed()
        compose.onNodeWithText("Add to favorites").performClick()
        assertEquals(listOf("favorite"), asked)
    }

    @Test
    fun theMenuOnlySharesAndSendsFeedbackWhileTheTvShowsAnotherTab() {
        show(tv = CastTvMessage.State(tabId = "2", title = "Yesterday"), tab = Tab("1", songName = "Wonderwall", capo = 2))
        compose.onNodeWithText("Yesterday").assertIsDisplayed()
        compose.onNodeWithContentDescription("More").performClick()
        // Favorites and playlists are for the phone's own tab; the one on the TV can still be shared
        compose.onNodeWithText("Add to favorites").assertDoesNotExist()
        compose.onNodeWithText("Share").assertIsDisplayed()
        compose.onNodeWithText("Send feedback").assertIsDisplayed()
        compose.onNodeWithText("Capo: 2nd Fret").assertDoesNotExist()
    }

    @Test
    fun feedbackCanBeSentWhileWaitingForTheTv() {
        show(tv = null)
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Send feedback").assertIsDisplayed()
    }

    @Test
    fun theCapoAndTuningAreShown() {
        show(tab = Tab("1", songName = "Wonderwall", capo = 2, tuning = "D A D G B E"))
        compose.onNodeWithText("Capo: 2nd Fret · Tuning: D A D G B E").assertIsDisplayed()
    }

    @Test
    fun controlsWaitForTheTv() {
        show(tv = null)
        compose.onAllNodesWithContentDescription("Start autoscroll").onFirst().assertIsNotEnabled()
        compose.onNodeWithText("Use flats").assertIsNotEnabled()
        compose.onNodeWithText("Stop").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun everythingCanBeReachedOnAPhoneOnItsSide() {
        show()
        // it scrolls, and starts with what's most used
        compose.onNodeWithContentDescription("Page down").assertExists()
        compose.onNodeWithText("Transpose").assertIsDisplayed()
    }

    /** How far the remote is from the left of the screen */
    private fun remoteLeft() = compose.onNodeWithContentDescription("Position in the tab", useUnmergedTree = true).getUnclippedBoundsInRoot().left

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port")
    fun itLeavesTheChordsBesideColumnsInViewOnATabletInPortrait() {
        show(chords = TabChordsUiState(pinnedInPortrait = true), songColumns = SongColumns.Two)
        // at the start, as the chords are at the end
        assertEquals(16.dp, remoteLeft())
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port")
    fun itIsAtTheEndOnATabletWhenTheChordsAreAcrossTheTop() {
        show(chords = TabChordsUiState(pinnedInPortrait = true), songColumns = SongColumns.One)
        assertTrue(remoteLeft() > 100.dp)
    }
}
