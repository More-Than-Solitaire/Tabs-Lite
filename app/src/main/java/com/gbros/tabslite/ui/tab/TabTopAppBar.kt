package com.gbros.tabslite.ui.tab

import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.material3.IconToggleButton
import com.gbros.tabslite.utilities.launchFilePicker
import android.app.Activity.RESULT_OK
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.ProBadge
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.PlaylistChecklistDialog
import com.gbros.tabslite.ui.common.PlaylistChecklistUiState

/** Shares [shareUrl] with another app, or calls [onShareClick] instead if it isn't null (as for a private tab) */
@Composable
internal fun ShareTabButton(title: String, shareUrl: String, onShareClick: (() -> Unit)? = null, enabled: Boolean = true) {
    val context = LocalContext.current
    IconButton(onClick = onShareClick ?: { context.shareTabLink(title, shareUrl) }, enabled = enabled) {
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

/** The tab screen's top bar on a phone or tablet (a TV has [TvTabTopBar]): Back, Cast, pin chords, Favorite, Share and a menu of the rest, with their dialogs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabTopAppBar(isFavorite: Boolean,
                 title: String,
                 shareUrl: String,
                 /** Replaces sharing [shareUrl], e.g. for a private tab, which is shared with people instead */
                 onShareClick: (() -> Unit)? = null,
                 /** Whether there's a tab to share yet */
                 canShare: Boolean = true,
                 /** Whether the tab has content to export yet */
                 canExport: Boolean = true,
                 playlistChecklist: PlaylistChecklistUiState,
                 chordsPinned: Boolean,
                 onNavigateBack: () -> Unit,
                 /** The Cast button, when the tab can be shown on a TV */
                 castButton: (@Composable () -> Unit)? = null,
                 /** Whether the tab can go in Favorites: not one a phone sent to this TV, which isn't stored */
                 canFavorite: Boolean = true,
                 onReloadClick: () -> Unit,
                 onCreatePlaylist: (title: String, description: String) -> Unit,
                 onPlaylistsChanged: (add: List<Playlist>, remove: List<Playlist>) -> Unit,
                 /** Opens the user's tags, to change which of them the tab has */
                 onTagsClick: () -> Unit = {},
                 onFavoriteButtonClick: () -> Unit,
                 onChordsPinnedToggled: (pinChords: Boolean) -> Unit = {},
                 onExport: (format: TabFileFormat, exportFile: String) -> Unit,
                 onEditTabClick: () -> Unit,
                 /** The user picked a file to import into a fix or a new version of this tab */
                 onImportFile: (file: Uri) -> Unit = {},
                 /** Whether the Import / export dialog offers importing, which needs the create screen (not without accounts) */
                 showImport: Boolean = true,
                 /** Whether the user has a note on this tab */
                 hasNote: Boolean = false,
                 /** Whether the user can write a note (they're signed in), rather than being asked to sign in */
                 canEditNote: Boolean = false,
                 /** Whether the user's note is loading, loaded or failed: the note item is disabled while loading, and reloads after a failure */
                 noteState: NoteState = NoteState.Loaded,
                 /** Whether the menu has notes at all (an edition without accounts has none) */
                 showNote: Boolean = true,
                 onNoteClick: () -> Unit = {},
                 /** Whether the tab has chords, to pin and to write with flats */
                 hasChords: Boolean = true,
                 useFlats: Boolean = false,
                 onUseFlatsToggled: (useFlats: Boolean) -> Unit = {},
                 /** Whether tabs are shown in a monospace font, which [onMonospaceToggled] switches */
                 monospace: Boolean = false,
                 onMonospaceToggled: (monospace: Boolean) -> Unit = {},
                 /** How much of the tab is shown, which the menu says */
                 viewMode: TabViewMode = TabViewMode.Default,
                 /** Opens the view mode picker */
                 onViewModeClick: () -> Unit = {},
                 /** Whether the phone's status and navigation bars are hidden, which [onImmersiveModeToggled] switches */
                 immersiveMode: Boolean = false,
                 /** Whether the menu has immersive mode at all (an edition without Pro has none) */
                 showImmersiveMode: Boolean = false,
                 /** Whether the user has Pro, which immersive mode needs; without it the item is marked Pro instead of having a switch */
                 isPlus: Boolean = false,
                 onImmersiveModeToggled: (immersive: Boolean) -> Unit = {},
                 /** Report a problem with this tab */
                 onReportProblemClick: () -> Unit = {},
                 /** Replaces the Back button, e.g. with the button that hides the list beside the tab */
                 navigationIcon: (@Composable () -> Unit)? = null,
) {
    var showMenu by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var showPlaylistsDialog by rememberSaveable { mutableStateOf(false) }

    var showImportExportDialog by rememberSaveable { mutableStateOf(false) }

    var exportFormat by rememberSaveable { mutableStateOf(TabFileFormat.Pdf) }
    val exportDataFilePickerActivityLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data?.data != null) {
            onExport(exportFormat, result.data!!.data!!.toString())
        }
    }

    // ChordPro files rarely have a MIME type the picker knows, so any file can be picked
    val importFilePickerLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportFile(uri)
    }

    val buttonCount = listOf(castButton != null, hasChords, canFavorite, true, true).count { it }
    // the whole window until it's laid out, which is where it is on a phone
    val windowWidth = LocalWindowInfo.current.containerSize.width.toFloat()
    var toolbarBounds by remember(windowWidth) { mutableStateOf(0f to windowWidth) }
    // with the status bar hidden the toolbar moves up beside the camera, rather than leaving that strip of the screen empty
    val cameraGap = if (immersiveMode) rememberToolbarGap(buttonCount, toolbarBounds.first, toolbarBounds.second) else null

    /** Leaves room for the camera, if it goes just before the last [buttonsLeft] buttons */
    @Composable
    fun CameraGap(buttonsLeft: Int) {
        if (cameraGap?.buttonsAfter == buttonsLeft) Spacer(Modifier.width(cameraGap.width))
    }

    TopAppBar(
        modifier = Modifier.onGloballyPositioned { toolbarBounds = it.positionInWindow().x.let { left -> left to left + it.size.width } },
        windowInsets = if (cameraGap == null) TopAppBarDefaults.windowInsets
            // the status bar's height goes as it's hidden, and is back with it
            else TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal).union(WindowInsets.statusBars),
        // the song's name is right under the bar, which scrolls away with it
        title = {},
        navigationIcon = navigationIcon ?: {
            BackButton(onClick = onNavigateBack)
        },
        actions = {
            val buttonsAfterChords = if (canFavorite) 3 else 2
            if (castButton != null) {
                CameraGap(buttonCount)
                castButton()
            }

            if (hasChords) {
                CameraGap(buttonsAfterChords + 1)
                // a toggle, so a screen reader says whether the chords are pinned
                IconToggleButton(checked = chordsPinned, onCheckedChange = onChordsPinnedToggled) {
                    Icon(
                        imageVector = ImageVector.vectorResource(if (chordsPinned) R.drawable.ic_chords_pinned else R.drawable.ic_chords),
                        contentDescription = stringResource(R.string.tab_pin_chords),
                    )
                }
            }

            if (canFavorite) {
                CameraGap(3)
                // a toggle too, so a screen reader says whether the tab is in Favorites
                IconToggleButton(checked = isFavorite, onCheckedChange = { onFavoriteButtonClick() }) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = stringResource(R.string.tab_favorite_button_accessibility_text),
                        tint = FAVORITE_RED
                    )
                }
            }

            CameraGap(2)
            ShareTabButton(title = title, shareUrl = shareUrl, onShareClick = onShareClick, enabled = canShare)

            // the menu lines up with what it's in: without this that's the whole row of buttons, not this one
            CameraGap(1)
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
                                    contentDescription = null,
                                )
                                Text(text = stringResource(R.string.title_add_to_playlist_dialog), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                            }
                        },
                        onClick = {
                            showMenu = false
                            showPlaylistsDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Row {
                                Icon(imageVector = Icons.AutoMirrored.Filled.Label, contentDescription = null)
                                Text(text = stringResource(R.string.title_tags), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                            }
                        },
                        onClick = {
                            showMenu = false
                            onTagsClick()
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
                    DropdownMenuItem(
                        text = {
                            Row {
                                Icon(imageVector = Icons.Default.Visibility, contentDescription = null)
                                Text(
                                    text = stringResource(R.string.tab_view_mode_item, stringResource(viewMode.nameResId())),
                                    modifier = Modifier.padding(top = 2.dp, start = 4.dp),
                                )
                            }
                        },
                        onClick = {
                            showMenu = false
                            onViewModeClick()
                        }
                    )
                    if (hasChords) {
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
                    if (showImmersiveMode) {
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.immersive_mode_title), modifier = Modifier.padding(top = 2.dp)) },
                            trailingIcon = {
                                if (isPlus) Switch(checked = immersiveMode, onCheckedChange = null) else ProBadge(isPlus = false)
                            },
                            onClick = {
                                showMenu = false
                                onImmersiveModeToggled(!immersiveMode)
                            },
                            modifier = if (!isPlus) Modifier else Modifier.semantics {
                                role = Role.Switch
                                toggleableState = ToggleableState(immersiveMode)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Row {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                )
                                Text(text = stringResource(R.string.generic_action_reload), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                            }
                        },
                        onClick = {
                            showMenu = false
                            onReloadClick()
                        }
                    )
                    DropdownMenuItem(
                        enabled = canExport || showImport,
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
                                    contentDescription = null,
                                )
                                Text(text = stringResource(R.string.action_edit_tab), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                            }
                        },
                        onClick = {
                            showMenu = false
                            onEditTabClick()
                        }
                    )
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
            CameraGap(0)
        }
    )

    if (showPlaylistsDialog) {
        PlaylistChecklistDialog(
            checklist = playlistChecklist,
            onChange = onPlaylistsChanged,
            onCreatePlaylist = onCreatePlaylist,
            onDismiss = { showPlaylistsDialog = false }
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
            canExport = canExport,
        )
    }
}

/** Preview of the top bar of a favorite tab. */
@Composable @Preview
private fun TabTopAppBarPreview() {
    val playlistForTest = Playlist(1, true, "My amazing playlist 1.0.1", 12345, 12345, "The playlist that I'm going to use to test this playlist entry item thing with lots of text.")
    val list = List(5) { playlistForTest.copy(playlistId = it + 1) }
    AppTheme {
        TabTopAppBar(
            isFavorite = true,
            shareUrl = "https://tabslite.com/tab/1234",
            playlistChecklist = PlaylistChecklistUiState(list),
            chordsPinned = false,
            onCreatePlaylist = {_, _->},
            onFavoriteButtonClick = {},
            onPlaylistsChanged = { _, _ -> },
            onNavigateBack = {},
            onReloadClick = {},
            onChordsPinnedToggled = {},
            onExport = { _, _ -> },
            title = "",
            onEditTabClick = {}
        )
    }
}
