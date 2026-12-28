package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.ui.common.SortBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Sorting Favorites by when and how often songs were played */
@RunWith(RobolectricTestRunner::class)
class SortByPlaysTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Adds a song to Favorites, and returns its tab's ID */
    private fun TestApp.addFavorite(name: String): String {
        val tabId = backend.addTab(songName = name, artistName = "Oasis").tabId
        val tab = newTabScreen(tabId)
        tab.tapFavorite()
        settle()
        close(tab)
        return tabId
    }

    /** Opens [tabId] for as long as it takes to count as played */
    private fun TestApp.play(tabId: String) {
        val tab = newTabScreen(tabId)
        passMinutesWhileOpen(1)
        close(tab)
    }

    /** The names of the favorites, in the order they're shown */
    private fun TestApp.shownIn(home: TestHomeScreen): List<String> {
        settle()
        return home.state.shown().favorites.songs.map { it.tab.songName }
    }

    /** Adds Wonderwall, Supersonic and Slide Away a day apart, plays Wonderwall a day later, and returns their tabs' IDs */
    private fun TestApp.addThreeAndPlayTheFirst(): List<String> {
        val ids = listOf("Wonderwall", "Supersonic", "Slide Away").map { name -> addFavorite(name).also { passHours(24) } }
        play(ids.first())
        return ids
    }

    @Test
    fun theSongsLeftAloneLongestAreFirstAndSayWhenTheyWerePlayed() = app.scenario {
        val (wonderwall) = addThreeAndPlayTheFirst()
        val home = newHome()
        assertNull(home.state.shown().favorites.lastPlayed)

        home.sortFavorites(SortBy.NotPlayedRecently)

        assertEquals(listOf("Supersonic", "Slide Away", "Wonderwall"), shownIn(home))
        assertEquals(mapOf(wonderwall to nowMs), home.state.shown().favorites.lastPlayed)
    }

    @Test
    fun aSongPlayedStaysWhereItIsAndSaysSoUntilTheListIsSortedAgain() = app.scenario {
        val (_, supersonic) = addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.NotPlayedRecently)
        val before = shownIn(home)

        play(supersonic)
        home.comeToFront()
        leaveAndReturn(home)
        assertEquals(before, shownIn(home))
        assertEquals(nowMs, home.state.shown().favorites.lastPlayed?.get(supersonic))

        // picking the order it's in sorts it again
        home.sortFavorites(SortBy.NotPlayedRecently)
        assertEquals(listOf("Slide Away", "Wonderwall", "Supersonic"), shownIn(home))
    }

    @Test
    fun theSongsPlayedTheMostAreFirstAndSayHowOften() = app.scenario {
        val (wonderwall, supersonic, slideAway) = addThreeAndPlayTheFirst()
        repeat(2) {
            passHours(1)
            play(supersonic)
        }
        // back at the song within minutes is still the same time playing it
        play(supersonic)
        val home = newHome()
        assertNull(home.state.shown().favorites.timesPlayed)

        home.sortFavorites(SortBy.MostPlayed)

        assertEquals(listOf("Supersonic", "Wonderwall", "Slide Away"), shownIn(home))
        assertEquals(mapOf(wonderwall to 1, supersonic to 2, slideAway to 0), home.state.shown().favorites.timesPlayed)
        assertNull(home.state.shown().favorites.lastPlayed)
    }

    @Test
    fun byMostPlayedASongPlayedStaysWhereItIsUntilTheListIsSortedAgain() = app.scenario {
        val (_, supersonic) = addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.MostPlayed)
        assertEquals(listOf("Wonderwall", "Slide Away", "Supersonic"), shownIn(home))

        play(supersonic)
        home.comeToFront()
        assertEquals(listOf("Wonderwall", "Slide Away", "Supersonic"), shownIn(home))
        assertEquals(1, home.state.shown().favorites.timesPlayed?.get(supersonic))

        home.sortFavorites(SortBy.MostPlayed)
        assertEquals(listOf("Supersonic", "Wonderwall", "Slide Away"), shownIn(home))
    }

    @Test
    fun byMostPlayedNothingCountsOnceTheHistoryIsClearedOrOff() = app.scenario {
        addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.MostPlayed)
        assertEquals("Wonderwall", shownIn(home).first())

        newAdvancedSettings().clearPlayHistory()
        assertEquals(listOf("Slide Away", "Supersonic", "Wonderwall"), shownIn(home))
        assertEquals(setOf(0), home.state.shown().favorites.timesPlayed?.values?.toSet())

        newAdvancedSettings().setKeepPlayHistory(false)
        shownIn(home)
        assertEquals(SortBy.DateAdded, home.state.shown().favorites.sortBy)
        assertFalse(SortBy.MostPlayed in home.state.shown().favorites.sortOptions)
    }

    @Test
    fun comingBackHoursLaterSortsAgain() = app.scenario {
        val (_, supersonic) = addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.NotPlayedRecently)
        shownIn(home)
        play(supersonic)

        passHours(5)
        home.comeToFront()

        assertEquals(listOf("Slide Away", "Wonderwall", "Supersonic"), shownIn(home))
    }

    @Test
    fun itIsRememberedAndPopularKeepsItsOwnOrder() = app.scenario {
        addThreeAndPlayTheFirst()
        newHome().sortFavorites(SortBy.NotPlayedRecently)
        settle()

        restart()

        val home = newHome()
        assertEquals(listOf("Supersonic", "Slide Away", "Wonderwall"), shownIn(home))
        assertEquals(SortBy.NotPlayedRecently, home.state.shown().favorites.sortBy)
        assertEquals(SortBy.Popularity, home.state.shown().popular.sortBy)
        assertFalse(SortBy.NotPlayedRecently in home.state.shown().popular.sortOptions)
    }

    @Test
    fun withoutAPlayHistoryItIsNotOfferedAndDateAddedIsUsedUntilItIsBack() = app.scenario {
        addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.NotPlayedRecently)
        assertTrue(SortBy.NotPlayedRecently in home.state.shown().favorites.sortOptions)

        newAdvancedSettings().setKeepPlayHistory(false)
        assertEquals(listOf("Slide Away", "Supersonic", "Wonderwall"), shownIn(home))
        val favorites = home.state.shown().favorites
        assertEquals(SortBy.DateAdded, favorites.sortBy)
        assertFalse(SortBy.NotPlayedRecently in favorites.sortOptions)
        assertNull(favorites.lastPlayed)

        newAdvancedSettings().setKeepPlayHistory(true)
        assertEquals(listOf("Supersonic", "Slide Away", "Wonderwall"), shownIn(home))
    }

    @Test
    fun clearingTheHistorySortsByWhenSongsWereAdded() = app.scenario {
        addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.NotPlayedRecently)
        assertEquals("Wonderwall", shownIn(home).last())

        newAdvancedSettings().clearPlayHistory()

        assertEquals(listOf("Wonderwall", "Supersonic", "Slide Away"), shownIn(home))
        assertEquals(emptyMap<String, Long>(), home.state.shown().favorites.lastPlayed)
    }

    @Test
    fun findingSongsKeepsTheOrderAndWhenTheyWerePlayed() = app.scenario {
        val (wonderwall) = addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.NotPlayedRecently)
        home.openFavoritesFilter()
        assertEquals(listOf("Supersonic", "Slide Away", "Wonderwall"), shownIn(home))

        home.setFavoritesFilterText("s")

        assertEquals(listOf("Supersonic", "Slide Away"), shownIn(home))
        assertEquals(nowMs, home.state.shown().favorites.lastPlayed?.get(wonderwall))
    }
}
