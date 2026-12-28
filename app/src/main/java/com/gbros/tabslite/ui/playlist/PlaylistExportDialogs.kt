package com.gbros.tabslite.ui.playlist

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.PlaylistExportFormat
import com.gbros.tabslite.data.PlaylistExportState
import com.gbros.tabslite.data.tab.TabFileNames
import com.gbros.tabslite.ui.common.ProgressDialog
import com.gbros.tabslite.ui.common.ResultText
import com.gbros.tabslite.ui.tab.EditTabChoice
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.launchFilePicker

/**
 * Exporting a playlist's songs: while [choosing], the formats, and then the system's picker for where they go; and whatever
 * [state] says of an export that's running or done. [onChoosingDone] is called once a format is chosen or the choice is closed.
 */
@Composable
fun PlaylistExportDialogs(choosing: Boolean, onChoosingDone: () -> Unit, playlistTitle: String, state: PlaylistExportState, actions: PlaylistActions) {
    val context = LocalContext.current
    // saved, since the app may be stopped while the picker is open
    var format by rememberSaveable { mutableStateOf(PlaylistExportFormat.Pdf) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        folder?.let { actions.onExport(format, it.toString()) }
    }
    val songListPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { file ->
        file?.let { actions.onExport(PlaylistExportFormat.SongList, it.toString()) }
    }

    var progressHidden by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.stage) { if (state.stage != PlaylistExportState.Stage.Running) progressHidden = false }

    if (choosing && state.stage == PlaylistExportState.Stage.Idle) {
        PlaylistExportFormatDialog(
            onExport = { chosen ->
                onChoosingDone()
                format = chosen
                if (chosen == PlaylistExportFormat.SongList) {
                    songListPicker.launchFilePicker(context, TabFileNames.safeName(playlistTitle, fallback = "Playlist") + ".txt")
                } else {
                    folderPicker.launchFilePicker(context, null)
                }
            },
            onDismiss = onChoosingDone,
        )
    }

    when (state.stage) {
        PlaylistExportState.Stage.Idle -> Unit
        // chosen again while it's hidden: there's one export at a time, so show how far it is
        PlaylistExportState.Stage.Running -> if (!progressHidden || choosing) {
            ProgressDialog(
                title = state.playlistTitle,
                done = state.doneCount,
                total = state.songCount,
                progressText = stringResource(R.string.message_export_playlist_progress, state.doneCount, state.songCount),
                isStopping = state.isCancelled,
                onHide = {
                    progressHidden = true
                    onChoosingDone()
                },
                onStop = actions.onStopExport,
            )
        }
        PlaylistExportState.Stage.Finished -> ExportResultDialog(state, onClose = {
            onChoosingDone()
            actions.onExportClosed()
        })
    }
}

/** The formats a playlist can be exported in */
@Composable
private fun PlaylistExportFormatDialog(onExport: (PlaylistExportFormat) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_export_playlist)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                EditTabChoice(
                    icon = Icons.AutoMirrored.Filled.List,
                    title = stringResource(R.string.action_export_song_list),
                    description = stringResource(R.string.description_export_song_list),
                    onClick = { onExport(PlaylistExportFormat.SongList) },
                )
                Text(stringResource(R.string.message_export_playlist), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                EditTabChoice(
                    icon = ImageVector.vectorResource(R.drawable.ic_picture_as_pdf),
                    title = stringResource(R.string.generic_action_export_to_pdf),
                    description = stringResource(R.string.description_export_pdf),
                    onClick = { onExport(PlaylistExportFormat.Pdf) },
                )
                EditTabChoice(
                    icon = Icons.Default.Description,
                    title = stringResource(R.string.action_export_chordpro),
                    description = stringResource(R.string.description_export_chordpro),
                    onClick = { onExport(PlaylistExportFormat.ChordPro) },
                )
                EditTabChoice(
                    icon = Icons.Default.Description,
                    title = stringResource(R.string.action_export_ultimate_guitar),
                    description = stringResource(R.string.description_export_ultimate_guitar),
                    onClick = { onExport(PlaylistExportFormat.UltimateGuitar) },
                )
                EditTabChoice(
                    icon = Icons.Default.Description,
                    title = stringResource(R.string.action_export_plain_text),
                    description = stringResource(R.string.description_export_plain_text),
                    onClick = { onExport(PlaylistExportFormat.PlainText) },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_close)) } },
    )
}

/** How the export went */
@Composable
private fun ExportResultDialog(state: PlaylistExportState, onClose: () -> Unit) {
    val unknownSong = stringResource(R.string.export_playlist_unknown_song)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(state.playlistTitle) },
        text = {
            ResultText(
                paragraphs = listOfNotNull(
                    if (state.exportedCount > 0) {
                        pluralStringResource(R.plurals.export_playlist_exported, state.exportedCount, state.exportedCount)
                    } else {
                        stringResource(R.string.export_playlist_none_exported)
                    },
                    if (state.couldNotWrite) stringResource(R.string.message_export_playlist_not_written) else null,
                    if (state.isOffline) stringResource(R.string.message_export_playlist_offline) else null,
                ),
                failed = state.failedSongs.map { it.ifEmpty { unknownSong } },
                failedText = pluralStringResource(R.plurals.export_playlist_failed, state.failedSongs.size, state.failedSongs.size),
            )
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.generic_action_close)) } },
    )
}

/** Preview of the formats */
@Composable @Preview
private fun PlaylistExportFormatDialogPreview() {
    AppTheme { PlaylistExportFormatDialog(onExport = {}, onDismiss = {}) }
}

/** Preview of an export with a song that isn't downloaded */
@Composable @Preview
private fun ExportResultDialogPreview() {
    AppTheme {
        ExportResultDialog(
            PlaylistExportState(PlaylistExportState.Stage.Finished, playlistTitle = "Campfire songs", songCount = 12, doneCount = 12, exportedCount = 11, failedSongs = listOf("Creep - Radiohead"), isOffline = true),
            onClose = {},
        )
    }
}
