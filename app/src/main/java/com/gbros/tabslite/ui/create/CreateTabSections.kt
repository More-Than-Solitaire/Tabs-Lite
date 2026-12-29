package com.gbros.tabslite.ui.create

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.ListMaxWidth
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.ui.tab.TabContentBlockView
import com.gbros.tabslite.ui.tab.rememberTabTextMeasurer
import com.gbros.tabslite.ui.theme.AppTheme

/** The editor's title, with the feedback button and a menu with the preview and importing a file; the preview has a button back to editing */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateTabTopBar(
    state: CreateTabUiState,
    showPreview: Boolean,
    onBack: () -> Unit,
    onSendFeedback: () -> Unit,
    onTogglePreview: () -> Unit,
    /** Picks a tab file to replace the content with */
    onImport: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    val modeTitle = stringResource(
        id = when (state.mode) {
            CreateTabMode.NewTab -> R.string.title_create_tab
            CreateTabMode.NewVersion -> R.string.title_new_version
            CreateTabMode.SuggestFix -> R.string.action_suggest_fix
            CreateTabMode.EditOwn -> R.string.action_edit_own_tab
        }
    )
    TopAppBar(
        title = {
            Column {
                Text(text = state.songName.ifEmpty { modeTitle }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (state.songName.isNotEmpty()) {
                    Text(
                        text = "${state.artistName} · $modeTitle",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        navigationIcon = { BackButton(onClick = onBack) },
        actions = {
            IconButton(onClick = onSendFeedback) {
                Icon(Icons.Default.Feedback, contentDescription = stringResource(id = R.string.menu_action_send_feedback))
            }
            if (showPreview) {
                IconButton(onClick = onTogglePreview) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(id = R.string.action_edit_tab_content))
                }
            }
            // the menu lines up with what it's in: without this that's the whole row of buttons, not this one
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(id = R.string.generic_action_more))
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    if (!showPreview) {
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.generic_action_preview)) },
                            leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onTogglePreview()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(id = R.string.action_import_from_file)) },
                        leadingIcon = { Icon(Icons.Default.FileOpen, contentDescription = null) },
                        enabled = state.tabLoad == TabLoad.Done,
                        onClick = {
                            showMenu = false
                            onImport()
                        },
                    )
                }
            }
        }
    )
}

/** What the user should know about the tab or their draft, above the editor; to be put in a column */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreateTabNotices(
    state: CreateTabUiState,
    actions: CreateTabActions,
    showPreview: Boolean,
    onLoadLatest: () -> Unit,
    onDiscardDraft: () -> Unit,
    onOpenDrafts: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    if (state.hasPendingFix) {
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            InfoCard(stringResource(id = R.string.message_pending_fix))
        }
    }

    if (state.replacesEarlierFix) {
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            InfoCard(stringResource(id = R.string.message_replaces_earlier_fix))
        }
    }

    state.declinedReason?.let { reason ->
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            InfoCard(if (reason.isBlank()) stringResource(R.string.label_tab_not_approved) else stringResource(R.string.message_declined_reason, reason))
        }
    }

    if (state.tabChangedSinceDraft) {
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            InfoCard(stringResource(id = R.string.message_tab_changed_since_draft)) {
                TextButton(onClick = onLoadLatest) {
                    Text(stringResource(id = R.string.action_load_latest_version))
                }
            }
        }
    }

    // a tab that changed says it's a draft too, and there's little room for both
    if (state.isSavedDraft && !state.tabChangedSinceDraft) {
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            InfoCard(stringResource(id = R.string.message_saved_draft)) {
                TextButton(onClick = onDiscardDraft) {
                    Text(stringResource(id = R.string.action_discard_tab_changes))
                }
            }
        }
    }

    if (state.draftsToOffer > 0 && !showPreview && !WindowInsets.isImeVisible) DraftsLine(state.draftsToOffer, onClick = onOpenDrafts)

    // one card at a time, and none while writing, which needs the room
    val roomForCard = !state.hasPendingFix && !state.replacesEarlierFix && state.declinedReason == null &&
        !state.tabChangedSinceDraft && !state.isSavedDraft &&
        !showPreview && !state.editor.fretPadOpen && !WindowInsets.isImeVisible
    val fixLimit = state.fixLimit
    if (fixLimit != null && roomForCard) {
        FixReminderCard(
            limit = fixLimit,
            onMakeNewVersion = { actions.makeNewVersion(openReview = false) },
            // the rules, which the dialog before this showed, would leave no room to tap in the tab
            compact = currentWindowSize().isShortAndWide,
            modifier = Modifier.readableWidth(ListMaxWidth).padding(horizontal = 16.dp),
        )
    } else if (state.showTabGuideCard && roomForCard) {
        TabGuideCard(
            onOpenGuide = onOpenGuide,
            onDismiss = actions::dismissTabGuideCard,
            modifier = Modifier.readableWidth(ListMaxWidth).padding(horizontal = 16.dp),
        )
    }
}

