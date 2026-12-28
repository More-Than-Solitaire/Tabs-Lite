package com.gbros.tabslite.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.ui.common.ProBadge
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.labelResId
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AppLinks
import com.gbros.tabslite.utilities.tvFieldKeys
import com.gbros.tabslite.utilities.hasMicrophone
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.openWebPage
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** The advanced settings screen */
@Serializable
data object AdvancedSettingsRoute

/** Opens the advanced settings screen */
fun NavController.navigateToAdvancedSettings() {
    navigate(AdvancedSettingsRoute)
}

/** Registers the advanced settings screen */
fun NavGraphBuilder.advancedSettingsScreen(onNavigateBack: () -> Unit, onNavigateToAccount: () -> Unit, onNavigateToSignIn: () -> Unit) {
    composable<AdvancedSettingsRoute> {
        val appContainer = LocalContext.current.appContainer
        val viewModel = viewModel { AdvancedSettingsViewModel(appContainer.settings, appContainer.account, appContainer.playHistory) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        val context = LocalContext.current
        AdvancedSettingsScreen(
            state = state,
            hasMicrophone = remember(context) { context.hasMicrophone() },
            onNavigateBack = onNavigateBack,
            onAppThemeChange = viewModel::setAppTheme,
            onAutoscrollModeChange = viewModel::setAutoscrollMode,
            onAutoscrollButtonOpacityChange = viewModel::setAutoscrollButtonOpacity,
            onImmersiveModeChange = viewModel::setImmersiveMode,
            onVolumeKeysSetSpeedChange = viewModel::setVolumeKeysSetSpeed,
            onPageTurnerModeChange = viewModel::setPageTurnerMode,
            onNavigateToAccount = onNavigateToAccount,
            onNavigateToSignIn = onNavigateToSignIn,
            onChordNotationChange = viewModel::setChordNotation,
            onAdminModeChange = viewModel::setAdminMode,
            onKeepPlayHistoryChange = viewModel::setKeepPlayHistory,
            onClearPlayHistory = viewModel::clearPlayHistory,
        )
    }
}

/** Settings most people won't need to change */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedSettingsScreen(
    state: AdvancedSettingsUiState,
    /** Whether the device has a microphone, which Smart Scroll needs (it's hidden without one) */
    hasMicrophone: Boolean,
    onNavigateBack: () -> Unit,
    onAppThemeChange: (ThemeSelection) -> Unit,
    onAutoscrollModeChange: (AutoscrollMode) -> Unit,
    onAutoscrollButtonOpacityChange: (Float) -> Unit,
    onImmersiveModeChange: (Boolean) -> Unit,
    onVolumeKeysSetSpeedChange: (Boolean) -> Unit,
    onPageTurnerModeChange: (PageTurnerMode) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSignIn: () -> Unit,
    onChordNotationChange: (ChordNotation) -> Unit,
    onAdminModeChange: (Boolean) -> Unit,
    onKeepPlayHistoryChange: (Boolean) -> Unit,
    onClearPlayHistory: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(text = stringResource(id = R.string.advanced_settings_title)) },
            navigationIcon = { BackButton(onClick = onNavigateBack) }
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
            ThemeSetting(theme = state.appTheme, onThemeChange = onAppThemeChange)
            if (hasMicrophone && state.showSmartScroll) {
                SmartScrollSetting(
                    mode = state.autoscrollMode,
                    signedIn = state.signedIn,
                    onModeChange = onAutoscrollModeChange,
                    onNavigateToSignIn = onNavigateToSignIn,
                    modifier = Modifier.padding(top = 24.dp)
                )
            }
            // a TV's volume keys are for its sound
            if (!LocalIsTv.current) {
                SwitchSetting(
                    title = stringResource(id = R.string.volume_keys_speed_title),
                    description = stringResource(id = R.string.volume_keys_speed_description),
                    checked = state.volumeKeysSetSpeed,
                    onCheckedChange = onVolumeKeysSetSpeedChange,
                    modifier = Modifier.padding(top = 24.dp)
                )
            }
            // Pro settings, left out without Pro in this edition
            if (state.showProSettings) {
                AutoscrollButtonOpacitySetting(
                    opacity = state.autoscrollButtonOpacity,
                    isPro = state.isPlus,
                    onOpacityChange = onAutoscrollButtonOpacityChange,
                    onNavigateToAccount = onNavigateToAccount,
                    modifier = Modifier.padding(top = 24.dp)
                )
                ProSwitchSetting(
                    title = stringResource(id = R.string.immersive_mode_title),
                    description = stringResource(id = R.string.immersive_mode_description),
                    checked = state.immersiveMode,
                    isPro = state.isPlus,
                    onCheckedChange = onImmersiveModeChange,
                    onNavigateToAccount = onNavigateToAccount,
                    modifier = Modifier.padding(top = 24.dp)
                )
                PageTurnerSetting(
                    mode = state.pageTurnerMode,
                    isPro = state.isPlus,
                    onModeChange = onPageTurnerModeChange,
                    onNavigateToAccount = onNavigateToAccount,
                    modifier = Modifier.padding(top = 24.dp)
                )
            }
            ChordNotationSetting(
                notation = state.chordNotation,
                onNotationChange = onChordNotationChange,
                modifier = Modifier.padding(top = 24.dp)
            )
            PlayHistorySetting(
                keepHistory = state.keepPlayHistory,
                hasHistory = state.hasPlayHistory,
                onKeepHistoryChange = onKeepPlayHistoryChange,
                onClear = onClearPlayHistory,
                modifier = Modifier.padding(top = 24.dp)
            )
            if (state.showAdminMode) {
                // whether an admin's account does what only admins can
                SwitchSetting(
                    title = stringResource(id = R.string.admin_mode_title),
                    description = stringResource(id = R.string.admin_mode_description),
                    checked = state.adminMode,
                    onCheckedChange = onAdminModeChange,
                    modifier = Modifier.padding(top = 24.dp)
                )
            }
            CopyrightPolicyLink(modifier = Modifier.padding(top = 24.dp))
        }
    }
}

