package com.gbros.tabslite.ui.tuner

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import com.gbros.tabslite.ui.common.opaqueScreen
import androidx.navigation.toRoute
import com.gbros.tabslite.R
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.ProNeededPrompt
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.common.nameRes
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.serialization.Serializable

/**
 * The tuner's instrument and tuning picker, starting on the tunings of the [TunerInstrument] named [instrument], or
 * on the list of instruments if it's null
 */
@Serializable
data class TuningPickerRoute(val instrument: String? = null)

/** Opens the tuning picker on [instrument]'s tunings (on a narrow screen, Back goes to the list of instruments) */
fun NavController.navigateToTuningPicker(instrument: TunerInstrument) {
    navigate(TuningPickerRoute(instrument.name))
}

/** Registers the tuning picker's destination, which goes back once a tuning is picked or saved */
fun NavGraphBuilder.tuningPickerScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAccount: () -> Unit,
) {
    opaqueScreen<TuningPickerRoute> { navBackStackEntry ->
        val route = navBackStackEntry.toRoute<TuningPickerRoute>()
        val app = LocalContext.current.appContainer
        val viewModel = viewModel { app.viewModels.tuningPicker(TunerInstrument.fromName(route.instrument)) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        TuningPickerScreen(
            state = state,
            onNavigateBack = onNavigateBack,
            onNavigateToAccount = onNavigateToAccount,
            onShowInstrument = viewModel::showInstrument,
            onShowInstrumentList = viewModel::showInstrumentList,
            onSelectTuning = {
                viewModel.selectTuning(it)
                onNavigateBack()
            },
            onSaveCustomTuning = {
                viewModel.saveCustomTuning(it)
                onNavigateBack()
            },
            onDeleteCustomTuning = viewModel::deleteCustomTuning,
            onToggleFavorite = viewModel::toggleFavorite,
            onUserMessageShown = viewModel::onUserMessageShown,
            onUserMessageAction = viewModel::onUserMessageAction,
        )
    }
}

/** The display name of a tuning: its custom name, or its built-in name (empty if it has neither) */
@Composable
fun tuningName(tuning: Tuning): String = tuning.customName ?: tuning.name?.let { stringResource(it.nameRes) }.orEmpty()

/** The tuning's notes, e.g. "E A D G B E" */
fun tuningNotes(tuning: Tuning, useFlats: Boolean, notation: ChordNotation = ChordNotation.English): String = tuning.strings.joinToString(" ") { Note.name(it, useFlats, notation) }

/** The headings the list of instruments is grouped under */
private enum class InstrumentGroup(@param:StringRes val nameRes: Int) {
    Guitars(R.string.tuner_group_guitars),
    Basses(R.string.tuner_group_basses),
    Folk(R.string.tuner_group_folk),
    Orchestral(R.string.tuner_group_orchestral),
}

/** The heading this instrument is listed under */
private val TunerInstrument.group: InstrumentGroup
    get() = when (this) {
        TunerInstrument.Guitar, TunerInstrument.BaritoneGuitar, TunerInstrument.Guitar7, TunerInstrument.Guitar12 -> InstrumentGroup.Guitars
        TunerInstrument.Bass, TunerInstrument.Bass5 -> InstrumentGroup.Basses
        TunerInstrument.Ukulele, TunerInstrument.Banjo, TunerInstrument.TenorBanjo, TunerInstrument.Mandolin -> InstrumentGroup.Folk
        TunerInstrument.Violin, TunerInstrument.Viola, TunerInstrument.Cello -> InstrumentGroup.Orchestral
    }

/** Guitars (6-string, baritone, then by string count), then the rest in the order they're declared */
private val instrumentOrder: List<TunerInstrument> = listOf(TunerInstrument.Guitar, TunerInstrument.BaritoneGuitar, TunerInstrument.Guitar7, TunerInstrument.Guitar12) +
    TunerInstrument.entries.filter { it.group != InstrumentGroup.Guitars }

/** Below this width the instruments and tunings are separate pages; at or above it they're side by side */
private val TWO_PANE_MIN_WIDTH = 600.dp

/**
 * Picks the tuner's instrument and tuning: a list of instruments, then the chosen instrument's tunings (side by
 * side on wide screens). Without Pro, Pro options show a lock, and say they need Pro when tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuningPickerScreen(
    state: TuningPickerUiState,
    onNavigateBack: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onShowInstrument: (TunerInstrument) -> Unit,
    onShowInstrumentList: () -> Unit,
    onSelectTuning: (Tuning) -> Unit,
    onSaveCustomTuning: (Tuning) -> Unit,
    onDeleteCustomTuning: (Tuning) -> Unit,
    onToggleFavorite: (Tuning) -> Unit,
    onUserMessageShown: () -> Unit = {},
    onUserMessageAction: (UserMessage.Action) -> Unit = {},
) {
    // saved across rotation: the instrument the editor is open for, and the id of the tuning being edited
    var editorInstrument by rememberSaveable { mutableStateOf<TunerInstrument?>(null) }
    var editingTuningId by rememberSaveable { mutableStateOf<String?>(null) }
    // the message about the Pro option just tapped without Pro
    var proNeeded by rememberSaveable { mutableStateOf<ProFeature?>(null) }
    var onUnlocked by remember { mutableStateOf<() -> Unit>({}) }
    proNeeded?.let { ProNeededPrompt(feature = it, onGetPro = onNavigateToAccount, onDismiss = { proNeeded = null }, onUnlocked = { onUnlocked() }) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val twoPane = maxWidth >= TWO_PANE_MIN_WIDTH
        val shownInstrument = state.instrument
        // the instrument whose tunings fill the screen, when they're a page of their own
        val tuningsPage = shownInstrument?.takeIf { !twoPane }
        val onTunings = tuningsPage != null

        BackHandler(enabled = onTunings, onBack = onShowInstrumentList)

        val tunings = @Composable { instrument: TunerInstrument, modifier: Modifier ->
            TuningList(
                instrument = instrument,
                state = state,
                onSelectTuning = {
                    if (it.isAvailable(state.isPlus)) {
                        onSelectTuning(it)
                    } else {
                        onUnlocked = { onSelectTuning(it) }
                        proNeeded = ProFeature.TunerTuning
                    }
                },
                onCreateCustom = {
                    val create = { editingTuningId = null; editorInstrument = instrument }
                    if (state.isPlus) {
                        create()
                    } else {
                        onUnlocked = create
                        proNeeded = ProFeature.CustomTuning
                    }
                },
                onEditCustom = { editingTuningId = it.id; editorInstrument = it.instrument },
                onDeleteCustom = onDeleteCustomTuning,
                onToggleFavorite = onToggleFavorite,
                modifier = modifier
            )
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(stringResource(tuningsPage?.nameRes ?: R.string.tuner_action_choose_tuning))
                    },
                    navigationIcon = { BackButton(onClick = if (onTunings) onShowInstrumentList else onNavigateBack) }
                )
            },
            contentWindowInsets = WindowInsets(0)
        ) { padding ->
            // the lists draw under the bottom navigation bar, but not under a side one or a cutout
            val contentModifier = Modifier
                .padding(padding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            when {
                twoPane -> {
                    val detailInstrument = shownInstrument ?: state.selected.instrument
                    Row(modifier = contentModifier.fillMaxSize()) {
                        InstrumentList(
                            state = state,
                            highlighted = detailInstrument,
                            showChevrons = false,
                            onShowInstrument = onShowInstrument,
                            modifier = Modifier.weight(2f).fillMaxHeight()
                        )
                        VerticalDivider()
                        tunings(detailInstrument, Modifier.weight(3f).fillMaxHeight())
                    }
                }
                tuningsPage != null -> tunings(tuningsPage, contentModifier.fillMaxSize())
                else -> InstrumentList(
                    state = state,
                    highlighted = null,
                    showChevrons = true,
                    onShowInstrument = onShowInstrument,
                    modifier = contentModifier.fillMaxSize()
                )
            }
        }

        UserMessageSnackbarHost(message = state.userMessage, onMessageShown = onUserMessageShown, onAction = onUserMessageAction)
    }

    val editingTuning = editingTuningId?.let { id -> state.customTunings.firstOrNull { it.id == id } }
    // a tuning that was deleted (or isn't loaded yet) can't be edited, and mustn't open as a new one
    editorInstrument?.takeIf { editingTuningId == null || editingTuning != null }?.let { instrument ->
        CustomTuningEditor(
            existing = editingTuning,
            initialInstrument = instrument,
            useFlats = state.useFlats,
            notation = state.notation,
            onSave = {
                editorInstrument = null
                editingTuningId = null
                onSaveCustomTuning(it)
            },
            onDismiss = {
                editorInstrument = null
                editingTuningId = null
            }
        )
    }
}

/**
 * Every instrument, grouped under headings, with the tuner's current one showing its tuning. [highlighted] is the
 * instrument whose tunings are shown beside the list, if any; [showChevrons] marks rows as opening another page.
 */
@Composable
private fun InstrumentList(
    state: TuningPickerUiState,
    highlighted: TunerInstrument?,
    showChevrons: Boolean,
    onShowInstrument: (TunerInstrument) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier) {
        InstrumentGroup.entries.forEach { group ->
            // Pro instruments are left out without Pro in this edition
            val instruments = instrumentOrder.filter { it.group == group && state.shows(it) }
            if (instruments.isEmpty()) return@forEach
            item(key = group.name) { SectionHeading(stringResource(group.nameRes)) }
            items(instruments, key = { it.name }) { instrument ->
                val isCurrent = instrument == state.selected.instrument
                val tuningCount = state.tuningCount(instrument)
                ListItem(
                    modifier = Modifier.clickable { onShowInstrument(instrument) },
                    headlineContent = { Text(stringResource(instrument.nameRes)) },
                    supportingContent = {
                        Text(
                            if (isCurrent) {
                                stringResource(R.string.tuner_current_tuning, tuningName(state.selected), tuningNotes(state.selected, state.useFlats, state.notation))
                            } else {
                                pluralStringResource(R.plurals.tuner_tuning_count, tuningCount, tuningCount)
                            },
                            maxLines = 1
                        )
                    },
                    leadingContent = { SelectionIcon(isSelected = isCurrent, isLocked = false) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (instrument.isPlus && !state.isPlus) {
                                Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.tuner_plus_locked), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (showChevrons) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    colors = ListItemDefaults.colors(
                        containerColor = if (instrument == highlighted) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                    )
                )
            }
        }
        bottomInsetSpacer()
    }
}

/** The built-in and custom tunings for [instrument], and a button to create a custom one */
@Composable
private fun TuningList(
    instrument: TunerInstrument,
    state: TuningPickerUiState,
    onSelectTuning: (Tuning) -> Unit,
    onCreateCustom: () -> Unit,
    onEditCustom: (Tuning) -> Unit,
    onDeleteCustom: (Tuning) -> Unit,
    onToggleFavorite: (Tuning) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier) {
        items(state.presetsFor(instrument), key = { it.id }) { tuning ->
            TuningRow(
                tuning = tuning,
                isSelected = tuning.id == state.selected.id,
                isLocked = !tuning.isAvailable(state.isPlus),
                useFlats = state.useFlats,
                notation = state.notation,
                onClick = { onSelectTuning(tuning) },
                trailing = { FavoriteStar(tuning, state, onToggleFavorite) }
            )
        }

        // custom tunings are a Pro feature, left out without Pro in this edition
        if (!state.showCustomTunings) {
            bottomInsetSpacer()
            return@LazyColumn
        }
        item(key = "custom_heading") {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SectionHeading(stringResource(R.string.tuner_custom_tunings))
        }
        items(state.customTuningsFor(instrument), key = { it.id }) { tuning ->
            TuningRow(
                tuning = tuning,
                isSelected = tuning.id == state.selected.id,
                isLocked = !state.isPlus,
                useFlats = state.useFlats,
                notation = state.notation,
                onClick = { onSelectTuning(tuning) },
                trailing = {
                    Row {
                        FavoriteStar(tuning, state, onToggleFavorite)
                        if (state.isPlus) {
                            IconButton(onClick = { onEditCustom(tuning) }) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.tuner_action_edit_custom))
                            }
                        }
                        IconButton(onClick = { onDeleteCustom(tuning) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.generic_action_delete))
                        }
                    }
                }
            )
        }
        item(key = "create_custom") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onCreateCustom) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.tuner_action_create_custom))
                }
                if (!state.isPlus) {
                    Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.tuner_plus_locked), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        bottomInsetSpacer()
    }
}