/** The editor, or the preview of the tab, or how loading the tab to change is going */
@Composable
internal fun CreateTabBody(
    state: CreateTabUiState,
    actions: CreateTabActions,
    showPreview: Boolean,
    fretPadDisplay: FretPadDisplay,
    onFretPadDisplayChange: (FretPadDisplay) -> Unit,
    /** Changes the instrument or tuning of the staff in this section */
    onChangeStaffTuning: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        if (showPreview) {
            TabPreview(state)
        } else if (state.tabLoad == TabLoad.Loading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else if (state.tabLoad == TabLoad.Failed) {
            Box(modifier = Modifier.align(Alignment.Center).readableWidth().padding(horizontal = 16.dp)) {
                ErrorCard(stringResource(id = R.string.message_tab_to_change_not_loaded)) {
                    TextButton(onClick = actions::retryTabLoad) {
                        Text(stringResource(id = R.string.generic_action_try_again))
                    }
                }
            }
        } else {
            DocumentEditor(
                state = state.editor,
                actions = actions,
                modifier = Modifier.fillMaxSize(),
                changeTuningLabel = when {
                    state.canChangeType -> stringResource(id = R.string.action_change_instrument_or_tuning)
                    state.tunings.isNotEmpty() -> stringResource(id = R.string.action_change_tuning)
                    else -> null
                },
                onChangeStaffTuning = onChangeStaffTuning,
                fretPadDisplay = fretPadDisplay,
                onFretPadDisplayChange = onFretPadDisplayChange,
            )
        }
    }
}

/** The tab as it will look once it's submitted */
@Composable
private fun TabPreview(state: CreateTabUiState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        val textMeasurer = rememberTabTextMeasurer()
        state.preview.forEach { block ->
            TabContentBlockView(
                block = block,
                fontSizeSp = 14f,
                fontStyle = state.fontStyle,
                textMeasurer = textMeasurer,
                onChordClick = {}
            )
        }
    }
}

/** The sheet to change [detail] of the tab, or nothing if it's null */
@Composable
internal fun TabDetailSheets(state: CreateTabUiState, actions: CreateTabActions, detail: TabDetail?, onDismiss: () -> Unit) {
    when (detail) {
        null -> {}
        TabDetail.Song -> SongPickerSheet(state = state, actions = actions, onDismiss = onDismiss)
        else -> TabDetailSheet(
            detail = detail,
            kind = state.kind,
            difficulty = state.difficulty,
            tuning = state.tuning,
            tunings = state.tunings,
            capo = state.capo,
            versionDescription = state.versionDescription,
            summary = state.summary,
            detailsRevision = state.detailsRevision,
            actions = actions,
            onDismiss = {
                if (detail == TabDetail.Tuning) actions.tuningSheetClosed()
                onDismiss()
            },
        )
    }
}

/** The sheet to change the instrument or tuning of the staff in section [sectionIndex] */
@Composable
internal fun ChangeStaffTuningSheet(state: CreateTabUiState, actions: CreateTabActions, sectionIndex: Int, onDismiss: () -> Unit) {
    StaffTuningSheet(
        kind = state.kind,
        tuning = state.tuning,
        tunings = state.tunings,
        canChangeInstrument = state.canChangeType,
        otherStavesHaveNotes = state.editor.content.hasNotesOutside(sectionIndex),
        onChange = { kind, tuning, wholeTab ->
            onDismiss()
            actions.changeStaffTuning(sectionIndex, kind, tuning, wholeTab)
        },
        onDismiss = onDismiss,
    )
}

/** Says how many drafts the user has ([count]), and opens the list of them */
@Composable
private fun DraftsLine(count: Int, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick, role = Role.Button)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
    ) {
        Icon(Icons.Default.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            text = pluralStringResource(R.plurals.message_you_have_drafts, count, count),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

/** Preview of [DraftsLine] */
@Preview(showBackground = true)
@Composable
private fun DraftsLinePreview() {
    AppTheme {
        DraftsLine(count = 3, onClick = {})
    }
}
