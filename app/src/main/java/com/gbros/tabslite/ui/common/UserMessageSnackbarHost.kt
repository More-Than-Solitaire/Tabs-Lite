package com.gbros.tabslite.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.viewFile

/**
 * Shows [message] as a snackbar at the bottom (error-styled for [UserMessage.isError], with an X, a View button
 * for a [UserMessage.file], and a button calling [onAction] for a [UserMessage.action]), then calls [onMessageShown]
 * once it's dismissed; place it as an overlay filling the screen.
 */
@Composable
fun UserMessageSnackbarHost(
    message: UserMessage?,
    onMessageShown: () -> Unit,
    modifier: Modifier = Modifier,
    onAction: (UserMessage.Action) -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current
    val currentOnAction by rememberUpdatedState(onAction)

    LaunchedEffect(message) {
        if (message != null) {
            val text = resources.getString(message.message.stringRes(), *message.formatArgs.toTypedArray())
            val file = message.file
            val action = message.action
            val actionLabel = when {
                action != null -> resources.getString(action.labelRes())
                file != null -> resources.getString(R.string.generic_action_view)
                else -> null
            }
            // suspends until the snackbar is dismissed; longer with a button, to give time to tap it
            val result = snackbarHostState.showSnackbar(
                message = text,
                actionLabel = actionLabel,
                duration = if (actionLabel != null || message.long) SnackbarDuration.Long else SnackbarDuration.Short,
                // can be closed before it times out, e.g. an error that the microphone couldn't be used, or one
                // over a button such as the tab's autoscroll button
                withDismissAction = true,
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (action != null) {
                    currentOnAction(action)
                } else if (file != null && !context.viewFile(file.document, file.mimeType)) {
                    snackbarHostState.showSnackbar(resources.getString(R.string.message_no_app_for_file))
                }
            }
            onMessageShown()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.BottomCenter,
    ) {
        SnackbarHost(hostState = snackbarHostState) { data ->
            SwipeToDismissSnackbar(data) {
                if (message?.isError == true) {
                    Snackbar(
                        snackbarData = data,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        // the X, which is otherwise light, for a dark snackbar
                        dismissActionContentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                } else {
                    Snackbar(snackbarData = data)
                }
            }
        }
    }
}

/** The text of this action's button */
@StringRes
private fun UserMessage.Action.labelRes(): Int = when (this) {
    UserMessage.Action.CalibrateChordFollowing -> R.string.chord_follow_calibrate
    UserMessage.Action.UndoReloadReset, UserMessage.Action.UndoDelete -> R.string.generic_action_undo
}

/** Dismisses [data] when the snackbar is swiped away in either direction */
@Composable
private fun SwipeToDismissSnackbar(data: SnackbarData, snackbar: @Composable () -> Unit) {
    // a new state for each snackbar, so the next one doesn't start swiped away
    key(data) {
        val state = rememberSwipeToDismissBoxState()
        LaunchedEffect(state.currentValue) {
            if (state.currentValue != SwipeToDismissBoxValue.Settled) data.dismiss()
        }
        SwipeToDismissBox(state = state, backgroundContent = { }) { snackbar() }
    }
}

/** Preview of [UserMessageSnackbarHost] with an error */
@Composable @Preview(showBackground = true)
private fun UserMessageSnackbarHostErrorPreview() {
    AppTheme {
        UserMessageSnackbarHost(
            message = UserMessage(Message.PdfExportFailed, isError = true),
            onMessageShown = { },
        )
    }
}
