package com.gbros.tabslite.ui.tuner

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets

/**
 * The display name of a tuning: its custom name, or its built-in name
 */
@Composable
fun tuningName(tuning: Tuning): String = tuning.customName ?: stringResource(tuning.nameRes)

/**
 * The tuning's notes, e.g. "E A D G B E"
 */
fun tuningNotes(tuning: Tuning, useFlats: Boolean, notation: ChordNotation = ChordNotation.English): String = tuning.strings.joinToString(" ") { Note.name(it, useFlats, notation) }

/**
 * Bottom sheet for picking an instrument and tuning. Pro-only options are shown with a lock and
 * open the Pro screen when tapped by someone without Pro.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuningPickerSheet(
    selected: Tuning,
    customTunings: List<Tuning>,
    isPlus: Boolean,
    useFlats: Boolean,
    notation: ChordNotation = ChordNotation.English,
    onSelect: (Tuning) -> Unit,
    onCreateCustom: (TunerInstrument) -> Unit,
    onEditCustom: (Tuning) -> Unit,
    onDeleteCustom: (Tuning) -> Unit,
    onNavigateToAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var instrument by rememberSaveable { mutableStateOf(selected.instrument) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            Text(
                text = stringResource(R.string.tuner_action_choose_tuning),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TunerInstrument.entries.forEach { option ->
                    val locked = option.isPlus && !isPlus
                    FilterChip(
                        selected = option == instrument,
                        onClick = { instrument = option },
                        label = { Text(stringResource(option.nameRes)) },
                        trailingIcon = if (locked) {
                            { Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.tuner_plus_locked), modifier = Modifier.size(16.dp)) }
                        } else null
                    )
                }
            }

            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                TuningPresets.forInstrument(instrument).forEach { tuning ->
                    TuningRow(
                        tuning = tuning,
                        isSelected = tuning.id == selected.id,
                        isLocked = !tuning.isAvailable(isPlus),
                        useFlats = useFlats,
                        notation = notation,
                        onClick = { if (tuning.isAvailable(isPlus)) onSelect(tuning) else onNavigateToAccount() }
                    )
                }

                val customForInstrument = customTunings.filter { it.instrument == instrument }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = stringResource(R.string.tuner_custom_tunings),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                customForInstrument.forEach { tuning ->
                    TuningRow(
                        tuning = tuning,
                        isSelected = tuning.id == selected.id,
                        isLocked = !isPlus,
                        useFlats = useFlats,
                        notation = notation,
                        onClick = { if (isPlus) onSelect(tuning) else onNavigateToAccount() },
                        trailing = {
                            Row {
                                if (isPlus) {
                                    IconButton(onClick = { onEditCustom(tuning) }) {
                                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.tuner_action_edit_custom))
                                    }
                                }
                                IconButton(onClick = { onDeleteCustom(tuning) }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.generic_action_delete))
                                }
                            }
                        }
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { if (isPlus) onCreateCustom(instrument) else onNavigateToAccount() }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.tuner_action_create_custom))
                    }
                    if (!isPlus) {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onNavigateToAccount) {
                            Text(stringResource(R.string.plus_action_get))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun TuningRow(
    tuning: Tuning,
    isSelected: Boolean,
    isLocked: Boolean,
    useFlats: Boolean,
    notation: ChordNotation = ChordNotation.English,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(tuningName(tuning)) },
        supportingContent = { Text(tuningNotes(tuning, useFlats, notation)) },
        leadingContent = {
            when {
                isSelected -> Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                isLocked -> Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.tuner_plus_locked), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> Spacer(Modifier.size(24.dp))
            }
        },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    )
}
