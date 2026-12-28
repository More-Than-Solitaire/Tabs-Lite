package com.gbros.tabslite.ui.home

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.data.FolderImportState
import com.gbros.tabslite.data.FolderImportState.Stage
import com.gbros.tabslite.ui.common.ProgressDialog
import com.gbros.tabslite.ui.common.ResultText
import com.gbros.tabslite.ui.theme.AppTheme

/** What the user does about importing a folder of tab files */
class FolderImportActions(
    /** Looks for tab files in the folder the user picked (a URI) */
    val onScan: (folder: String) -> Unit = {},
    /** Imports the files found */
    val onStart: () -> Unit = {},
    /** Ends the import after the file it's on */
    val onStop: () -> Unit = {},
    /** The user closed what was found, or how the import went */
    val onClose: () -> Unit = {},
)

/** Says that importing a folder needs an account, with a button to sign in */
@Composable
fun ImportFolderSignInDialog(onSignIn: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_import_folder)) },
        text = { Text(stringResource(R.string.message_import_folder_sign_in)) },
        confirmButton = { TextButton(onClick = onSignIn) { Text(stringResource(R.string.action_sign_in)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) } },
    )
}

/**
 * Where importing a folder stands: what was found, to confirm, then the progress unless [progressHidden], and how it went;
 * nothing when there's no import
 */
@Composable
fun ImportFolderDialog(
    state: FolderImportState,
    actions: FolderImportActions,
    onOpenPlaylist: (playlistId: Int) -> Unit,
    progressHidden: Boolean = false,
    onHideProgress: () -> Unit = {},
) {
    val title = stringResource(R.string.title_import_folder)
    when (state.stage) {
        Stage.Idle -> Unit
        Stage.Scanning -> AlertDialog(
            onDismissRequest = {},
            title = { Text(title) },
            text = { Text(stringResource(R.string.message_import_folder_scanning)) },
            confirmButton = {},
        )
        Stage.Unreadable -> AlertDialog(
            onDismissRequest = actions.onClose,
            title = { Text(title) },
            text = { Text(stringResource(R.string.message_import_folder_unreadable)) },
            confirmButton = { TextButton(onClick = actions.onClose) { Text(stringResource(R.string.generic_action_close)) } },
        )
        Stage.Ready -> FoundFilesDialog(title, state, actions)
        Stage.Running -> if (!progressHidden) {
            ProgressDialog(
                title = title,
                done = state.doneCount,
                total = state.fileCount,
                progressText = stringResource(R.string.message_import_folder_progress, state.doneCount, state.fileCount),
                isStopping = state.isCancelled,
                onHide = onHideProgress,
                onStop = actions.onStop,
            )
        }
        Stage.Finished -> AlertDialog(
            onDismissRequest = actions.onClose,
            title = { Text(title) },
            text = {
                ResultText(
                    paragraphs = resultParagraphs(state),
                    failed = state.failedFiles,
                    failedText = pluralStringResource(R.plurals.import_folder_failed, state.failedFiles.size, state.failedFiles.size),
                )
            },
            confirmButton = {
                val playlistId = state.playlistId
                if (playlistId != null) {
                    TextButton(onClick = { actions.onClose(); onOpenPlaylist(playlistId) }) { Text(stringResource(R.string.action_open_playlist)) }
                }
            },
            dismissButton = { TextButton(onClick = actions.onClose) { Text(stringResource(R.string.generic_action_close)) } },
        )
    }
}

/** What was found in the folder and what importing it does, with Import and Cancel, or that there's nothing to import */
@Composable
private fun FoundFilesDialog(title: String, state: FolderImportState, actions: FolderImportActions) {
    val isEmpty = state.fileCount == 0
    val skipped = if (state.skippedCount > 0) pluralStringResource(R.plurals.import_folder_skipped, state.skippedCount, state.skippedCount) else null
    AlertDialog(
        onDismissRequest = actions.onClose,
        title = { Text(title) },
        text = {
            ResultText(
                if (isEmpty) {
                    listOf(stringResource(R.string.message_import_folder_empty, state.name))
                } else {
                    listOfNotNull(
                        pluralStringResource(R.plurals.import_folder_found, state.fileCount, state.fileCount, state.name),
                        stringResource(R.string.message_import_folder_private),
                        skipped,
                    )
                }
            )
        },
        confirmButton = {
            if (isEmpty) {
                TextButton(onClick = actions.onClose) { Text(stringResource(R.string.generic_action_close)) }
            } else {
                TextButton(onClick = actions.onStart) { Text(stringResource(R.string.action_import_folder_start)) }
            }
        },
        dismissButton = if (isEmpty) null else {
            { TextButton(onClick = actions.onClose) { Text(stringResource(R.string.generic_action_cancel)) } }
        },
    )
}

/** How the import went, apart from the files that failed */
@Composable
private fun resultParagraphs(state: FolderImportState): List<String> = buildList {
    if (state.importedCount > 0) {
        add(pluralStringResource(R.plurals.import_folder_imported, state.importedCount, state.importedCount, state.name))
    } else {
        add(stringResource(R.string.import_folder_none_imported))
    }
    if (state.isOffline) add(stringResource(R.string.message_import_folder_offline))
    if (state.notReadCount > 0) add(pluralStringResource(R.plurals.import_folder_not_read, state.notReadCount, state.notReadCount))
    if (state.skippedCount > 0) add(pluralStringResource(R.plurals.import_folder_skipped, state.skippedCount, state.skippedCount))
}

/** Preview of what was found in a folder */
@Composable @Preview
private fun ImportFolderReadyPreview() {
    AppTheme {
        ImportFolderDialog(FolderImportState(Stage.Ready, "Campfire songs", fileCount = 24, skippedCount = 3), FolderImportActions(), {})
    }
}

/** Preview of an import that couldn't read a file */
@Composable @Preview
private fun ImportFolderFinishedPreview() {
    AppTheme {
        val state = FolderImportState(
            Stage.Finished, "Campfire songs", fileCount = 24, skippedCount = 3, doneCount = 24, importedCount = 23, failedFiles = listOf("Creep.txt"), playlistId = 1,
        )
        ImportFolderDialog(state, FolderImportActions(), {})
    }
}
