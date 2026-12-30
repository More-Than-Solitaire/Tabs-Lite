package com.gbros.tabslite.ui.home

import com.gbros.tabslite.ui.common.SongListUiState
import android.text.format.DateUtils.DAY_IN_MILLIS
import android.text.format.DateUtils.HOUR_IN_MILLIS
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.SongSelectionActions
import com.gbros.tabslite.ui.common.longAgo
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What Favorites says while it's sorted by when or how often songs were played */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-port-xhdpi")
class PlaysRowTest {
    /** Shows Home */
    @get:Rule
    val compose = createComposeRule()

    /** The time now */
    private val now = System.currentTimeMillis()

    /** A favorite named [name], added [daysAgo], or before that was stored if null */
    private fun favorite(id: Int, name: String, daysAgo: Int?) =
        PlaylistTab(Tab(tabId = "$id", songName = name), PlaylistEntry(id, -1, "$id", null, null, daysAgo?.let { now - it * DAY_IN_MILLIS } ?: 0, 0))

    /** Shows Home with [favorites] */
    private fun show(favorites: SongListUiState) = compose.setContent {
        AppTheme { HomeScreen(HomeUiState(favorites = favorites), TabsSearchBarState(query = ""), HomeActions(), SongSelectionActions(), HomeNavigation()) }
    }

    @Test
    fun eachRowSaysWhenItWasPlayedOrAdded() {
        show(SongListUiState(
            listOf(favorite(1, "Wonderwall", 500), favorite(2, "Supersonic", 800), favorite(3, "Slide Away", null)),
            SortBy.NotPlayedRecently, SortBy.forFavorites(keepsPlayHistory = true), lastPlayed = mapOf("1" to now - 100 * DAY_IN_MILLIS),
        ))

        compose.onNodeWithText("Last played 3 months ago").assertExists()
        compose.onNodeWithText("No recorded plays \u00b7 Added 2 years ago").assertExists()
        compose.onNodeWithText("No recorded plays").assertExists()
    }

    @Test
    fun eachRowSaysHowOftenItWasPlayed() {
        show(SongListUiState(
            listOf(favorite(1, "Wonderwall", 500), favorite(2, "Supersonic", 800), favorite(3, "Slide Away", 3)),
            SortBy.MostPlayed, SortBy.forFavorites(keepsPlayHistory = true), timesPlayed = mapOf("1" to 12, "2" to 1, "3" to 0),
        ))

        compose.onNodeWithText("Sort by: Most Played").assertExists()
        compose.onNodeWithText("Played 12 times in the past year").assertExists()
        compose.onNodeWithText("Played 1 time in the past year").assertExists()
        compose.onNodeWithText("No recorded plays").assertExists()
    }

    @Test
    fun otherOrdersSayNothingAndOnlyOfferWhatTheyCan() {
        show(SongListUiState(listOf(favorite(1, "Wonderwall", 500)), sortOptions = SortBy.forFavorites(keepsPlayHistory = false)))

        compose.onAllNodesWithText("played", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Sort by: Date Added").performClick()
        compose.onNodeWithText("Popularity").assertExists()
        compose.onAllNodesWithText("Not Played Recently").assertCountEquals(0)
        compose.onAllNodesWithText("Most Played").assertCountEquals(0)
    }

    @Test
    fun longAgoUsesTheLargestUnitThatFits() {
        fun ago(ms: Long) = longAgo(now - ms, now)
        assertEquals("1 minute ago", ago(0))
        assertEquals("5 hours ago", ago(5 * HOUR_IN_MILLIS))
        assertEquals("6 days ago", ago(6 * DAY_IN_MILLIS))
        assertEquals("1 week ago", ago(7 * DAY_IN_MILLIS))
        assertEquals("4 weeks ago", ago(29 * DAY_IN_MILLIS))
        assertEquals("1 month ago", ago(30 * DAY_IN_MILLIS))
        assertEquals("11 months ago", ago(364 * DAY_IN_MILLIS))
        assertEquals("1 year ago", ago(365 * DAY_IN_MILLIS))
        assertEquals("3 years ago", ago(1100 * DAY_IN_MILLIS))
    }
}
