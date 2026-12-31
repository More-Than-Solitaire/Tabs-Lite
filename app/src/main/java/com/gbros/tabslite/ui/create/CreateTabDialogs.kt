package com.gbros.tabslite.ui.create

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.rememberNotificationRequest

/** What the user is asked before a draft is lost */
internal enum class DraftQuestion { SaveBeforeLeaving, Discard, LoadLatest }

/** Asks [question], or shows nothing if it's null. */
@Composable
internal fun DraftQuestionDialog(
    question: DraftQuestion?,
    onSaveDraft: () -> Unit,
    onDiscardAndLeave: () -> Unit,
    onLoadLatest: () -> Unit,
    onKeepEditing: () -> Unit,
) {
    when (question) {
        DraftQuestion.SaveBeforeLeaving -> SaveDraftDialog(onSaveDraft = onSaveDraft, onDiscard = onDiscardAndLeave, onKeepEditing = onKeepEditing)
        DraftQuestion.Discard -> DiscardDraftDialog(onDiscard = onDiscardAndLeave, onKeepEditing = onKeepEditing)
        DraftQuestion.LoadLatest -> DiscardDraftDialog(onDiscard = onLoadLatest, onKeepEditing = onKeepEditing)
        null -> {}
    }
}

/** Says that the tab or fix was submitted, once it is. Shows nothing for an edit of the user's own tab, which closes the editor instead. */
@Composable
internal fun SubmittedDialog(state: CreateTabUiState, actions: CreateTabActions, onBack: () -> Unit, onOpenTab: (String) -> Unit) {
    var suppressed by rememberSaveable { mutableStateOf(false) }
    if (state.submissionStatus !is LoadingState.Success || suppressed) return
    val openTab = {
        suppressed = true
        state.createdTabId?.let(onOpenTab) ?: onBack()
    }
    when (state.mode) {
        CreateTabMode.EditOwn -> {}
        CreateTabMode.SuggestFix ->
            if (state.offersNotification) NotificationOfferDialog(state, actions, onClose = onBack) else FixSubmittedDialog(state, onClose = onBack)
        CreateTabMode.NewTab, CreateTabMode.NewVersion ->
            if (state.offersNotification) NotificationOfferDialog(state, actions, onClose = openTab) else TabSubmittedDialog(state, onOpenTab = openTab)
    }
}

/** Says that the tab or fix was submitted, and asks whether to tell the user on this device when it's reviewed. Whatever they answer, it closes. */
@Composable
private fun NotificationOfferDialog(state: CreateTabUiState, actions: CreateTabActions, onClose: () -> Unit) {
    val notify = rememberNotificationRequest(
        onAllowed = {
            actions.turnOnNotifications()
            onClose()
        },
        onDenied = {
            actions.onNotificationsDenied()
            onClose()
        },
    )
    val isFix = state.mode == CreateTabMode.SuggestFix
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(id = R.string.title_notify_when_reviewed)) },
        text = {
            val submitted = stringResource(id = if (isFix) R.string.message_notify_fix_submitted else R.string.message_notify_tab_submitted)
            val offer = stringResource(id = if (state.getsReviewEmails) R.string.message_notify_besides_email else R.string.message_notify)
            // too tall for a phone held sideways
            Text("$submitted\n\n$offer", modifier = Modifier.verticalScroll(rememberScrollState()))
        },
        confirmButton = {
            Button(onClick = notify) {
                Text(stringResource(id = R.string.action_notify_me))
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) {
                Text(stringResource(id = R.string.generic_action_not_now))
            }
        },
    )
}

/** Says whether the submitted fix was published or waits for review */
@Composable
private fun FixSubmittedDialog(state: CreateTabUiState, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(id = if (state.wasPublished) R.string.message_fix_published_title else R.string.message_fix_submitted_title)) },
        text = {
            val message = when {
                state.wasPublished -> R.string.message_fix_published_description
                state.publishes -> R.string.message_fix_not_published
                else -> R.string.message_fix_submitted_description
            }
            Text(stringResource(id = message))
        },
        confirmButton = {
            TextButton(onClick = onClose) {
                Text(stringResource(id = R.string.generic_action_close))
            }
        }
    )
}

/** Says that the new tab was submitted, and opens it when closed */
@Composable
private fun TabSubmittedDialog(state: CreateTabUiState, onOpenTab: () -> Unit) {
    AlertDialog(
        onDismissRequest = onOpenTab,
        title = { Text(stringResource(id = if (state.wasPublished) R.string.message_tab_published_title else R.string.message_tab_creation_success_title)) },
        text = {
            val message = when {
                state.wasPublished -> R.string.message_publish_tab
                state.keepPrivate -> R.string.message_private_tab_creation_success_description
                else -> R.string.message_tab_creation_success_description
            }
            Text(stringResource(id = message))
        },
        confirmButton = {
            TextButton(onClick = onOpenTab) {
                Text(stringResource(id = R.string.action_navigate_to_new_tab))
            }
        }
    )
}

/** Says why submitting failed, if it did, until the user closes it */
@Composable
internal fun SubmitErrorDialog(state: CreateTabUiState) {
    // saved, so a dismissed error doesn't come back when the screen is rotated
    var suppressed by rememberSaveable(state.submissionStatus) { mutableStateOf(false) }
    val error = state.submissionStatus as? LoadingState.Error ?: return
    if (suppressed) return
    AlertDialog(
        onDismissRequest = { suppressed = true },
        title = {
            Text(
                stringResource(
                    id = when {
                        state.mode == CreateTabMode.SuggestFix -> R.string.action_suggest_fix
                        state.mode == CreateTabMode.EditOwn -> R.string.action_edit_own_tab
                        // it's still on its way, so it hasn't failed
                        error.message == Message.SharingQueued -> R.string.title_create_tab
                        else -> R.string.message_tab_creation_failed_title
                    }
                )
            )
        },
        text = { Text(stringResource(id = error.message.stringRes()).format(error.errorDetails)) },
        confirmButton = {
            TextButton(onClick = { suppressed = true }) {
                Text(stringResource(id = R.string.generic_action_close))
            }
        }
    )
}

/** Asks before throwing away the draft the user saved earlier */
@Composable
private fun DiscardDraftDialog(onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(id = R.string.title_discard_tab_changes)) },
        text = { Text(stringResource(id = R.string.message_discard_tab_changes)) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(stringResource(id = R.string.action_discard_tab_changes))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing) {
                Text(stringResource(id = R.string.action_keep_editing))
            }
        },
    )
}

/** Asks before leaving the screen would lose what the user changed, offering to save it as a draft */
@Composable
private fun SaveDraftDialog(onSaveDraft: () -> Unit, onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(id = R.string.title_save_tab_draft)) },
        text = { Text(stringResource(id = R.string.message_save_tab_draft)) },
        confirmButton = {
            TextButton(onClick = onSaveDraft) {
                Text(stringResource(id = R.string.action_save_tab_draft))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onKeepEditing) {
                    Text(stringResource(id = R.string.action_keep_editing))
                }
                TextButton(onClick = onDiscard) {
                    Text(stringResource(id = R.string.action_discard_tab_changes))
                }
            }
        },
    )
}

/** Preview of [SaveDraftDialog] */
@Preview
@Composable
private fun SaveDraftDialogPreview() {
    AppTheme {
        SaveDraftDialog(onSaveDraft = {}, onDiscard = {}, onKeepEditing = {})
    }
}
