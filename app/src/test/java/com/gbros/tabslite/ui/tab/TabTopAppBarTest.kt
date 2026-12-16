package com.gbros.tabslite.ui.tab

import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w384dp-h832dp-mdpi")
class TabTopAppBarTest {
    @get:Rule
    val compose = createComposeRule()

    /** With a Cast button the row of buttons is wide enough for the menu to fit at its left end, away from the edge */
    @Test
    fun theMenuOpensUnderItsButtonWhenThereIsACastButton() {
        compose.setContent {
            AppTheme {
                TabTopAppBar(
                    isFavorite = false,
                    title = "",
                    shareUrl = "",
                    allPlaylists = emptyList(),
                    selectedPlaylistTitle = null,
                    selectPlaylistConfirmButtonEnabled = false,
                    chordsPinned = false,
                    onNavigateBack = {},
                    castButton = { IconButton(onClick = {}) {} },
                    onReloadClick = {},
                    onAddToPlaylist = {},
                    onCreatePlaylist = { _, _ -> },
                    onPlaylistSelectionChange = {},
                    onFavoriteButtonClick = {},
                    onExport = { _, _ -> },
                    onEditTabClick = {},
                )
            }
        }
        val button = compose.onNodeWithContentDescription("More")
        button.performClick()

        val menuItem = compose.onNode(hasText("Reload") and hasClickAction()).fetchSemanticsNode()
        assertEquals(button.fetchSemanticsNode().rightOnScreen(), menuItem.rightOnScreen(), 8f)
    }

    private fun SemanticsNode.rightOnScreen() = positionOnScreen.x + size.width
}
