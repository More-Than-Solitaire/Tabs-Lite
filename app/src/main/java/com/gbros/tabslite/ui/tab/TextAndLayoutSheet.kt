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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.ui.theme.AppTheme
import kotlin.math.roundToInt

/** A sheet with how the tab's text is shown: in how many columns, how big and in which font */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextAndLayoutSheet(
    columns: SongColumns,
    fontSizeSp: Float,
    monospace: Boolean,
    onColumnsChange: (SongColumns) -> Unit,
    /** Makes the text a step bigger or smaller */
    onZoom: (bigger: Boolean) -> Unit,
    onMonospaceChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        TextAndLayoutContent(columns, fontSizeSp, monospace, onColumnsChange, onZoom, onMonospaceChange)
    }
}

/** What's in [TextAndLayoutSheet] */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TextAndLayoutContent(
    columns: SongColumns,
    fontSizeSp: Float,
    monospace: Boolean,
    onColumnsChange: (SongColumns) -> Unit,
    onZoom: (bigger: Boolean) -> Unit,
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
                Text(
                    stringResource(R.string.tab_columns_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ColumnsPicker(columns, onColumnsChange)
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.tab_text_size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { onZoom(false) }) {
                Icon(ImageVector.vectorResource(R.drawable.ic_remove), stringResource(R.string.tab_text_smaller))
            }
            Text(
                fontSizeSp.roundToInt().toString(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 32.dp),
            )
            IconButton(onClick = { onZoom(true) }) {
                Icon(Icons.Default.Add, stringResource(R.string.tab_text_bigger))
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = monospace, role = Role.Switch, onValueChange = onMonospaceChange)
                .heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.tab_use_monospace), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(checked = monospace, onCheckedChange = null)
        }
    }
}

/** Buttons to pick how many columns songs are shown in */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnsPicker(columns: SongColumns, onColumnsChange: (SongColumns) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        SongColumns.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == columns,
                onClick = { onColumnsChange(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = SongColumns.entries.size),
                // the color says which is picked; a check mark would make them all wider
                icon = {},
            ) {
                Text(if (option == SongColumns.Auto) stringResource(R.string.tab_columns_auto) else option.most.toString(), maxLines = 1)
            }
        }
    }
}

/** Preview of the sheet with two columns picked. */
@Composable @Preview
private fun TextAndLayoutPreview() {
    AppTheme {
        Surface {
            TextAndLayoutContent(SongColumns.Two, fontSizeSp = 16f, monospace = false, onColumnsChange = {}, onZoom = {}, onMonospaceChange = {})
        }
    }
}
