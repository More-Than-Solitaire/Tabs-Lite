package com.gbros.tabslite.ui.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.TablatureInstrumentPicker
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.theme.AppTheme

/** Asks which instrument and tuning a staff of tablature is for, and whether the rest of the tab is too */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffTuningSheet(
    /** What the tab is now */
    kind: NewTabKind,
    /** The tab's tuning now, or null if none is chosen */
    tuning: TabTuning?,
    /** The tunings the tab can have as it is */
    tunings: List<TabTuning>,
    canChangeInstrument: Boolean,
    /** Whether changing the whole tab renames the strings under other notes */
    otherStavesHaveNotes: Boolean,
    /** The tuning is null for drums, which have none */
    onChange: (kind: NewTabKind, tuning: TabTuning?, wholeTab: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column {
            StaffTuningContent(kind, tuning, tunings, canChangeInstrument, otherStavesHaveNotes, onChange)
        }
    }
}

/** What [StaffTuningSheet] shows */
@Composable
internal fun ColumnScope.StaffTuningContent(
    kind: NewTabKind,
    tuning: TabTuning?,
    tunings: List<TabTuning>,
    canChangeInstrument: Boolean,
    otherStavesHaveNotes: Boolean,
    onChange: (kind: NewTabKind, tuning: TabTuning?, wholeTab: Boolean) -> Unit,
) {
    // tablature in a chords tab is for guitar
    val currentInstrument = if (canChangeInstrument && !kind.isTabs) NewTabKind.GuitarTabs else kind
    var instrument by rememberSaveable { mutableStateOf(currentInstrument) }
    var chosenTuning by rememberSaveable { mutableStateOf(tuning) }
    val options = if (instrument == currentInstrument) tunings else instrument.tunings
    val fits = options.isEmpty() || chosenTuning in options

    Column(
        modifier = Modifier
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        SheetTitle(
            text = stringResource(id = if (canChangeInstrument) R.string.action_change_instrument_or_tuning else R.string.action_change_tuning),
            description = stringResource(id = R.string.hint_change_staff_tuning),
        )
        if (otherStavesHaveNotes) InfoCard(stringResource(id = R.string.message_other_tablature_has_notes))
        TablatureInstrumentPicker(
            kind = instrument,
            tuning = chosenTuning,
            tunings = options,
            onKindSelected = { picked ->
                instrument = picked
                if (chosenTuning !in picked.tunings) chosenTuning = picked.tunings.firstOrNull()
            },
            onTuningSelected = { chosenTuning = it },
            modifier = Modifier.padding(vertical = 8.dp),
            canChangeInstrument = canChangeInstrument,
        )
    }
    // outside the part that scrolls, so they're in sight on a phone held sideways too
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // beside each other on a phone held sideways, which has little height
        maxItemsInEachRow = if (currentWindowSize().isShortAndWide) 2 else 1,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
    ) {
        val change = { wholeTab: Boolean -> onChange(instrument, chosenTuning.takeIf { options.isNotEmpty() }, wholeTab) }
        Button(onClick = { change(true) }, enabled = fits, modifier = Modifier.weight(1f)) {
            Text(stringResource(id = R.string.action_change_whole_tab))
        }
        OutlinedButton(onClick = { change(false) }, enabled = fits, modifier = Modifier.weight(1f)) {
            Text(stringResource(id = R.string.action_change_only_this_tablature))
        }
    }
}

/** Preview of [StaffTuningSheet] for bass, with notes elsewhere in the tab */
@Preview(showBackground = true)
@Composable
private fun StaffTuningPreview() {
    AppTheme {
        Column {
            StaffTuningContent(
                kind = NewTabKind.BassTabs,
                tuning = TabTuning.BassDropD,
                tunings = NewTabKind.BassTabs.tunings,
                canChangeInstrument = true,
                otherStavesHaveNotes = true,
                onChange = { _, _, _ -> },
            )
        }
    }
}
