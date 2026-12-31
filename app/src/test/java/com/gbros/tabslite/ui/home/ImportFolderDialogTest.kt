package com.gbros.tabslite.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.FolderImportState
import com.gbros.tabslite.data.FolderImportState.Stage
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What [ImportFolderDialog] says and offers at each step */
@RunWith(RobolectricTestRunner::class)
class ImportFolderDialogTest {
    /** Shows the dialog */
    @get:Rule
    val compose = createComposeRule()

    /** What the user tapped, in order */
    private val taps = mutableListOf<String>()

    /** Records what the user tapped */
    private val actions = object : FolderImportActions {
        override fun importFolder() {
            taps += "start"
        }

        override fun cancelFolderImport() {
            taps += "stop"
        }

        override fun onFolderImportClosed() {
            taps += "close"
        }
    }

    /** Shows the dialog for [state], with its progress hidden if [progressHidden] */
    private fun show(state: FolderImportState, progressHidden: Boolean = false) = compose.setContent {
        AppTheme {
            ImportFolderDialog(
                state,
                actions,
                onOpenPlaylist = { taps += "playlist $it" },
                progressHidden = progressHidden,
                onHideProgress = { taps += "hide" },
            )
        }
    }

    @Test
    fun itSaysTheTabsArePrivateBeforeImporting() {
        show(FolderImportState(Stage.Ready, "Gig", fileCount = 3, skippedCount = 1))

        compose.onNodeWithText("3 tab files in “Gig”.").assertIsDisplayed()
        compose.onNodeWithText("private tabs, which only you can see", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Import").performClick()
        assertEquals(listOf("start"), taps)
    }

    @Test
    fun anEmptyFolderCantBeImported() {
        show(FolderImportState(Stage.Ready, "Photos", skippedCount = 9))

        compose.onNodeWithText("No tab files found in “Photos”", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Import").assertDoesNotExist()
    }

    @Test
    fun aRunningImportCanBeHiddenOrStopped() {
        show(FolderImportState(Stage.Running, "Gig", fileCount = 3, doneCount = 1))

        compose.onNodeWithText("1 of 3 files").assertIsDisplayed()
        compose.onNodeWithText("Hide").performClick()
        compose.onNodeWithText("Stop").performClick()
        assertEquals(listOf("hide", "stop"), taps)
    }

    @Test
    fun hiddenProgressShowsNothing() {
        show(FolderImportState(Stage.Running, "Gig", fileCount = 3), progressHidden = true)

        compose.onNodeWithText("Stop").assertDoesNotExist()
    }

    @Test
    fun theResultListsWhatFailedAndOpensThePlaylist() {
        show(FolderImportState(Stage.Finished, "Gig", fileCount = 3, doneCount = 3, importedCount = 2, failedFiles = listOf("Creep.txt"), playlistId = 7))

        compose.onNodeWithText("Imported 2 tabs into the playlist “Gig”.").assertIsDisplayed()
        compose.onNodeWithText("• Creep.txt").assertIsDisplayed()
        compose.onNodeWithText("Open playlist").performClick()
        assertEquals(listOf("close", "playlist 7"), taps)
    }
}
