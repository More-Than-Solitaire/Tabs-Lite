package com.gbros.tabslite.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.tryOpenUri

/**
 * The app's main menu, opened from the app icon in the home screen's search bar. Creating and
 * importing tabs come first, then the tuner, Send feedback and Advanced settings, and backups.
 */
@Composable
fun AboutDialog(
    modifier: Modifier = Modifier,
    onDismissRequest: () -> Unit,
    /**
     * Opens the account screen (Tabs Lite Pro), or null to hide it, in an edition without accounts
     */
    onNavigateToAccount: (() -> Unit)?,
    /**
     * Whether to link to the app's Google Play page to leave a review (not in the free software
     * edition, which isn't on Google Play)
     */
    showLeaveReview: Boolean = true,
    onCreateTabClicked: () -> Unit,
    /**
     * Picks a tab file to import, or null to hide Import, in an edition without accounts (an
     * imported tab needs sign-in to submit)
     */
    onImportTabClicked: (() -> Unit)?,
    onExportPlaylistsClicked: () -> Unit,
    onImportPlaylistsClicked: () -> Unit,
    /** Opens the tuner, or null to hide it on a device without a microphone */
    onNavigateToTuner: (() -> Unit)?,
    onNavigateToAdvancedSettings: () -> Unit,
    onSendFeedbackClicked: () -> Unit,
) {
    // a TV has no files to pick, no browser for the links, and creating a tab needs a touchscreen
    val isTv = LocalIsTv.current
    val windowSize = currentWindowSize()
    // two columns where the window is wider than it's tall, at most 840dp wide on a tablet
    val isWide = windowSize.isWide
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = !isWide)
    ) {
        BoxWithConstraints {
            val dialogMaxHeight = maxHeight * 0.98f

            Card(
                modifier = modifier
                    .heightIn(max = dialogMaxHeight)
                    .then(if (isWide) Modifier.widthIn(max = if (windowSize.isLarge) 840.dp else Dp.Infinity).fillMaxWidth(0.95f) else Modifier),
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Column(modifier = Modifier.heightIn(max = dialogMaxHeight)) {
                    MenuHeader(isWide = isWide, onDismissRequest = onDismissRequest, onNavigateToAccount = onNavigateToAccount, showLeaveReview = showLeaveReview)

                    // creating and importing tabs, the tuner, feedback and settings
                    val actions = @Composable { shapeOf: @Composable (Int) -> Shape ->
                        if (!isTv) {
                            MenuSection(shape = shapeOf(0)) {
                                CreateImportButtons(onCreateTabClicked = onCreateTabClicked, onImportTabClicked = onImportTabClicked)
                            }
                        }
                        MenuSection(shape = if (isTv) MaterialTheme.shapes.extraLarge else shapeOf(1)) {
                            if (onNavigateToTuner != null) {
                                MenuRow(
                                    icon = Icons.Default.GraphicEq,
                                    title = stringResource(id = R.string.tuner_title),
                                    onClick = onNavigateToTuner,
                                    showChevron = true
                                )
                            }
                            // near the top, so it shows without scrolling
                            MenuRow(
                                icon = Icons.Default.Feedback,
                                title = stringResource(id = R.string.menu_action_send_feedback),
                                description = stringResource(id = R.string.menu_description_send_feedback),
                                onClick = onSendFeedbackClicked
                            )
                            MenuRow(
                                icon = Icons.Default.Settings,
                                title = stringResource(id = R.string.advanced_settings_title),
                                onClick = onNavigateToAdvancedSettings,
                                showChevron = true
                            )
                        }
                    }
                    val backups = @Composable { shape: Shape ->
                        MenuSection(shape = shape, title = stringResource(id = R.string.menu_section_backup)) {
                            MenuRow(
                                icon = ImageVector.vectorResource(id = R.drawable.ic_download),
                                title = stringResource(id = R.string.app_action_import_playlists),
                                description = stringResource(id = R.string.menu_description_import_playlists),
                                onClick = onImportPlaylistsClicked
                            )
                            MenuRow(
                                icon = ImageVector.vectorResource(id = R.drawable.ic_upload),
                                title = stringResource(id = R.string.app_action_export_playlists),
                                onClick = onExportPlaylistsClicked
                            )
                        }
                    }
                    if (isWide) {
                        // two columns, so the actions and the backups both fit with little scrolling
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                actions { index -> groupedShape(index, count = 2) }
                            }
                            // a TV has no backups, so the actions fill the width
                            if (!isTv) Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                backups(MaterialTheme.shapes.extraLarge)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            actions { index -> groupedShape(index, count = 3) }
                            if (!isTv) backups(groupedShape(2, count = 3))
                        }
                        ReviewDonateButtons(onNavigateToAccount, showLeaveReview)
                    }

                    AboutCredit()
                }
            }
        }
    }
}

/**
 * The shape of the card at [index] of [count] cards stacked as one group: round on the outside
 * corners of the group, nearly square where the cards meet
 */
@Composable
private fun groupedShape(index: Int, count: Int): Shape {
    val outer = MaterialTheme.shapes.extraLarge
    val inner = MaterialTheme.shapes.extraSmall
    return when {
        count == 1 -> outer
        index == 0 -> outer.copy(bottomStart = inner.bottomStart, bottomEnd = inner.bottomEnd)
        index == count - 1 -> outer.copy(topStart = inner.topStart, topEnd = inner.topEnd)
        else -> inner
    }
}

