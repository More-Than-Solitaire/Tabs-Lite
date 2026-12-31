package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.stringRes

/** Room to leave at the end of controls below the tab so the autoscroll button's column (56dp wide, 16dp in) never covers them */
private val AUTOSCROLL_BUTTON_CLEARANCE = 96.dp

/** What's below the tab's content, emitted into the list item it's called from: rating it, the playlist's buttons, and room for what's over the end */
@Composable
internal fun TabEnd(
    state: TabUiState,
    showRating: Boolean,
    navigation: TabNavigation,
    onRate: (stars: Int) -> Unit,
    /** Focuses the first of these controls, for a TV's remote */
    focus: FocusRequester,
    bottomClearance: Dp,
) {
    Column(Modifier.focusRequester(focus).focusGroup()) {
        // rate the tab once you've seen all of it. Private tabs aren't rated, and nothing is
        // rated without accounts.
        if (showRating) {
            TabRating(
                myRating = state.myRating,
                onRate = onRate,
                // beside the autoscroll button, never under it, even while its slider and
                // mode toggle stretch the button's column up the screen
                modifier = Modifier.padding(top = 32.dp, end = AUTOSCROLL_BUTTON_CLEARANCE)
            )
        }
        Spacer(modifier = Modifier.padding(vertical = 24.dp))
        val playlist = state.playlist
        if (playlist != null) {
            PlaylistNavigation(playlist, navigation, Modifier.padding(end = AUTOSCROLL_BUTTON_CLEARANCE))
        } else {
            Spacer(Modifier.padding(vertical = 16.dp))
        }
    }

    Spacer(
        Modifier.windowInsetsPadding(
            WindowInsets(
                bottom = max(
                    TabInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 16.dp,
                    TabInsets.safeContent.asPaddingValues().calculateBottomPadding()
                ) + bottomClearance
            )
        )
    )
}

/** In place of the tab's content while it loads, or once that failed: what went wrong, and what can be done about it ([onReport] is null if it can't be reported) */
@Composable
internal fun TabNotLoaded(loadingState: LoadingState, onReload: () -> Unit, onJoin: (() -> Unit)?, onReport: (() -> Unit)?) {
    Box(
        modifier = Modifier.padding(all = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        if (loadingState is LoadingState.Error) {
            ErrorCard(
                text = String.format(stringResource(loadingState.message.stringRes()), loadingState.errorDetails),
                action = when {
                    loadingState.message == Message.TabJoinToOpen && onJoin != null -> {
                        { TextButton(onClick = onJoin) { Text(stringResource(R.string.action_join_shared)) } }
                    }
                    // taken down, so it would only fail again
                    loadingState.message == Message.TabUnavailableForLegalReasons -> null
                    onReport != null -> {
                        {
                            Column(horizontalAlignment = Alignment.End) {
                                TextButton(onClick = onReload) { Text(stringResource(R.string.generic_action_try_again)) }
                                TextButton(onClick = onReport) { Text(stringResource(R.string.action_report_link)) }
                            }
                        }
                    }
                    else -> {
                        { TextButton(onClick = onReload) { Text(stringResource(R.string.generic_action_try_again)) } }
                    }
                },
            )
        } else {
            CircularProgressIndicator()
        }
    }
}
