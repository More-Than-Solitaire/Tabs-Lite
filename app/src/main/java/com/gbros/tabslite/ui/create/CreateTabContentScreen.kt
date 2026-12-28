package com.gbros.tabslite.ui.create

import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.DraftKind
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.ListMaxWidth
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import androidx.compose.material.icons.filled.Feedback
import com.gbros.tabslite.ui.tab.TabContentBlockView
import com.gbros.tabslite.ui.tab.rememberTabTextMeasurer
import com.gbros.tabslite.ui.tab.TabRoute
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.ui.theme.AppTheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import com.gbros.tabslite.utilities.NoSearchShortcut
import com.gbros.tabslite.utilities.OnKeyboardShortcut
import com.gbros.tabslite.utilities.handleShortcut
import com.gbros.tabslite.utilities.modifiers
import com.gbros.tabslite.utilities.KeepScreenOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.serialization.Serializable

/** The tab editor's route: writing a new tab or version, suggesting a fix, or changing the user's own tab */
@Serializable
data class CreateTabContentRoute(
    /** The song the tab is for, or null to pick it in the editor */
    val songId: String? = null,
    /** The tab whose content a new version starts from, or null */
    val tabId: String? = null,
    /** The tab to suggest a fix to (or change in place, with [editOwn]), or null for a new tab or version */
    val editTabId: String? = null,
    /** A tab file whose content (and capo, if it names one) fills in the editor, or null */
    val importUri: String? = null,
    /** Whether [editTabId] is the user's own private or pending tab, changed in place instead of as a fix */
    val editOwn: Boolean = false,
    /** What the song picker searches for to start with, when [songId] is null */
    val songQuery: String? = null,
    /** Whether to open on the review sheet, going on from the one of a fix that became this new version */
    val review: Boolean = false,
    /** The editor of the draft to carry on from ([DraftSummary.editor]), or null to start fresh (or, changing a tab, from its draft) */
    val draft: String? = null,
)

/**
 * Write a new tab, picking its song in the editor. [songQuery] is what the song picker searches for to start
 * with; [importUri] is a tab file to fill in the editor (and the song picker, with the song it names).
 */
fun NavController.navigateToCreateTab(importUri: String? = null, songQuery: String? = null) {
    navigate(CreateTabContentRoute(importUri = importUri, songQuery = songQuery))
}

/** Write a new tab for the song with [songId], filled in from the tab file at [importUri] if given */
fun NavController.navigateToCreateTabContent(songId: String, importUri: String? = null) {
    navigate(CreateTabContentRoute(songId, importUri = importUri))
}

/** Write a new version of [songId] starting from the content of [tabId] (or of the file at [importUri]) */
fun NavController.navigateToPrefilledCreateTabContent(songId: String, tabId: String, importUri: String? = null) {
    navigate(CreateTabContentRoute(songId, tabId, importUri = importUri))
}

/** Suggest a fix to the tab with [tabId], filled in from the file at [importUri] if given */
fun NavController.navigateToSuggestTabFix(songId: String, tabId: String, importUri: String? = null) {
    navigate(CreateTabContentRoute(songId, editTabId = tabId, importUri = importUri))
}

/** Change the user's own private or pending tab in place */
fun NavController.navigateToEditOwnTab(songId: String, tabId: String, importUri: String? = null) {
    navigate(CreateTabContentRoute(songId, editTabId = tabId, importUri = importUri, editOwn = true))
}

/** Carry on writing [draft] where the user left off */
fun NavController.navigateToDraft(draft: DraftSummary) {
    val startedFrom = draft.startedFrom
    navigate(
        when (draft.kind) {
            DraftKind.NewTab -> CreateTabContentRoute(songId = startedFrom, draft = draft.editor)
            DraftKind.NewVersion -> CreateTabContentRoute(draft.songId, tabId = startedFrom, draft = draft.editor)
            DraftKind.Fix -> CreateTabContentRoute(draft.songId, editTabId = startedFrom, draft = draft.editor)
            DraftKind.OwnTab -> CreateTabContentRoute(draft.songId, editTabId = startedFrom, editOwn = true, draft = draft.editor)
        }
    )
}