/** A setting's choice, with a menu of its [options]; those that are [isLocked] need Pro, so they're marked and can't be picked */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SettingDropdown(
    selected: T,
    options: List<T>,
    labelResId: (T) -> Int,
    onSelected: (T) -> Unit,
    isLocked: (T) -> Boolean = { false },
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.padding(top = 8.dp)
    ) {
        TextField(
            value = stringResource(id = labelResId(selected)),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = ExposedDropdownMenuDefaults.textFieldColors(),
            modifier = Modifier.tvFieldKeys { expanded = true }.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                val locked = isLocked(option)
                DropdownMenuItem(
                    text = { Text(stringResource(id = labelResId(option))) },
                    onClick = {
                        onSelected(option)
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
}

/** Whether the app is light or dark, or follows the device */
@Composable
private fun ThemeSetting(
    theme: ThemeSelection,
    onThemeChange: (ThemeSelection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(text = stringResource(id = R.string.theme_selection_title), style = MaterialTheme.typography.titleMedium)
        SettingDropdown(
            selected = theme,
            options = listOf(ThemeSelection.System, ThemeSelection.ForceLight, ThemeSelection.ForceDark),
            labelResId = ThemeSelection::labelResId,
            onSelected = onThemeChange,
        )
    }
}

/** The string resource that names this theme in the settings dropdown */
private fun ThemeSelection.labelResId(): Int = when (this) {
    ThemeSelection.System -> R.string.theme_selection_system
    ThemeSelection.ForceLight -> R.string.theme_selection_light
    ThemeSelection.ForceDark -> R.string.theme_selection_dark
}

/**
 * Smart Scroll: autoscroll follows the chords being played. A beta that needs an account, so it's locked with a sign-in button
 * while [signedIn] is false.
 */
@Composable
private fun SmartScrollSetting(
    mode: AutoscrollMode,
    signedIn: Boolean,
    onModeChange: (AutoscrollMode) -> Unit,
    onNavigateToSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val smartScroll = mode == AutoscrollMode.FollowChords
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = smartScroll,
                    enabled = signedIn,
                    role = Role.Switch,
                    onValueChange = { on -> onModeChange(if (on) AutoscrollMode.FollowChords else AutoscrollMode.Timed) }
                )
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(id = R.string.smart_scroll_title), style = MaterialTheme.typography.titleMedium)
                    BetaBadge()
                }
                Text(
                    text = stringResource(id = R.string.smart_scroll_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            // the whole row toggles it, so the switch itself takes no clicks
            Switch(checked = smartScroll, onCheckedChange = null, enabled = signedIn)
        }
        if (!signedIn) {
            TextButton(onClick = onNavigateToSignIn, modifier = Modifier.padding(top = 4.dp)) {
                Text(text = stringResource(id = R.string.smart_scroll_sign_in))
            }
        }
    }
}

