package com.gbros.tabslite.ui.common

import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.ui.tags.ManageTagsUiState
import com.gbros.tabslite.ui.tags.ManageTagsViewModel
import com.gbros.tabslite.ui.theme.AppTheme

/** How tall the list of tags gets before it scrolls */
private val MAX_LIST_HEIGHT = 400.dp

/** The user's tags, to rename and delete, over whichever screen it's opened from */
@Composable
fun ManageTagsDialog(onDismiss: () -> Unit) {
    val app = LocalContext.current.appContainer
    val viewModel = viewModel { ManageTagsViewModel(app.tags) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ManageTagsDialog(state, onRename = viewModel::rename, onDelete = viewModel::delete, onDismiss = onDismiss)
}

/** The user's tags with how many songs each has, and buttons to rename and delete it */
@Composable
private fun ManageTagsDialog(state: ManageTagsUiState, onRename: (tagId: Int, name: String) -> Unit, onDelete: (tagId: Int) -> Unit, onDismiss: () -> Unit) {
    var renamingId by rememberSaveable { mutableStateOf<Int?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<Int?>(null) }

    AlertDialog(
        title = { Text(stringResource(R.string.action_manage_tags)) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = MAX_LIST_HEIGHT)) {
                if (state.tags.isEmpty() && !state.isLoading) item(key = "about") { Text(stringResource(R.string.tags_about)) }
                items(state.tags, key = { it.tag.tagId }) { (tag, songCount) ->
                    ListItem(
                        headlineContent = { Text(tag.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(pluralStringResource(R.plurals.tag_song_count, songCount, songCount)) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { renamingId = tag.tagId }) { Icon(Icons.Default.Edit, stringResource(R.string.action_rename_tag, tag.name)) }
                                IconButton(onClick = { deletingId = tag.tagId }) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete_tag, tag.name)) }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_done)) } },
    )

    state.tags.firstOrNull { it.tag.tagId == renamingId }?.let { (tag, _) ->
        RenameTagDialog(
            tag = tag,
            mergeTarget = { state.mergeTarget(tag.tagId, it) },
            onRename = { renamingId = null; onRename(tag.tagId, it) },
            onDismiss = { renamingId = null },
        )
    }
    state.tags.firstOrNull { it.tag.tagId == deletingId }?.let { (tag, _) ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.tag_delete_confirm_title, tag.name),
            text = stringResource(R.string.tag_delete_confirm_message),
            onConfirm = { deletingId = null; onDelete(tag.tagId) },
            onDismiss = { deletingId = null },
        )
    }
}

/** Asks for the new name of [tag], and says so if there's already a tag of that name ([mergeTarget]), which it then merges into */
@Composable
private fun RenameTagDialog(tag: SongTag, mergeTarget: (name: String) -> SongTag?, onRename: (name: String) -> Unit, onDismiss: () -> Unit) {
    // the cursor starts at the end, to correct or add to the name
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(tag.name, TextRange(tag.name.length))) }
    val name = field.text
    val focusRequester = remember { FocusRequester() }
    val target = mergeTarget(name)
    val canRename = SongTag.cleanName(name).let { it.isNotEmpty() && it != tag.name }
    AlertDialog(
        title = { Text(stringResource(R.string.title_rename_tag)) },
        text = {
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
            OutlinedTextField(
                value = field,
                onValueChange = { if (it.text.length <= SongTag.MAX_NAME_LENGTH) field = it },
                modifier = Modifier.focusRequester(focusRequester),
                singleLine = true,
                supportingText = if (target == null) null else { { Text(stringResource(R.string.tag_merge_message, target.name)) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (canRename && target == null) onRename(name) }),
            )
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onRename(name) }, enabled = canRename) {
                Text(stringResource(if (target == null) R.string.action_rename else R.string.action_merge))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) } },
    )
}

/** Preview of [ManageTagsDialog] with two tags */
@Composable @Preview
private fun ManageTagsDialogPreview() {
    AppTheme {
        ManageTagsDialog(
            state = ManageTagsUiState(listOf("Campfire" to 12, "Easy" to 1).mapIndexed { i, (name, songs) -> ManageTagsUiState.Item(SongTag(i + 1, name, dateCreated = 0), songs) }),
            onRename = { _, _ -> },
            onDelete = {},
            onDismiss = {},
        )
    }
}