/** Go on with a fix as [version], replacing the fix's editor in the back stack; the new one opens its draft */
fun NavController.navigateToVersionOfFix(version: NewVersionOf) {
    navigate(CreateTabContentRoute(version.songId, version.tabId, review = version.openReview, draft = version.draft)) {
        popUpTo<CreateTabContentRoute> { inclusive = true }
    }
}

/** Open the tab that was just created, replacing the editor (which can no longer submit) in the back stack */
fun NavController.navigateToCreatedTab(tabId: String) {
    navigate(TabRoute(tabId, source = UsageMetrics.TabSource.CREATED.value)) {
        popUpTo<CreateTabContentRoute> { inclusive = true }
    }
}

/** The most of an imported file that's read: tabs are a few kilobytes, so anything bigger isn't one */
private const val MAX_IMPORT_BYTES = 1_000_000

/** Reads the tab file at [uri] that the user picked to import, as text; throws IOException if it can't be opened or is too big */
internal suspend fun readImportedFile(contentResolver: ContentResolver, uri: String): String = withContext(Dispatchers.IO) {
    val input = contentResolver.openInputStream(Uri.parse(uri)) ?: throw IOException("Couldn't open $uri")
    val bytes = ByteArrayOutputStream()
    input.use {
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = it.read(buffer)
            if (read < 0) break
            bytes.write(buffer, 0, read)
            if (bytes.size() > MAX_IMPORT_BYTES) throw IOException("The file is too big to be a tab")
        }
    }
    bytes.toString(Charsets.UTF_8.name())
}

/** Registers the tab editor's destination */
fun NavGraphBuilder.createTabContentScreen(
    onNavigateBack: () -> Unit,
    onNavigateToTabByTabId: (String) -> Unit,
    onNavigateToSignIn: () -> Unit,
    onNavigateToGuide: () -> Unit,
    onNavigateToVersionOfFix: (NewVersionOf) -> Unit,
    onNavigateToDrafts: () -> Unit,
) {
    composable<CreateTabContentRoute> { navBackStackEntry ->
        val route = navBackStackEntry.toRoute<CreateTabContentRoute>()
        val context = LocalContext.current
        val app = context.appContainer
        // the application's, so the ViewModel doesn't keep the activity. Read permission for a picked file is the app's.
        val contentResolver = context.applicationContext.contentResolver
        val importFile: (suspend () -> String)? = route.importUri?.let { uri -> { readImportedFile(contentResolver, uri) } }
        val viewModel = viewModel {
            CreateTabViewModel(
                route.songId, route.tabId, route.editTabId, app.tabs, app.playlists, app.settings, app.account, app.feedback, app.reviews, app.editorClipboard,
                importFile = importFile, editOwn = route.editOwn, initialSongQuery = route.songQuery, draftToOpen = route.draft,
                // keeps the draft if the app's process is stopped while it's in the background
                savedState = createSavedStateHandle(),
            )
        }
        val state by viewModel.state.collectAsStateWithLifecycle()

        CreateTabContentScreen(
            state = state,
            actions = viewModel,
            navigateBack = onNavigateBack,
            navigateToTabByTabId = onNavigateToTabByTabId,
            onSignIn = onNavigateToSignIn,
            onOpenGuide = onNavigateToGuide,
            onOpenNewVersion = onNavigateToVersionOfFix,
            onOpenDrafts = onNavigateToDrafts,
            openReview = route.review,
        )
    }
}

