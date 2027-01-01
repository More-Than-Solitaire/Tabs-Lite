package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R

/** Making an invite link (Pro), and the link once it's made; offers Pro without it, once [isCheckingPro] is false. [showProBadge] is false in an edition without Pro. */
@Composable
fun InviteSection(
    isPro: Boolean,
    isCheckingPro: Boolean,
    inviteLink: String?,
    isCreatingInvite: Boolean,
    onCreateInvite: () -> Unit,
    onSendLink: (link: String) -> Unit,
    onGetPro: () -> Unit,
    enabled: Boolean = true,
    showProBadge: Boolean = true,
    /** It offers Pro, as the user doesn't have it */
    onProOffered: () -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!isPro && isCheckingPro) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        if (!isPro) {
            LaunchedEffect(Unit) { onProOffered() }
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
