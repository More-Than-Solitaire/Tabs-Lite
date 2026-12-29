package com.gbros.tabslite.ui.tab

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.KeepSystemBarsHidden
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.ui.theme.AppTheme

/** The opacity of a view mode that can't be picked, as Material's disabled text */
private const val DISABLED_ALPHA = 0.38f

/** This view mode's name */
@StringRes
internal fun TabViewMode.nameResId(): Int = when (this) {
    TabViewMode.Default -> R.string.tab_view_mode_default
    TabViewMode.LyricsOnly -> R.string.tab_view_mode_lyrics_only
    TabViewMode.ChordMap -> R.string.tab_view_mode_chord_map
}

/** What this view mode shows, or why it can't be picked for the tab unless it's [available] */
@StringRes
private fun TabViewMode.descriptionResId(available: Boolean): Int = when (this) {
    TabViewMode.Default -> R.string.tab_view_mode_default_description
    TabViewMode.LyricsOnly -> if (available) R.string.tab_view_mode_lyrics_only_description else R.string.tab_view_mode_lyrics_only_unavailable
    TabViewMode.ChordMap -> if (available) R.string.tab_view_mode_chord_map_description else R.string.tab_view_mode_chord_map_unavailable
}

/** A sheet to pick how much of the tab is shown; those not [available] have nothing of this tab to show, so can't be picked */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewModeSheet(selected: TabViewMode, available: Set<TabViewMode>, onSelect: (TabViewMode) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        KeepSystemBarsHidden()
        ViewModeContent(selected, available, onSelect)
    }
}

/** The view mode sheet's content */
@Composable
private fun ViewModeContent(selected: TabViewMode, available: Set<TabViewMode>, onSelect: (TabViewMode) -> Unit) {
    Column(modifier = Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Text(
            text = stringResource(R.string.tab_view_mode_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() },
        )
        Text(
            text = stringResource(R.string.tab_view_mode_all_tabs),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp),
        )
        Column(modifier = Modifier.selectableGroup()) {
            for (mode in TabViewMode.entries) {
                ViewModeRow(mode, isSelected = mode == selected, isAvailable = mode in available, onClick = { onSelect(mode) })
            }
        }
    }
}

/** One view mode to pick, with what it shows */
@Composable
private fun ViewModeRow(mode: TabViewMode, isSelected: Boolean, isAvailable: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isSelected, enabled = isAvailable, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        // the whole row takes the tap
        RadioButton(selected = isSelected, onClick = null, enabled = isAvailable)
        Column(modifier = Modifier.padding(start = 16.dp).alpha(if (isAvailable) 1f else DISABLED_ALPHA)) {
            Text(stringResource(mode.nameResId()), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(mode.descriptionResId(isAvailable)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Preview of the picker for a tab without lyrics. */
@Composable @Preview(showBackground = true)
private fun ViewModeContentPreview() {
    AppTheme {
        ViewModeContent(selected = TabViewMode.ChordMap, available = setOf(TabViewMode.Default, TabViewMode.ChordMap), onSelect = {})
    }
}
