package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.withPlainLineBreaks

/** The user's private note on the tab, shown above the tab's content; tapping calls [onClick] */
@Composable
fun TabNote(note: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val editLabel = stringResource(R.string.tab_edit_note)
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = modifier
            .fillMaxWidth()
            .semantics { onClick(label = editLabel) { onClick(); true } }
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.tab_note_title),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Text(text = note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** In place of the user's note on the tab, when it couldn't be loaded, with a button to try again */
@Composable
fun NoteLoadFailed(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Text(
                text = stringResource(R.string.tab_note_load_failed),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp)
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.generic_action_try_again))
            }
        }
    }
}

/** Write or change the user's private [note] (null if there's none) on a tab; saving an empty note deletes it. */
@Composable
fun NoteDialog(note: String?, onSave: (text: String) -> Unit, onDismiss: () -> Unit) {
    // the cursor starts at the end, to add to the note
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(note.orEmpty(), TextRange(note.orEmpty().length))) }
    val focusRequester = remember { FocusRequester() }

    AlertDialog(
        icon = { Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null) },
        title = { Text(stringResource(R.string.tab_note_title)) },
        text = {
            // ready to type, with the keyboard open
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
            OutlinedTextField(
                value = text.copy(text = text.text.withPlainLineBreaks()),
                onValueChange = { text = if (it.text.length <= TabRepository.MAX_NOTE_LENGTH) it else it.copy(text = it.text.take(TabRepository.MAX_NOTE_LENGTH)) },
                placeholder = { Text(stringResource(R.string.tab_note_hint)) },
                minLines = 3,
                maxLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onSave(text.text) }) {
                Text(stringResource(R.string.generic_action_save))
            }
        },
        dismissButton = {
            Row {
                if (note != null) {
                    TextButton(onClick = { onSave("") }) {
                        Text(stringResource(R.string.generic_action_delete))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.generic_action_dismiss))
                }
            }
        }
    )
}

/** Preview of a note. */
@Composable @Preview(showBackground = true)
private fun TabNotePreview() {
    AppTheme {
        TabNote(note = "Capo 2 when playing with Sam.\nSkip the second bridge.", onClick = {}, modifier = Modifier.padding(8.dp))
    }
}

/** Preview of the note dialog. */
@Composable @Preview
private fun NoteDialogPreview() {
    AppTheme {
        NoteDialog(note = "Capo 2 when playing with Sam.", onSave = {}, onDismiss = {})
    }
}
