package com.gbros.tabslite.ui.common

import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Says that what was just tapped needs Pro ([text]) and offers it, so the account screen doesn't open without a reason */
@Composable
fun ProNeededDialog(@StringRes text: Int, onGetPro: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        title = { Text(text = stringResource(R.string.plus_title)) },
        text = { Text(text = stringResource(text)) },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onDismiss(); onGetPro() }) {
                Text(stringResource(R.string.plus_action_get))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.generic_action_cancel))
            }
        }
    )
}

/** Preview of [ProNeededDialog] for sharing a playlist */
@Composable @Preview
private fun ProNeededDialogPreview() {
    AppTheme {
        ProNeededDialog(R.string.message_playlist_share_pro_needed, onGetPro = {}, onDismiss = {})
    }
}
