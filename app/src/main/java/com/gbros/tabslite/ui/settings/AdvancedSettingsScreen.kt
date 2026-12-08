package com.gbros.tabslite.ui.settings

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.gbros.tabslite.data.media.NowPlayingListenerService
import com.gbros.tabslite.ui.common.ProBadge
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
        val context = LocalContext.current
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
            onNavigateToAccount = onNavigateToAccount,
            onSuggestNowPlayingChange = { enabled ->
                viewModel.setSuggestNowPlaying(enabled)
                if (enabled && state.isPlus && !state.nowPlayingAccess) openNotificationAccessSettings(context)
            },
            onGrantNowPlayingAccess = { openNotificationAccessSettings(context) },
        )
    }
}

/**
 * Open the system settings where the user gives the app notification access: straight to this
 * app's page where Android has one (Android 11+), otherwise the list of apps
 */
private fun openNotificationAccessSettings(context: Context) {
    val listIntent = Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    val intents = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(
                Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, NowPlayingListenerService::class.java).flattenToString()
                )
            )
        }
        add(listIntent)
    }
    for (intent in intents) {
        try {
            context.startActivity(intent)
            return
        } catch (ex: ActivityNotFoundException) {
            // some devices (e.g. Android Go) leave these pages out; try the next
            Log.i("tabslite.AdvancedSettings", "No notification access settings for ${intent.action}: ${ex.message}")
        }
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
    onNavigateToAccount: () -> Unit,
    onSuggestNowPlayingChange: (Boolean) -> Unit,
    onGrantNowPlayingAccess: () -> Unit,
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
            SuggestNowPlayingSetting(
                enabled = state.suggestNowPlaying,
                hasAccess = state.nowPlayingAccess,
                isPlus = state.isPlus,
                onEnabledChange = onSuggestNowPlayingChange,
                onGrantAccess = onGrantNowPlayingAccess,
                onNavigateToAccount = onNavigateToAccount,
                modifier = Modifier.padding(top = 24.dp)
            )
        }
    }
}

/**
 * Whether the search bar suggests the song another app is playing, which needs notification access.
 * A Tabs Lite Pro setting: without Pro it shows as off and locked, and tapping it opens the Pro
 * account screen.
 */
@Composable
private fun SuggestNowPlayingSetting(
    enabled: Boolean,
    hasAccess: Boolean,
    isPlus: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onGrantAccess: () -> Unit,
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
                        Modifier.toggleable(value = enabled, role = Role.Switch, onValueChange = onEnabledChange)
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
        } else if (enabled && !hasAccess) {
            Text(
                text = stringResource(id = R.string.now_playing_setting_no_access),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = onGrantAccess) {
                Text(text = stringResource(id = R.string.now_playing_setting_grant_access))
            }
        }
    }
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
            onNavigateToAccount = {},
            onSuggestNowPlayingChange = {},
            onGrantNowPlayingAccess = {},
        )
    }
}

@Composable @Preview
private fun AdvancedSettingsScreenWithProPreview() {
    AppTheme {
        AdvancedSettingsScreen(
            state = AdvancedSettingsUiState(autoscrollButtonOpacity = 0.5f, autoscrollHideSystemBars = true, isPlus = true, suggestNowPlaying = true),
            onNavigateBack = {},
            onAutoscrollButtonOpacityChange = {},
            onAutoscrollHideSystemBarsChange = {},
            onNavigateToAccount = {},
            onSuggestNowPlayingChange = {},
            onGrantNowPlayingAccess = {},
        )
    }
}
