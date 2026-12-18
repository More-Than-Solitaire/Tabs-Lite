package com.gbros.tabslite.ui.tab

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The phone's remote for a tab on the TV ([TabRemote]), with the piano chords pinned */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port")
class TabRemoteTest {
    /** Shows the remote */
    @get:Rule
    val compose = createComposeRule()

    /** What the remote asked for, in words, oldest first */
    private val asked = mutableListOf<String>()

    /** Shows the remote for [tab], in a playlist with a next song, with the TV showing [tv] (null while waiting for it) */
    private fun show(tv: CastTvMessage.State? = CastTvMessage.State(tabId = "1", title = "Wonderwall", transpose = 2, useFlats = true, chords = listOf("G", "C")), tab: Tab = Tab("1", songName = "Wonderwall")) {
        compose.setContent {
            AppTheme {
                TabRemote(
                    state = TabUiState(
                        tab = tab,
                        chords = TabChordsUiState(
                            instrument = Instrument.Piano,
                            pinnedInPortrait = true,
                            pinnedPianoChords = listOf("G", "C").mapNotNull { PianoChord.voicings(it)?.firstOrNull() },
                        ),
                        playlist = TabPlaylistUiState(title = "Campfire", nextEntryId = 2),
                    ),
                    remote = TabRemoteUiState(tvName = "Den", tv = tv),
                    actions = TabRemoteActions(
                        onStop = {}, onPlayPause = {}, onPage = {}, onSeek = {}, onTranspose = {}, onSimplify = {},
                        onUseFlats = { asked += "flats $it" },
                        onZoom = {}, onSpeed = {}, onRetry = {},
                        onPinChords = { pin, landscape -> asked += "pin $pin" + if (landscape) " in landscape" else "" },
                    ),
                    onNavigateBack = {},
                    onChordClick = { asked += "chord $it" },
                    menu = TabRemoteMenuActions(onFavorite = { asked += "favorite" }),
                )
            }
        }
    }

    @Test
    fun theChordButtonsDoWhatTheySay() {
        show()
        compose.onNodeWithText("Use flats").performClick()
        compose.onNodeWithText("Chords").performClick()
        compose.onNodeWithText("G").performClick()
        assertEquals(listOf("flats false", "pin false", "chord G"), asked)
    }

    @Test
    fun theTabCanBeShared() {
        show()
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Share").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun favoritesAndPlaylistsAreInTheMenu() {
        show()
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Add to playlist").assertIsDisplayed()
        compose.onNodeWithText("Add to favorites").performClick()
        assertEquals(listOf("favorite"), asked)
    }

    @Test
    fun theMenuOnlySharesAndSendsFeedbackWhileTheTvShowsAnotherTab() {
        show(tv = CastTvMessage.State(tabId = "2", title = "Yesterday"), tab = Tab("1", songName = "Wonderwall", capo = 2))
        compose.onNodeWithContentDescription("More").performClick()
        // Favorites and playlists are for the phone's own tab; the one on the TV can still be shared
        compose.onNodeWithText("Add to favorites").assertDoesNotExist()
        compose.onNodeWithText("Share").assertIsDisplayed()
        compose.onNodeWithText("Send feedback").assertIsDisplayed()
        compose.onNodeWithText("Capo: 2nd Fret").assertDoesNotExist()
    }

    @Test
    fun feedbackCanBeSentWhileWaitingForTheTv() {
        show(tv = null)
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Send feedback").assertIsDisplayed()
    }

    @Test
    fun theCapoAndTuningAreShown() {
        show(tab = Tab("1", songName = "Wonderwall", capo = 2, tuning = "D A D G B E"))
        compose.onNodeWithText("Capo: 2nd Fret · Tuning: D A D G B E").assertIsDisplayed()
    }

    @Test
    fun controlsWaitForTheTv() {
        show(tv = null)
        compose.onNodeWithContentDescription("Start autoscroll").assertIsNotEnabled()
        compose.onNodeWithText("Use flats").assertIsNotEnabled()
        // the fingerings are on the phone
        compose.onNodeWithText("Chords").assertIsEnabled()
        compose.onNodeWithText("Stop").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun pinnedChordsDontCoverTheControlsInLandscape() {
        show()
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        for (button in listOf("Start autoscroll", "Page down", "Next song in playlist")) {
            val bounds = compose.onNodeWithContentDescription(button).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$button ends at ${bounds.bottom}", bounds.bottom <= screen.bottom)
        }
        val chord = compose.onNodeWithText("G").getUnclippedBoundsInRoot()
        val next = compose.onNodeWithContentDescription("Next song in playlist").getUnclippedBoundsInRoot()
        assertTrue("the chords are beside the controls", chord.left >= next.right)
        assertTrue(chord.left > 0.dp)
    }
}
