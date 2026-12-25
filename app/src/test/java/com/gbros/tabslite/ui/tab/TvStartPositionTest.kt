package com.gbros.tabslite.ui.tab

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.LocalIsTv
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where a tab starts on a TV: at the music if a phone opened it, since the phone has the rest */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land")
class TvStartPositionTest {
    /** Shows the tab screen */
    @get:Rule
    val compose = createComposeRule()

    /** Opens a 40-verse tab on a TV, at its content if [startAtContent], else at its header */
    private fun open(startAtContent: Boolean) {
        val text = (1..40).joinToString("\n\n") { "[Verse $it]\nline $it" }
        val noText: (String) -> Unit = {}
        compose.setContent {
            AppTheme {
                CompositionLocalProvider(LocalIsTv provides true) {
                    TabScreen(
                        state = TabUiState(
                            loadingState = LoadingState.Success,
                            tab = Tab("1", songName = "Creep", artistName = "Radiohead", difficulty = "novice"),
                            content = TabContent(text).contentBlocks,
                            fontSizeSp = 20f,
                        ),
                        startAtContent = startAtContent,
                        onNavigateBack = {}, onNavigateToTabByTabId = noText, onArtistClicked = { _, _ -> },
                        onPlaylistNextSongClick = {}, onPlaylistPreviousSongClick = {},
                        onTransposeUpClick = {}, onTransposeDownClick = {}, onTransposeResetClick = {},
                        onTextClick = { _, _ -> }, onZoom = {}, onZoomFinished = {}, onChordDetailsDismiss = {},
                        onAutoscrollSliderValueChange = {}, onAutoscrollButtonClick = {}, onAutoscrollSliderValueChangeFinished = {},
                        onReload = {}, onFavoriteButtonClick = {}, onAddPlaylistDialogPlaylistSelected = {}, onAddToPlaylist = {},
                        onCreatePlaylist = { _, _ -> }, onInstrumentSelected = {}, onTuningSelected = {},
                        onUseFlatsToggled = { _, _ -> }, onChordsPinnedToggled = { _, _ -> }, onExport = { _, _ -> },
                        onUserMessageShown = {}, onRate = {}, onSignInToRate = {}, onNavigateToAccount = {},
                        onNewVersionClick = { _, _, _ -> }, onSuggestFixClick = { _, _, _ -> },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun aTabAPhoneOpenedStartsAtTheMusic() {
        open(startAtContent = true)
        compose.onNodeWithText("Verse 1]", substring = true).assertIsDisplayed()
        compose.onNodeWithText("E A D G B E", substring = true).assertDoesNotExist()
    }

    @Test
    fun aTabOpenedOnTheTvStartsAtItsHeader() {
        open(startAtContent = false)
        compose.onNodeWithText("E A D G B E", substring = true).assertIsDisplayed()
    }
}
