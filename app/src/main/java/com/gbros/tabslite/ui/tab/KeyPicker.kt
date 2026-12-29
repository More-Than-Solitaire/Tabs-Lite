package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.KeyChoice
import com.gbros.tabslite.data.tab.KeyChoices
import com.gbros.tabslite.ui.theme.AppTheme

/** The most of a key's chords its row shows; the first are the most played */
private const val MOST_CHORDS = 8

/** Wide enough for four chords on one row */
private val KEY_MENU_MIN_WIDTH = 240.dp

/** What the tab's header says about its key, and what its menu of keys does */
class KeyPickerState(
    /** The key shown and the easier ones */
    val keys: KeyChoices,
    /** The keys to choose from; empty for no menu */
    val choices: List<KeyChoice>,
    /** Whether the chords are for an instrument a capo goes on */
    val showCapo: Boolean,
    /** How key and chord names are written */
    val notation: ChordNotation,
    /** Whether none is easier than as written, which the menu says */
    val noEasierKey: Boolean = false,
    /** The user picked the key this many half steps from how the tab is written */
    val onKeyChosen: (transpose: Int) -> Unit,
)

/** What the header says of [this]: the key, the capo (the tab's own, or once transposed the one for its original key) and the easiest key while it's as written; may be empty */
@Composable
internal fun KeyPickerState.summary(): String = listOfNotNull(
    keys.current.key.ifBlank { null }?.let { stringResource(R.string.tab_key, notation.display(it)) },
    when {
        keys.isTransposed -> if (showCapo) capoForOriginalKey(keys.current) else null
        keys.written.capo > 0 -> stringResource(R.string.song_version_capo, keys.written.capo)
        else -> null
    },
    choices.firstOrNull { it in keys.easier }?.takeIf { !keys.isTransposed }
        ?.let { stringResource(R.string.tab_easier_key, if (it.key.isBlank()) signed(it.transpose) else notation.display(it.key)) },
).joinToString(" · ")

/** Which capo makes [choice] sound in the tab's original key, named unless the tab's own capo leaves unclear what its key means */
@Composable
private fun KeyPickerState.capoForOriginalKey(choice: KeyChoice): String {
    val original = keys.written.key.takeIf { it.isNotBlank() && keys.written.capo == 0 }
    return when {
        choice.capo == 0 -> stringResource(R.string.tab_no_capo_for_original_key)
        original != null -> stringResource(R.string.tab_capo_for_key, choice.capo, notation.display(original))
        else -> stringResource(R.string.tab_capo_for_original_key, choice.capo)
    }
}

/** [KeyPickerState.summary], which opens a menu of the keys to choose from; plain text if there are none */
@Composable
internal fun KeyPicker(state: KeyPickerState, modifier: Modifier = Modifier) {
    val summary = state.summary()
    if (state.choices.isEmpty()) {
        Text(summary, modifier = modifier)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            // no taller than the text beside it, so it doesn't push the tab down; Compose widens where it takes touches
            modifier = Modifier.clickable(role = Role.DropdownList, onClickLabel = stringResource(R.string.tab_choose_key)) { expanded = true },
        ) {
            Text(summary, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            KeyMenuItems(state) {
                expanded = false
                state.onKeyChosen(it.transpose)
            }
        }
    }
}

/** A row for each key to choose from, with the one shown marked, and one that adds the rest of the twelve keys below them */
@Composable
internal fun KeyMenuItems(state: KeyPickerState, onClick: (KeyChoice) -> Unit) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    state.choices.forEach { KeyItem(state, it, onClick) }
    if (state.noEasierKey) {
        Text(
            text = stringResource(R.string.tab_no_easier_key),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
    if (showAll) state.keys.every.filter { state.choices.none(it::isSameKeyAs) }.forEach { KeyItem(state, it, onClick) }
    // stays once all are shown, since a TV's remote would lose its place if the row it's on went away
    DropdownMenuItem(
        text = { Text(stringResource(if (showAll) R.string.tab_show_fewer_keys else R.string.tab_show_all_keys), color = MaterialTheme.colorScheme.primary) },
        onClick = { showAll = !showAll },
        modifier = Modifier.widthIn(min = KEY_MENU_MIN_WIDTH),
    )
}

/** The row that picks [choice], marked if it's the key shown */
@Composable
private fun KeyItem(state: KeyPickerState, choice: KeyChoice, onClick: (KeyChoice) -> Unit) {
    val current = choice.isSameKeyAs(state.keys.current)
    DropdownMenuItem(
        text = { KeyOption(state, choice) },
        leadingIcon = { if (current) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        onClick = { onClick(choice) },
        modifier = Modifier.widthIn(min = KEY_MENU_MIN_WIDTH).semantics { selected = current },
    )
}

/** What the menu says about [choice]: the key, its chords with the harder ones outlined, and the capo for the original key */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyOption(state: KeyPickerState, choice: KeyChoice) {
    val written = choice == state.keys.written
    val key = state.notation.display(choice.key)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            when {
                written && key.isBlank() -> stringResource(R.string.tab_as_written)
                written -> stringResource(R.string.tab_key_as_written, key)
                key.isBlank() -> stringResource(R.string.tab_transpose_by, signed(choice.transpose))
                else -> stringResource(R.string.tab_key_transposed, key, signed(choice.transpose))
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            choice.chords.take(MOST_CHORDS).forEach { ChordName(state.notation.display(it), harder = it in choice.harderChords) }
            if (choice.chords.size > MOST_CHORDS) Text("…", modifier = Modifier.clearAndSetSemantics { })
        }
        val harder = choice.harderChords
        val chordsNote = if (harder.isEmpty()) stringResource(R.string.tab_key_all_easy)
        else stringResource(R.string.tab_key_harder_chords, harder.take(MOST_CHORDS).joinToString(", ") { state.notation.display(it) } + if (harder.size > MOST_CHORDS) "…" else "")
        val capoNote = when {
            !written -> state.capoForOriginalKey(choice)
            choice.capo > 0 -> stringResource(R.string.song_version_capo, choice.capo)
            else -> null
        }
        listOfNotNull(chordsNote, capoNote).forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One of a key's chords: filled if it has an easy open shape, only outlined if it's [harder] */
@Composable
private fun ChordName(chord: String, harder: Boolean) {
    val shape = MaterialTheme.shapes.extraSmall
    val colors = MaterialTheme.colorScheme
    Text(
        text = chord,
        style = MaterialTheme.typography.labelLarge,
        color = if (harder) colors.onSurface else colors.onPrimaryContainer,
        modifier = (if (harder) Modifier.border(1.dp, colors.outline, shape) else Modifier.background(colors.primaryContainer, shape))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** [halfSteps] with a plus if it's up, as the transpose control shows it */
internal fun signed(halfSteps: Int): String = if (halfSteps > 0) "+$halfSteps" else "$halfSteps"

/** Preview of the header's text and the menu's rows for a song in Bb. */
@Composable @Preview(showBackground = true, widthDp = 320)
private fun KeyPickerPreview() {
    val keys = KeyChoices.of("{ch:Bb} {ch:F} {ch:Gm} {ch:Eb}", "Bb", capo = 0, transpose = 0, useFlats = true, simplify = null) ?: return
    val state = KeyPickerState(keys, keys.all, showCapo = true, ChordNotation.English) {}
    AppTheme {
        Column {
            KeyPicker(state)
            KeyMenuItems(state) {}
        }
    }
}