/**
 * One screen for writing a tab: its details as chips along the top, the editor (or a preview of the
 * tab) filling the rest, and a review sheet with anything still missing before submitting
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateTabContentScreen(
    state: CreateTabUiState,
    actions: CreateTabActions,
    navigateBack: () -> Unit,
    navigateToTabByTabId: (String) -> Unit,
    onSignIn: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenNewVersion: (NewVersionOf) -> Unit = {},
    /** Opens the list of drafts */
    onOpenDrafts: () -> Unit = {},
    /** Whether the review sheet is open to start with */
    openReview: Boolean = false,
) {
    val isFix = state.mode == CreateTabMode.SuggestFix
    val keyboardController = LocalSoftwareKeyboardController.current
    var showPreview by rememberSaveable { mutableStateOf(false) }
    var openDetail by rememberSaveable { mutableStateOf<TabDetail?>(null) }
    // the section of the staff whose instrument or tuning is being changed
    var tuningStaff by rememberSaveable { mutableStateOf<Int?>(null) }
    var showReview by rememberSaveable { mutableStateOf(openReview) }
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    KeepScreenOn()

    // back from signing in to submit: carry on where the user was
    var reviewAfterSignIn by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.isSignedIn) {
        if (state.isSignedIn && reviewAfterSignIn) {
            reviewAfterSignIn = false
            showReview = true
        }
    }

    // leaving would lose what the user changed, so ask first
    var askToSaveDraft by rememberSaveable { mutableStateOf(false) }
    var askToDiscardDraft by rememberSaveable { mutableStateOf(false) }
    val leave = { if (state.hasUnsavedChanges) askToSaveDraft = true else navigateBack() }
    BackHandler(enabled = state.hasUnsavedChanges) { askToSaveDraft = true }
    // declared after, so it goes first: Back closes the preview before leaving
    BackHandler(enabled = showPreview) { showPreview = false }
    // and the fret pad, as it does the keyboard
    BackHandler(enabled = state.editor.fretPadOpen, onBack = actions::closeFretPad)
    var fretPadDisplay by rememberFretPadDisplay()
    NoSearchShortcut()
    OnKeyboardShortcut { event ->
        val saves = event.key == Key.S && event.modifiers.ctrlOnly && !event.modifiers.shift
        handleShortcut(event, Unit.takeIf { saves }) {
            if (event.nativeKeyEvent.repeatCount == 0) actions.saveDraftInPlace()
            true
        }
    }
    val discardAndLeave = {
        askToSaveDraft = false
        askToDiscardDraft = false
        actions.discardDraft()
        navigateBack()
    }
    if (askToSaveDraft) {
        SaveDraftDialog(
            onSaveDraft = {
                askToSaveDraft = false
                actions.saveDraft()
            },
            onDiscard = discardAndLeave,
            onKeepEditing = { askToSaveDraft = false },
        )
    }
    if (askToDiscardDraft) DiscardDraftDialog(onDiscard = discardAndLeave, onKeepEditing = { askToDiscardDraft = false })
    var askToLoadLatest by rememberSaveable { mutableStateOf(false) }
    if (askToLoadLatest) {
        DiscardDraftDialog(
            onDiscard = {
                askToLoadLatest = false
                actions.loadLatestVersion()
            },
            onKeepEditing = { askToLoadLatest = false },
        )
    }
    LaunchedEffect(state.draftSaved) { if (state.draftSaved) navigateBack() }
    LaunchedEffect(state.newVersionOf) { state.newVersionOf?.let(onOpenNewVersion) }

    var successDialogSuppressed by rememberSaveable { mutableStateOf(false) }
    // tablature needs a tuning, to name its strings
    LaunchedEffect(state.askForTuning) {
        if (state.askForTuning) {
            keyboardController?.hide()
            openDetail = TabDetail.Tuning
        }
    }
    val isEditOwn = state.mode == CreateTabMode.EditOwn
    LaunchedEffect(state.submissionStatus) {
        if (state.submissionStatus is LoadingState.Success) {
            showReview = false
            // the changes show on the tab as soon as it's saved
            if (isEditOwn) navigateBack()
        }
    }
    if (state.submissionStatus is LoadingState.Success && !successDialogSuppressed && !isEditOwn) {
        if (isFix) {
            AlertDialog(
                onDismissRequest = navigateBack,
                title = { Text(stringResource(id = if (state.wasPublished) R.string.message_fix_published_title else R.string.message_fix_submitted_title)) },
                text = {
                    val message = when {
                        state.wasPublished -> R.string.message_fix_published_description
                        state.publishes -> R.string.message_fix_not_published
                        else -> R.string.message_fix_submitted_description
                    }
                    Text(stringResource(id = message))
                },
                confirmButton = {
                    TextButton(onClick = navigateBack) {
                        Text(stringResource(id = R.string.generic_action_close))
                    }
                }
            )
        } else {
            val openNewTab = {
                successDialogSuppressed = true
                state.createdTabId?.let(navigateToTabByTabId) ?: navigateBack()
            }
            AlertDialog(
                onDismissRequest = openNewTab,
                title = { Text(stringResource(id = if (state.wasPublished) R.string.message_tab_published_title else R.string.message_tab_creation_success_title)) },
                text = {
                    val message = when {
                        state.wasPublished -> R.string.message_publish_tab
                        state.keepPrivate -> R.string.message_private_tab_creation_success_description
                        else -> R.string.message_tab_creation_success_description
                    }
                    Text(stringResource(id = message))
                },
                confirmButton = {
                    TextButton(onClick = openNewTab) {
                        Text(stringResource(id = R.string.action_navigate_to_new_tab))
                    }
                }
            )
        }
    }

    // saved, so a dismissed error doesn't come back when the screen is rotated
    var errorDialogSuppressed by rememberSaveable(state.submissionStatus) { mutableStateOf(false) }
    if (state.submissionStatus is LoadingState.Error && !errorDialogSuppressed) {
        val errorMessage = (state.submissionStatus as LoadingState.Error)
        AlertDialog(
            onDismissRequest = { errorDialogSuppressed = true },
            title = {
                Text(
                    stringResource(
                        id = when {
                            state.mode == CreateTabMode.SuggestFix -> R.string.action_suggest_fix
                            state.mode == CreateTabMode.EditOwn -> R.string.action_edit_own_tab
                            // it's still on its way, so it hasn't failed
                            errorMessage.message == Message.SharingQueued -> R.string.title_create_tab
                            else -> R.string.message_tab_creation_failed_title
                        }
                    )
                )
            },
            text = { Text(stringResource(id = errorMessage.message.stringRes()).format(errorMessage.errorDetails)) },
            confirmButton = {
                TextButton(onClick = { errorDialogSuppressed = true }) {
                    Text(stringResource(id = R.string.generic_action_close))
                }
            }
        )
    }

    // the keyboard leaves a phone held sideways no room for the text under everything else; Back closes it, and brings the rest back
    val writingInShortWindow = WindowInsets.isImeVisible && currentWindowSize().isShortAndWide
    Column(
        modifier = Modifier
            .fillMaxSize()
            // which the top app bar takes care of while it's there
            .then(if (writingInShortWindow) Modifier.statusBarsPadding() else Modifier)
            // a side navigation bar or a cutout, when the phone is held sideways
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .imePadding()
    ) {
        if (!writingInShortWindow) {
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
                navigationIcon = { BackButton(onClick = leave) },
                actions = {
                    IconButton(onClick = {
                        keyboardController?.hide()
                        showFeedbackSheet = true
                    }) {
                        Icon(Icons.Default.Feedback, contentDescription = stringResource(id = R.string.menu_action_send_feedback))
                    }
                    IconButton(onClick = {
                        keyboardController?.hide()
                        if (!showPreview) actions.closeFretPad()
                        showPreview = !showPreview
                    }) {
                        if (showPreview) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(id = R.string.action_edit_tab_content))
                        } else {
                            Icon(Icons.Default.Visibility, contentDescription = stringResource(id = R.string.generic_action_preview))
                        }
                    }
                }
            )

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
                        TextButton(onClick = { askToLoadLatest = true }) {
                            Text(stringResource(id = R.string.action_load_latest_version))
                        }
                    }
                }
            }

            // a tab that changed says it's a draft too, and there's little room for both
            if (state.isSavedDraft && !state.tabChangedSinceDraft) {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    InfoCard(stringResource(id = R.string.message_saved_draft)) {
                        TextButton(onClick = { askToDiscardDraft = true }) {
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

            TabDetailChips(
                isFix = isFix,
                difficulty = state.difficulty,
                tuning = state.tuning,
                capo = state.capo,
                hasDescription = state.versionDescription.isNotBlank(),
                hasSummary = state.summary.isNotBlank(),
                onOpen = { keyboardController?.hide(); openDetail = it },
                songName = if (state.canChangeSong) state.songName else null,
                kind = if (state.canChangeType) state.kind else null,
                hasTuning = state.tunings.isNotEmpty(),
                needsDescription = state.needsDescription,
            )
            HorizontalDivider()
        }

        Box(modifier = Modifier.weight(1f)) {
            if (showPreview) {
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
                    onChangeStaffTuning = { tuningStaff = it },
                    fretPadDisplay = fretPadDisplay,
                    onFretPadDisplayChange = { fretPadDisplay = it },
                )
            }
        }

        // the keyboard and the fret pad need the room while writing; the review button comes back once they close
        if (!WindowInsets.isImeVisible && !(state.editor.fretPadOpen && fretPadDisplay.showsPad)) {
            Button(
                onClick = { showReview = true },
                modifier = Modifier
                    .navigationBarsPadding()
                    .readableWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(stringResource(id = if (isEditOwn && !state.isResubmission && !state.publishes) R.string.action_review_and_save else R.string.action_review_and_submit))
            }
        }
    }

    if (openDetail == TabDetail.Song) {
        SongPickerSheet(state = state, actions = actions, onDismiss = { openDetail = null })
    } else openDetail?.let { detail ->
        TabDetailSheet(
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
                openDetail = null
            },
        )
    }

    tuningStaff?.let { sectionIndex ->
        StaffTuningSheet(
            kind = state.kind,
            tuning = state.tuning,
            tunings = state.tunings,
            canChangeInstrument = state.canChangeType,
            otherStavesHaveNotes = state.editor.content.hasNotesOutside(sectionIndex),
            onChange = { kind, tuning, wholeTab ->
                tuningStaff = null
                actions.changeStaffTuning(sectionIndex, kind, tuning, wholeTab)
            },
            onDismiss = { tuningStaff = null },
        )
    }

    if (showReview) {
        ReviewTabSheet(
            state = state,
            versionDescription = state.versionDescription,
            onFixProblem = { problem ->
                showReview = false
                showPreview = false
                openDetail = problem.detail()
            },
            onSubmit = actions::submitTab,
            onRetrySong = actions::retrySongDetails,
            onSignIn = {
                // the app may be closed while the user signs in, e.g. in their email app
                actions.keepDraftForSignIn()
                reviewAfterSignIn = true
                showReview = false
                onSignIn()
            },
            onDismiss = { showReview = false },
            onKeepPrivateChange = actions::keepPrivateUpdated,
            onMakeNewVersion = { actions.makeNewVersion() },
        )
    }

    if (showFeedbackSheet) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title),
            defaultEmail = state.accountEmail,
            isPro = state.isPlus,
            onSend = { message, email, screenshot ->
                showFeedbackSheet = false
                actions.sendFeedback(message, email, screenshot)
            },
            onDismiss = { showFeedbackSheet = false }
        )
    }

    UserMessageSnackbarHost(message = state.userMessage, onMessageShown = actions::onUserMessageShown, onAction = actions::onUserMessageAction)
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

