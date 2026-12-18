package com.gbros.tabslite.ui.playlist

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Asks before deleting something that can't be brought back */
@Composable
fun ConfirmDeleteDialog(title: String, text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        icon = { Icon(Icons.Default.Delete, contentDescription = null) },
        title = { Text(text = title) },
        text = { Text(text = text) },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.generic_action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.generic_action_cancel))
            }
        }
    )
}

/** Preview of [ConfirmDeleteDialog] for deleting a playlist */
@Composable @Preview
private fun ConfirmDeleteDialogPreview() {
    AppTheme {
        ConfirmDeleteDialog(
            title = stringResource(R.string.playlist_delete_confirm_title),
            text = stringResource(R.string.playlist_delete_confirm_message),
            onConfirm = {},
            onDismiss = {},
        )
    }
}
