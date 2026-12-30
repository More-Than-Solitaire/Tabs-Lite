package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.withPlainLineBreaks
import kotlinx.coroutines.delay

/** How long after the last keystroke an edited title or description is saved */
private const val SAVE_EDIT_DELAY_MS = 1_000L

/**
 * A playlist's editable title and description, with Back, a share button (hidden if [onSharePlaylist] is null)
 * and a menu to delete the playlist or send feedback. [songControls], for the songs below, are under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistHeader(
    title: String,
    description: String,
    onTitleChange: (title: String) -> Unit,
    onDescriptionChange: (description: String) -> Unit,
    onNavigateBack: () -> Unit,
    onDeletePlaylist: () -> Unit,
    onSendFeedback: () -> Unit = {},
    /** Opens the dialog for exporting the playlist's songs, or null to hide it */
    onExport: (() -> Unit)? = null,
    onSharePlaylist: (() -> Unit)? = null,
    isShared: Boolean = false,
    isSharedWithPeople: Boolean = false,
    /** Whether to show the title and its buttons; without them, this still starts below the status bar */
    showTitle: Boolean = true,
    /** Whether to show the description */
    showDescription: Boolean = true,
    /** Whether [songControls] are beside the description rather than below it, for a window with little height */
    controlsBesideDescription: Boolean = false,
    songControls: @Composable () -> Unit = {},
) {
    val titleField = rememberEditedText(title, onTitleChange)
    val descriptionField = rememberEditedText(description, onDescriptionChange)
    val focusManager = LocalFocusManager.current

    Column {
        if (showTitle) {
            TopAppBar(
                title = {
                    TextField(
                        value = titleField.text,
                        onValueChange = titleField::edit,
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.placeholder_playlist_title)) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        colors = TextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.background),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { titleField.focusChanged(it.isFocused) }
                    )
                },
                navigationIcon = { BackButton(onClick = onNavigateBack) },
                actions = {
                    if (onSharePlaylist != null) {
                        IconButton(onClick = onSharePlaylist) {
                            if (isShared) {
                                Icon(Icons.Default.Link, stringResource(R.string.playlist_share_dialog_title), tint = MaterialTheme.colorScheme.primary)
                            } else if (isSharedWithPeople) {
                                Icon(Icons.Default.Group, stringResource(R.string.playlist_shared_with_people_status), tint = MaterialTheme.colorScheme.primary)
                            } else {
                                Icon(Icons.Default.Share, stringResource(R.string.playlist_action_share))
                            }
                        }
                    }
                    var menuShowing by remember { mutableStateOf(false) }
                    IconButton(onClick = { menuShowing = true }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.playlist_menu_more))
                    }
                    DropdownMenu(expanded = menuShowing, onDismissRequest = { menuShowing = false }) {
                        if (onExport != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_export_playlist)) },
                                leadingIcon = { Icon(ImageVector.vectorResource(R.drawable.ic_upload), contentDescription = null) },
                                onClick = { menuShowing = false; onExport() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.generic_action_delete)) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                            onClick = { menuShowing = false; onDeletePlaylist() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_action_send_feedback)) },
                            leadingIcon = { Icon(Icons.Default.Feedback, contentDescription = null) },
                            onClick = { menuShowing = false; onSendFeedback() },
                        )
                    }
                }
            )
        } else {
            Spacer(modifier = Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
        }

        // in landscape the navigation bar is at the side, where it would cover the filter button
        Box(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            if (controlsBesideDescription && showDescription) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) { DescriptionField(descriptionField) }
                    Box(modifier = Modifier.weight(1f)) { songControls() }
                }
            } else {
                Column {
                    if (showDescription) DescriptionField(descriptionField)
                    songControls()
                }
            }
        }
    }
}

/** The playlist's editable description */
@Composable
private fun DescriptionField(field: EditedText) {
    TextField(
        value = field.text.withPlainLineBreaks(),
        onValueChange = field::edit,
        // a longer description scrolls inside the field, so it leaves room for the songs
        maxLines = 4,
        placeholder = { Text(stringResource(R.string.placeholder_playlist_description)) },
        colors = TextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.background),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { field.focusChanged(it.isFocused) }
    )
}

/**
 * The text of a field that edits [saved], a value the ViewModel holds: it takes new values of [saved] except while
 * the user edits it, and saves their edits with [save] after a pause, when it loses focus and when it's disposed.
 */
@Composable
private fun rememberEditedText(saved: String, save: (String) -> Unit): EditedText {
    val text = rememberSaveable { mutableStateOf(saved) }
    val edited = rememberSaveable { mutableStateOf(false) }
    val currentSaved = rememberUpdatedState(saved)
    val currentSave = rememberUpdatedState(save)
    val field = remember { EditedText(text, edited, currentSaved, currentSave) }

    LaunchedEffect(saved, field.isFocused) { field.takeSaved() }
    LaunchedEffect(text.value, edited.value) {
        if (edited.value) {
            delay(SAVE_EDIT_DELAY_MS)
            field.saveEdit()
        }
    }
    DisposableEffect(field) {
        onDispose { field.saveEdit() }
    }
    return field
}

/** The state behind [rememberEditedText] */
private class EditedText(
    /** What the field shows */
    private val textState: MutableState<String>,
    /** Whether the user changed the text since it was last saved or taken from [saved] */
    private val edited: MutableState<Boolean>,
    /** The ViewModel's value */
    private val saved: State<String>,
    /** Saves the user's edit to the ViewModel */
    private val save: State<(String) -> Unit>,
) {
    /** What the field shows */
    val text: String get() = textState.value

    /** Whether the field has focus */
    var isFocused: Boolean by mutableStateOf(false)
        private set

    /** What [saved] was when an edit was last saved, until the ViewModel shows the edit; null otherwise */
    private var savedBeforeEdit: String? = null

    /** The user typed [newText] */
    fun edit(newText: String) {
        textState.value = newText
        edited.value = true
    }

    /** The field gained or lost focus; losing it saves the edit */
    fun focusChanged(focused: Boolean) {
        if (isFocused && !focused) saveEdit()
        isFocused = focused
    }

    /** Saves what the user typed, if they changed the text since it was last saved */
    fun saveEdit() {
        if (!edited.value) return
        edited.value = false
        if (textState.value != saved.value) {
            savedBeforeEdit = saved.value
            save.value(textState.value)
        }
    }

    /** Shows the ViewModel's value, unless the user is editing the field or the ViewModel doesn't show their last edit yet */
    fun takeSaved() {
        if (edited.value || isFocused) return
        if (saved.value == savedBeforeEdit) return
        savedBeforeEdit = null
        textState.value = saved.value
    }
}

/** Preview of [PlaylistHeader] for a playlist shared with a link */
@Composable @Preview
private fun PlaylistHeaderPreview() {
    AppTheme {
        PlaylistHeader("Playlist title", "playlist description", {}, {}, {}, {}, onSharePlaylist = {}, isShared = true)
    }
}