@Composable
private fun MenuHeader(isWide: Boolean, onDismissRequest: () -> Unit, onNavigateToAccount: (() -> Unit)?, showLeaveReview: Boolean) {
    if (isWide) {
        val uriHandler = LocalUriHandler.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(modifier = Modifier.padding(all = 4.dp), onClick = onDismissRequest) {
                Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(id = R.string.generic_action_close))
            }
            Text(
                text = stringResource(id = R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 8.dp)
            )
            Spacer(modifier = Modifier.weight(1f))
            // the Pro, Review and Donate buttons, which sit under the menu in portrait
            if (onNavigateToAccount != null) {
                TextButton(onClick = onNavigateToAccount) {
                    Text(text = stringResource(id = R.string.plus_title))
                }
            }
            if (!LocalIsTv.current) {
                if (showLeaveReview) {
                    TextButton(onClick = { uriHandler.tryOpenUri("https://play.google.com/store/apps/details?id=com.gbros.tabslite") }) {
                        Text(text = stringResource(id = R.string.app_action_leave_review))
                    }
                }
                TextButton(onClick = { uriHandler.tryOpenUri("https://github.com/sponsors/More-Than-Solitaire") }) {
                    Text(text = stringResource(id = R.string.app_action_donate))
                }
            }
        }
    } else {
        Box(modifier = Modifier.fillMaxWidth()) {
            IconButton(modifier = Modifier.padding(all = 4.dp), onClick = onDismissRequest) {
                Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(id = R.string.generic_action_close))
            }
            Text(
                text = stringResource(id = R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

/**
 * A card of the menu, with an optional heading
 */
@Composable
private fun MenuSection(shape: Shape, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
        shape = shape
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
            )
        }
        content()
    }
}

/**
 * The two ways to start a new tab, as the menu's most prominent buttons
 */
@Composable
private fun CreateImportButtons(onCreateTabClicked: () -> Unit, onImportTabClicked: (() -> Unit)?) {
    Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = onCreateTabClicked,
                modifier = Modifier.weight(1f),
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding
            ) {
                Icon(imageVector = Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                Text(text = stringResource(id = R.string.menu_action_create_tab), maxLines = 1)
            }
            if (onImportTabClicked != null) {
                FilledTonalButton(
                    onClick = onImportTabClicked,
                    modifier = Modifier.weight(1f),
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding
                ) {
                    Icon(imageVector = Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    Text(text = stringResource(id = R.string.menu_action_import_tab), maxLines = 1)
                }
            }
        }
        if (onImportTabClicked != null) {
            Text(
                text = stringResource(id = R.string.menu_description_import_tab),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }
    }
}

/**
 * A tappable row of the menu: an icon, a title with optional supporting text, and an arrow if it
 * opens another screen
 */
@Composable
private fun MenuRow(icon: ImageVector?, title: String, onClick: () -> Unit, description: String? = null, showChevron: Boolean = false) {
    ListItem(
        headlineContent = { Text(text = title) },
        supportingContent = description?.let { { Text(text = it) } },
        leadingContent = icon?.let { { Icon(imageVector = it, contentDescription = null) } },
        trailingContent = if (showChevron) {
            { Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) }
        } else null,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick)
    )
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

@Composable
private fun ReviewDonateButtons(onNavigateToAccount: (() -> Unit)?, showLeaveReview: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        val uriHandler = LocalUriHandler.current
        if (onNavigateToAccount != null) {
            TextButton(onClick = onNavigateToAccount) {
                Text(text = stringResource(id = R.string.plus_title))
            }
        }
        if (showLeaveReview) {
            TextButton(onClick = { uriHandler.tryOpenUri("https://play.google.com/store/apps/details?id=com.gbros.tabslite") }) {
                Text(text = stringResource(id = R.string.app_action_leave_review))
            }
        }
        TextButton(onClick = { uriHandler.tryOpenUri("https://github.com/sponsors/More-Than-Solitaire") }) {
            Text(text = stringResource(id = R.string.app_action_donate))
        }
    }
}

@Composable @Preview
private fun AboutDialogPreview() {
    AppTheme {
        AboutDialog(
            onDismissRequest = {},
            onNavigateToAccount = {},
            onCreateTabClicked = {},
            onImportTabClicked = {},
            onExportPlaylistsClicked = {},
            onImportPlaylistsClicked = {},
            onNavigateToTuner = {},
            onNavigateToAdvancedSettings = {},
            onSendFeedbackClicked = {},
        )
    }
}

@Composable @Preview
private fun AboutDialogWithoutAccountsPreview() {
    AppTheme {
        AboutDialog(
            onDismissRequest = {},
            onNavigateToAccount = null,
            showLeaveReview = false,
            onCreateTabClicked = {},
            onImportTabClicked = null,
            onExportPlaylistsClicked = {},
            onImportPlaylistsClicked = {},
            onNavigateToTuner = {},
            onNavigateToAdvancedSettings = {},
            onSendFeedbackClicked = {},
        )
    }
}
