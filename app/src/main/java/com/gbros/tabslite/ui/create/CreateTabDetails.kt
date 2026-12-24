package com.gbros.tabslite.ui.create

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.ui.tab.capoText
import com.gbros.tabslite.ui.theme.AppTheme

/** A detail of the tab being written that opens in its own bottom sheet */
enum class TabDetail { Song, Summary, Type, Difficulty, Tuning, Capo, Description }

/** This difficulty's name, or "Set difficulty" if it's [TabDifficulty.NotSet] */
@Composable
fun TabDifficulty.label(): String = when (this) {
    TabDifficulty.NotSet -> stringResource(id = R.string.action_set_difficulty)
    TabDifficulty.novice -> stringResource(id = R.string.difficulty_novice)
    TabDifficulty.intermediate -> stringResource(id = R.string.difficulty_intermediate)
    TabDifficulty.advanced -> stringResource(id = R.string.difficulty_advanced)
}

/** What this difficulty means, for choosing one; null if it's [TabDifficulty.NotSet] */
@Composable
private fun TabDifficulty.description(): String? = when (this) {
    TabDifficulty.NotSet -> null
    TabDifficulty.novice -> stringResource(id = R.string.description_difficulty_novice)
    TabDifficulty.intermediate -> stringResource(id = R.string.description_difficulty_intermediate)
    TabDifficulty.advanced -> stringResource(id = R.string.description_difficulty_advanced)
}

/** What a new tab is, as its chip and the review sheet show it */
@Composable
fun NewTabKind.label(): String = stringResource(
    when (this) {
        NewTabKind.Chords -> R.string.tab_type_chords
        NewTabKind.GuitarTabs -> R.string.create_tab_kind_guitar_tabs
        NewTabKind.BassTabs -> R.string.create_tab_kind_bass_tabs
        NewTabKind.DrumTabs -> R.string.create_tab_kind_drum_tabs
        NewTabKind.OtherTabs -> R.string.create_tab_kind_other_tabs
    }
)

/** The instrument a kind of tablature is for, as the Type sheet lists them under Tabs, and the sheet of a staff */
@Composable
internal fun NewTabKind.instrumentLabel(): String = stringResource(
    when (this) {
        NewTabKind.Chords, NewTabKind.GuitarTabs -> R.string.create_tab_instrument_guitar
        NewTabKind.BassTabs -> R.string.create_tab_instrument_bass
        NewTabKind.DrumTabs -> R.string.create_tab_instrument_drums
        NewTabKind.OtherTabs -> R.string.create_tab_instrument_other
    }
)

/** This tuning's name */
@Composable
fun TabTuning.label(): String = when (this) {
    TabTuning.Standard -> stringResource(id = R.string.tuner_tuning_standard)
    TabTuning.DropD -> stringResource(id = R.string.tuner_tuning_drop_d)
    TabTuning.Celtic -> stringResource(id = R.string.tuning_celtic)
    TabTuning.OpenG -> stringResource(id = R.string.tuner_tuning_open_g)
    TabTuning.OpenD -> stringResource(id = R.string.tuner_tuning_open_d)
    TabTuning.HalfStepDown -> stringResource(id = R.string.tuner_tuning_half_step_down)
    TabTuning.DoubleDropD -> stringResource(id = R.string.tuning_double_drop_d)
    TabTuning.OpenC -> stringResource(id = R.string.tuning_open_c)
    TabTuning.OpenE -> stringResource(id = R.string.tuner_tuning_open_e)
    TabTuning.DropC -> stringResource(id = R.string.tuner_tuning_drop_c)
    TabTuning.CSharpStandard -> stringResource(id = R.string.tuner_tuning_c_sharp_standard)
    TabTuning.CStandard -> stringResource(id = R.string.tuner_tuning_c_standard)
    TabTuning.BStandard -> stringResource(id = R.string.tuner_tuning_b_standard)
    TabTuning.DropB -> stringResource(id = R.string.tuner_tuning_drop_b)
    TabTuning.DropBFlat -> stringResource(id = R.string.tuner_tuning_drop_b_flat)
    TabTuning.BassStandard, TabTuning.UkuleleStandard -> stringResource(id = R.string.tuner_tuning_standard)
    TabTuning.BassDropD -> stringResource(id = R.string.tuner_tuning_drop_d)
    TabTuning.BassHalfStepDown -> stringResource(id = R.string.tuner_tuning_half_step_down)
    TabTuning.BassDropC -> stringResource(id = R.string.tuner_tuning_drop_c)
    TabTuning.UkuleleBaritone -> stringResource(id = R.string.tuner_tuning_baritone)
}

/**
 * The tab's details as a row of chips above the editor. Each opens its [TabDetail] sheet.
 */
