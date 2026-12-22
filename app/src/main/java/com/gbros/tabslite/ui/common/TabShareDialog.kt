package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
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
    val viewModel = viewModel(key = "share-$tabId") { TabSharingViewModel(tabId, app.tabs, app.playlists, app.account) }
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
) {
    AlertDialog(
        icon = { Icon(Icons.Default.Group, contentDescription = null) },
        title = { Text(stringResource(R.string.share_tab_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.share_tab_invite_description))
                InviteSection(
                    isPro = state.isPro,
                    showProBadge = state.showProBadge,
                    inviteLink = state.inviteLink,
                    isCreatingInvite = state.isCreatingInvite,
                    onCreateInvite = onCreateInvite,
                    onSendLink = onSendLink,
                    onGetPro = onGetPro,
                )
                state.message?.let { ErrorCard(stringResource(it.message.stringRes())) }
                if (state.showsPeople) {
                    HorizontalDivider()
                    PeopleWithAccess(
                        people = state.people,
                        removing = state.removing,
                        onRemove = onRemovePerson,
                        error = state.peopleError?.let { stringResource(it.stringRes()) },
                        onRetry = onRetryPeople,
                    )
                } else if (!state.isAuthor) {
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

/** Making an invite link (Pro), and the link once it's made; [showProBadge] is false in an edition without Pro */
@Composable
fun InviteSection(
    isPro: Boolean,
    inviteLink: String?,
    isCreatingInvite: Boolean,
    onCreateInvite: () -> Unit,
    onSendLink: (link: String) -> Unit,
    onGetPro: () -> Unit,
    enabled: Boolean = true,
    showProBadge: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!isPro) {
            Text(stringResource(R.string.message_invite_pro_needed), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onGetPro) { Text(stringResource(R.string.plus_action_get)) }
            return@Column
        }
        if (inviteLink != null) {
            Text(stringResource(R.string.invite_link_created), style = MaterialTheme.typography.bodyMedium)
            ShareLinkField(inviteLink)
            TextButton(onClick = { onSendLink(inviteLink) }) { Text(stringResource(R.string.playlist_action_send_link)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onCreateInvite, enabled = enabled && !isCreatingInvite) {
                if (isCreatingInvite) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                }
                Text(stringResource(if (inviteLink == null) R.string.action_create_invite_link else R.string.action_create_another_invite_link))
            }
            // inviting people is a Pro feature, which the user has
            if (showProBadge) ProBadge(isPlus = true)
        }
    }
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
        TabShareDialog(TabSharingUiState(isPro = false), {}, {}, {}, {}, {}, {}, {})
    }
}
