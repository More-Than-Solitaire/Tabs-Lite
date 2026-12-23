package com.gbros.tabslite.ui.tab

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordCustomization
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.ui.common.ProBadge
import com.gbros.tabslite.ui.theme.AppTheme
import kotlin.math.roundToInt

/** What the user can do in the simplify chords sheet */
data class SimplifyChordsActions(
    /** The sheet was opened from the Simplify button or the chord settings menu */
    val onOpened: () -> Unit = {},
    /** The slider was let go on a different level */
    val onLevelChange: (level: Int) -> Unit = {},
    /** The Customize switch was flipped */
    val onCustomizeToggled: (customize: Boolean) -> Unit = {},
    /** A kind of chord other than major was tapped, to keep it or not */
    val onQualityToggled: (quality: ChordQuality, keep: Boolean) -> Unit = { _, _ -> },
    /** The keep bass notes checkbox was toggled */
    val onKeepBassToggled: (keep: Boolean) -> Unit = {},
    /** The keep repeated chords checkbox was toggled */
    val onKeepRepeatsToggled: (keep: Boolean) -> Unit = {},
    /** The user asked to get Tabs Lite Pro to customize */
    val onNavigateToAccount: () -> Unit = {},
)

/** The name of simplify [level]. */
@StringRes
internal fun simplifyLevelName(level: Int): Int = when (level) {
    0 -> R.string.simplify_level_0
    1 -> R.string.simplify_level_1
    2 -> R.string.simplify_level_2
    3 -> R.string.simplify_level_3
    else -> R.string.simplify_level_4
}

/** What simplify [level] keeps. */
@StringRes
private fun levelDescription(level: Int): Int = when (level) {
    0 -> R.string.simplify_level_0_description
    1 -> R.string.simplify_level_1_description
    2 -> R.string.simplify_level_2_description
    3 -> R.string.simplify_level_3_description
    else -> R.string.simplify_level_4_description
}

/** The button that opens the simplify sheet: "Simplify" while chords are as written, otherwise "Simplified"; short, so the header's buttons fit on one row */
@Composable
fun SimplifyChordsButton(state: SimplifyChordsUiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (!state.active) {
        OutlinedButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(stringResource(R.string.tab_simplify), maxLines = 1)
        }
    } else {
        FilledTonalButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(stringResource(R.string.tab_simplified), maxLines = 1)
        }
    }
}

/** A couple of words saying how chords are simplified, for while they are */
fun SimplifyChordsUiState.shortLabelResId(): Int = if (isCustom) R.string.simplify_custom else simplifyShortLabel(level)

/** A couple of words for simplify [level], below [ChordProfile.ORIGINAL_LEVEL] */
@StringRes
internal fun simplifyShortLabel(level: Int): Int = when (level) {
    0 -> R.string.simplify_short_0
    1 -> R.string.simplify_short_1
    2 -> R.string.simplify_short_2
    else -> R.string.simplify_short_3
}

/** A sheet to pick how far chords are simplified, from Beginner to Advanced, and (with Pro) which kinds of chord to keep */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimplifyChordsSheet(state: SimplifyChordsUiState, actions: SimplifyChordsActions, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        SimplifyChordsContent(state, actions)
    }
}