@Composable
fun TabDetailChips(
    isFix: Boolean,
    difficulty: TabDifficulty,
    tuning: TabTuning?,
    capo: Int,
    hasDescription: Boolean,
    hasSummary: Boolean,
    onOpen: (TabDetail) -> Unit,
    modifier: Modifier = Modifier,
    /** The song the tab is for, if it can be picked here (empty while none is); null hides the song chip */
    songName: String? = null,
    /** What the tab is, if it can be changed here; null hides the type chip */
    kind: NewTabKind? = null,
    /** False hides the tuning chip, for drums, which have no tuning */
    hasTuning: Boolean = true,
    /** Whether the tab can't be submitted without a description */
    needsDescription: Boolean = false,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        if (songName != null) {
            if (songName.isEmpty()) {
                DetailChip(label = stringResource(id = R.string.action_pick_song), needsAttention = true, onClick = { onOpen(TabDetail.Song) })
            } else {
                AssistChip(
                    onClick = { onOpen(TabDetail.Song) },
                    label = { Text(songName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp)) },
                    leadingIcon = { Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                )
            }
        }
        if (isFix) {
            AssistChip(
                onClick = { onOpen(TabDetail.Summary) },
                label = { Text(stringResource(id = if (hasSummary) R.string.label_edit_summary else R.string.action_add_edit_summary)) },
                leadingIcon = { Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
            )
        }
        if (kind != null) {
            AssistChip(onClick = { onOpen(TabDetail.Type) }, label = { Text(kind.label()) })
        }
        DetailChip(label = difficulty.label(), needsAttention = difficulty == TabDifficulty.NotSet, onClick = { onOpen(TabDetail.Difficulty) })
        if (hasTuning) {
            DetailChip(label = tuning?.label() ?: stringResource(id = R.string.action_set_tuning), needsAttention = tuning == null, onClick = { onOpen(TabDetail.Tuning) })
        }
        AssistChip(onClick = { onOpen(TabDetail.Capo) }, label = { Text(stringResource(id = R.string.tab_capo, capoText(capo))) })
        if (needsDescription && !hasDescription) {
            DetailChip(label = stringResource(id = R.string.action_add_description), needsAttention = true, onClick = { onOpen(TabDetail.Description) })
        } else {
            AssistChip(
                onClick = { onOpen(TabDetail.Description) },
                label = { Text(stringResource(id = if (hasDescription) R.string.label_create_tab_version_description else R.string.action_add_description)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
            )
        }
    }
}

/** A chip for a detail, highlighted with a warning while [needsAttention] (the detail has to be set before submitting) */
@Composable
private fun DetailChip(label: String, needsAttention: Boolean, onClick: () -> Unit) {
    if (needsAttention) {
        AssistChip(
            onClick = onClick,
            label = { Text(label) },
            leadingIcon = { Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                labelColor = MaterialTheme.colorScheme.onErrorContainer,
                leadingIconContentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
            border = null,
        )
    } else {
        AssistChip(onClick = onClick, label = { Text(label) })
    }
}

/** The bottom sheet for changing one [TabDetail] (except [TabDetail.Song], which has [SongPickerSheet]) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabDetailSheet(
    detail: TabDetail,
    kind: NewTabKind,
    difficulty: TabDifficulty,
    tuning: TabTuning?,
    /** The tunings [kind] can have */
    tunings: List<TabTuning>,
    capo: Int,
    versionDescription: String,
    summary: String,
    /** Goes up when the ViewModel fills in [versionDescription] or [summary] itself; see [CreateTabUiState.detailsRevision] */
    detailsRevision: Int,
    actions: CreateTabActions,
    onDismiss: () -> Unit,
) {
    // what the text fields show is kept here, so typing shows at once
    var descriptionText by remember(detailsRevision) { mutableStateOf(versionDescription) }
    var summaryText by remember(detailsRevision) { mutableStateOf(summary) }
    // text fields open the sheet fully, so the keyboard doesn't cover them
    val textDetail = detail == TabDetail.Description || detail == TabDetail.Summary
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = textDetail),
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            when (detail) {
                TabDetail.Song -> {}  // the song picker is a sheet of its own, SongPickerSheet
                TabDetail.Type -> {
                    SheetTitle(stringResource(id = R.string.label_create_tab_type), stringResource(id = R.string.hint_create_tab_type))
                    Choices(
                        options = listOf(NewTabKind.Chords, NewTabKind.GuitarTabs),
                        selected = if (kind.isTabs) NewTabKind.GuitarTabs else NewTabKind.Chords,
                        label = { stringResource(if (it.isTabs) R.string.tab_type_tabs else R.string.tab_type_chords) },
                        onSelect = {
                            if (!it.isTabs) {
                                actions.kindUpdated(it)
                                onDismiss()
                            } else if (!kind.isTabs) {
                                // stays open to pick the instrument
                                actions.kindUpdated(NewTabKind.GuitarTabs)
                            }
                        },
                    )
                    if (kind.isTabs) {
                        Text(
                            text = stringResource(id = R.string.label_create_tab_instrument),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = 40.dp, top = 8.dp, bottom = 4.dp),
                        )
                        Box(modifier = Modifier.padding(start = 40.dp)) {
                            Choices(
                                options = NewTabKind.entries.filter { it.isTabs },
                                selected = kind,
                                label = { it.instrumentLabel() },
                                onSelect = { actions.kindUpdated(it); onDismiss() },
                            )
                        }
                    }
                }
                TabDetail.Difficulty -> {
                    var showDescriptions by rememberSaveable { mutableStateOf(false) }
                    SheetTitle(stringResource(id = R.string.label_create_tab_difficulty), stringResource(id = R.string.hint_create_tab_difficulty)) {
                        IconButton(onClick = { showDescriptions = !showDescriptions }) {
                            Icon(Icons.Default.Info, contentDescription = stringResource(id = R.string.action_difficulty_info), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Choices(
                        options = TabDifficulty.entries.filter { it != TabDifficulty.NotSet },
                        selected = difficulty,
                        label = { it.label() },
                        supportingText = { if (showDescriptions) it.description() else null },
                        onSelect = { actions.difficultyUpdated(it); onDismiss() },
                    )
                }
                TabDetail.Tuning -> {
                    SheetTitle(stringResource(id = R.string.label_create_tab_tuning), stringResource(id = R.string.hint_create_tab_tuning))
                    Choices(
                        options = tunings,
                        selected = tuning,
                        label = { it.label() },
                        supportingText = { it.toString() },
                        onSelect = { actions.tuningUpdated(it); onDismiss() },
                    )
                }
                TabDetail.Capo -> {
                    SheetTitle(stringResource(id = R.string.label_create_tab_capo), stringResource(id = R.string.hint_create_tab_capo))
                    CapoStepper(capo = capo, onCapoChange = actions::capoUpdated)
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(id = R.string.generic_action_done))
                    }
                }
                TabDetail.Description -> {
                    SheetTitle(stringResource(id = R.string.label_create_tab_version_description), stringResource(id = R.string.hint_create_tab_version_description))
                    OutlinedTextField(
                        value = descriptionText,
                        onValueChange = { descriptionText = it; actions.versionDescriptionUpdated(it) },
                        minLines = 3,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(id = R.string.generic_action_done))
                    }
                }
                TabDetail.Summary -> {
                    SheetTitle(stringResource(id = R.string.label_edit_summary), stringResource(id = R.string.hint_edit_summary))
                    OutlinedTextField(
                        value = summaryText,
                        onValueChange = { summaryText = it; actions.summaryUpdated(it) },
                        minLines = 2,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(id = R.string.generic_action_done))
                    }
                }
            }
        }
    }
}

