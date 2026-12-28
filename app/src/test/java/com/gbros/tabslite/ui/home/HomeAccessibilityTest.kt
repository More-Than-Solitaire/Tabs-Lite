package com.gbros.tabslite.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.TextLayoutResult
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.common.SongSelectionActions
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Home and its menu with a screen reader and with text at 200%, on a phone */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-port-xhdpi")
class HomeAccessibilityTest {
    /** Shows the screens */
    @get:Rule
    val compose = createComposeRule()

    /** Matches a progress indicator */
    private val isProgress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

    /** Shows [content] with text at [fontScale] times its normal size, set for the device since a dialog doesn't inherit a density */
    private fun show(fontScale: Float = 1f, content: @Composable () -> Unit) {
        RuntimeEnvironment.setFontScale(fontScale)
        compose.setContent { AppTheme(content = content) }
    }

    /** Shows Home with an import [importProgress] of the way through, or none at 0 */
    private fun showHome(importProgress: Float = 0f, fontScale: Float = 1f) = show(fontScale) {
        HomeScreen(HomeUiState(importProgress = importProgress), TabsSearchBarState(query = ""), HomeActions(), SongSelectionActions(), HomeNavigation())
    }

    /** Shows the menu */
    private fun showMenu(fontScale: Float) = show(fontScale) {
        MainMenuDialog(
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

    /** How the text [text] was laid out */
    private fun layoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode().config
            .getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!(results)
        return results.single()
    }

    @Test
    fun theMenuButtonIsNamedAndOnlyShowsProgressDuringAnImport() {
        showHome()
        compose.onNode(hasContentDescription("Menu") and hasClickAction()).assertExists()
        compose.onNode(isProgress, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun anImportShowsItsProgressOnTheMenuButton() {
        showHome(importProgress = 0.5f)
        compose.onNode(isProgress, useUnmergedTree = true).assertExists()
    }

    @Test
    fun pageNamesStayOnOneLineWithLargeText() {
        showHome(fontScale = 2f)
        for (name in listOf("Favorites", "Popular", "Playlists")) {
            val layout = layoutOf(name)
            assertEquals(name, 1, layout.lineCount)
            assertFalse("$name is cut off", layout.hasVisualOverflow)
        }
    }

    @Test
    fun createAndImportStackWhenTheirTextDoesNotFit() {
        showMenu(fontScale = 2f)
        assertTrue(compose.onNodeWithText("Import tab").getUnclippedBoundsInRoot().top >= compose.onNodeWithText("Create tab").getUnclippedBoundsInRoot().bottom)
        for (name in listOf("Create tab", "Import tab")) {
            assertEquals("$name is cut off or wrapped", name.length, layoutOf(name).getLineEnd(0))
        }
    }

    @Test
    fun createAndImportAreSideBySideWhenTheyFit() {
        showMenu(fontScale = 1f)
        assertEquals(compose.onNodeWithText("Create tab").getUnclippedBoundsInRoot().top, compose.onNodeWithText("Import tab").getUnclippedBoundsInRoot().top)
    }

    @Test
    fun theLastPlaylistScrollsClearOfTheCreateButton() {
        val playlists = (1..30).map { Playlist(it, true, "Playlist $it", 0, 0, "") }
        show {
            PlaylistListView(items = playlists.map(PlaylistsItem::OfPlaylist), sharedSyncIds = emptySet(), onCreatePlaylist = { _, _ -> }, onNavigateToPlaylist = {}, onNavigateToSavedSearch = {})
        }
        // the space above, the playlists, and the space below
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(playlists.size + 1)
        val last = compose.onNodeWithText("Playlist 30").getUnclippedBoundsInRoot()
        val button = compose.onNodeWithContentDescription("Create", substring = true, ignoreCase = true).getUnclippedBoundsInRoot()
        assertTrue("the playlist ends at ${last.bottom}, the button starts at ${button.top}", last.bottom <= button.top)
    }
}
