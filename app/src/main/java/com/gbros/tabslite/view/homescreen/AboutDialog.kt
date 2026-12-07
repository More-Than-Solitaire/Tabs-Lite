package com.gbros.tabslite.view.homescreen

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gbros.tabslite.R
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.tryOpenUri
import com.gbros.tabslite.view.tabview.labelResId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutDialog(
    modifier: Modifier = Modifier,
    selectedTheme: ThemeSelection,
    selectedFontStyle: FontStyle,
    selectedPageTurnerMode: PageTurnerMode,
    selectedAutoscrollMode: AutoscrollMode,
    isPlus: Boolean,
    onDismissRequest: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onExportPlaylistsClicked: () -> Unit,
    onImportPlaylistsClicked: () -> Unit,
    onNavigateToCreateTab: () -> Unit,
    onNavigateToTuner: () -> Unit,
    onSwitchThemeMode: (ThemeSelection) -> Unit,
    onSwitchFontStyle: (FontStyle) -> Unit,
    onSwitchPageTurnerMode: (PageTurnerMode) -> Unit,
    onSwitchAutoscrollMode: (AutoscrollMode) -> Unit,
    onNavigateToAdvancedSettings: () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = !isLandscape)
    ) {
        BoxWithConstraints {
            val dialogMaxHeight = maxHeight * 0.98f

            Card(
                modifier = modifier
                    .heightIn(max = dialogMaxHeight)
                    .then(if (isLandscape) Modifier.fillMaxWidth(0.95f) else Modifier),
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Column(modifier = Modifier.heightIn(max = dialogMaxHeight)) {
                    if (isLandscape) {
                        // Landscape: Custom header with title left, buttons right
                        LandscapeAboutDialogHeader(onDismissRequest, onNavigateToAccount)
                    } else {
                        // Portrait: Standard centered header
                        AboutDialogHeader(onDismissRequest)
                    }

                    if (isLandscape) {
                        // Landscape: settings and actions in one scrolling card
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
                            shape = MaterialTheme.shapes.extraLarge
                        ) {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                // Top: Import/Export with Create New Tab
                                ImportExportActionsCompact(
                                    onImportPlaylistsClicked = onImportPlaylistsClicked,
                                    onExportPlaylistsClicked = onExportPlaylistsClicked,
                                    onNavigateToCreateTab = onNavigateToCreateTab,
                                    onNavigateToTuner = onNavigateToTuner
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                // Bottom: Theme/Font Settings
                                ThemeFontSettingsCard(
                                    selectedTheme = selectedTheme,
                                    selectedFontStyle = selectedFontStyle,
                                    selectedPageTurnerMode = selectedPageTurnerMode,
                                    selectedAutoscrollMode = selectedAutoscrollMode,
                                    isPlus = isPlus,
                                    onSwitchThemeMode = onSwitchThemeMode,
                                    onSwitchFontStyle = onSwitchFontStyle,
                                    onSwitchPageTurnerMode = onSwitchPageTurnerMode,
                                    onSwitchAutoscrollMode = onSwitchAutoscrollMode,
                                    onNavigateToAdvancedSettings = onNavigateToAdvancedSettings,
                                    onNavigateToAccount = onNavigateToAccount
                                )
                            }
                        }
                    } else {
                        // Portrait: settings, then actions; scrolls if the screen is too short
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                        ) {
                            ThemeFontSettingsCard(
                                selectedTheme = selectedTheme,
                                selectedFontStyle = selectedFontStyle,
                                selectedPageTurnerMode = selectedPageTurnerMode,
                                selectedAutoscrollMode = selectedAutoscrollMode,
                                isPlus = isPlus,
                                onSwitchThemeMode = onSwitchThemeMode,
                                onSwitchFontStyle = onSwitchFontStyle,
                                onSwitchPageTurnerMode = onSwitchPageTurnerMode,
                                onSwitchAutoscrollMode = onSwitchAutoscrollMode,
                                onNavigateToAdvancedSettings = onNavigateToAdvancedSettings,
                                onNavigateToAccount = onNavigateToAccount,
                                shape = MaterialTheme.shapes.extraLarge.copy(
                                    bottomStart = MaterialTheme.shapes.extraSmall.bottomStart,
                                    bottomEnd = MaterialTheme.shapes.extraSmall.bottomEnd
                                )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            ImportExportActionsCard(
                                onImportPlaylistsClicked = onImportPlaylistsClicked,
                                onExportPlaylistsClicked = onExportPlaylistsClicked,
                                onNavigateToCreateTab = onNavigateToCreateTab,
                                onNavigateToTuner = onNavigateToTuner
                            )
                        }
                        ReviewDonateButtons(onNavigateToAccount)
                    }

                    AboutCredit()
                }
            }
        }
    }
}