/** A setting that's on or off, with [description] under its title; see [ProSwitchSetting] for one that needs Pro */
@Composable
private fun SwitchSetting(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        // the whole row toggles it, so the switch itself takes no clicks
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Whether the tabs opened and played are remembered, and a button that forgets them. Turning it off asks whether to forget them too. */
@Composable
private fun PlayHistorySetting(
    keepHistory: Boolean,
    hasHistory: Boolean,
    onKeepHistoryChange: (Boolean) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var askToClear by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier) {
        SwitchSetting(
            title = stringResource(id = R.string.play_history_title),
            description = stringResource(id = R.string.play_history_description),
            checked = keepHistory,
            onCheckedChange = { on ->
                onKeepHistoryChange(on)
                if (!on && hasHistory) askToClear = true
            },
        )
        TextButton(onClick = { askToClear = true }, enabled = hasHistory, modifier = Modifier.padding(top = 4.dp)) {
            Text(text = stringResource(id = R.string.play_history_clear))
        }
    }
    if (askToClear) {
        AlertDialog(
            title = { Text(text = stringResource(id = R.string.play_history_clear_confirm_title)) },
            text = { Text(text = stringResource(id = R.string.play_history_clear_confirm_message)) },
            onDismissRequest = { askToClear = false },
            confirmButton = {
                TextButton(onClick = {
                    askToClear = false
                    onClear()
                }) {
                    Text(text = stringResource(id = R.string.generic_action_clear), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { askToClear = false }) { Text(text = stringResource(id = R.string.play_history_keep)) }
            },
        )
    }
}

/** Opens the website's copyright policy, which says how to send a DMCA notice */
@Composable
private fun CopyrightPolicyLink(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { context.openWebPage(AppLinks.COPYRIGHT_POLICY) }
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

/** How chord and note names are shown: English (B), German (H), or Do Re Mi */
@Composable
private fun ChordNotationSetting(
    notation: ChordNotation,
    onNotationChange: (ChordNotation) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.selectableGroup()) {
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
                    .heightIn(min = 48.dp)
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
 * What a Bluetooth page turner or foot pedal press does on the tab screen; a Pro setting, so without Pro
 * the modes that need it are marked Pro and disabled, and a button gets Pro.
 */
@Composable
private fun PageTurnerSetting(
    mode: PageTurnerMode,
    isPro: Boolean,
    onModeChange: (PageTurnerMode) -> Unit,
    onNavigateToAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        ProSettingHeader(
            title = stringResource(id = R.string.page_turner_selection_title),
            description = stringResource(id = R.string.page_turner_setting_description),
            isPro = isPro,
        )
        SettingDropdown(
            selected = mode,
            options = PageTurnerMode.entries,
            labelResId = PageTurnerMode::labelResId,
            onSelected = onModeChange,
            // Off stays open to everyone, since without Pro a press says it's a Pro feature
            isLocked = { !isPro && it.needsPro },
        )
        GetProButton(isPro = isPro, onNavigateToAccount = onNavigateToAccount)
    }
}

/** The string resource that names this page turner mode in the settings dropdown */
private fun PageTurnerMode.labelResId(): Int = when (this) {
    PageTurnerMode.Off -> R.string.page_turner_selection_off
    PageTurnerMode.Autoscroll -> R.string.page_turner_selection_autoscroll
    PageTurnerMode.PageDown -> R.string.page_turner_selection_page
    PageTurnerMode.LineDown -> R.string.page_turner_selection_line
}

/**
 * How opaque the autoscroll button is while autoscroll runs; a Pro setting, so without Pro the slider is
 * disabled at the default opacity, and a button gets Pro.
 */
@Composable
private fun AutoscrollButtonOpacitySetting(
    opacity: Float,
    isPro: Boolean,
    onOpacityChange: (Float) -> Unit,
    onNavigateToAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // follow the finger while dragging, and only save once it's let go; kept until the saved value arrives, or the thumb would jump back
    var draggedOpacity by remember(opacity) { mutableStateOf<Float?>(null) }
    val shownOpacity = draggedOpacity ?: opacity
    val percent = (shownOpacity * 100).roundToInt()
    val name = stringResource(id = R.string.autoscroll_button_opacity_title)

    Column(modifier = modifier) {
        ProSettingHeader(
            title = stringResource(id = R.string.autoscroll_button_opacity_title),
            description = stringResource(id = R.string.autoscroll_button_opacity_description),
            isPro = isPro,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Slider(
                value = shownOpacity,
                onValueChange = { draggedOpacity = (it * 100).roundToInt() / 100f },
                onValueChangeFinished = { draggedOpacity?.let(onOpacityChange) },
                valueRange = 0f..1f,
                enabled = isPro,
                modifier = Modifier.weight(1f).semantics { contentDescription = name }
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
        GetProButton(isPro = isPro, onNavigateToAccount = onNavigateToAccount)
    }
}

/**
 * A Tabs Lite Pro setting that's on or off. Without Pro it shows as off and locked, and tapping it
 * opens the Pro account screen.
 */
@Composable
private fun ProSwitchSetting(
    title: String,
    description: String,
    checked: Boolean,
    isPro: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onNavigateToAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isPro) {
                        Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                    } else {
                        Modifier.clickable(onClick = onNavigateToAccount)
                    }
                )
        ) {
            Column(modifier = Modifier.weight(1f)) {
                ProSettingHeader(title = title, description = description, isPro = isPro)
            }
            // the whole row toggles it, so the switch itself takes no clicks
            Switch(checked = checked && isPro, onCheckedChange = null, enabled = isPro)
        }
        GetProButton(isPro = isPro, onNavigateToAccount = onNavigateToAccount)
    }
}

