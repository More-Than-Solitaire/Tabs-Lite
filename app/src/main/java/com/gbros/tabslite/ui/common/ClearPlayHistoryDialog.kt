package com.gbros.tabslite.ui.common

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Asks before forgetting every tab that was opened and played */
@Composable
fun ClearPlayHistoryDialog(onClear: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        title = { Text(text = stringResource(id = R.string.play_history_clear_confirm_title)) },
        text = { Text(text = stringResource(id = R.string.play_history_clear_confirm_message)) },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onClear) { Text(text = stringResource(id = R.string.generic_action_clear), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(id = R.string.play_history_keep)) }
        },
    )
}

/** Preview of [ClearPlayHistoryDialog] */
@Composable @Preview
private fun ClearPlayHistoryDialogPreview() {
    AppTheme { ClearPlayHistoryDialog(onClear = {}, onDismiss = {}) }
}
