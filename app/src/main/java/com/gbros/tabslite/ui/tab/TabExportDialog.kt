package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.ui.theme.AppTheme

/** Export this tab to a file (PDF, ChordPro, Ultimate Guitar or plain text) */
@Composable
fun TabExportDialog(
    onExport: (TabFileFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.title_export_tab)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                EditTabChoice(
                    icon = ImageVector.vectorResource(R.drawable.ic_picture_as_pdf),
                    title = stringResource(id = R.string.generic_action_export_to_pdf),
                    description = stringResource(id = R.string.description_export_pdf),
                    onClick = { onExport(TabFileFormat.Pdf) },
                )
                EditTabChoice(
                    icon = Icons.Default.Description,
                    title = stringResource(id = R.string.action_export_chordpro),
                    description = stringResource(id = R.string.description_export_chordpro),
                    onClick = { onExport(TabFileFormat.ChordPro) },
                )
                EditTabChoice(
                    icon = Icons.Default.Description,
                    title = stringResource(id = R.string.action_export_ultimate_guitar),
                    description = stringResource(id = R.string.description_export_ultimate_guitar),
                    onClick = { onExport(TabFileFormat.UltimateGuitar) },
                )
                EditTabChoice(
                    icon = Icons.Default.Description,
                    title = stringResource(id = R.string.action_export_plain_text),
                    description = stringResource(id = R.string.description_export_plain_text),
                    onClick = { onExport(TabFileFormat.PlainText) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.generic_action_close))
            }
        },
    )
}

/** Preview of the dialog. */
@Composable @Preview
private fun TabExportDialogPreview() {
    AppTheme {
        TabExportDialog(onExport = {}, onDismiss = {})
    }
}