/**
 * The title of a Tabs Lite Pro setting, marked Pro, over what it does. Emits them into the column
 * it's called from.
 */
@Composable
private fun ProSettingHeader(title: String, description: String, isPro: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f, fill = false)
        )
        ProBadge(isPlus = isPro)
    }
    Text(
        text = description,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
}

/** Opens the Pro account screen, under a setting that needs Pro; nothing with Pro */
@Composable
private fun GetProButton(isPro: Boolean, onNavigateToAccount: () -> Unit) {
    if (!isPro) {
        TextButton(onClick = onNavigateToAccount) {
            Text(text = stringResource(id = R.string.plus_action_get))
        }
    }
}

/** Preview of [AdvancedSettingsScreen] without Pro */
@Composable @PhoneAndTabletPreviews
private fun AdvancedSettingsScreenPreview() {
    AppTheme {
        AdvancedSettingsScreen(
            state = AdvancedSettingsUiState(autoscrollButtonOpacity = 0.5f),
            hasMicrophone = true,
            onNavigateBack = {},
            onAppThemeChange = {},
            onAutoscrollModeChange = {},
            onAutoscrollButtonOpacityChange = {},
            onImmersiveModeChange = {},
            onVolumeKeysSetSpeedChange = {},
            onPageTurnerModeChange = {},
            onNavigateToAccount = {},
            onNavigateToSignIn = {},
            onChordNotationChange = {},
            onAdminModeChange = {},
            onKeepPlayHistoryChange = {},
            onClearPlayHistory = {},
        )
    }
}

/** Preview of [AdvancedSettingsScreen] with Pro and German chord names, for an admin */
@Composable @Preview
private fun AdvancedSettingsScreenWithProPreview() {
    AppTheme {
        AdvancedSettingsScreen(
            state = AdvancedSettingsUiState(autoscrollButtonOpacity = 0.5f, immersiveMode = true, isPlus = true, signedIn = true, chordNotation = ChordNotation.German, showAdminMode = true),
            hasMicrophone = true,
            onNavigateBack = {},
            onAppThemeChange = {},
            onAutoscrollModeChange = {},
            onAutoscrollButtonOpacityChange = {},
            onImmersiveModeChange = {},
            onVolumeKeysSetSpeedChange = {},
            onPageTurnerModeChange = {},
            onNavigateToAccount = {},
            onNavigateToSignIn = {},
            onChordNotationChange = {},
            onAdminModeChange = {},
            onKeepPlayHistoryChange = {},
            onClearPlayHistory = {},
        )
    }
}