/** Asks before throwing away the draft the user saved earlier */
@Composable
private fun DiscardDraftDialog(onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(id = R.string.title_discard_tab_changes)) },
        text = { Text(stringResource(id = R.string.message_discard_tab_changes)) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(stringResource(id = R.string.action_discard_tab_changes))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing) {
                Text(stringResource(id = R.string.action_keep_editing))
            }
        },
    )
}

/** Asks before leaving the screen would lose what the user changed, offering to save it as a draft */
@Composable
private fun SaveDraftDialog(onSaveDraft: () -> Unit, onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(id = R.string.title_save_tab_draft)) },
        text = { Text(stringResource(id = R.string.message_save_tab_draft)) },
        confirmButton = {
            TextButton(onClick = onSaveDraft) {
                Text(stringResource(id = R.string.action_save_tab_draft))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onKeepEditing) {
                    Text(stringResource(id = R.string.action_keep_editing))
                }
                TextButton(onClick = onDiscard) {
                    Text(stringResource(id = R.string.action_discard_tab_changes))
                }
            }
        },
    )
}

/** Preview of [SaveDraftDialog] */
@Preview
@Composable
private fun SaveDraftDialogPreview() {
    AppTheme {
        SaveDraftDialog(onSaveDraft = {}, onDiscard = {}, onKeepEditing = {})
    }
}
