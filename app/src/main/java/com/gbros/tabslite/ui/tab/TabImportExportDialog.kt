package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.ui.theme.AppTheme

/** Export this tab to a file (PDF, ChordPro, Ultimate Guitar or plain text), or import one (left out if [onImport] is null) */
@Composable
fun TabImportExportDialog(
    onExport: (TabFileFormat) -> Unit,
    onImport: (() -> Unit)?,
    onDismiss: () -> Unit,
    /** Whether the tab has content to export yet */
    canExport: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.title_import_export)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                SectionLabel(stringResource(id = R.string.label_export))
                EditTabChoice(
                    icon = ImageVector.vectorResource(R.drawable.ic_picture_as_pdf),
                    title = stringResource(id = R.string.generic_action_export_to_pdf),
                    description = stringResource(id = R.string.description_export_pdf),
                    onClick = { onExport(TabFileFormat.Pdf) },
                    enabled = canExport,
                )
                EditTabChoice(
                    icon = Icons.Default.Description,
                    title = stringResource(id = R.string.action_export_chordpro),
                    description = stringResource(id = R.string.description_export_chordpro),
                    onClick = { onExport(TabFileFormat.ChordPro) },
                    enabled = canExport,
                )
                EditTabChoice(
                    icon = Icons.Default.Description,
                    title = stringResource(id = R.string.action_export_ultimate_guitar),
                    description = stringResource(id = R.string.description_export_ultimate_guitar),
                    onClick = { onExport(TabFileFormat.UltimateGuitar) },
                    enabled = canExport,
                )
                EditTabChoice(
                    icon = Icons.Default.Description,
                    title = stringResource(id = R.string.action_export_plain_text),
                    description = stringResource(id = R.string.description_export_plain_text),
                    onClick = { onExport(TabFileFormat.PlainText) },
                    enabled = canExport,
                )
                if (onImport != null) {
                    SectionLabel(stringResource(id = R.string.label_import))
                    EditTabChoice(
                        icon = Icons.Default.FileOpen,
                        title = stringResource(id = R.string.action_import_from_file),
                        description = stringResource(id = R.string.description_import_from_file),
                        onClick = onImport,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.generic_action_close))
            }
        },
    )
}

/** A heading for a section of the dialog. */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
    )
}

/** Preview of the dialog with importing. */
@Composable @Preview
private fun TabImportExportDialogPreview() {
    AppTheme {
        TabImportExportDialog(onExport = {}, onImport = {}, onDismiss = {})
    }
}
