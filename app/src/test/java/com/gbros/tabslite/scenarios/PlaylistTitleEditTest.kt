package com.gbros.tabslite.scenarios

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestPlaylistScreen
import com.gbros.tabslite.ui.common.SongSelectionActions
import com.gbros.tabslite.ui.playlist.PlaylistActions
import com.gbros.tabslite.ui.playlist.PlaylistScreen
import com.gbros.tabslite.ui.playlist.PlaylistSharingActions
import com.gbros.tabslite.ui.playlist.PlaylistUiState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Editing a playlist's title and description in its header. The real screen composable is drawn
 * from the state a real ViewModel produced, with the ViewModel's callbacks.
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistTitleEditTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Draws the playlist screen in an activity, so tests can press Back. */
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Creates a playlist named [title]; returns its ID. */
    private fun TestApp.newPlaylist(title: String): Int {
        newHome().createPlaylist(title)
        return newHome().state.shown().playlists.single { it.title == title }.playlistId
    }

    /** The title's text field on the drawn screen. */
    private val titleField get() = compose.onAllNodes(hasSetTextAction()).onFirst()
    /** The description's text field on the drawn screen. */
    private val descriptionField get() = compose.onAllNodes(hasSetTextAction()).onLast()

    /** The saved title of the playlist with [playlistId], from a new playlist screen. */
    private fun TestApp.titleOf(playlistId: Int) = newPlaylistScreen(playlistId).state.shown().title
    /** The saved description of the playlist with [playlistId], from a new playlist screen. */
    private fun TestApp.descriptionOf(playlistId: Int) = newPlaylistScreen(playlistId).state.shown().description

    /**
     * The playlist screen showing [state], closed (as by Back) when [isOpen] returns false
     */
    private fun showPlaylist(screen: TestPlaylistScreen, state: () -> PlaylistUiState, isOpen: () -> Boolean = { true }, navigateBack: () -> Unit = {}): @Composable () -> Unit = {
        AppTheme {
            if (isOpen()) {
                PlaylistScreen(
                    state = state(),
                    actions = PlaylistActions(onTitleChange = screen::rename, onDescriptionChange = screen::describe),
                    sharingActions = PlaylistSharingActions(),
                    selectionActions = SongSelectionActions(),
                    onNavigateToAccount = {},
                    onNavigateToPlaylistEntry = {},
                    onNavigateBack = navigateBack,
                )
            }
        }
    }

    @Test
    fun aRenameIsSavedWhenTheSystemBackClosesThePlaylistRightAway() = app.scenario {
        val gig = newPlaylist("Gig")
        val screen = newPlaylistScreen(gig)
        val state = screen.state.shown()
        var open by mutableStateOf(true)
        // no time passes, so only closing the screen saves the edit
        compose.mainClock.autoAdvance = false
        compose.setContent(showPlaylist(screen, { state }, { open }, navigateBack = { open = false }))
        compose.mainClock.advanceTimeByFrame()

        titleField.performClick()
        titleField.performTextReplacement("Friday gig")
        descriptionField.performTextReplacement("Covers")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeByFrame()
        settle()

        assertEquals(false, open)
        assertEquals("Friday gig", titleOf(gig))
        assertEquals("Covers", descriptionOf(gig))
    }

    @Test
    fun aRenameIsSavedWhenTheBackArrowClosesThePlaylist() = app.scenario {
        val gig = newPlaylist("Gig")
        val screen = newPlaylistScreen(gig)
        val state = screen.state.shown()
        var open by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent(showPlaylist(screen, { state }, { open }, navigateBack = { open = false }))
        compose.mainClock.advanceTimeByFrame()

        titleField.performClick()
        titleField.performTextReplacement("Friday gig")
        compose.onNode(hasContentDescription("Back")).performClick()
        compose.mainClock.advanceTimeByFrame()
        settle()

        assertEquals("Friday gig", titleOf(gig))
    }

    @Test
    fun aRenameIsSavedWhileTheUserStaysOnThePlaylist() = app.scenario {
        val gig = newPlaylist("Gig")
        val screen = newPlaylistScreen(gig)
        compose.setContent(showPlaylist(screen, { screen.state.value }))

        titleField.performClick()
        titleField.performTextReplacement("Friday gig")
        compose.mainClock.advanceTimeBy(2_000)
        settle()

        assertEquals("Friday gig", titleOf(gig))
    }

    @Test
    fun aRenameSurvivesRecreatingTheScreen() = app.scenario {
        val gig = newPlaylist("Gig")
        val screen = newPlaylistScreen(gig)
        // what the screen was given before the rename, as an activity being recreated may be at first
        val state = screen.state.shown()
        val restoration = StateRestorationTester(compose)
        restoration.setContent(showPlaylist(screen, { state }))

        titleField.performClick()
        titleField.performTextReplacement("Friday gig")
        restoration.emulateSavedInstanceStateRestore()

        titleField.assertTextEquals("Friday gig")
        settle()
        assertEquals("Friday gig", titleOf(gig))
    }

    @Test
    fun aSyncedTitleDoesNotReplaceWhatTheUserIsTyping() = app.scenario {
        val gig = newPlaylist("Gig")
        val screen = newPlaylistScreen(gig)
        var state by mutableStateOf(screen.state.shown())
        compose.setContent(showPlaylist(screen, { state }))

        titleField.performClick()
        titleField.performTextReplacement("Friday gig")
        state = state.copy(title = "Gig (renamed on the web)")
        compose.waitForIdle()

        titleField.assertTextEquals("Friday gig")
    }

    @Test
    fun aSyncedTitleShowsWhenTheUserIsNotEditing() = app.scenario {
        val gig = newPlaylist("Gig")
        val screen = newPlaylistScreen(gig)
        var state by mutableStateOf(screen.state.shown())
        compose.setContent(showPlaylist(screen, { state }))

        state = state.copy(title = "Gig (renamed on the web)")
        compose.waitForIdle()

        titleField.assertTextEquals("Gig (renamed on the web)")
    }
}
