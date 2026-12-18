package com.gbros.tabslite.ui.tuner

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.nameRes
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.ui.theme.AppTheme

/** The lowest note a string can be set to, as a MIDI number (A0) */
private const val LOWEST_MIDI = 21
/** The highest note a string can be set to, as a MIDI number (E6) */
private const val HIGHEST_MIDI = 88

/**
 * Dialog for creating a custom tuning (from [initialInstrument]), or editing [existing] if it isn't null. [onSave]
 * gets the tuning, with a blank id if it's new.
 */
@Composable
fun CustomTuningEditor(
    existing: Tuning?,
    initialInstrument: TunerInstrument,
    useFlats: Boolean,
    notation: ChordNotation = ChordNotation.English,
    onSave: (Tuning) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultName = stringResource(R.string.tuner_custom_default_name)
    var instrument by rememberSaveable { mutableStateOf(existing?.instrument ?: initialInstrument) }
    var name by rememberSaveable { mutableStateOf(existing?.customName ?: defaultName) }
    // an ArrayList, so it survives rotation in the saved state
    var strings by rememberSaveable(instrument) {
        mutableStateOf<List<Int>>(
            ArrayList(existing?.takeIf { it.instrument == instrument }?.strings ?: TuningPresets.forInstrument(instrument).first().strings)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.tuner_custom_title_new else R.string.tuner_custom_title_edit)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text(stringResource(R.string.tuner_custom_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (existing == null) {
                    Text(stringResource(R.string.tuner_custom_instrument_label), style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TunerInstrument.entries.forEach { option ->
                            FilterChip(selected = option == instrument, onClick = { instrument = option }, label = { Text(stringResource(option.nameRes)) })
                        }
                    }
                }
                strings.forEachIndexed { index, midi ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(text = "${index + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(24.dp))
                        IconButton(
                            onClick = { strings = strings.toMutableList().also { it[index] = (midi - 1).coerceAtLeast(LOWEST_MIDI) } },
                            enabled = midi > LOWEST_MIDI
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.tuner_action_lower_string, index + 1))
                        }
                        Text(
                            text = Note.nameWithOctave(midi, useFlats, notation),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { strings = strings.toMutableList().also { it[index] = (midi + 1).coerceAtMost(HIGHEST_MIDI) } },
                            enabled = midi < HIGHEST_MIDI
                        ) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.tuner_action_raise_string, index + 1))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    Tuning(
                        id = existing?.id ?: "",
                        instrument = instrument,
                        strings = strings,
                        isPlus = true,
                        customName = name.trim().ifBlank { defaultName }
                    )
                )
            }) {
                Text(stringResource(R.string.tuner_action_save_tuning))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_dismiss)) }
        }
    )
}

/** Preview of [CustomTuningEditor] for a new tuning */
@Preview
@Composable
private fun CustomTuningEditorPreview() {
    AppTheme {
        CustomTuningEditor(existing = null, initialInstrument = TunerInstrument.Guitar, useFlats = false, onSave = {}, onDismiss = {})
    }
}
