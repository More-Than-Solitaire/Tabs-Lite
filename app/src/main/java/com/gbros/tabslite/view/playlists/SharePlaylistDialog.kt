package com.gbros.tabslite.view.playlists

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Shows a shared playlist's link, with options to send it or stop sharing
 */
@Composable
fun SharePlaylistDialog(
    link: String,
    isBusy: Boolean,
    onSendLink: () -> Unit,
    onStopSharing: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        icon = { Icon(Icons.Default.Share, contentDescription = null) },
        title = { Text(text = stringResource(R.string.playlist_share_dialog_title)) },
        text = {
            Column {
                Text(text = stringResource(R.string.playlist_share_dialog_message))
                Spacer(modifier = Modifier.height(12.dp))
                SelectionContainer {
                    Text(text = link, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onSendLink, enabled = !isBusy) {
                Text(stringResource(R.string.playlist_action_send_link))
            }
        },
        dismissButton = {
            TextButton(onClick = onStopSharing, enabled = !isBusy) {
                Text(stringResource(R.string.playlist_action_stop_sharing), color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

/**
 * Open the system share sheet to send a shared playlist's link
 */
fun sendPlaylistLink(context: Context, link: String, title: String) {
    val sendIntent = Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_TEXT, link)
        putExtra(Intent.EXTRA_TITLE, title)
        type = "text/plain"
    }
    context.startActivity(Intent.createChooser(sendIntent, null))
}

@Composable @Preview
private fun SharePlaylistDialogPreview() {
    AppTheme {
        SharePlaylistDialog("https://tabslite.com/playlist/abc123", isBusy = false, {}, {}, {})
    }
}
