package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.ui.theme.AppTheme

/** Saves the new tags as their names and colors in turn */
private val NEW_TAGS_SAVER = listSaver<List<TagRepository.NewTag>, String>(
    save = { tags -> tags.flatMap { listOf(it.name, it.color.orEmpty()) } },
    restore = { saved -> saved.chunked(2) { (name, color) -> TagRepository.NewTag(name, color.ifEmpty { null }) } },
)

/**
 * The user's tags as chips to pick, checked if the song has the tag (or with a dash, if only some of the picked songs have it), under a
 * field that finds a tag or names a new one, which its plus button makes. Done calls [onChange] if anything changed.
 */
@Composable
fun TagsDialog(checklist: TagChecklistUiState, onChange: (TagRepository.Change) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    /** The tags the user picked and unpicked, by ID; one left or put back as it was isn't in it */
    var changes by rememberSaveable(stateSaver = CHANGES_SAVER) { mutableStateOf(emptyMap()) }
    // new tags, which are only made with Done
    var created by rememberSaveable(stateSaver = NEW_TAGS_SAVER) { mutableStateOf(emptyList()) }
    // the name of the new tag that's being given a color
    var naming by rememberSaveable { mutableStateOf<String?>(null) }
    var managing by rememberSaveable { mutableStateOf(false) }

    val newName = checklist.newName(text, created)
    // a tag whose whole name was typed, which means it as much as a tap on it
    val named = checklist.tags.firstOrNull { SongTag.key(it.name) == SongTag.key(text) }
    val withNamed = when {
        named == null -> changes
        named.tagId in checklist.withAll -> changes - named.tagId
        else -> changes + (named.tagId to true)
    }
    AlertDialog(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.title_tags), modifier = Modifier.weight(1f))
                if (checklist.tags.isNotEmpty()) TextButton(onClick = { managing = true }) { Text(stringResource(R.string.action_manage_tags)) }
            }
        },
        text = {
            // the field scrolls too: with large text, a phone on its side has no room for more than it
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(SongTag.MAX_NAME_LENGTH) },
                    label = { Text(stringResource(R.string.tags_find_or_create)) },
                    trailingIcon = {
                        IconButton(onClick = { naming = newName }, enabled = newName != null) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.title_new_tag))
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        when {
                            newName != null -> naming = newName
                            named != null -> { changes = withNamed; text = "" }
                            else -> defaultKeyboardAction(ImeAction.Done)
                        }
                    }),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
                val found = checklist.find(text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (tag in created) {
                        key(tag.name) {
                            PickableTagChip(tag.name, tag.color ?: TagColor.DEFAULT_HEX, ToggleableState.On, onClick = { created = created - tag })
                        }
                    }
                    for (tag in found) {
                        key(tag.tagId) {
                            val initial = when (tag.tagId) {
                                in checklist.withAll -> ToggleableState.On
                                in checklist.withSome -> ToggleableState.Indeterminate
                                else -> ToggleableState.Off
                            }
                            PickableTagChip(
                                label = tag.name,
                                color = tag.color,
                                state = changes[tag.tagId]?.let(::ToggleableState) ?: initial,
                                onClick = { changes = changes.toggled(tag.tagId, initial); text = "" },
                            )
                        }
                    }
                    if (newName != null && found.isEmpty()) Text(stringResource(R.string.tags_create_hint, newName))
                    else if (checklist.tags.isEmpty() && created.isEmpty()) Text(stringResource(R.string.tags_about))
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
                    create = created + listOfNotNull(newName?.let { TagRepository.NewTag(it, checklist.suggestedColor(created)) }),
                )
                if (!change.isEmpty) onChange(change)
            }) { Text(stringResource(R.string.generic_action_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) } },
    )

    naming?.let { name ->
        NewTagDialog(
            name = name,
            suggestedColor = checklist.suggestedColor(created),
            onCreate = { color -> created = created + TagRepository.NewTag(name, color); text = ""; naming = null },
            onDismiss = { naming = null },
        )
    }
    if (managing) ManageTagsDialog(onDismiss = { managing = false })
}

/** Asks for the color of a new tag called [name], starting with [suggestedColor] */
@Composable
private fun NewTagDialog(name: String, suggestedColor: String, onCreate: (color: String) -> Unit, onDismiss: () -> Unit) {
    var color by rememberSaveable { mutableStateOf(suggestedColor) }
    AlertDialog(
        title = { Text(stringResource(R.string.title_new_tag)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                TagLabel(name, color)
                TagColorPicker(color, onPick = { color = it })
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onCreate(color) }) { Text(stringResource(R.string.action_create_tag)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) } },
    )
}

/** Preview of [TagsDialog] for several songs, with a tag in each state */
@Composable @Preview
private fun TagsDialogPreview() {
    AppTheme {
        TagsDialog(
            checklist = TagChecklistUiState(
                tags = listOf("Campfire", "Easy", "Needs work").mapIndexed { i, name -> SongTag(i + 1, name, TagColor.entries[i].hex, dateCreated = 0) },
                withAll = setOf(1),
                withSome = setOf(2),
            ),
            onChange = {},
            onDismiss = {},
        )
    }
}
