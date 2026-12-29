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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.gbros.tabslite.utilities.KeyboardFocus
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.ui.common.SongSelectionActions
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.After
import org.junit.Assert.assertFalse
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

    /** Whether the search bar is open over the page */
    private var searchOpen by mutableStateOf(false)

    /** What's typed in the search bar */
    private var query by mutableStateOf("")

    @After
    fun forgetKeys() = KeyboardFocus.onTouch()

    /** Shows Home with a few playlists */
    private fun showHome() {
        val playlists = (1..3).map { Playlist(it, true, "Playlist $it", 0, 0, "") }
        compose.setContent {
            inputMode = LocalInputModeManager.current
            AppTheme {
                HomeScreen(HomeUiState(playlists = playlists, playlistItems = playlists.map(PlaylistsItem::OfPlaylist), playlistCount = 30), TabsSearchBarState(query = query, onQueryChange = { query = it }, expanded = searchOpen, onExpandedChange = { searchOpen = it }), HomeActions(), SongSelectionActions(), HomeNavigation())
            }
        }
    }

    /** Presses Tab [times] times and returns the text of what had focus after each, failing if any of it is off the screen */
    private fun tabThrough(times: Int): List<String> {
        // leaving touch mode focuses a control by itself, which in the app only happens once a key was noted
        note(Key.Tab)
        compose.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        return (1..times).flatMap { press ->
            press(Key.Tab)
            compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { node ->
                val left = node.positionInRoot.x
                val name = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: node.config.toString()
                assertTrue("press $press focused $name at $left", left >= screen.left && left + node.size.width <= screen.right)
                name
            }
        }
    }

    /** Notes a press of [key] without delivering it to the screen */
    private fun note(key: Key) = compose.runOnIdle {
        KeyboardFocus.onKey(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key.nativeKeyCode))
    }

    /** Presses [key], noted first as the activity's root view does */
    private fun press(key: Key) {
        note(key)
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    /** The page's tab */
    private fun pageTab(name: String) = compose.onNode(hasText(name) and hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))

    @Test
    fun tabStaysOnThePageShown() {
        showHome()
        val focused = tabThrough(times = 25)
        pageTab("Favorites").assertIsSelected()
        assertFalse("search opened", searchOpen)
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

    /** Tabs to the search field, which stays closed */
    private fun tabToSearch() {
        showHome()
        tabThrough(times = 1)
        repeat(20) { if (compose.onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes().isEmpty()) press(Key.Tab) }
        searchField().assertIsFocused()
        assertFalse(searchOpen)
    }

    /** The search bar's text field */
    private fun searchField() = compose.onNode(hasSetTextAction() and hasText("Search", substring = true) and !hasText("playlists", substring = true, ignoreCase = true))

    @Test
    fun typingInTheFocusedSearchFieldOpensIt() {
        tabToSearch()
        searchField().performTextInput("a")
        compose.waitForIdle()
        assertTrue(searchOpen)
    }

    @Test
    fun enterInTheFocusedSearchFieldOpensIt() {
        tabToSearch()
        press(Key.Enter)
        assertTrue(searchOpen)
    }

    @Test
    fun tappingTheFocusedSearchFieldOpensIt() {
        tabToSearch()
        KeyboardFocus.onTouch()
        searchField().performTouchInput { click() }
        compose.waitForIdle()
        assertTrue(searchOpen)
    }

    @Test
    fun tappingTheSearchFieldOpensIt() {
        showHome()
        KeyboardFocus.onTouch()
        searchField().performTouchInput { click() }
        compose.waitForIdle()
        assertTrue(searchOpen)
    }

    @Test
    fun aPageKeepsItsStateWhileAnotherIsUsedWithTheKeyboard() {
        showHome()
        pageTab("Playlists").performClick()
        compose.onNodeWithText("Filter").performClick()
        compose.onNodeWithContentDescription("Search playlists").performTextInput("camp")
        pageTab("Favorites").performClick()
        tabThrough(times = 3)
        compose.onNodeWithText("camp").assertDoesNotExist()
        pageTab("Playlists").performClick()
        compose.onNodeWithText("camp").assertIsDisplayed()
    }
}
