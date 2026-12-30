package com.gbros.tabslite.ui.home

import com.gbros.tabslite.ui.common.SignInPrompt
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import com.gbros.tabslite.utilities.launchFilePicker
import android.content.Context
import android.content.Intent
import com.gbros.tabslite.utilities.hasHardwareKeyboard
import com.gbros.tabslite.utilities.KeyboardShortcutHelp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.create.TAB_FILE_MIME_TYPES
import com.gbros.tabslite.data.FolderImportState
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.utilities.openWebPage
import com.gbros.tabslite.utilities.tryOpenUri

/** The MIME type of a backup file */
private const val BACKUP_MIME_TYPE = "application/json"
/** The file name a new backup is given to start with */
private const val BACKUP_FILE_NAME = "tabslite_backup.json"

/** Picks where to save a backup, among places a file can be written to */
private class CreateBackupFile : ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE) {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).addCategory(Intent.CATEGORY_OPENABLE)
}

/**
 * The home screen's main menu while [visible], and what its rows open from the home screen itself (the file
 * pickers for backups and for importing a tab, and the feedback form). Every row closes the menu.
 */
@Composable
fun HomeMenu(
    visible: Boolean,
    onDismiss: () -> Unit,
    state: HomeUiState,
    actions: HomeActions,
    navigation: HomeNavigation,
    /** Opens the tuner, or null to hide it on a device without a microphone */
    onNavigateToTuner: (() -> Unit)?,
) {
    val context = LocalContext.current
    // kept while the file picker is open, which can outlive this activity
    var exportSettings by rememberSaveable { mutableStateOf(true) }
    val exportPlaylistsPicker = rememberLauncherForActivityResult(remember { CreateBackupFile() }) { destination ->
        destination?.let { actions.onExportPlaylists(it.toString(), exportSettings) }  // null when the user cancelled
    }
    val importPlaylistsPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { file ->
        file?.let { actions.onImportPlaylists(it.toString()) }
    }
    var showExportBackup by rememberSaveable { mutableStateOf(false) }
    if (showExportBackup) {
        ExportBackupDialog(
            onExport = { includeSettings ->
                showExportBackup = false
                exportSettings = includeSettings
                exportPlaylistsPicker.launchFilePicker(context, BACKUP_FILE_NAME)
            },
            onDismiss = { showExportBackup = false },
        )
    }
    if (state.askToRestoreSettings) {
        ImportBackupDialog(onImport = actions.onConfirmImport, onDismiss = actions.onCancelImport)
    }
    // the user picks the tab's song next, then the file fills in the editor
    val importTabPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        file?.let { navigation.toCreateTab(it.toString()) }
    }

    val importFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        folder?.let { actions.folderImport.onScan(it.toString()) }
    }
    var showSignInToImportFolder by rememberSaveable { mutableStateOf(false) }
    if (showSignInToImportFolder) {
        SignInPrompt(
            text = R.string.message_import_folder_sign_in,
            onNavigateToSignIn = navigation.toAccount,
            onDismiss = { showSignInToImportFolder = false },
            onSignedIn = { importFolderPicker.launchFilePicker(context, null) },
        )
    }
    var importProgressHidden by rememberSaveable { mutableStateOf(false) }
    // the next import's progress shows, whether or not this one's was hidden
    LaunchedEffect(state.folderImport.stage) { if (state.folderImport.stage != FolderImportState.Stage.Running) importProgressHidden = false }
    ImportFolderDialog(
        state = state.folderImport,
        actions = actions.folderImport,
        onOpenPlaylist = navigation.toPlaylist,
        progressHidden = importProgressHidden,
        onHideProgress = { importProgressHidden = true },
    )

    // before the file picker, Import tab says which files it reads, until the user asks not to be told again
    var showImportTabFormats by rememberSaveable { mutableStateOf(false) }
    if (showImportTabFormats) {
        ImportTabFormatsDialog(
            onContinue = {
                showImportTabFormats = false
                importTabPicker.launchFilePicker(context, TAB_FILE_MIME_TYPES)
            },
            onDontShowAgain = {
                showImportTabFormats = false
                actions.onDismissImportTabFormats()
                importTabPicker.launchFilePicker(context, TAB_FILE_MIME_TYPES)
            },
            onDismiss = { showImportTabFormats = false },
        )
    }

    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    if (showFeedbackSheet) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title),
            defaultEmail = state.accountEmail,
            isPro = state.isPlus,
            onSend = { message, email, screenshot ->
                showFeedbackSheet = false
                actions.onSendFeedback(message, email, screenshot)
            },
            onDismiss = { showFeedbackSheet = false }
        )
    }

    if (!visible) return

    val uriHandler = LocalUriHandler.current
    fun closingMenu(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    MainMenuDialog(
        newResponses = state.newResponses,
        onNewResponsesClicked = closingMenu {
            val only = state.newResponses.singleOrNull()
            if (only != null) navigation.toTab(only.tabId, TabSource.REVIEW_RESPONSE) else navigation.toReviewResponses()
        },
        onDismissRequest = onDismiss,
        // without accounts, tabs are created on the website
        onCreateTabClicked = closingMenu {
            val onWeb = state.createTabOnWebUrl
            if (onWeb == null) navigation.toCreateTab(null) else context.openWebPage(onWeb)
        },
        draftCount = state.draftCount,
        onDraftsClicked = closingMenu(navigation.toDrafts),
        onImportTabClicked = if (state.showImportTab) {
            closingMenu {
                if (state.showImportTabFormats) showImportTabFormats = true else importTabPicker.launchFilePicker(context, TAB_FILE_MIME_TYPES)
            }
        } else null,
        onImportFolderClicked = if (state.showImportTab) {
            closingMenu {
                if (!state.isSignedIn) {
                    showSignInToImportFolder = true
                } else if (state.folderImport.stage == FolderImportState.Stage.Running) {
                    importProgressHidden = false
                } else {
                    importFolderPicker.launchFilePicker(context, null)
                }
            }
        } else null,
        onNavigateToAccount = if (state.showAccount) closingMenu(navigation.toAccount) else null,
        showLeaveReview = state.showLeaveReview,
        onExportPlaylistsClicked = closingMenu { showExportBackup = true },
        onImportPlaylistsClicked = closingMenu { importPlaylistsPicker.launchFilePicker(context, BACKUP_MIME_TYPE) },
        onNavigateToTuner = onNavigateToTuner?.let { closingMenu(it) },
        onNavigateToAdvancedSettings = closingMenu(navigation.toAdvancedSettings),
        onKeyboardShortcutsClicked = if (hasHardwareKeyboard()) closingMenu(KeyboardShortcutHelp::showList) else null,
        // without accounts, feedback is an email
        onSendFeedbackClicked = closingMenu {
            if (!state.sendsFeedbackByEmail) {
                showFeedbackSheet = true
            } else {
                uriHandler.tryOpenUri(supportEmailUri(context, subject = "Tabs Lite feedback"))
            }
        }
    )
}