/** A detail sheet's title, with an optional [action] button beside it and a description under it */
@Composable
internal fun SheetTitle(text: String, description: String, action: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
        action()
    }
    Text(
        text = description,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 16.dp)
    )
}

/** Radio buttons for [options], with [selected] checked and any [supportingText] under each; [onSelect] is called when one is tapped */
@Composable
internal fun <T> Choices(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    supportingText: @Composable (T) -> String? = { null },
) {
    Column(modifier = Modifier.selectableGroup()) {
        options.forEach { option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = option == selected, onClick = { onSelect(option) }, role = Role.RadioButton)
                    .padding(vertical = 8.dp)
            ) {
                RadioButton(selected = option == selected, onClick = null)
                Column(modifier = Modifier.padding(start = 16.dp)) {
                    Text(label(option), style = MaterialTheme.typography.bodyLarge)
                    supportingText(option)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** The capo fret, with buttons that lower and raise it within [CreateTabViewModel.CAPO_RANGE] */
@Composable
private fun CapoStepper(capo: Int, onCapoChange: (Int) -> Unit) {
    val range = CreateTabViewModel.CAPO_RANGE
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth()
    ) {
        FilledTonalIconButton(onClick = { onCapoChange((capo - 1).coerceIn(range)) }, enabled = capo > range.first) {
            Icon(Icons.Default.Remove, contentDescription = stringResource(id = R.string.action_lower_capo))
        }
        Text(
            text = capoText(capo),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
        FilledTonalIconButton(onClick = { onCapoChange((capo + 1).coerceIn(range)) }, enabled = capo < range.last) {
            Icon(Icons.Default.Add, contentDescription = stringResource(id = R.string.action_raise_capo))
        }
    }
}

/** Preview of [TabDetailChips] for a new tab */
@Preview(showBackground = true)
@Composable
private fun TabDetailChipsPreview() {
    AppTheme {
        TabDetailChips(
            isFix = false,
            difficulty = TabDifficulty.NotSet,
            tuning = TabTuning.Standard,
            capo = 2,
            hasDescription = false,
            hasSummary = false,
            onOpen = {},
            kind = NewTabKind.BassTabs,
        )
    }
}
