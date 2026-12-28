package com.gbros.tabslite.ui.home

import com.gbros.tabslite.ui.review.title
import com.gbros.tabslite.data.tab.ReviewResponse
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.filled.MarkUnreadChatAlt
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
import androidx.compose.material.icons.filled.DriveFolderUpload
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AppLinks
import com.gbros.tabslite.utilities.tryOpenUri

/**
 * The app's main menu, opened from the app icon in the home screen's search bar. Creating and
 * importing tabs come first, then the tuner, Send feedback and Advanced settings, and backups. Answers from moderators the user
 * hasn't seen are above them all.
 */
@Composable
fun MainMenuDialog(
    modifier: Modifier = Modifier,
    onDismissRequest: () -> Unit,
    /** Opens the account screen (Tabs Lite Pro), or null to hide it, in an edition without accounts */
    onNavigateToAccount: (() -> Unit)?,
    /** Whether to link to the app's Google Play page to leave a review (not in the free software edition) */
    showLeaveReview: Boolean = true,
    /** The user tapped Create tab */
    onCreateTabClicked: () -> Unit,
    /** Picks a tab file to import, or null to hide Import, in an edition without accounts (it needs sign-in to submit) */
    onImportTabClicked: (() -> Unit)?,
    /** Picks a folder of tab files to import into a new playlist, or null to hide it, as for [onImportTabClicked] */
    onImportFolderClicked: (() -> Unit)? = null,
    /** The user tapped Export backup */
    onExportPlaylistsClicked: () -> Unit,
    /** The user tapped Import backup */
    onImportPlaylistsClicked: () -> Unit,
    /** Opens the tuner, or null to hide it on a device without a microphone */
    onNavigateToTuner: (() -> Unit)?,
    /** Opens the advanced settings */
    onNavigateToAdvancedSettings: () -> Unit,
    /** Shows the list of keyboard shortcuts, or null to hide it without a keyboard */
    onKeyboardShortcutsClicked: (() -> Unit)? = null,
    /** The user tapped Send feedback */
    onSendFeedbackClicked: () -> Unit,
    /** What moderators answered about the user's tabs and fixes that the user hasn't seen */
    newResponses: List<ReviewResponse> = emptyList(),
    /** Opens the tab of the only one of [newResponses], or the list of them */
    onNewResponsesClicked: () -> Unit = {},
    /** How many unfinished tabs the user has; the link to them is hidden when it's 0 */
    draftCount: Int = 0,
    /** Opens the list of unfinished tabs */
    onDraftsClicked: () -> Unit = {},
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

                    val actions: List<MenuSectionContent> = buildList {
                        if (newResponses.isNotEmpty()) add { shape -> NewResponsesSection(shape, newResponses, onNewResponsesClicked) }
                        if (!isTv) add { shape ->
                            MenuSection(shape = shape) {
                                CreateImportButtons(onCreateTabClicked = onCreateTabClicked, onImportTabClicked = onImportTabClicked)
                                if (onImportFolderClicked != null) {
                                    MenuRow(
                                        icon = Icons.Default.DriveFolderUpload,
                                        title = stringResource(id = R.string.menu_action_import_folder),
                                        description = stringResource(id = R.string.menu_description_import_folder),
                                        onClick = onImportFolderClicked
                                    )
                                }
                                if (draftCount > 0) {
                                    MenuRow(
                                        icon = Icons.Default.EditNote,
                                        title = stringResource(id = R.string.menu_action_drafts, draftCount),
                                        onClick = onDraftsClicked,
                                        showChevron = true
                                    )
                                }
                            }
                        }
                        add { shape ->
                            MenuSection(shape = shape) {
                                if (onNavigateToTuner != null) {
                                    MenuRow(
                                        icon = Icons.Default.GraphicEq,
                                        title = stringResource(id = R.string.tuner_title),
                                        onClick = onNavigateToTuner,
                                        showChevron = true
                                    )
                                }
                                if (onNavigateToAccount != null) {
                                    MenuRow(
                                        icon = Icons.Default.Person,
                                        title = stringResource(id = R.string.menu_action_account),
                                        onClick = onNavigateToAccount,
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
                                if (onKeyboardShortcutsClicked != null) {
                                    MenuRow(
                                        icon = Icons.Default.Keyboard,
                                        title = stringResource(id = R.string.shortcut_list),
                                        onClick = onKeyboardShortcutsClicked
                                    )
                                }
                            }
                        }
                    }
                    val backups: MenuSectionContent = { shape ->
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
                                description = stringResource(id = R.string.menu_description_export_playlists),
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
                                MenuSectionGroup(actions)
                            }
                            // a TV has no backups, so the actions fill the width
                            if (!isTv) Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                MenuSectionGroup(listOf(backups))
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
                            MenuSectionGroup(if (isTv) actions else actions + backups)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            ProReviewDonateButtons(onNavigateToAccount, showLeaveReview)
                        }
                    }

                    AboutCredit()
                }
            }
        }
    }
}

/** A card of the menu, drawn with the shape its place in a group of cards gives it */
private typealias MenuSectionContent = @Composable (shape: Shape) -> Unit

/**
 * Cards stacked as one group: round on the outside corners of the group, nearly square where the
 * cards meet. Emits them into the column it's called from.
 */
