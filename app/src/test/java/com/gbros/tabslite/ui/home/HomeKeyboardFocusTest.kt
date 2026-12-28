package com.gbros.tabslite.ui.home

import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.common.SongSelectionActions
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Moving through Home on a phone with a keyboard's Tab key */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-port-xhdpi")
class HomeKeyboardFocusTest {
    /** Shows Home */
    @get:Rule
    val compose = createComposeRule()

    /** Whether Home is used by touch or with a keyboard; set by [showHome] */
    private lateinit var inputMode: InputModeManager

    /** Shows Home with a few playlists */
    private fun showHome() {
        val playlists = (1..3).map { Playlist(it, true, "Playlist $it", 0, 0, "") }
        compose.setContent {
            inputMode = LocalInputModeManager.current
            AppTheme {
                HomeScreen(HomeUiState(playlists = playlists, playlistCount = 30), TabsSearchBarState(query = ""), HomeActions(), SongSelectionActions(), HomeNavigation())
            }
        }
    }

    /** Presses Tab [times] times and returns the text of what had focus after each, failing if any of it is off the screen */
    private fun tabThrough(times: Int): List<String> {
        compose.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        return (1..times).flatMap { press ->
            compose.onRoot().performKeyInput { pressKey(Key.Tab) }
            compose.waitForIdle()
            compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { node ->
                val left = node.positionInRoot.x
                val name = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: node.config.toString()
                assertTrue("press $press focused $name at $left", left >= screen.left && left + node.size.width <= screen.right)
                name
            }
        }
    }

    /** The page's tab */
    private fun pageTab(name: String) = compose.onNode(hasText(name) and hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))

    @Test
    fun tabStaysOnThePageShown() {
        showHome()
        val focused = tabThrough(times = 25)
        pageTab("Favorites").assertIsSelected()
        assertTrue("nothing got the focus", focused.isNotEmpty())
        assertTrue("$focused", focused.none { it.startsWith("Playlist ") })
    }

    @Test
    fun tabReachesWhatIsOnThePageSwitchedTo() {
        showHome()
        pageTab("Playlists").performClick()
        val focused = tabThrough(times = 25)
        pageTab("Playlists").assertIsSelected()
        assertTrue("$focused", focused.any { it.startsWith("Playlist 1") })
    }

    @Test
    fun aPageKeepsItsStateWhileAnotherIsUsedWithTheKeyboard() {
        showHome()
        pageTab("Playlists").performClick()
        compose.onNode(hasSetTextAction() and hasText("Search playlists", substring = true, ignoreCase = true)).performTextInput("camp")
        pageTab("Favorites").performClick()
        tabThrough(times = 3)
        compose.onNodeWithText("camp").assertDoesNotExist()
        pageTab("Playlists").performClick()
        compose.onNodeWithText("camp").assertIsDisplayed()
    }
}