/** The star that has the tuner offer [tuning]; nothing for a tuning that can't be used without Pro */
@Composable
private fun FavoriteStar(tuning: Tuning, state: TuningPickerUiState, onToggle: (Tuning) -> Unit) {
    if (!state.canFavorite(tuning)) return
    val isFavorite = tuning.id in state.favoriteIds
    IconToggleButton(checked = isFavorite, onCheckedChange = { onToggle(tuning) }) {
        Icon(if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = stringResource(R.string.tuner_action_favorite))
    }
}

/** Adds space at the end of the list for the navigation bar */
private fun LazyListScope.bottomInsetSpacer() {
    item(key = "bottom_inset") {
        Spacer(Modifier.padding(PaddingValues(bottom = 16.dp)).windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

/** A heading in the instrument or tuning list */
@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

/** A check if [isSelected], else a lock if [isLocked], else a blank space of the same size */
@Composable
private fun SelectionIcon(isSelected: Boolean, isLocked: Boolean) {
    when {
        isSelected -> Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        isLocked -> Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.tuner_plus_locked), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> Spacer(Modifier.size(24.dp))
    }
}

/** A tuning's name and notes, with a check if selected or a lock if locked, and optional [trailing] buttons */
@Composable
private fun TuningRow(
    tuning: Tuning,
    isSelected: Boolean,
    isLocked: Boolean,
    useFlats: Boolean,
    notation: ChordNotation = ChordNotation.English,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(tuningName(tuning)) },
        supportingContent = { Text(tuningNotes(tuning, useFlats, notation)) },
        leadingContent = { SelectionIcon(isSelected = isSelected, isLocked = isLocked) },
        trailingContent = trailing,
    )
}

