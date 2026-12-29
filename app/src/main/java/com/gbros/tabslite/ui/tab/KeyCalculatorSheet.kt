package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.KeyCalculator
import com.gbros.tabslite.data.tab.MusicalKey
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.KeepSystemBarsHidden

/** The most chords listed, the most played ones */
private const val MOST_CHORDS_LISTED = 8

/** The highest fret the calculator's capo goes on, unless the tab's own is higher; the next is the same key as no capo */
private const val HIGHEST_CAPO = 11

/** Wide enough for the values not to move their buttons */
private val STEPPER_VALUE_MIN_WIDTH = 72.dp

/** A sheet that works out which key the tab is played and heard in. Its transposition is the tab's, but the capo is only to try: the tab keeps its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeyCalculatorSheet(
    calculator: KeyCalculator,
    notation: ChordNotation,
    onTransposeDown: () -> Unit,
    onTransposeUp: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        KeepSystemBarsHidden()
        KeyCalculatorContent(calculator, notation, onTransposeDown, onTransposeUp)
    }
}

/** What's in [KeyCalculatorSheet] */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeyCalculatorContent(calculator: KeyCalculator, notation: ChordNotation, onTransposeDown: () -> Unit, onTransposeUp: () -> Unit) {
    var capo by rememberSaveable(calculator.tabCapo) { mutableIntStateOf(calculator.tabCapo) }

    // as on the tab itself, which has no transpose buttons without chords
    val canTranspose = calculator.chords.isNotEmpty()

    @Composable
    fun name(key: MusicalKey) = stringResource(
        if (key.isMinor) R.string.key_calculator_minor else R.string.key_calculator_major,
        notation.display(key.note(calculator.useFlats)),
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
    ) {
        Text(stringResource(R.string.key_calculator), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })

        val written = calculator.written
        val chordsKey = calculator.writtenChordsKey
        if (calculator.isWrittenKeyWrong && written != null && chordsKey != null) {
            WrongKeyCard(
                if (calculator.tabCapo == 0) stringResource(R.string.key_calculator_wrong, name(written), name(chordsKey))
                else stringResource(R.string.key_calculator_wrong_with_capo, name(written), name(chordsKey), calculator.tabCapo, name(chordsKey + calculator.tabCapo))
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Fact(R.string.key_calculator_written, if (written == null) stringResource(R.string.key_calculator_not_given) else name(written))
            if (!canTranspose && calculator.transpose != 0) Fact(R.string.key_calculator_transposed, signed(calculator.transpose))
            if (calculator.chords.isNotEmpty()) {
                val more = if (calculator.chords.size > MOST_CHORDS_LISTED) " …" else ""
                Fact(R.string.key_calculator_chords, calculator.chords.take(MOST_CHORDS_LISTED).joinToString("  ") { notation.display(it) } + more)
                val keys = calculator.chordsKeys.map { name(it) }
                Fact(R.string.key_calculator_chords_fit, keys.reduce { all, key -> stringResource(R.string.key_calculator_or, all, key) })
            }
            val best = calculator.chordsKeys.firstOrNull()
            when {
                best == null -> Note(stringResource(R.string.key_calculator_no_chords))
                calculator.isGuess -> Note(stringResource(R.string.key_calculator_guess))
                best == calculator.shapes.relative -> Note(stringResource(R.string.key_calculator_same_notes, name(calculator.shapes), name(best)))
            }
        }

        if (canTranspose) {
            Stepper(
                label = R.string.key_calculator_transposed,
                value = signed(calculator.transpose),
                hint = R.string.key_calculator_transpose_hint,
                lowerLabel = R.string.tab_transpose_down,
                raiseLabel = R.string.tab_transpose_up,
                onLower = onTransposeDown,
                onRaise = onTransposeUp,
            )
        }
        Stepper(
            label = R.string.label_create_tab_capo,
            value = if (capo == 0) stringResource(R.string.filter_no_capo) else stringResource(R.string.song_version_capo, capo),
            hint = R.string.key_calculator_capo_hint,
            lowerLabel = R.string.action_lower_capo,
            raiseLabel = R.string.action_raise_capo,
            onLower = if (capo > 0) { { capo-- } } else null,
            onRaise = if (capo < maxOf(HIGHEST_CAPO, calculator.tabCapo)) { { capo++ } } else null,
        )

        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.medium,
            // so a screen reader says the new key as the capo moves
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Result(R.string.key_calculator_playing, name(calculator.shapes))
                    Result(R.string.key_calculator_sounding, name(calculator.sounding(capo)))
                }
                val original = calculator.capoForOriginalKey
                Text(
                    when {
                        (capo - original).mod(12) == 0 -> stringResource(R.string.key_calculator_sounds_original)
                        original == 0 -> stringResource(R.string.tab_no_capo_for_original_key)
                        else -> stringResource(R.string.tab_capo_for_original_key, original)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** A warning that the tab's key doesn't match its chords, with [text] saying what they fit instead */
@Composable
private fun WrongKeyCard(text: String) {
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Icon(Icons.Default.Warning, contentDescription = null)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.key_calculator_wrong_title), style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** What's known about the tab: a [label] and its [value] across from it */
@Composable
private fun Fact(label: Int, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** A sentence that explains what it's under */
@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A key the calculator worked out, under its [label] */
@Composable
private fun Result(label: Int, key: String) {
    Column {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
        Text(key, style = MaterialTheme.typography.headlineSmall)
    }
}

/** A [label] with its [value] between buttons that lower and raise it, and a [hint] below; a null [onLower] or [onRaise] is as far as it goes */
@Composable
private fun Stepper(label: Int, value: String, hint: Int, lowerLabel: Int, raiseLabel: Int, onLower: (() -> Unit)?, onRaise: (() -> Unit)?) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            FilledTonalIconButton(onClick = { onLower?.invoke() }, enabled = onLower != null) {
                Icon(Icons.Default.Remove, contentDescription = stringResource(lowerLabel))
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp).widthIn(min = STEPPER_VALUE_MIN_WIDTH),
            )
            FilledTonalIconButton(onClick = { onRaise?.invoke() }, enabled = onRaise != null) {
                Icon(Icons.Default.Add, contentDescription = stringResource(raiseLabel))
            }
        }
        Note(stringResource(hint))
    }
}

/** Preview of the calculator for a tab whose key is right. */
@Composable @Preview(showBackground = true, widthDp = 360)
private fun KeyCalculatorPreview() = CalculatorPreview("{ch:G} {ch:D} {ch:Em} {ch:C} {ch:G}", "A", capo = 2)

/** Preview of the calculator for a tab whose key doesn't match its chords. */
@Composable @Preview(showBackground = true, widthDp = 360)
private fun WrongKeyPreview() = CalculatorPreview("{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C}", "A", capo = 0)

/** The calculator for a tab with this [content] that says it's in [key] */
@Composable
private fun CalculatorPreview(content: String, key: String, capo: Int) {
    val calculator = KeyCalculator.of(content, key, capo, transpose = 0, useFlats = true) ?: return
    AppTheme { Surface { KeyCalculatorContent(calculator, ChordNotation.English, onTransposeDown = {}, onTransposeUp = {}) } }
}
