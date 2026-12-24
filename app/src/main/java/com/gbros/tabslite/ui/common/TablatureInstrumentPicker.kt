package com.gbros.tabslite.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.theme.AppTheme

/** Picks the instrument and tuning tablature is for, as chords' are picked; every tuning is free here */
@Composable
fun TablatureInstrumentPicker(
    kind: NewTabKind,
    /** Null if none is chosen */
    tuning: TabTuning?,
    /** The tunings to pick from */
    tunings: List<TabTuning>,
    onKindSelected: (NewTabKind) -> Unit,
    onTuningSelected: (TabTuning) -> Unit,
    modifier: Modifier = Modifier,
    /** Whether the instrument can be picked too, or just the tuning */
    canChangeInstrument: Boolean = true,
) {
    InstrumentTuningPicker(
        instruments = if (canChangeInstrument) NewTabKind.entries.filter { it.isTabs }.map { it.option() } else emptyList(),
        instrument = kind,
        onInstrumentSelected = onKindSelected,
        tunings = tunings.map { PickerOption(it, label = it.label(), menuLabel = tuningNameWithNotes(it.tuningName, it.notes)) },
        tuning = tuning,
        onTuningSelected = onTuningSelected,
        modifier = modifier,
    )
}

/** This tuning's name, or its notes if it has none */
@Composable
fun TabTuning.label(): String = tuningName?.let { stringResource(it.nameRes) } ?: notes

/** The instrument this kind of tablature is for, to pick */
@Composable
private fun NewTabKind.option(): PickerOption<NewTabKind> = PickerOption(
    value = this,
    label = stringResource(instrument?.nameRes ?: R.string.create_tab_instrument_drums),
    icon = instrument?.icon() ?: Icons.Filled.MusicNote,
)

/** Preview of [TablatureInstrumentPicker] for a ukulele */
@Preview(showBackground = true)
@Composable
private fun TablatureInstrumentPickerPreview() {
    AppTheme {
        TablatureInstrumentPicker(
            kind = NewTabKind.UkuleleTabs,
            tuning = TabTuning.UkuleleStandard,
            tunings = NewTabKind.UkuleleTabs.tunings,
            onKindSelected = {},
            onTuningSelected = {},
        )
    }
}