/** A picker state with a Guitar tuning selected, a favorite and one custom tuning, for the previews */
private val previewState = TuningPickerUiState(
    selected = TuningPresets.forInstrument(TunerInstrument.Guitar)[1],
    customTunings = listOf(Tuning("custom_1", TunerInstrument.Guitar, listOf(40, 45, 50, 55, 59, 62), isPlus = true, customName = "Double drop D")),
    favoriteIds = setOf(TuningPresets.GUITAR_STANDARD.id),
)

/** [TuningPickerScreen] with [state], for the previews */
@Composable
private fun TuningPickerForPreview(state: TuningPickerUiState) {
    AppTheme {
        TuningPickerScreen(
            state = state,
            onNavigateBack = {},
            onNavigateToAccount = {},
            onShowInstrument = {},
            onShowInstrumentList = {},
            onSelectTuning = {},
            onSaveCustomTuning = {},
            onDeleteCustomTuning = {},
            onToggleFavorite = {},
        )
    }
}

/** Preview of the list of instruments */
@Preview
@Composable
private fun TuningPickerInstrumentsPreview() = TuningPickerForPreview(previewState)

/** Preview of Guitar's tunings */
@Preview
@Composable
private fun TuningPickerTuningsPreview() = TuningPickerForPreview(previewState.copy(instrument = TunerInstrument.Guitar))

/** Preview of the instruments and tunings side by side, in the dark theme */
@Preview(widthDp = 800, heightDp = 400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TuningPickerTwoPanePreview() = TuningPickerForPreview(previewState.copy(instrument = TunerInstrument.Guitar))
