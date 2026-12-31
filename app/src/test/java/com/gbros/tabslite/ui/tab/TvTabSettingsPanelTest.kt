package com.gbros.tabslite.ui.tab

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Which rows of the TV's settings panel close it, before what they do */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvTabSettingsPanelTest {
    /** Shows the panel */
    @get:Rule
    val compose = createComposeRule()

    /** What the panel's rows did, in order, each with whether the panel was still open */
    private val done = mutableListOf<Pair<String, Boolean>>()

    /** The tab screen's sheets, with the panel open */
    private lateinit var sheets: TabSheets

    /** Records that [action] was done */
    private fun record(action: String) {
        done += action to sheets.tvSettings
    }

    /** Records the panel's actions */
    private val actions = object : TabActions, TabChordActions, TabAutoscrollActions {
        override fun onZoomFinished() = record("zoom")
        override fun onCompactSpacingChange(compact: Boolean) = record("compact $compact")
        override fun onReload() = record("reload")
        override fun onRate(stars: Int) = record("rate $stars")
        override fun onTransposeUpClick() = record("transpose")
        override fun onUseFlatsToggled(useFlats: Boolean, from: UseFlatsToggleLocation) = record("flats ${from.name}")
        override fun onSimplifyOpened() = record("simplify")
        override fun onKeyboardSpeedStep(faster: Boolean) = record("faster $faster")
    }

    /** Shows the panel for a tab in a playlist, with another version, to someone who [canRate] or has to sign in to */
    private fun show(canRate: Boolean = true) {
        val tab = Tab(tabId = "1", version = 1, artistId = "a", artistName = "Someone")
        val state = TabUiState(
            tab = tab,
            canRate = canRate,
            playlist = TabPlaylistUiState(title = "Sunday set", nextEntryId = 3, previousEntryId = 2),
            versionGroups = listOf(VersionGroup(NewTabKind.Chords, listOf(tab, Tab(tabId = "2", version = 2)))),
        )
        val navigation = TabNavigation(
            toTab = { id, _ -> record("tab $id") },
            toPlaylistEntry = { record("entry $it") },
            toArtist = { id, _ -> record("artist $id") },
        )
        compose.setContent {
            sheets = rememberTabSheets()
            AppTheme {
                TvTabSheetsHost(sheets, state, navigation, actions, actions, actions, onReportProblem = { record("report") }, showRating = true)
            }
        }
        compose.runOnIdle { sheets.tvSettings = true }
    }

    /** Selects the row with this [text] */
    private fun select(text: String) = compose.onNodeWithText(text, substring = true).performScrollTo().performClick()

    /** Checks that selecting the row with this [text] closes the panel, then does [action] */
    private fun assertCloses(text: String, action: String) {
        compose.runOnIdle {
            done.clear()
            sheets.tvSettings = true
        }
        select(text)
        compose.runOnIdle { assertEquals(listOf(action to false), done) }
    }

    @Test
    fun rowsThatOpenSomethingCloseThePanelFirst() {
        show()
        assertCloses("Previous song", "entry 2")
        assertCloses("Next song", "entry 3")
        assertCloses("Other tabs by Someone", "artist a")
        assertCloses("Reload", "reload")
        assertCloses("Send feedback", "report")
        assertCloses("Version 2", "tab 2")
    }

    @Test
    fun simplifyAndPlaylistsOpenInThePanelsPlace() {
        show()
        select("Simplify")
        compose.runOnIdle {
            assertEquals(listOf("simplify" to false), done)
            assertEquals(true, sheets.simplify)
            sheets.tvSettings = true
        }
        select("Playlists")
        compose.runOnIdle {
            assertEquals(false, sheets.tvSettings)
            assertEquals(true, sheets.tvPlaylists)
        }
    }

    @Test
    fun settingsAndRatingKeepThePanelOpen() {
        show()
        compose.onNodeWithContentDescription("Transpose up").performScrollTo().performClick()
        select("Compact spacing")
        compose.onNodeWithContentDescription("4 stars", substring = true).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("transpose" to true, "compact true" to true, "rate 4" to true), done) }
    }

    @Test
    fun ratingSignedOutClosesThePanelToAskToSignIn() {
        show(canRate = false)
        compose.onNodeWithContentDescription("4 stars", substring = true).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("rate 4" to false), done) }
    }
}
