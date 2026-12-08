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
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.ui.common.ProBadge
import com.gbros.tabslite.ui.common.NotificationAccessDialog
import com.gbros.tabslite.ui.theme.AppTheme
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
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            AutoscrollButtonOpacitySetting(
                opacity = state.autoscrollButtonOpacity,
                onOpacityChange = onAutoscrollButtonOpacityChange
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
 * without Pro the dropdown is replaced by a button to get Pro.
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
        if (!isPlus) {
            TextButton(onClick = onNavigateToAccount) {
                Text(text = stringResource(id = R.string.plus_action_get))
            }
        } else {
            var expanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded },
                modifier = Modifier.padding(top = 8.dp)
            ) {
                TextField(
                    value = stringResource(id = mode.labelResId()),
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    colors = ExposedDropdownMenuDefaults.textFieldColors(),
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    PageTurnerMode.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(id = option.labelResId())) },
                            onClick = {
                                onModeChange(option)
                                expanded = false
                            }
                        )
                    }
                }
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
 * A Tabs Lite Pro setting: without Pro it shows as off and locked, and tapping it opens the Pro
 * account screen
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

@Composable
private fun AutoscrollButtonOpacitySetting(opacity: Float, onOpacityChange: (Float) -> Unit) {
    // follow the finger while dragging, and only save once it's let go
    var draggedOpacity by remember { mutableStateOf<Float?>(null) }
    val shownOpacity = draggedOpacity ?: opacity
    val percent = (shownOpacity * 100).roundToInt()

    Column(modifier = Modifier.widthIn(max = 600.dp)) {
        Text(text = stringResource(id = R.string.autoscroll_button_opacity_title), style = MaterialTheme.typography.titleMedium)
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
        )
    }
}

@Composable @Preview
private fun AdvancedSettingsScreenWithProPreview() {
    AppTheme {
        AdvancedSettingsScreen(
            state = AdvancedSettingsUiState(autoscrollButtonOpacity = 0.5f, autoscrollHideSystemBars = true, isPlus = true, suggestNowPlaying = true, nowPlayingAccess = true),
            onNavigateBack = {},
            onAutoscrollButtonOpacityChange = {},
            onAutoscrollHideSystemBarsChange = {},
            onPageTurnerModeChange = {},
            onNavigateToAccount = {},
            onSuggestNowPlayingChange = {},
        )
    }
}
