package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InviteSection
import com.gbros.tabslite.ui.common.PeopleWithAccess
import com.gbros.tabslite.ui.common.RemovePersonDialog
import com.gbros.tabslite.ui.common.TabSharingUiState
import com.gbros.tabslite.ui.common.TabSharingViewModel
import com.gbros.tabslite.ui.common.sendLink
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * The share dialog of a private tab, connected to its [TabSharingViewModel]; [title] is for the share sheet,
 * and [onLeft] is called once the user stopped having access to the tab.
 */
@Composable
fun TabShareDialogHost(
    tabId: String,
    title: String,
    onDismiss: () -> Unit,
    onLeft: () -> Unit,
    onNavigateToAccount: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.appContainer
    val viewModel = viewModel(key = "share-$tabId") { app.viewModels.tabSharing(tabId) }
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.showsPeople) {
        if (state.showsPeople) viewModel.loadPeople()
    }
    // sent from here, with the current activity, once the ViewModel made the link
    LaunchedEffect(state.linkToSend) {
        state.linkToSend?.let { link ->
            sendLink(context, link, title)
            viewModel.onLinkSent()
        }
    }
    LaunchedEffect(state.hasLeft) {
        if (state.hasLeft) {
            onDismiss()
            onLeft()
        }
    }

    TabShareDialog(
        state = state,
        onCreateInvite = viewModel::createInvite,
        onSendLink = { link -> sendLink(context, link, title) },
        onRemovePerson = viewModel::askToRemovePerson,
        onRetryPeople = viewModel::loadPeople,
        onLeave = viewModel::leave,
        onGetPro = { onDismiss(); onNavigateToAccount() },
        onDismiss = { viewModel.onMessageShown(); onDismiss() },
        onProOffered = viewModel::onProNeeded,
    )
    state.confirmingRemoval?.let { asking ->
        RemovePersonDialog(
            state = asking,
            isTab = true,
            onConfirm = viewModel::onRemovePersonConfirmed,
            onDismiss = viewModel::onRemovePersonDismissed,
        )
    }
}

/**
 * Shares a private tab with people: an invite link (Pro), and for its author, who has access with
 * a button to remove each. Someone it's shared with can stop having access instead.
 */
@Composable
fun TabShareDialog(
    state: TabSharingUiState,
    onCreateInvite: () -> Unit,
    onSendLink: (link: String) -> Unit,
    onRemovePerson: (uid: String) -> Unit,
    onRetryPeople: () -> Unit,
    onLeave: () -> Unit,
    onGetPro: () -> Unit,
    onDismiss: () -> Unit,
    onProOffered: () -> Unit = {},
) {
    AlertDialog(
        icon = { Icon(Icons.Default.Group, contentDescription = null) },
        title = { Text(stringResource(R.string.share_tab_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.share_tab_invite_description))
                InviteSection(
                    isPro = state.isPro,
                    isCheckingPro = state.isCheckingPro,
                    showProBadge = state.showProBadge,
                    inviteLink = state.inviteLink,
                    isCreatingInvite = state.isCreatingInvite,
                    onCreateInvite = onCreateInvite,
                    onSendLink = onSendLink,
                    onGetPro = onGetPro,
                    onProOffered = onProOffered,
                )
                state.message?.let {
                    val text = stringResource(it.message.stringRes())
                    if (it.isError) ErrorCard(text) else Text(text)
                }
                if (state.showsPeople) {
                    HorizontalDivider()
                    PeopleWithAccess(
                        people = state.people,
                        removing = state.removing,
                        onRemove = onRemovePerson,
                        error = state.peopleError?.let { stringResource(it.stringRes()) },
                        onRetry = onRetryPeople,
                    )
                } else if (state.showsLeave) {
                    HorizontalDivider()
                    Text(stringResource(R.string.description_leave_shared_tab), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onLeave, enabled = !state.isLeaving) {
                        Text(stringResource(R.string.action_leave_shared_tab), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_close)) }
        },
    )
}

/** Preview of [TabShareDialog] for the tab's author, with Pro */
@Composable @Preview
private fun TabShareDialogAuthorPreview() {
    AppTheme {
        TabShareDialog(
            state = TabSharingUiState(
                isAuthor = true,
                isPro = true,
                inviteLink = "https://tabslite.com/tab/abc?invite=0123456789abcdefghijklmnopqrstuvwxyzABCDEFG",
                people = listOf(SharingRules.Access("1", "Ada", 0, null), SharingRules.Access("2", "Grace", 0, null)),
            ),
            onCreateInvite = {}, onSendLink = {}, onRemovePerson = {}, onRetryPeople = {}, onLeave = {}, onGetPro = {}, onDismiss = {},
        )
    }
}

/** Preview of [TabShareDialog] for someone it's shared with, without Pro */
@Composable @Preview
private fun TabShareDialogReaderPreview() {
    AppTheme {
        TabShareDialog(TabSharingUiState(isAuthor = false), {}, {}, {}, {}, {}, {}, {})
    }
}

/** Preview of [TabShareDialog] before the tab and account have loaded */
@Composable @Preview
private fun TabShareDialogLoadingPreview() {
    AppTheme {
        TabShareDialog(TabSharingUiState(isCheckingPro = true), {}, {}, {}, {}, {}, {}, {})
    }
}