/** The simplify sheet's content: the level slider and, if [SimplifyChordsUiState.showCustomize], the Customize section. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimplifyChordsContent(state: SimplifyChordsUiState, actions: SimplifyChordsActions) {
    // the slider moves as it's dragged, and the level is saved when it's let go
    var sliderLevel by remember { mutableIntStateOf(state.level) }
    LaunchedEffect(state.level) { sliderLevel = state.level }

    Column(
        modifier = Modifier
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Text(stringResource(R.string.simplify_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))

        // while the slider is dragged, the level it's on (moving it clears custom changes)
        val sliderDescription = stringResource(R.string.simplify_title)
        val levelTitle = stringResource(simplifyLevelName(sliderLevel))
        Text(
            if (state.isCustom && sliderLevel == state.level) stringResource(R.string.simplify_level_custom, levelTitle) else levelTitle,
            style = MaterialTheme.typography.titleMedium,
        )
        Slider(
            value = sliderLevel.toFloat(),
            onValueChange = { sliderLevel = it.roundToInt() },
            onValueChangeFinished = { if (sliderLevel != state.level) actions.onLevelChange(sliderLevel) },
            valueRange = 0f..ChordProfile.ORIGINAL_LEVEL.toFloat(),
            steps = ChordProfile.ORIGINAL_LEVEL - 1,
            // the level by name, rather than as a percentage
            modifier = Modifier.semantics {
                contentDescription = sliderDescription
                stateDescription = levelTitle
            },
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.simplify_beginner), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.simplify_advanced), style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(8.dp))
        Text(styledStringResource(levelDescription(sliderLevel)), style = MaterialTheme.typography.bodyMedium)

        // customizing is a Pro feature, left out without Pro in this edition
        if (state.showCustomize) {
            Spacer(Modifier.height(16.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = state.customize, role = Role.Switch, onValueChange = actions.onCustomizeToggled)
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.simplify_customize), style = MaterialTheme.typography.titleMedium)
                ProBadge(isPlus = state.isPlus, modifier = Modifier.padding(start = 8.dp))
                Spacer(Modifier.weight(1f))
                Switch(checked = state.customize, onCheckedChange = null)
            }
        }

        if (state.customize && state.showCustomize) {
            // without Pro, the checkboxes show what the slider's level keeps, which is what applies; so
            // do they while the slider is dragged, since moving it clears the changes
            val profile = if (state.isPlus && sliderLevel == state.level) state.customProfile else ChordProfile.forLevel(sliderLevel)
            Text(stringResource(R.string.simplify_customize_description), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChordQuality.entries.forEach { quality ->
                    val kept = quality in profile.kept
                    ChordQualityChip(
                        quality = quality,
                        notation = state.notation,
                        kept = kept,
                        enabled = state.isPlus,
                        // major chords are always kept, so that chip stays on
                        onClick = { if (quality != ChordQuality.MAJOR) actions.onQualityToggled(quality, !kept) },
                    )
                }
            }
            CheckboxRow(R.string.simplify_keep_bass, profile.keepBass, state.isPlus, actions.onKeepBassToggled)
            CheckboxRow(R.string.simplify_keep_repeats, !profile.removeRepeats, state.isPlus, actions.onKeepRepeatsToggled)
            if (!state.isPlus) {
                Text(stringResource(R.string.simplify_plus_needed), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = actions.onNavigateToAccount) {
                    Text(stringResource(R.string.plus_action_get))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** A checkbox with its [label], for a customize option; tapping either toggles it. */
@Composable
private fun CheckboxRow(@StringRes label: Int, checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .heightIn(min = 48.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(horizontal = 12.dp))
        Text(styledStringResource(label), style = MaterialTheme.typography.bodyLarge)
    }
}

/** Preview of the sheet at level 1. */
@Composable @Preview(showBackground = true)
private fun SimplifyChordsPreview() {
    AppTheme {
        SimplifyChordsContent(SimplifyChordsUiState(level = 1), SimplifyChordsActions())
    }
}

/** Preview of the sheet customized, with Pro. */
@Composable @Preview(showBackground = true)
private fun SimplifyChordsCustomPreview() {
    AppTheme {
        SimplifyChordsContent(
            SimplifyChordsUiState(level = 1, customize = true, customization = ChordCustomization(added = setOf(ChordQuality.DOM7, ChordQuality.DIM)), isPlus = true),
            SimplifyChordsActions(),
        )
    }
}

/** Preview of the Customize section locked without Pro. */
@Composable @Preview(showBackground = true)
private fun SimplifyChordsLockedPreview() {
    AppTheme {
        SimplifyChordsContent(SimplifyChordsUiState(level = 2, customize = true), SimplifyChordsActions())
    }
}
