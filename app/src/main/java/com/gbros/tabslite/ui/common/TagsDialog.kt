package com.gbros.tabslite.ui.common

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.ui.theme.AppTheme

/** How tall the list of tags gets before it scrolls */
private val MAX_LIST_HEIGHT = 300.dp

/**
 * The user's tags with a check mark at each that the song has (or a dash, if only some of the picked songs have it), to tick and
 * untick, under a field that finds a tag or names a new one. Done calls [onChange] if anything changed.
 */
@Composable
fun TagsDialog(checklist: TagChecklistUiState, onChange: (TagRepository.Change) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    /** The tags the user ticked and unticked, by ID; one left or put back as it was isn't in it */
    var changes by rememberSaveable(stateSaver = CHANGES_SAVER) { mutableStateOf(emptyMap()) }
    // the names of new tags, which are only made with Done
    var created by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var managing by rememberSaveable { mutableStateOf(false) }

    val newName = checklist.newName(text, created)
    // a tag whose whole name was typed, which means it as much as a tap on it
    val named = checklist.tags.firstOrNull { SongTag.key(it.name) == SongTag.key(text) }
    val withNamed = when {
        named == null -> changes
        named.tagId in checklist.withAll -> changes - named.tagId
        else -> changes + (named.tagId to true)
    }
    val create = { name: String ->
        created = created + name
        text = ""
    }
    AlertDialog(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.title_tags), modifier = Modifier.weight(1f))
                if (checklist.tags.isNotEmpty()) TextButton(onClick = { managing = true }) { Text(stringResource(R.string.action_manage_tags)) }
            }
        },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(SongTag.MAX_NAME_LENGTH) },
                    label = { Text(stringResource(R.string.tags_find_or_create)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        when {
                            newName != null -> create(newName)
                            named != null -> { changes = withNamed; text = "" }
                            else -> defaultKeyboardAction(ImeAction.Done)
                        }
                    }),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
                val listState = rememberLazyListState()
                // a list keeps its place when a row is added above it, which would hide Create
                LaunchedEffect(text) { listState.scrollToItem(0) }
                LazyColumn(state = listState, modifier = Modifier.heightIn(max = MAX_LIST_HEIGHT)) {
                    if (newName != null) item(key = "create") { CreateTagRow(newName, onClick = { create(newName) }) }
                    items(created, key = { it }) { name -> ChecklistRow(name, ToggleableState.On, onClick = { created = created - name }) }
                    items(checklist.find(text), key = { it.tagId }) { tag ->
                        val initial = when (tag.tagId) {
                            in checklist.withAll -> ToggleableState.On
                            in checklist.withSome -> ToggleableState.Indeterminate
                            else -> ToggleableState.Off
                        }
                        ChecklistRow(tag.name, changes[tag.tagId]?.let(::ToggleableState) ?: initial, onClick = { changes = changes.toggled(tag.tagId, initial); text = "" })
                    }
                    if (checklist.tags.isEmpty() && created.isEmpty() && newName == null) item(key = "about") { Text(stringResource(R.string.tags_about)) }
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                val tagIds = checklist.tags.map { it.tagId }.filter { it in withNamed }
                val change = TagRepository.Change(
                    add = tagIds.filterTo(mutableSetOf()) { withNamed[it] == true },
                    remove = tagIds.filterTo(mutableSetOf()) { withNamed[it] == false },
                    // a name still in the field was typed to be added
                    create = created + listOfNotNull(newName),
                )
                if (!change.isEmpty) onChange(change)
            }) { Text(stringResource(R.string.generic_action_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) } },
    )

    if (managing) ManageTagsDialog(onDismiss = { managing = false })
}

/** Makes a tag called [name] */
@Composable
private fun CreateTagRow(name: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.action_create_tag, name)) },
        leadingContent = {
            // as wide as a check box, so the names line up
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

/** Preview of [TagsDialog] for several songs, with a tag in each state */
@Composable @Preview
private fun TagsDialogPreview() {
    AppTheme {
        TagsDialog(
            checklist = TagChecklistUiState(
                tags = listOf("Campfire", "Easy", "Needs work").mapIndexed { i, name -> SongTag(i + 1, name, dateCreated = 0) },
                withAll = setOf(1),
                withSome = setOf(2),
            ),
            onChange = {},
            onDismiss = {},
        )
    }
}
