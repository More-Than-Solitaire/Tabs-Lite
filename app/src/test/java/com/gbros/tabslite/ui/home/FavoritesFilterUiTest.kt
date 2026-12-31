package com.gbros.tabslite.ui.home

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.gbros.tabslite.ui.home.NoHomeActions
import com.gbros.tabslite.utilities.LocalIsTv
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.data.filter.FilterOption
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.ui.common.SongFilterUiState
import com.gbros.tabslite.ui.common.SongFilterActions
import com.gbros.tabslite.ui.common.SongListUiState
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The field and row that filter Favorites, on a phone */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-port-xhdpi")
class FavoritesFilterUiTest {
    /** Shows Home */
    @get:Rule
    val compose = createComposeRule()

    /** What Favorites is filtered by */
    private var filter by mutableStateOf<SongFilterUiState?>(null)

    /** The search bar, closed */
    private var searchBar by mutableStateOf(TabsSearchBarState(query = ""))

    /** What Home asked its ViewModel to find, last first */
    private val typed = mutableListOf<String>()

    /** What the user picked */
    private val toggled = mutableListOf<FilterValue>()

    /** Whether Home is used by touch or with a remote */
    private lateinit var inputMode: InputModeManager

    /** Shows Home with one favorite, and opens the filter */
    private fun openFilter(isTv: Boolean = false) {
        val song = PlaylistTab(Tab(tabId = "1", songName = "Wonderwall", artistName = "Oasis"), PlaylistEntry(1, -1, "1", null, null, 0, 0))
        val chords = FilterOption(FilterValue.OfKind(TabType.Chords), 1, picked = false)
        val actions = object : HomeActions {
            override val favoritesFilter = object : SongFilterActions {
                override fun openFilter() {
                    filter = SongFilterUiState(options = mapOf(FilterGroup.Kind to listOf(chords)), shownCount = 1, totalCount = 1)
                }

                override fun closeFilter() {
                    filter = null
                }

                override fun setFilterText(text: String) = typed.add(0, text)

                override fun toggleFilter(value: FilterValue) {
                    toggled += value
                }
            }
        }
        compose.setContent {
            inputMode = LocalInputModeManager.current
            CompositionLocalProvider(LocalIsTv provides isTv) {
                AppTheme {
                    HomeScreen(
                        HomeUiState(favorites = SongListUiState(listOf(song), filter = filter)), searchBar,
                        actions, NoHomeActions, HomeNavigation(),
                    )
                }
            }
        }
        compose.onNodeWithText("Filter").performClick()
    }

    @Test
    fun theFieldTakesFocusAndTheButtonsTypeInIt() {
        openFilter()
        val field = compose.onNodeWithContentDescription("Find in Favorites")
        field.assertIsFocused()

        compose.onNodeWithText("Artist").performScrollTo().performClick()
        field.performTextInput("oasis")
        assertEquals("artist:oasis", typed.first())
        compose.onNodeWithText("Exact phrase").performScrollTo().performClick()
        field.performTextInput("let it be")
        assertEquals("artist:oasis \"let it be\"", typed.first())
    }

    @Test
    fun aGroupOpensItsValuesAndBackReturns() {
        openFilter()
        compose.onNodeWithText("Kind").performClick()
        compose.onNodeWithText("Chords (1)").assertIsDisplayed().performClick()
        assertEquals(listOf<FilterValue>(FilterValue.OfKind(TabType.Chords)), toggled)
        compose.onNodeWithText("Artist").assertDoesNotExist()
    }

    @Test
    fun theOpenSearchBarHasTheOnlyRow() {
        openFilter()
        compose.onAllNodesWithText("Artist").assertCountEquals(1)
        searchBar = TabsSearchBarState(query = "", expanded = true)
        compose.onAllNodesWithText("Artist").assertCountEquals(1)
        compose.onNodeWithContentDescription("Find in Favorites").assertExists()
    }

    /** Presses [key] on the remote */
    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun aRemoteStaysInTheRowAsGroupsOpenAndClose() {
        openFilter(isTv = true)
        compose.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        compose.onNodeWithText("Kind").requestFocus()
        press(Key.Enter)
        compose.onNodeWithText("Chords (1)").assertIsFocused()
        press(Key.DirectionLeft)
        press(Key.Enter)
        compose.onNodeWithText("Kind").assertIsFocused()
    }
}
