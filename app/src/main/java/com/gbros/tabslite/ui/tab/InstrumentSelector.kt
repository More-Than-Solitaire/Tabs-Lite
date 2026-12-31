package com.gbros.tabslite.ui.tab

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.ui.common.InstrumentTuningPicker
import com.gbros.tabslite.ui.common.PickerOption
import com.gbros.tabslite.ui.common.ProNeededPrompt
import com.gbros.tabslite.ui.common.icon
import com.gbros.tabslite.ui.common.nameRes
import com.gbros.tabslite.ui.common.tuningNameWithNotes
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Picks the chord diagrams' instrument from [instruments] and, if [tunings] has more than one, the tuning; Pro
 * options are marked, and picking one without Pro says so instead, and offers [onNavigateToAccount].
 */
@Composable
fun InstrumentSelector(
    instrument: Instrument,
    tuning: ChordTuning?,
    isPlus: Boolean,
    onInstrumentSelected: (Instrument) -> Unit,
    onTuningSelected: (ChordTuning) -> Unit,
    onNavigateToAccount: () -> Unit,
    modifier: Modifier = Modifier,
    instruments: List<Instrument> = Instrument.entries,
    tunings: List<ChordTuning> = ChordTuning.forInstrument(instrument),
) {
    /** The message about the Pro option just picked without Pro, or null */
    var proNeeded by rememberSaveable { mutableStateOf<ProFeature?>(null) }
    var onUnlocked by remember { mutableStateOf<() -> Unit>({}) }
    proNeeded?.let { ProNeededPrompt(feature = it, onGetPro = onNavigateToAccount, onDismiss = { proNeeded = null }, onUnlocked = { onUnlocked() }) }

    InstrumentTuningPicker(
        instruments = instruments.map { PickerOption(it, label = stringResource(it.nameRes), icon = it.icon(), isPlus = it.isPlus) },
        instrument = instrument,
        onInstrumentSelected = {
            if (isPlus || !it.isPlus) {
                onInstrumentSelected(it)
            } else {
                onUnlocked = { onInstrumentSelected(it) }
                proNeeded = ProFeature.ChordInstrument
            }
        },
        tunings = tunings.map {
            PickerOption(it, label = it.name?.let { name -> stringResource(name.nameRes) } ?: it.notes, menuLabel = tuningNameWithNotes(it.name, it.notes), isPlus = it.isPlus)
        },
        tuning = tuning,
        onTuningSelected = {
            if (it.isAvailable(isPlus)) {
                onTuningSelected(it)
            } else {
                onUnlocked = { onTuningSelected(it) }
                proNeeded = ProFeature.ChordTuning
            }
        },
        modifier = modifier,
        isPlus = isPlus,
    )
}

/** Preview of the guitar selector without Pro. */
@Preview
@Composable
private fun InstrumentSelectorPreview() {
    AppTheme {
        InstrumentSelector(Instrument.Guitar, ChordTuning.standard(Instrument.Guitar), isPlus = false, {}, {}, {})
    }
}

/** Preview of the banjo selector. */
@Preview
@Composable
private fun InstrumentSelectorBanjoPreview() {
    AppTheme {
        InstrumentSelector(Instrument.Banjo, ChordTuning.standard(Instrument.Banjo), isPlus = true, {}, {}, {})
    }
}

/** Preview of the 7-string guitar selector. */
@Preview
@Composable
private fun InstrumentSelectorSevenStringGuitarPreview() {
    AppTheme {
        InstrumentSelector(Instrument.SevenStringGuitar, ChordTuning.standard(Instrument.SevenStringGuitar), isPlus = true, {}, {}, {})
    }
}

/** Preview of the bass selector. */
@Preview
@Composable
private fun InstrumentSelectorBassPreview() {
    AppTheme {
        InstrumentSelector(Instrument.Bass, ChordTuning.standard(Instrument.Bass), isPlus = true, {}, {}, {})
    }
}

/** Preview of the piano selector, which has no tuning. */
@Preview
@Composable
private fun InstrumentSelectorPianoPreview() {
    AppTheme {
        InstrumentSelector(Instrument.Piano, null, isPlus = false, {}, {}, {})
    }
}