@Composable
private fun MenuSectionGroup(sections: List<MenuSectionContent>) {
    val outer = MaterialTheme.shapes.extraLarge
    val inner = MaterialTheme.shapes.extraSmall
    sections.forEachIndexed { index, section ->
        section(
            when {
                sections.size == 1 -> outer
                index == 0 -> outer.copy(bottomStart = inner.bottomStart, bottomEnd = inner.bottomEnd)
                index == sections.lastIndex -> outer.copy(topStart = inner.topStart, topEnd = inner.topEnd)
                else -> inner
            }
        )
    }
}

/** The menu's title and close button, with the Pro or donate and review buttons beside them when [isWide] */
@Composable
private fun MenuHeader(isWide: Boolean, onDismissRequest: () -> Unit, onNavigateToAccount: (() -> Unit)?, showLeaveReview: Boolean) {
    if (isWide) {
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
            // these sit under the menu when it isn't wide
            ProReviewDonateButtons(onNavigateToAccount, showLeaveReview)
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
 * The Pro (or, in an edition without it, Donate) and Leave a review buttons, for the row they're called from. A TV
 * only has Pro, as it has no browser for the links.
 */
@Composable
private fun ProReviewDonateButtons(onNavigateToAccount: (() -> Unit)?, showLeaveReview: Boolean) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    if (LocalIsTv.current) return
    if (showLeaveReview) {
        TextButton(onClick = { uriHandler.tryOpenUri(AppLinks.playStoreListing(context.packageName)) }) {
            Text(text = stringResource(id = R.string.app_action_leave_review))
        }
    }
    // Pro is the way to support the app where there is one, and two such buttons side by side was one too many (ANDROID-70)
    if (onNavigateToAccount == null) {
        TextButton(onClick = { uriHandler.tryOpenUri(AppLinks.DONATE) }) {
            Text(text = stringResource(id = R.string.app_action_donate))
        }
    }
}

/** A card of the menu, with an optional heading */
@Composable
private fun MenuSection(
    shape: Shape,
    title: String? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(color),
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

/** The highlighted card at the top of the menu about [responses]: the only one's outcome and song, or how many there are */
@Composable
private fun NewResponsesSection(shape: Shape, responses: List<ReviewResponse>, onClick: () -> Unit) {
    MenuSection(shape = shape, color = MaterialTheme.colorScheme.primaryContainer) {
        val only = responses.singleOrNull()
        MenuRow(
            icon = Icons.Default.MarkUnreadChatAlt,
            title = if (only != null) only.outcome.title() else pluralStringResource(R.plurals.menu_new_review_responses, responses.size, responses.size),
            description = if (only != null) "${only.songName} · ${only.artistName}" else stringResource(R.string.menu_description_review_responses),
            onClick = onClick,
            showChevron = true,
        )
    }
}

/** The two ways to start a new tab, as the menu's most prominent buttons; Import is hidden when [onImportTabClicked] is null */
@Composable
private fun CreateImportButtons(onCreateTabClicked: () -> Unit, onImportTabClicked: (() -> Unit)?) {
    Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
        SideBySideOrStacked(spacing = 8.dp) {
            FilledTonalButton(
                onClick = onCreateTabClicked,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding
            ) {
                Icon(imageVector = Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                Text(text = stringResource(id = R.string.menu_action_create_tab))
            }
            if (onImportTabClicked != null) {
                FilledTonalButton(
                    onClick = onImportTabClicked,
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding
                ) {
                    Icon(imageVector = Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    Text(text = stringResource(id = R.string.menu_action_import_tab))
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

/** Lays out [content]'s children at equal widths in a row, [spacing] apart, or one above the other if any wouldn't fit on one line */
@Composable
private fun SideBySideOrStacked(spacing: Dp, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val columnWidth = (constraints.maxWidth - gap * (measurables.size - 1)) / measurables.size
        val stacked = measurables.any { it.maxIntrinsicWidth(Constraints.Infinity) > columnWidth }
        val childWidth = if (stacked) constraints.maxWidth else columnWidth
        val children = measurables.map { it.measure(Constraints(minWidth = childWidth, maxWidth = childWidth)) }
        val height = if (stacked) children.sumOf { it.height } + gap * (children.size - 1) else children.maxOf { it.height }
        layout(constraints.maxWidth, height) {
            var x = 0
            var y = 0
            for (child in children) {
                child.placeRelative(x, y)
                if (stacked) y += child.height + gap else x += childWidth + gap
            }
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

/** The app's about text at the bottom of the menu */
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

/** Preview of [MainMenuDialog] with accounts, and an answer from moderators */
@Composable @Preview
private fun MainMenuDialogPreview() {
    AppTheme {
        MainMenuDialog(
            newResponses = listOf(ReviewResponse("1", accountUid = "", isFix = false, isApproved = false, songName = "Wonderwall", artistName = "Oasis")),
            draftCount = 3,
            onDismissRequest = {},
            onNavigateToAccount = {},
            onCreateTabClicked = {},
            onImportTabClicked = {},
            onImportFolderClicked = {},
            onExportPlaylistsClicked = {},
            onImportPlaylistsClicked = {},
            onNavigateToTuner = {},
            onNavigateToAdvancedSettings = {},
            onSendFeedbackClicked = {},
        )
    }
}

/** Preview of [MainMenuDialog] in the edition without accounts */
@Composable @Preview
private fun MainMenuDialogWithoutAccountsPreview() {
    AppTheme {
        MainMenuDialog(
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