@Composable
private fun AboutDialogHeader(onDismissRequest: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            IconButton(modifier = Modifier.padding(all = 4.dp), onClick = onDismissRequest) {
                Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(id = R.string.generic_action_close))
            }
        }
        Row(
            modifier = Modifier.matchParentSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(text = stringResource(id = R.string.app_name), style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun LandscapeAboutDialogHeader(onDismissRequest: () -> Unit, onNavigateToAccount: () -> Unit) {
    val uriHandler = LocalUriHandler.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Close button
        IconButton(modifier = Modifier.padding(all = 4.dp), onClick = onDismissRequest) {
            Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(id = R.string.generic_action_close))
        }

        // Title - left aligned
        Text(
            text = stringResource(id = R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 8.dp)
        )

        Spacer(modifier = Modifier.weight(1f))

        // Pro, Review and Donate buttons - right aligned
        TextButton(onClick = onNavigateToAccount) {
            Text(text = stringResource(id = R.string.plus_title))
        }
        TextButton(onClick = { uriHandler.tryOpenUri("https://play.google.com/store/apps/details?id=com.gbros.tabslite") }) {
            Text(text = stringResource(id = R.string.app_action_leave_review))
        }
        TextButton(onClick = { uriHandler.tryOpenUri("https://github.com/sponsors/More-Than-Solitaire") }) {
            Text(text = stringResource(id = R.string.app_action_donate))
        }
    }
}

