package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** The most names of files or songs that failed a dialog lists, so a long list doesn't take long to draw */
private const val MAX_NAMES = 100

/** How far an import or export is: [done] of [total], as [progressText] says, with buttons to hide it and to stop */
@Composable
fun ProgressDialog(title: String, done: Int, total: Int, progressText: String, isStopping: Boolean, onHide: () -> Unit, onStop: () -> Unit) {
    AlertDialog(
        onDismissRequest = onHide,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator(progress = { if (total == 0) 0f else done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                Text(if (isStopping) stringResource(R.string.message_stopping) else progressText)
                Text(stringResource(R.string.message_import_folder_background))
            }
        },
        confirmButton = { TextButton(onClick = onHide) { Text(stringResource(R.string.action_hide_progress)) } },
        dismissButton = { TextButton(onClick = onStop, enabled = !isStopping) { Text(stringResource(R.string.action_stop_progress)) } },
    )
}

/** The [paragraphs] about an import or export, and under them the names of what [failed], after [failedText] */
@Composable
fun ResultText(paragraphs: List<String>, failed: List<String> = emptyList(), failedText: String = "") {
    Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        paragraphs.forEach { Text(it) }
        if (failed.isNotEmpty()) {
            Text(failedText)
            Column {
                failed.take(MAX_NAMES).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                if (failed.size > MAX_NAMES) Text("…", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Preview of [ProgressDialog] */
@Composable @Preview
private fun ProgressDialogPreview() {
    AppTheme {
        ProgressDialog("Import a folder", done = 12, total = 40, progressText = "12 of 40 files", isStopping = false, onHide = {}, onStop = {})
    }
}

/** Preview of [ResultText] with files that failed */
@Composable @Preview
private fun ResultTextPreview() {
    AppTheme {
        ResultText(listOf("Imported 3 tabs."), listOf("Creep.txt"), pluralStringResource(R.plurals.import_folder_failed, 1, 1))
    }
}
