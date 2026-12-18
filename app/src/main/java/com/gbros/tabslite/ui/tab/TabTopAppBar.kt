package com.gbros.tabslite.ui.tab

import androidx.compose.material3.IconToggleButton
import com.gbros.tabslite.utilities.launchFilePicker
import android.app.Activity.RESULT_OK
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.AddToPlaylistDialog
import com.gbros.tabslite.utilities.LocalIsTv

/**
 * Shares a link to the tab with another app
 *
 * @param onShareClick Replaces sharing [shareUrl], e.g. for a private tab, which is shared with people instead
 */
@Composable
internal fun ShareTabButton(title: String, shareUrl: String, onShareClick: (() -> Unit)? = null) {
    val context = LocalContext.current
    IconButton(onClick = onShareClick ?: { context.shareTabLink(title, shareUrl) }) {
        Icon(
            imageVector = Icons.Default.Share,
            contentDescription = stringResource(R.string.generic_action_share),
        )
    }
}

/** Let the user pick an app to send a tab's link with */
internal fun Context.shareTabLink(title: String, shareUrl: String) {
    val sendIntent = Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_TEXT, shareUrl)
        putExtra(Intent.EXTRA_TITLE, title)
        type = "text/plain"
    }
    startActivity(Intent.createChooser(sendIntent, null))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabTopAppBar(isFavorite: Boolean,
                 title: String,
                 shareUrl: String,
                 /**
                  * Replaces sharing [shareUrl], e.g. for a private tab, which is shared with people instead
                  */
                 onShareClick: (() -> Unit)? = null,
                 allPlaylists: List<Playlist>,
                 selectedPlaylistTitle: String?,
                 selectPlaylistConfirmButtonEnabled: Boolean,
                 chordsPinned: Boolean,
                 onNavigateBack: () -> Unit,
                 /**
                  * The Cast button, when the tab can be shown on a TV
                  */
                 castButton: (@Composable () -> Unit)? = null,
                 /**
                  * Whether the tab can go in Favorites: not one a phone sent to this TV, which isn't stored
                  */
                 canFavorite: Boolean = true,
                 onReloadClick: () -> Unit,
                 onAddToPlaylist: () -> Unit,
                 onCreatePlaylist: (title: String, description: String) -> Unit,
                 onPlaylistSelectionChange: (Playlist) -> Unit,
                 onFavoriteButtonClick: () -> Unit,
                 onChordsPinnedToggled: (pinChords: Boolean) -> Unit = {},
                 onExport: (format: TabFileFormat, exportFile: String) -> Unit,
                 onEditTabClick: () -> Unit,
                 /**
                  * The user picked a file to import into a fix or a new version of this tab
                  */
                 onImportFile: (file: Uri) -> Unit = {},
                 /**
                  * Whether the Import / export dialog offers importing a file, which needs the create
                  * screen (not in an edition without accounts)
                  */
                 showImport: Boolean = true,
                 /**
                  * Whether the user has a note on this tab, and whether they can write one (they're signed in)
                  */
                 hasNote: Boolean = false,
                 canEditNote: Boolean = false,
                 /**
                  * Whether the user's note has loaded: until it has, the menu doesn't offer writing one
                  */
                 noteState: NoteState = NoteState.Loaded,
                 /**
                  * Whether the menu has notes at all (an edition without accounts has none)
                  */
                 showNote: Boolean = true,
                 onNoteClick: () -> Unit = {},
                 /**
                  * Whether the menu offers writing chords with flats (tabs without chords have none to write)
                  */
                 showUseFlats: Boolean = true,
                 useFlats: Boolean = false,
                 onUseFlatsToggled: (useFlats: Boolean) -> Unit = {},
                 /**
                  * Whether tabs are shown in a monospace font, and what switches it
                  */
                 monospace: Boolean = false,
                 onMonospaceToggled: (monospace: Boolean) -> Unit = {},
                 /**
                  * Opens the feedback form, to report a problem with this tab
                  */
                 onReportProblemClick: () -> Unit = {},
                 /**
                  * Replaces the Back button, e.g. with the button that hides the list beside the tab
                  */
                 navigationIcon: (@Composable () -> Unit)? = null,
) {
    val currentContext = LocalContext.current
    // a TV has no apps to share with or files to pick, and the editor needs a touchscreen
    val isTv = LocalIsTv.current

    // remember whether three-dot menu is shown currently
    var showMenu by remember { mutableStateOf(false) }

    val context = LocalContext.current
    // remember whether the Add To Playlist dialog is shown currently
    var showAddToPlaylistDialog by rememberSaveable { mutableStateOf(false) }

    // remember whether the Import / export dialog is shown currently
    var showImportExportDialog by remember { mutableStateOf(false) }

    // handle export: the user picks where to save the file in the format they chose
    var exportFormat by rememberSaveable { mutableStateOf(TabFileFormat.Pdf) }
    val exportDataFilePickerActivityLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data?.data != null) {
            onExport(exportFormat, result.data!!.data!!.toString())
        } // else: user cancelled the action
    }

    // handle import. ChordPro files rarely have a MIME type the picker knows, so any file can be picked.
    val importFilePickerLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportFile(uri)
    }

    val topAppBarState = rememberTopAppBarState()
    TopAppBar(
        title = {
            Text(
                text = if (topAppBarState.overlappedFraction > 0) title else "",
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
            )
        },
        scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(state = topAppBarState,),
        navigationIcon = navigationIcon ?: {
            IconButton(onClick = onNavigateBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.generic_action_back))
            }
        },
        actions = {
            castButton?.invoke()

            // a toggle, so a screen reader says whether the chords are pinned
            IconToggleButton(checked = chordsPinned, onCheckedChange = onChordsPinnedToggled) {
                Icon(
                    imageVector = if (chordsPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = stringResource(R.string.tab_pin_chords),
                )
            }
            
            if (canFavorite) {
                IconButton(onClick = onFavoriteButtonClick) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = stringResource(R.string.tab_favorite_button_accessibility_text),
                        tint = Color(4294925653)
                    )
                }
            }

            if (!isTv) {
                ShareTabButton(title = title, shareUrl = shareUrl, onShareClick = onShareClick)
            }

            // the menu lines up with what it's in: without this that's the whole row of buttons, not this one
            Box {
                IconButton(onClick = { showMenu = !showMenu }) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.generic_action_more))
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = {
                            Row {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = stringResource(R.string.title_add_to_playlist_dialog),
                                )
                                Text(text = stringResource(R.string.title_add_to_playlist_dialog), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                            }
                        },
                        onClick = {
                            showMenu = false
                            showAddToPlaylistDialog = true
                        }
                    )
                    if (showNote) {
                        DropdownMenuItem(
                            enabled = !canEditNote || noteState != NoteState.Loading,
                            text = {
                                val noteLabel = stringResource(
                                    when {
                                        !canEditNote -> R.string.tab_sign_in_to_add_note
                                        noteState == NoteState.Loading -> R.string.tab_note_loading
                                        noteState == NoteState.Failed -> R.string.tab_note_reload
                                        hasNote -> R.string.tab_edit_note
                                        else -> R.string.tab_add_note
                                    }
                                )
                                Row {
                                    Icon(imageVector = Icons.AutoMirrored.Filled.Notes, contentDescription = null)
                                    Text(text = noteLabel, modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                                }
                            },
                            onClick = {
                                showMenu = false
                                onNoteClick()
                            }
                        )
                    }
                    if (showUseFlats) {
                        UseFlatsMenuItem(
                            useFlats = useFlats,
                            onClick = {
                                showMenu = false
                                onUseFlatsToggled(!useFlats)
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.tab_use_monospace), modifier = Modifier.padding(top = 2.dp)) },
                        // the whole item toggles it, so the switch itself takes no clicks
                        trailingIcon = { Switch(checked = monospace, onCheckedChange = null) },
                        onClick = { onMonospaceToggled(!monospace) },
                        modifier = Modifier.semantics {
                            role = Role.Switch
                            toggleableState = ToggleableState(monospace)
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Row {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = stringResource(R.string.generic_action_reload),
                                )
                                Text(text = stringResource(R.string.generic_action_reload), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                            }
                        },
                        onClick = {
                            showMenu = false
                            onReloadClick()
                        }
                    )
                    if (!isTv) {
                        DropdownMenuItem(
                            text = {
                                Row {
                                    Icon(imageVector = Icons.Default.ImportExport, contentDescription = null)
                                    Text(text = stringResource(R.string.action_import_export), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                                }
                            },
                            onClick = {
                                showMenu = false
                                showImportExportDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Row {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.action_edit_tab),
                                    )
                                    Text(text = stringResource(R.string.action_edit_tab), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                                }
                            },
                            onClick = {
                                showMenu = false
                                // navigate to tab edit screen
                                onEditTabClick()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Row {
                                Icon(imageVector = Icons.Default.Flag, contentDescription = null)
                                Text(text = stringResource(R.string.tab_action_report_problem), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                            }
                        },
                        onClick = {
                            showMenu = false
                            onReportProblemClick()
                        }
                    )
                }
            }
        }
    )

    if (showAddToPlaylistDialog) {
        AddToPlaylistDialog(
            playlists = allPlaylists,
            selectedPlaylistDropdownText = selectedPlaylistTitle,
            onSelectionChange = onPlaylistSelectionChange,
            confirmButtonEnabled = selectPlaylistConfirmButtonEnabled,
            onConfirm = {
                showAddToPlaylistDialog = false
                onAddToPlaylist()
            },
            onCreatePlaylist = onCreatePlaylist,
            onDismiss = { showAddToPlaylistDialog = false }
        )
    }

    if (showImportExportDialog) {
        TabImportExportDialog(
            onExport = { format ->
                showImportExportDialog = false
                exportFormat = format
                val exportFileIntent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = format.mimeType
                    putExtra(Intent.EXTRA_TITLE, "$title.${format.extension}")
                }
                exportDataFilePickerActivityLauncher.launchFilePicker(context, exportFileIntent)
            },
            onImport = if (showImport) {
                {
                    showImportExportDialog = false
                    importFilePickerLauncher.launchFilePicker(context, arrayOf("*/*"))
                }
            } else null,
            onDismiss = { showImportExportDialog = false },
        )
    }
}

@Composable @Preview
private fun TabTopAppBarPreview() {
    val playlistForTest = Playlist(1, true, "My amazing playlist 1.0.1", 12345, 12345, "The playlist that I'm going to use to test this playlist entry item thing with lots of text.")
    val list = listOf(playlistForTest, playlistForTest, playlistForTest ,playlistForTest, playlistForTest)
    AppTheme {
        TabTopAppBar(
            isFavorite = true,
            shareUrl = "https://tabslite.com/tab/1234",
            allPlaylists = list,
            selectedPlaylistTitle = "Test",
            selectPlaylistConfirmButtonEnabled = false,
            chordsPinned = false,
            onAddToPlaylist = {},
            onCreatePlaylist = {_, _->},
            onFavoriteButtonClick = {},
            onPlaylistSelectionChange = {},
            onNavigateBack = {},
            onReloadClick = {},
            onChordsPinnedToggled = {},
            onExport = { _, _ -> },
            title = "",
            onEditTabClick = {}
        )
    }
}
