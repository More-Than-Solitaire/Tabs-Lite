package com.gbros.tabslite.ui.create

import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.DraftKind
import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.gbros.tabslite.utilities.launchFilePicker
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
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
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.tab.TabRoute
import com.gbros.tabslite.utilities.UsageMetrics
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

/** Write a new version of [songId] starting from the content of [tabId] */
fun NavController.navigateToPrefilledCreateTabContent(songId: String, tabId: String) {
    navigate(CreateTabContentRoute(songId, tabId))
}

/** Suggest a fix to the tab with [tabId] */
fun NavController.navigateToSuggestTabFix(songId: String, tabId: String) {
    navigate(CreateTabContentRoute(songId, editTabId = tabId))
}

/** Change the user's own private or pending tab in place */
fun NavController.navigateToEditOwnTab(songId: String, tabId: String) {
    navigate(CreateTabContentRoute(songId, editTabId = tabId, editOwn = true))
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

/** ChordPro files rarely have a MIME type the file picker knows, so any file can be picked */
internal val TAB_FILE_MIME_TYPES = arrayOf("*/*")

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
            navigation = CreateTabNavigation(
                onBack = onNavigateBack,
                onOpenTab = onNavigateToTabByTabId,
                onSignIn = onNavigateToSignIn,
                onOpenGuide = onNavigateToGuide,
                onNewVersion = onNavigateToVersionOfFix,
                onOpenDrafts = onNavigateToDrafts,
            ),
            openReview = route.review,
            onImportFile = { uri -> viewModel.importFile { readImportedFile(contentResolver, uri) } },
        )
    }
}

/** Where the tab editor leads */
class CreateTabNavigation(
    /** Closes the editor */
    val onBack: () -> Unit = {},
    /** Opens the tab with this ID, once it's submitted */
    val onOpenTab: (String) -> Unit = {},
    /** Opens the account screen, to sign in and submit */
    val onSignIn: () -> Unit = {},
    /** Opens the guide to writing tabs */
    val onOpenGuide: () -> Unit = {},
    /** Opens a new version of the tab that a fix was started for */
    val onNewVersion: (NewVersionOf) -> Unit = {},
    /** Opens the list of drafts */
    val onOpenDrafts: () -> Unit = {},
)

/**
 * One screen for writing a tab: its details as chips along the top, the editor (or a preview of the
 * tab) filling the rest, and a review sheet with anything still missing before submitting
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateTabContentScreen(
    state: CreateTabUiState,
    actions: CreateTabActions,
    navigation: CreateTabNavigation,
    /** Whether the review sheet is open to start with */
    openReview: Boolean = false,
    /** Replaces the content with the tab file at the URI that the user picked */
    onImportFile: (uri: String) -> Unit = {},
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    var showPreview by rememberSaveable { mutableStateOf(false) }
    var openDetail by rememberSaveable { mutableStateOf<TabDetail?>(null) }
    // the section of the staff whose instrument or tuning is being changed
    var tuningStaff by rememberSaveable { mutableStateOf<Int?>(null) }
    var showReview by rememberSaveable { mutableStateOf(openReview) }
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    KeepScreenOn()
    val context = LocalContext.current
    val importFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) onImportFile(file.toString())
    }

    // back from signing in to submit: carry on where the user was
    var reviewAfterSignIn by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.isSignedIn) {
        if (state.isSignedIn && reviewAfterSignIn) {
            reviewAfterSignIn = false
            showReview = true
        }
    }

    // leaving would lose what the user changed, so ask first
    var draftQuestion by rememberSaveable { mutableStateOf<DraftQuestion?>(null) }
    val leave = { if (state.hasUnsavedChanges) draftQuestion = DraftQuestion.SaveBeforeLeaving else navigation.onBack() }
    BackHandler(enabled = state.hasUnsavedChanges) { draftQuestion = DraftQuestion.SaveBeforeLeaving }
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
    DraftQuestionDialog(
        question = draftQuestion,
        onSaveDraft = {
            draftQuestion = null
            actions.saveDraft()
        },
        onDiscardAndLeave = {
            draftQuestion = null
            actions.discardDraft()
            navigation.onBack()
        },
        onLoadLatest = {
            draftQuestion = null
            actions.loadLatestVersion()
        },
        onKeepEditing = { draftQuestion = null },
    )
    LaunchedEffect(state.draftSaved) { if (state.draftSaved) navigation.onBack() }
    LaunchedEffect(state.newVersionOf) { state.newVersionOf?.let(navigation.onNewVersion) }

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
            if (isEditOwn) navigation.onBack()
        }
    }
    SubmittedDialog(state, onBack = navigation.onBack, onOpenTab = navigation.onOpenTab)
    SubmitErrorDialog(state)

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
            CreateTabTopBar(
                state = state,
                showPreview = showPreview,
                onBack = leave,
                onSendFeedback = {
                    keyboardController?.hide()
                    showFeedbackSheet = true
                },
                onTogglePreview = {
                    keyboardController?.hide()
                    if (!showPreview) actions.closeFretPad()
                    showPreview = !showPreview
                },
                onImport = {
                    keyboardController?.hide()
                    importFilePicker.launchFilePicker(context, TAB_FILE_MIME_TYPES)
                },
            )
            CreateTabNotices(
                state = state,
                actions = actions,
                showPreview = showPreview,
                onLoadLatest = { draftQuestion = DraftQuestion.LoadLatest },
                onDiscardDraft = { draftQuestion = DraftQuestion.Discard },
                onOpenDrafts = navigation.onOpenDrafts,
                onOpenGuide = navigation.onOpenGuide,
            )
            TabDetailChips(
                isFix = state.mode == CreateTabMode.SuggestFix,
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

        CreateTabBody(
            state = state,
            actions = actions,
            showPreview = showPreview,
            fretPadDisplay = fretPadDisplay,
            onFretPadDisplayChange = { fretPadDisplay = it },
            onChangeStaffTuning = { tuningStaff = it },
            modifier = Modifier.weight(1f),
        )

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

    TabDetailSheets(state = state, actions = actions, detail = openDetail, onDismiss = { openDetail = null })

    tuningStaff?.let { sectionIndex ->
        ChangeStaffTuningSheet(state = state, actions = actions, sectionIndex = sectionIndex, onDismiss = { tuningStaff = null })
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
                navigation.onSignIn()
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
