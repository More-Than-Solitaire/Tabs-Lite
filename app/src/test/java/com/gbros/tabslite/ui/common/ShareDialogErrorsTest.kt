package com.gbros.tabslite.ui.common

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.playlist.PlaylistUiState
import com.gbros.tabslite.ui.playlist.SharePlaylistDialog
import com.gbros.tabslite.ui.tab.TabShareDialog
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The share dialogs of a private tab and a playlist when something fails, which they show themselves. */
@RunWith(RobolectricTestRunner::class)
class ShareDialogErrorsTest {
    /** Draws the dialogs. */
    @get:Rule
    val compose = createComposeRule()

    /** How many times Try again was tapped */
    private var retries = 0

    /** The app's text for [id] */
    private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

    /** Shows [dialog], whose list of people failed to load, and checks it says so and can try again */
    private fun showsTheErrorAndTriesAgain(dialog: @Composable () -> Unit) {
        compose.setContent { AppTheme { dialog() } }

        compose.onNodeWithText(string(R.string.message_people_load_failed)).assertExists()
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate))
            .fetchSemanticsNodes().let { assertEquals(0, it.size) }
        compose.onNodeWithText(string(R.string.generic_action_try_again)).performScrollTo().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun aTabsPeopleThatDidntLoadCanBeTriedAgain() = showsTheErrorAndTriesAgain {
        TabShareDialog(
            state = TabSharingUiState(isAuthor = true, isPro = true, peopleError = Message.PeopleLoadFailed),
            onCreateInvite = {}, onSendLink = {}, onRemovePerson = {}, onRetryPeople = { retries++ }, onLeave = {}, onGetPro = {}, onDismiss = {},
        )
    }

    /** The playlist share dialog in [state] */
    @Composable
    private fun PlaylistDialog(state: PlaylistUiState) = SharePlaylistDialog(
        state = state,
        onShareWithLink = {}, onSendLink = {}, onStopSharing = {}, onCreateInvite = {}, onRemoveMember = {}, onRetryPeople = { retries++ }, onGetPro = {}, onDismiss = {},
    )

    @Test
    fun aPlaylistsPeopleThatDidntLoadCanBeTriedAgain() = showsTheErrorAndTriesAgain {
        PlaylistDialog(PlaylistUiState(isPlus = true, memberCount = 1, peopleError = Message.PeopleLoadFailed))
    }

    @Test
    fun aPlaylistInviteThatFailedSaysSoInTheDialog() {
        compose.setContent {
            AppTheme { PlaylistDialog(PlaylistUiState(isPlus = true, userMessage = UserMessage(Message.InviteFailed, isError = true))) }
        }

        compose.onNodeWithText(string(R.string.message_invite_failed)).assertExists()
    }
}
