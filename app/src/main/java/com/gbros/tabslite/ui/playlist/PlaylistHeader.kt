package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.delay

/**
 * How long after the last keystroke an edited title or description is saved
 */
private const val SAVE_EDIT_DELAY_MS = 1_000L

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
    onSharePlaylist: (() -> Unit)? = null,
    isShared: Boolean = false,
    isSharedWithPeople: Boolean = false,
) {
    val titleField = rememberEditedText(title, onTitleChange)
    val descriptionField = rememberEditedText(description, onDescriptionChange)
    val focusManager = LocalFocusManager.current

    Column {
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
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.generic_action_back))
                }
            },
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

        TextField(
            value = descriptionField.text,
            onValueChange = descriptionField::edit,
            placeholder = { Text(stringResource(R.string.placeholder_playlist_description)) },
            colors = TextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.background),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { descriptionField.focusChanged(it.isFocused) }
        )
    }
}

/**
 * The text of a field that edits [saved], a value the ViewModel holds. It starts as [saved] and
 * takes the new value when [saved] changes (a sync, say), except while the user is editing it:
 * then what they typed stays, and is saved with [save] a moment after they stop typing, when the
 * field loses focus, and when the screen closes (Back, or opening another screen). What they typed
 * survives the activity being recreated (rotation).
 */
@Composable
private fun rememberEditedText(saved: String, save: (String) -> Unit): EditedText {
    val text = rememberSaveable { mutableStateOf(saved) }
    // the user changed the text since it was last saved or taken from [saved]
    val edited = rememberSaveable { mutableStateOf(false) }
    val currentSaved = rememberUpdatedState(saved)
    val currentSave = rememberUpdatedState(save)
    val field = remember { EditedText(text, edited, currentSaved, currentSave) }

    // a new value from the ViewModel shows unless the user is editing the field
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

private class EditedText(
    private val textState: MutableState<String>,
    private val edited: MutableState<Boolean>,
    private val saved: State<String>,
    private val save: State<(String) -> Unit>,
) {
    val text: String get() = textState.value

    var isFocused: Boolean by mutableStateOf(false)
        private set

    // what [saved] was when an edit was last saved, until the ViewModel shows the edit
    private var savedBeforeEdit: String? = null

    fun edit(newText: String) {
        textState.value = newText
        edited.value = true
    }

    fun focusChanged(focused: Boolean) {
        if (isFocused && !focused) saveEdit()
        isFocused = focused
    }

    /**
     * Save what the user typed, if they changed the text since it was last saved
     */
    fun saveEdit() {
        if (!edited.value) return
        edited.value = false
        if (textState.value != saved.value) {
            savedBeforeEdit = saved.value
            save.value(textState.value)
        }
    }

    /**
     * Show the ViewModel's value, unless the user is editing the field or the ViewModel doesn't
     * show their last edit yet
     */
    fun takeSaved() {
        if (edited.value || isFocused) return
        if (saved.value == savedBeforeEdit) return
        savedBeforeEdit = null
        textState.value = saved.value
    }
}

@Composable @Preview
private fun PlaylistHeaderPreview() {
    AppTheme {
        PlaylistHeader("Playlist title", "playlist description", {}, {}, {}, {}, onSharePlaylist = {}, isShared = true)
    }
}
