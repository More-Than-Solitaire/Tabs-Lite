package com.gbros.tabslite.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Asks whether to include the settings in a backup, before the user picks where to save it */
@Composable
fun ExportBackupDialog(onExport: (includeSettings: Boolean) -> Unit, onDismiss: () -> Unit) = BackupSettingsDialog(
    title = R.string.app_action_export_playlists,
    message = R.string.message_export_backup,
    option = R.string.backup_include_settings,
    optionDescription = R.string.backup_include_settings_description,
    confirm = R.string.action_export,
    onConfirm = onExport,
    onDismiss = onDismiss,
)

/** Asks whether to restore the settings of the backup the user picked, which has some; dismissing it imports nothing */
@Composable
fun ImportBackupDialog(onImport: (restoreSettings: Boolean) -> Unit, onDismiss: () -> Unit) = BackupSettingsDialog(
    title = R.string.app_action_import_playlists,
    message = R.string.message_import_backup,
    option = R.string.backup_restore_settings,
    optionDescription = R.string.backup_restore_settings_description,
    confirm = R.string.action_import,
    onConfirm = onImport,
    onDismiss = onDismiss,
)

/** A dialog with one checkbox about the settings, ticked to start with, which [onConfirm] gets */
@Composable
private fun BackupSettingsDialog(
    @StringRes title: Int,
    @StringRes message: Int,
    @StringRes option: Int,
    @StringRes optionDescription: Int,
    @StringRes confirm: Int,
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var withSettings by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        title = { Text(stringResource(title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(message))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = withSettings, role = Role.Checkbox, onValueChange = { withSettings = it })
                        .heightIn(min = 48.dp),
                ) {
                    Checkbox(checked = withSettings, onCheckedChange = null, modifier = Modifier.padding(end = 16.dp))
                    Column {
                        Text(stringResource(option), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text(stringResource(optionDescription), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onConfirm(withSettings) }) { Text(stringResource(confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) }
        },
    )
}

/** Preview of [ExportBackupDialog] */
@Composable @Preview
private fun ExportBackupDialogPreview() {
    AppTheme { ExportBackupDialog({}, {}) }
}

/** Preview of [ImportBackupDialog] */
@Composable @Preview
private fun ImportBackupDialogPreview() {
    AppTheme { ImportBackupDialog({}, {}) }
}
