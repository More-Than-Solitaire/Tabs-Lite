package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.InviteSection
import com.gbros.tabslite.ui.common.PeopleWithAccess
import com.gbros.tabslite.ui.common.ProBadge
import com.gbros.tabslite.ui.common.ShareLinkField
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Shares the playlist in [state] with a link anyone can open, or with people the user invites (a 7-day invite link),
 * one way at a time, and lists who it's shared with, with a button to remove each
 */
@Composable
fun SharePlaylistDialog(
    state: PlaylistUiState,
    onShareWithLink: () -> Unit,
    onSendLink: (link: String) -> Unit,
    onStopSharing: () -> Unit,
    onCreateInvite: () -> Unit,
    onRemoveMember: (uid: String) -> Unit,
    onRetryPeople: () -> Unit,
    onGetPro: () -> Unit,
    onDismiss: () -> Unit,
    onProOffered: () -> Unit = {},
) {
    val link = state.shareLink
    val isBusy = state.isUpdatingShare
    AlertDialog(
        icon = { Icon(Icons.Default.Share, contentDescription = null) },
        title = { Text(text = stringResource(R.string.playlist_action_share)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(text = stringResource(R.string.playlist_share_option_link), style = MaterialTheme.typography.titleSmall)
                Text(text = stringResource(R.string.playlist_share_dialog_message), style = MaterialTheme.typography.bodyMedium)
                if (link != null) {
                    ShareLinkField(link)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onSendLink(link) }, enabled = !isBusy) {
                            Text(stringResource(R.string.playlist_action_send_link))
                        }
                        TextButton(onClick = onStopSharing, enabled = !isBusy) {
                            Text(stringResource(R.string.playlist_action_stop_sharing), color = MaterialTheme.colorScheme.error)
                        }
                    }
                } else if (state.isPlus) {
                    // the rules don't allow a playlist shared with people to also have a link
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = onShareWithLink, enabled = !isBusy && state.memberCount == 0) {
                            Text(stringResource(R.string.playlist_action_share_link))
                        }
                        // sharing with a link is a Pro feature, which the user has
                        ProBadge(isPlus = true)
                    }
                }

                HorizontalDivider()
                Text(text = stringResource(R.string.playlist_share_option_people), style = MaterialTheme.typography.titleSmall)
                Text(text = stringResource(R.string.playlist_share_option_people_description), style = MaterialTheme.typography.bodyMedium)
                InviteSection(
                    isPro = state.isPlus,
                    isCheckingPro = state.isCheckingPro,
                    inviteLink = state.inviteLink,
                    isCreatingInvite = state.isCreatingInvite,
                    onCreateInvite = onCreateInvite,
                    onSendLink = onSendLink,
                    onGetPro = onGetPro,
                    onProOffered = onProOffered,
                    enabled = link == null,
                )
                // here rather than in the screen's snackbar, which this dialog covers
                state.userMessage?.let { message ->
                    val text = stringResource(message.message.stringRes(), *message.formatArgs.toTypedArray())
                    if (message.isError) ErrorCard(text) else InfoCard(text)
                }
                if (state.memberCount > 0 || !state.people.isNullOrEmpty()) {
                    PeopleWithAccess(
                        people = state.people,
                        removing = state.removingMembers,
                        onRemove = onRemoveMember,
                        error = state.peopleError?.let { stringResource(it.stringRes()) },
                        onRetry = onRetryPeople,
                    )
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_close)) }
        },
    )
}

/** Preview of [SharePlaylistDialog] for a playlist shared with a link */
@Composable @Preview
private fun SharePlaylistDialogLinkPreview() {
    AppTheme {
        SharePlaylistDialog(PlaylistUiState(isPlus = true, shareLink = "https://tabslite.com/playlist/abc123"), {}, {}, {}, {}, {}, {}, {}, {})
    }
}

/** Preview of [SharePlaylistDialog] for a playlist shared with two people */
@Composable @Preview
private fun SharePlaylistDialogPeoplePreview() {
    AppTheme {
        SharePlaylistDialog(
            PlaylistUiState(
                isPlus = true,
                memberCount = 2,
                people = listOf(SharingRules.Access("1", "Ada", 0, null), SharingRules.Access("2", "Grace", 0, null)),
            ),
            {}, {}, {}, {}, {}, {}, {}, {},
        )
    }
}