@Composable
private fun AboutCredit() {
    Text(
        text = stringResource(id = R.string.app_about),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeFontSettingsCard(
    selectedTheme: ThemeSelection,
    selectedFontStyle: FontStyle,
    selectedPageTurnerMode: PageTurnerMode,
    selectedAutoscrollMode: AutoscrollMode,
    isPlus: Boolean,
    onSwitchThemeMode: (ThemeSelection) -> Unit,
    onSwitchFontStyle: (FontStyle) -> Unit,
    onSwitchPageTurnerMode: (PageTurnerMode) -> Unit,
    onSwitchAutoscrollMode: (AutoscrollMode) -> Unit,
    onNavigateToAdvancedSettings: () -> Unit,
    onNavigateToAccount: () -> Unit,
    shape: Shape = MaterialTheme.shapes.extraSmall
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
        shape = shape
    ) {
        Column {
            // theme selection
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(all = 8.dp)
                    .fillMaxWidth()
            ) {
                Text(modifier = Modifier.padding(all = 8.dp), text = stringResource(R.string.theme_selection_title))
                Spacer(modifier = Modifier.weight(1f))
                var themeDropdownExpanded by remember { mutableStateOf(false) }
                val currentDarkModePreference = when (selectedTheme) {
                    ThemeSelection.ForceDark -> {
                        stringResource(id = R.string.theme_selection_dark)
                    }

                    ThemeSelection.ForceLight -> {
                        stringResource(id = R.string.theme_selection_light)
                    }

                    else -> {
                        stringResource(id = R.string.theme_selection_system)
                    }
                }
                ExposedDropdownMenuBox(
                    expanded = themeDropdownExpanded,
                    onExpandedChange = { themeDropdownExpanded = !themeDropdownExpanded },
                    modifier = Modifier
                        .width(200.dp)
                        .padding(start = 8.dp)
                ) {
                    TextField(
                        value = currentDarkModePreference,
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = themeDropdownExpanded) },
                        colors = ExposedDropdownMenuDefaults.textFieldColors(),
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = themeDropdownExpanded,
                        onDismissRequest = { themeDropdownExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.theme_selection_system)) },
                            onClick = {
                                onSwitchThemeMode(ThemeSelection.System)
                                themeDropdownExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.theme_selection_light)) },
                            onClick = {
                                onSwitchThemeMode(ThemeSelection.ForceLight)
                                themeDropdownExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.theme_selection_dark)) },
                            onClick = {
                                onSwitchThemeMode(ThemeSelection.ForceDark)
                                themeDropdownExpanded = false
                            }
                        )
                    }
                }

            }

            // font style
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(all = 8.dp)
                    .fillMaxWidth()
            ) {
                Text(modifier = Modifier.padding(all = 8.dp), text = stringResource(R.string.font_style_selection_title))
                Spacer(modifier = Modifier.weight(1f))
                        // versions dropdown to switch versions of this song
                var fontStyleDropdownExpanded by remember { mutableStateOf(false) }
                val currentFontStylePreference = when (selectedFontStyle) {
                    FontStyle.Modern -> {
                        stringResource(id = R.string.font_style_selection_modern)
                    }

                    FontStyle.Mono -> {
                        stringResource(id = R.string.font_style_selection_mono)
                    }
                }
                ExposedDropdownMenuBox(
                    expanded = fontStyleDropdownExpanded,
                    onExpandedChange = { fontStyleDropdownExpanded = !fontStyleDropdownExpanded },
                    modifier = Modifier
                        .width(200.dp)
                        .padding(start = 8.dp)
                ) {
                    TextField(
                        value = currentFontStylePreference,
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = fontStyleDropdownExpanded) },
                        colors = ExposedDropdownMenuDefaults.textFieldColors(),
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = fontStyleDropdownExpanded,
                        onDismissRequest = { fontStyleDropdownExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.font_style_selection_modern)) },
                            onClick = {
                                onSwitchFontStyle(FontStyle.Modern)
                                fontStyleDropdownExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.font_style_selection_mono)) },
                            onClick = {
                                onSwitchFontStyle(FontStyle.Mono)
                                fontStyleDropdownExpanded = false
                            }
                        )
                    }
                }
            }

            // autoscroll: timed, or following the chords being played
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(all = 8.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    modifier = Modifier
                        .weight(1f)
                        .padding(all = 8.dp),
                    text = stringResource(R.string.autoscroll_mode_selection_title)
                )
                var autoscrollModeDropdownExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = autoscrollModeDropdownExpanded,
                    onExpandedChange = { autoscrollModeDropdownExpanded = !autoscrollModeDropdownExpanded },
                    modifier = Modifier
                        .width(200.dp)
                        .padding(start = 8.dp)
                ) {
                    TextField(
                        value = stringResource(id = selectedAutoscrollMode.labelResId()),
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = autoscrollModeDropdownExpanded) },
                        colors = ExposedDropdownMenuDefaults.textFieldColors(),
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = autoscrollModeDropdownExpanded,
                        onDismissRequest = { autoscrollModeDropdownExpanded = false }
                    ) {
                        AutoscrollMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(stringResource(id = mode.labelResId())) },
                                onClick = {
                                    onSwitchAutoscrollMode(mode)
                                    autoscrollModeDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            // page turner / foot pedal behavior
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(all = 8.dp)
                    .fillMaxWidth()
            ) {
                // let the label wrap rather than squeezing the dropdown, since it's longer than the others
                Text(
                    modifier = Modifier
                        .weight(1f)
                        .padding(all = 8.dp),
                    text = stringResource(R.string.page_turner_selection_title)
                )
                if (!isPlus) {
                    // page turner support is a Tabs Lite Pro feature
                    TextButton(onClick = onNavigateToAccount) {
                        Text(text = stringResource(id = R.string.plus_action_get))
                    }
                } else {
                var pageTurnerDropdownExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = pageTurnerDropdownExpanded,
                    onExpandedChange = { pageTurnerDropdownExpanded = !pageTurnerDropdownExpanded },
                    modifier = Modifier
                        .width(200.dp)
                        .padding(start = 8.dp)
                ) {
                    TextField(
                        value = stringResource(id = selectedPageTurnerMode.labelResId()),
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = pageTurnerDropdownExpanded) },
                        colors = ExposedDropdownMenuDefaults.textFieldColors(),
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = pageTurnerDropdownExpanded,
                        onDismissRequest = { pageTurnerDropdownExpanded = false }
                    ) {
                        PageTurnerMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(stringResource(id = mode.labelResId())) },
                                onClick = {
                                    onSwitchPageTurnerMode(mode)
                                    pageTurnerDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
                }
            }

            // settings most people won't need to change
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onNavigateToAdvancedSettings)
                    .padding(all = 8.dp)
            ) {
                Text(
                    modifier = Modifier
                        .weight(1f)
                        .padding(all = 8.dp),
                    text = stringResource(R.string.advanced_settings_title)
                )
                Icon(
                    modifier = Modifier.padding(all = 8.dp),
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null
                )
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

@Composable
private fun ImportExportActionsCard(
    onImportPlaylistsClicked: () -> Unit,
    onExportPlaylistsClicked: () -> Unit,
    onNavigateToCreateTab: () -> Unit,
    onNavigateToTuner: () -> Unit,
    compact: Boolean = false
) {
    val rowPadding = if (compact) 4.dp else 8.dp
    val iconPadding = if (compact) 4.dp else 8.dp
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.extraLarge.copy(topStart = MaterialTheme.shapes.extraSmall.topStart, topEnd = MaterialTheme.shapes.extraSmall.topEnd)
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(all = rowPadding)
                    .fillMaxWidth()
                    .clickable { onImportPlaylistsClicked() }
            ) {
                Icon(modifier = Modifier.padding(all = iconPadding), imageVector = ImageVector.vectorResource(id = R.drawable.ic_download), contentDescription = "")
                Text(
                    modifier = Modifier.padding(all = iconPadding),
                    text = stringResource(id = R.string.app_action_import_playlists),
                    style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(all = rowPadding)
                    .fillMaxWidth()
                    .clickable { onExportPlaylistsClicked() }
            ) {
                Icon(modifier = Modifier.padding(all = iconPadding), imageVector = ImageVector.vectorResource(id = R.drawable.ic_upload), contentDescription = "")
                Text(
                    modifier = Modifier.padding(all = iconPadding),
                    text = stringResource(id = R.string.app_action_export_playlists),
                    style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
                )
            }
            TunerActionRow(onNavigateToTuner = onNavigateToTuner, rowPadding = rowPadding, iconPadding = iconPadding, compact = compact)
            TextButton(onClick = onNavigateToCreateTab) {
                Text(
                    text = "Create New Tab",
                    style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun ImportExportActionsCompact(
    onImportPlaylistsClicked: () -> Unit,
    onExportPlaylistsClicked: () -> Unit,
    onNavigateToCreateTab: () -> Unit,
    onNavigateToTuner: () -> Unit,
) {
    val rowPadding = 4.dp
    val iconPadding = 4.dp
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(all = rowPadding)
                .fillMaxWidth()
                .clickable { onImportPlaylistsClicked() }
        ) {
            Icon(modifier = Modifier.padding(all = iconPadding), imageVector = ImageVector.vectorResource(id = R.drawable.ic_download), contentDescription = "")
            Text(
                modifier = Modifier.padding(all = iconPadding),
                text = stringResource(id = R.string.app_action_import_playlists),
                style = MaterialTheme.typography.bodySmall
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(all = rowPadding)
                .fillMaxWidth()
                .clickable { onExportPlaylistsClicked() }
        ) {
            Icon(modifier = Modifier.padding(all = iconPadding), imageVector = ImageVector.vectorResource(id = R.drawable.ic_upload), contentDescription = "")
            Text(
                modifier = Modifier.padding(all = iconPadding),
                text = stringResource(id = R.string.app_action_export_playlists),
                style = MaterialTheme.typography.bodySmall
            )
        }
        TunerActionRow(onNavigateToTuner = onNavigateToTuner, rowPadding = rowPadding, iconPadding = iconPadding, compact = true)
        TextButton(onClick = onNavigateToCreateTab) {
            Text(
                text = "Create New Tab",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun TunerActionRow(onNavigateToTuner: () -> Unit, rowPadding: Dp, iconPadding: Dp, compact: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(all = rowPadding)
            .fillMaxWidth()
            .clickable { onNavigateToTuner() }
    ) {
        Icon(modifier = Modifier.padding(all = iconPadding), imageVector = Icons.Default.GraphicEq, contentDescription = "")
        Text(
            modifier = Modifier.padding(all = iconPadding),
            text = stringResource(id = R.string.tuner_title),
            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun ReviewDonateButtons(onNavigateToAccount: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        val uriHandler = LocalUriHandler.current
        TextButton(onClick = onNavigateToAccount) {
            Text(text = stringResource(id = R.string.plus_title))
        }
        TextButton(onClick = { uriHandler.tryOpenUri("https://play.google.com/store/apps/details?id=com.gbros.tabslite") }) {
            Text(text = stringResource(id = R.string.app_action_leave_review))
        }
        TextButton(onClick = { uriHandler.tryOpenUri("https://github.com/sponsors/More-Than-Solitaire") }) {
            Text(text = stringResource(id = R.string.app_action_donate))
        }
    }
}


@Composable @Preview
private fun AboutDialogPreview() {
    AppTheme {
        AboutDialog(Modifier, ThemeSelection.System, FontStyle.Modern, PageTurnerMode.Autoscroll, AutoscrollMode.Timed, false, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    }
}
