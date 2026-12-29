package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.KeepSystemBarsHidden
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.ui.theme.AppTheme

/** A sheet with how the tab's text is shown: in how many [columns], of the [mostColumns] there's room for, fitted on the page if [fitSong], with [compactSpacing] or not, and in which font */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextAndLayoutSheet(
    columns: SongColumns,
    mostColumns: Int,
    fitSong: Boolean,
    /** Whether [fitSong] doesn't work for this song */
    tooLongToFit: Boolean,
    compactSpacing: Boolean,
    monospace: Boolean,
    onColumnsChange: (SongColumns) -> Unit,
    onFitSongChange: (Boolean) -> Unit,
    onCompactSpacingChange: (Boolean) -> Unit,
    onMonospaceChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        KeepSystemBarsHidden()
        TextAndLayoutContent(columns, mostColumns, fitSong, tooLongToFit, compactSpacing, monospace, onColumnsChange, onFitSongChange, onCompactSpacingChange, onMonospaceChange)
    }
}

/** What's in [TextAndLayoutSheet] */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TextAndLayoutContent(
    columns: SongColumns,
    mostColumns: Int,
    fitSong: Boolean,
    tooLongToFit: Boolean,
    compactSpacing: Boolean,
    monospace: Boolean,
    onColumnsChange: (SongColumns) -> Unit,
    onFitSongChange: (Boolean) -> Unit,
    onCompactSpacingChange: (Boolean) -> Unit,
    onMonospaceChange: (Boolean) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
    ) {
        Text(stringResource(R.string.tab_text_and_layout), style = MaterialTheme.typography.titleLarge)

        // the buttons go below the label where they don't fit beside it
        FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(end = 16.dp)) {
                Text(stringResource(R.string.tab_columns), style = MaterialTheme.typography.titleMedium)
                if (SongColumns.entries.any { !it.fits(mostColumns) }) {
                    Text(
                        stringResource(R.string.tab_columns_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            ColumnsPicker(columns, mostColumns, onColumnsChange)
        }

        SwitchRow(
            label = stringResource(R.string.tab_fit_text),
            description = stringResource(if (tooLongToFit) R.string.tab_too_long_to_fit else R.string.tab_fit_text_description),
            checked = fitSong,
            onCheckedChange = onFitSongChange,
        )

        FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.tab_spacing), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(end = 16.dp))
            SpacingPicker(compactSpacing, onCompactSpacingChange)
        }

        SwitchRow(stringResource(R.string.tab_use_monospace), description = null, checked = monospace, onCheckedChange = onMonospaceChange)
    }
}

/** A switch with its [label], and a [description] below that if it isn't null */
@Composable
private fun SwitchRow(label: String, description: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 48.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Whether there's room for this many columns, where there's room for [mostColumns]; [SongColumns.Auto] picks from those that fit */
private fun SongColumns.fits(mostColumns: Int): Boolean = this == SongColumns.Auto || most <= mostColumns

/** Buttons to pick how many columns songs are shown in; one picked on a wider screen stays picked where there's no room for it */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnsPicker(columns: SongColumns, mostColumns: Int, onColumnsChange: (SongColumns) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        SongColumns.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == columns,
                onClick = { onColumnsChange(option) },
                enabled = option.fits(mostColumns),
                shape = SegmentedButtonDefaults.itemShape(index = index, count = SongColumns.entries.size),
                // the color says which is picked; a check mark would make them all wider
                icon = {},
            ) {
                Text(if (option == SongColumns.Auto) stringResource(R.string.tab_columns_auto) else option.most.toString(), maxLines = 1)
            }
        }
    }
}

/** Buttons to pick the usual space between a song's lines and sections, or less of it if [compact] */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpacingPicker(compact: Boolean, onCompactChange: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        listOf(false to R.string.tab_spacing_normal, true to R.string.tab_spacing_compact).forEachIndexed { index, (option, label) ->
            SegmentedButton(
                selected = option == compact,
                onClick = { onCompactChange(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                icon = {},
            ) {
                Text(stringResource(label), maxLines = 1)
            }
        }
    }
}

/** Preview of the sheet with two columns picked. */
@Composable @Preview
private fun TextAndLayoutPreview() {
    AppTheme {
        Surface {
            TextAndLayoutContent(SongColumns.Two, mostColumns = 2, fitSong = true, tooLongToFit = false, compactSpacing = true, monospace = false, onColumnsChange = {}, onFitSongChange = {}, onCompactSpacingChange = {}, onMonospaceChange = {})
        }
    }
}
