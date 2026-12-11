package com.gbros.tabslite.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
 * Says which files Import tab reads, before the file picker opens. Both buttons carry on to the file picker;
 * dismissing the dialog any other way (back, tapping outside) cancels the import.
 *
 * @param onContinue the user read it: open the file picker
 * @param onDontShowAgain open the file picker, and skip this dialog from now on
 * @param onDismiss cancel the import
 */
@Composable
fun ImportTabFormatsDialog(onContinue: () -> Unit, onDontShowAgain: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        icon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null) },
        title = { Text(stringResource(R.string.title_import_tab_formats)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.message_import_tab_formats))
                Column(modifier = Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FormatItem(stringResource(R.string.import_tab_format_chordpro))
                    FormatItem(stringResource(R.string.import_tab_format_ultimate_guitar))
                    FormatItem(stringResource(R.string.import_tab_format_plain_text))
                }
                Text(stringResource(R.string.message_import_tab_formats_not_supported))
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onContinue) { Text(stringResource(R.string.generic_action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDontShowAgain) { Text(stringResource(R.string.action_dont_show_again)) }
        },
    )
}

@Composable
private fun FormatItem(text: String) {
    Row {
        Text("•", modifier = Modifier.padding(end = 8.dp))
        Text(text)
    }
}

@Composable @Preview
private fun ImportTabFormatsDialogPreview() {
    AppTheme {
        ImportTabFormatsDialog({}, {}, {})
    }
}
