package com.gbros.tabslite.view.createtab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.editor.sanitizeChordName
import com.gbros.tabslite.ui.theme.AppTheme

private val COMMON_CHORDS: List<String> = run {
    val roots = listOf("C", "D", "E", "F", "G", "A", "B", "Bb", "Eb", "F#", "C#", "Ab")
    val qualities = listOf("", "m", "7", "m7", "maj7", "sus2", "sus4", "add9", "dim", "aug")
    qualities.flatMap { quality -> roots.map { root -> root + quality } }
}

private const val MAX_SUGGESTIONS = 18

/**
 * Dialog for choosing a chord name: a text field plus suggestions (chords already in the tab first, then common
 * chords) filtered by what has been typed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChordPickerDialog(
    title: String,
    initialChord: String,
    usedChords: List<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var chord by remember { mutableStateOf(TextFieldValue(initialChord, TextRange(0, initialChord.length))) }
    val focusRequester = remember { FocusRequester() }
    val cleanChord = sanitizeChordName(chord.text)
    val suggestions = remember(chord.text, usedChords) {
        (usedChords + COMMON_CHORDS).distinct()
            .filter { it.startsWith(chord.text.trim(), ignoreCase = true) }
            .take(MAX_SUGGESTIONS)
    }

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = chord,
                    onValueChange = { chord = it },
                    label = { Text(stringResource(id = R.string.label_create_tab_chord)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (cleanChord.isNotEmpty()) onConfirm(cleanChord) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    suggestions.forEach { suggestion ->
                        SuggestionChip(onClick = { onConfirm(suggestion) }, label = { Text(suggestion) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(cleanChord) }, enabled = cleanChord.isNotEmpty()) {
                Text(stringResource(id = R.string.generic_action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.generic_action_close))
            }
        }
    )
}

@Preview
@Composable
private fun ChordPickerDialogPreview() {
    AppTheme {
        ChordPickerDialog(title = "Add chord", initialChord = "", usedChords = listOf("Am", "F"), onConfirm = {}, onDismiss = {})
    }
}
