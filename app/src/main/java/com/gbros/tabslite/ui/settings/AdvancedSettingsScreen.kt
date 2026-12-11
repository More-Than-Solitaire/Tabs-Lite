package com.gbros.tabslite.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.TabColumns
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.ui.common.ProBadge
import com.gbros.tabslite.ui.common.labelResId
import com.gbros.tabslite.ui.common.NotificationAccessDialog
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.COPYRIGHT_POLICY_URL
import com.gbros.tabslite.utilities.openWebPage
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * The advanced settings screen
 */
@Serializable
data object AdvancedSettingsRoute

fun NavController.navigateToAdvancedSettings() {
    navigate(AdvancedSettingsRoute)
}

fun NavGraphBuilder.advancedSettingsScreen(onNavigateBack: () -> Unit, onNavigateToAccount: () -> Unit) {
    composable<AdvancedSettingsRoute> {
        val appContainer = LocalContext.current.appContainer
        val viewModel = viewModel { AdvancedSettingsViewModel(appContainer.settings, appContainer.account, appContainer.nowPlaying) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        // notification access is given in the system settings, so check again on coming back
        LifecycleResumeEffect(Unit) {
            viewModel.refreshNowPlayingAccess()
            onPauseOrDispose { }
        }

        AdvancedSettingsScreen(
            state = state,
            onNavigateBack = onNavigateBack,
            onAutoscrollButtonOpacityChange = viewModel::setAutoscrollButtonOpacity,
            onAutoscrollHideSystemBarsChange = viewModel::setAutoscrollHideSystemBars,
            onPageTurnerModeChange = viewModel::setPageTurnerMode,
            onNavigateToAccount = onNavigateToAccount,
            onSuggestNowPlayingChange = viewModel::setSuggestNowPlaying,
            onChordNotationChange = viewModel::setChordNotation,
            onTabColumnsChange = viewModel::setTabColumns,
        )
    }
}

/**
 * Settings most people won't need to change
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedSettingsScreen(
    state: AdvancedSettingsUiState,
    onNavigateBack: () -> Unit,
    onAutoscrollButtonOpacityChange: (Float) -> Unit,
    onAutoscrollHideSystemBarsChange: (Boolean) -> Unit,
    onPageTurnerModeChange: (PageTurnerMode) -> Unit,
    onNavigateToAccount: () -> Unit,
    onSuggestNowPlayingChange: (Boolean) -> Unit,
    onChordNotationChange: (ChordNotation) -> Unit,
    onTabColumnsChange: (TabColumns) -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(text = stringResource(id = R.string.advanced_settings_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(id = R.string.generic_action_back))
                }
            }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars)
                // in the middle of a tablet's screen, still scrolling with a drag anywhere across it
                .readableWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Pro settings, left out without Pro in this edition
            if (state.showProSettings) {
                AutoscrollButtonOpacitySetting(
                    opacity = state.autoscrollButtonOpacity,
                    isPlus = state.isPlus,
                    onOpacityChange = onAutoscrollButtonOpacityChange,
                    onNavigateToAccount = onNavigateToAccount,
                )
                AutoscrollHideSystemBarsSetting(
                    hide = state.autoscrollHideSystemBars,
                    isPlus = state.isPlus,
                    onHideChange = onAutoscrollHideSystemBarsChange,
                    onNavigateToAccount = onNavigateToAccount,
                    modifier = Modifier.padding(top = 24.dp)
                )
                PageTurnerSetting(
                    mode = state.pageTurnerMode,
                    isPlus = state.isPlus,
                    onModeChange = onPageTurnerModeChange,
                    onNavigateToAccount = onNavigateToAccount,
                    modifier = Modifier.padding(top = 24.dp)
                )
                SuggestNowPlayingSetting(
                    enabled = state.suggestNowPlaying,
                    hasAccess = state.nowPlayingAccess,
                    isPlus = state.isPlus,
                    onEnabledChange = onSuggestNowPlayingChange,
                    onNavigateToAccount = onNavigateToAccount,
                    modifier = Modifier.padding(top = 24.dp)
                )
            }
            ChordNotationSetting(
                notation = state.chordNotation,
                onNotationChange = onChordNotationChange,
                // the first setting without the Pro ones
                modifier = Modifier.padding(top = if (state.showProSettings) 24.dp else 0.dp)
            )
            // phones always show one column, so only tablets have the choice
            if (LocalConfiguration.current.smallestScreenWidthDp >= TabColumns.MIN_TWO_COLUMN_WIDTH_DP) {
                TabColumnsSetting(
                    columns = state.tabColumns,
                    onColumnsChange = onTabColumnsChange,
                    modifier = Modifier.padding(top = 24.dp)
                )
            }
            CopyrightPolicyLink(modifier = Modifier.padding(top = 24.dp))
        }
    }
}

/**
 * Opens the website's copyright policy, which says how to send a DMCA notice
 */
@Composable
private fun CopyrightPolicyLink(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .clickable(role = Role.Button) { context.openWebPage(COPYRIGHT_POLICY_URL) }
            .padding(vertical = 8.dp)
    ) {
        Text(text = stringResource(id = R.string.advanced_settings_copyright), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(id = R.string.advanced_settings_copyright_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

/**
 * How chord and note names are shown: English (B), German (H), or Do Re Mi
 */
@Composable
private fun ChordNotationSetting(
    notation: ChordNotation,
    onNotationChange: (ChordNotation) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.widthIn(max = 600.dp).selectableGroup()) {
        Text(text = stringResource(id = R.string.chord_notation_title), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(id = R.string.chord_notation_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        ChordNotation.entries.forEach { option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = option == notation, role = Role.RadioButton, onClick = { onNotationChange(option) })
                    .padding(vertical = 4.dp)
            ) {
                // the whole row selects it, so the button itself takes no clicks
                RadioButton(selected = option == notation, onClick = null, modifier = Modifier.padding(end = 16.dp))
                Text(text = stringResource(id = option.labelResId()), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/**
 * How many columns tabs are shown in on a wide screen: Auto (two in landscape), one or two
 */
@Composable
private fun TabColumnsSetting(
    columns: TabColumns,
    onColumnsChange: (TabColumns) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.widthIn(max = 600.dp).selectableGroup()) {
        Text(text = stringResource(id = R.string.tab_columns_title), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(id = R.string.tab_columns_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        TabColumns.entries.forEach { option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = option == columns, role = Role.RadioButton, onClick = { onColumnsChange(option) })
                    .padding(vertical = 4.dp)
            ) {
                // the whole row selects it, so the button itself takes no clicks
                RadioButton(selected = option == columns, onClick = null, modifier = Modifier.padding(end = 16.dp))
                Text(
                    text = stringResource(
                        id = when (option) {
                            TabColumns.Auto -> R.string.tab_columns_selection_auto
                            TabColumns.One -> R.string.tab_columns_selection_one
                            TabColumns.Two -> R.string.tab_columns_selection_two
                        }
                    ),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}

/**
 * Whether the search bar suggests the song another app is playing, which needs notification access:
 * without it, it's off, and turning it on first explains why, then sends the user to the system
 * settings to give it. A Tabs Lite Pro setting: without Pro it shows as off and locked, and tapping
 * it opens the Pro account screen.
 */
@Composable
private fun SuggestNowPlayingSetting(
    enabled: Boolean,
    hasAccess: Boolean,
    isPlus: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onNavigateToAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var askForAccess by remember { mutableStateOf(false) }
    if (askForAccess) {
        NotificationAccessDialog(
            onContinue = {
                askForAccess = false
                onEnabledChange(true)
            },
            onDismiss = { askForAccess = false },
        )
    }
    val onToggle = { turnOn: Boolean -> if (turnOn && !hasAccess) askForAccess = true else onEnabledChange(turnOn) }

    Column(modifier = modifier.widthIn(max = 600.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isPlus) {
                        Modifier.toggleable(value = enabled, role = Role.Switch, onValueChange = onToggle)
                    } else {
                        Modifier.clickable(onClick = onNavigateToAccount)
                    }
                )
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(id = R.string.now_playing_setting_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    ProBadge(isPlus = isPlus)
                }
                Text(
                    text = stringResource(id = R.string.now_playing_setting_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            // the whole row toggles it, so the switch itself takes no clicks
            Switch(checked = enabled && isPlus, onCheckedChange = null, enabled = isPlus)
        }
        if (!isPlus) {
            TextButton(onClick = onNavigateToAccount) {
                Text(text = stringResource(id = R.string.plus_action_get))
            }
        }
    }
}

/**
 * What a Bluetooth page turner or foot pedal press does on the tab screen. A Tabs Lite Pro setting:
 * without Pro the dropdown shows Off, its other modes are marked Pro and disabled, and a button
 * gets Pro.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageTurnerSetting(
    mode: PageTurnerMode,
    isPlus: Boolean,
    onModeChange: (PageTurnerMode) -> Unit,
    onNavigateToAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.widthIn(max = 600.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(id = R.string.page_turner_selection_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f, fill = false)
            )
            ProBadge(isPlus = isPlus)
        }
        Text(
            text = stringResource(id = R.string.page_turner_setting_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        // without Pro the dropdown shows Off, and opens to show the modes, marked Pro and disabled
        var expanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.padding(top = 8.dp)
        ) {
            TextField(
                value = stringResource(id = (if (isPlus) mode else PageTurnerMode.Off).labelResId()),
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                colors = ExposedDropdownMenuDefaults.textFieldColors(),
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                PageTurnerMode.entries.forEach { option ->
                    // Off is what free accounts have, so only the other modes need Pro
                    val locked = !isPlus && option != PageTurnerMode.Off
                    DropdownMenuItem(
                        text = { Text(stringResource(id = option.labelResId())) },
                        onClick = {
                            onModeChange(option)
                            expanded = false
                        },
                        enabled = !locked,
                        trailingIcon = if (locked) {
                            { ProBadge(isPlus = false) }
                        } else null
                    )
                }
            }
        }
        if (!isPlus) {
            TextButton(onClick = onNavigateToAccount) {
                Text(text = stringResource(id = R.string.plus_action_get))
            }
        }
    }
}

/**
 * The string resource that names this page turner mode in the settings dropdown
 */
private fun PageTurnerMode.labelResId(): Int = when (this) {
    PageTurnerMode.Off -> R.string.page_turner_selection_off
    PageTurnerMode.Autoscroll -> R.string.page_turner_selection_autoscroll
    PageTurnerMode.PageDown -> R.string.page_turner_selection_page
    PageTurnerMode.LineDown -> R.string.page_turner_selection_line
}

/**
 * Hide the status and navigation bars while autoscroll runs. A Tabs Lite Pro setting: without Pro
 * it shows as off and locked, and tapping it opens the Pro account screen.
 */
@Composable
private fun AutoscrollHideSystemBarsSetting(
    hide: Boolean,
    isPlus: Boolean,
    onHideChange: (Boolean) -> Unit,
    onNavigateToAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.widthIn(max = 600.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isPlus) {
                        Modifier.toggleable(value = hide, role = Role.Switch, onValueChange = onHideChange)
                    } else {
                        Modifier.clickable(onClick = onNavigateToAccount)
                    }
                )
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(id = R.string.autoscroll_hide_system_bars_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    ProBadge(isPlus = isPlus)
                }
                Text(
                    text = stringResource(id = R.string.autoscroll_hide_system_bars_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            // the whole row toggles it, so the switch itself takes no clicks
            Switch(checked = hide && isPlus, onCheckedChange = null, enabled = isPlus)
        }
        if (!isPlus) {
            TextButton(onClick = onNavigateToAccount) {
                Text(text = stringResource(id = R.string.plus_action_get))
            }
        }
    }
}

/**
 * How opaque the autoscroll button is while autoscroll runs. A Tabs Lite Pro setting: without Pro
 * the slider is disabled at the default opacity, and a button gets Pro.
 */
@Composable
private fun AutoscrollButtonOpacitySetting(
    opacity: Float,
    isPlus: Boolean,
    onOpacityChange: (Float) -> Unit,
    onNavigateToAccount: () -> Unit,
) {
    // follow the finger while dragging, and only save once it's let go
    var draggedOpacity by remember { mutableStateOf<Float?>(null) }
    val shownOpacity = draggedOpacity ?: opacity
    val percent = (shownOpacity * 100).roundToInt()

    Column(modifier = Modifier.widthIn(max = 600.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(id = R.string.autoscroll_button_opacity_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f, fill = false)
            )
            ProBadge(isPlus = isPlus)
        }
        Text(
            text = stringResource(id = R.string.autoscroll_button_opacity_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Slider(
                value = shownOpacity,
                onValueChange = { draggedOpacity = (it * 100).roundToInt() / 100f },
                onValueChangeFinished = {
                    draggedOpacity?.let(onOpacityChange)
                    draggedOpacity = null
                },
                valueRange = 0f..1f,
                enabled = isPlus,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(id = R.string.autoscroll_button_opacity_percent, percent),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.widthIn(min = 48.dp)
            )
            // what the button will look like; the padding leaves room in the faded layer for its shadow
            Box(
                modifier = Modifier
                    .alpha(shownOpacity)
                    .padding(8.dp)
                    .clearAndSetSemantics { }
            ) {
                FloatingActionButton(onClick = {}) {
                    Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_pause), contentDescription = null)
                }
            }
        }
        if (!isPlus) {
            TextButton(onClick = onNavigateToAccount) {
                Text(text = stringResource(id = R.string.plus_action_get))
            }
        }
    }
}

@Composable @Preview
private fun AdvancedSettingsScreenPreview() {
    AppTheme {
        AdvancedSettingsScreen(
            state = AdvancedSettingsUiState(autoscrollButtonOpacity = 0.5f),
            onNavigateBack = {},
            onAutoscrollButtonOpacityChange = {},
            onAutoscrollHideSystemBarsChange = {},
            onPageTurnerModeChange = {},
            onNavigateToAccount = {},
            onSuggestNowPlayingChange = {},
            onChordNotationChange = {},
        )
    }
}

@Composable @Preview
private fun AdvancedSettingsScreenWithProPreview() {
    AppTheme {
        AdvancedSettingsScreen(
            state = AdvancedSettingsUiState(autoscrollButtonOpacity = 0.5f, autoscrollHideSystemBars = true, isPlus = true, suggestNowPlaying = true, nowPlayingAccess = true, chordNotation = ChordNotation.German),
            onNavigateBack = {},
            onAutoscrollButtonOpacityChange = {},
            onAutoscrollHideSystemBarsChange = {},
            onPageTurnerModeChange = {},
            onNavigateToAccount = {},
            onSuggestNowPlayingChange = {},
            onChordNotationChange = {},
        )
    }
}
