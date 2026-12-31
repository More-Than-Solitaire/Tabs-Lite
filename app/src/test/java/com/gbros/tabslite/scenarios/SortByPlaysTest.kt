package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.favoritesIn
import com.gbros.tabslite.testing.TestApp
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
        tab.onFavoriteButtonClick()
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

        assertEquals(listOf("Supersonic", "Slide Away", "Wonderwall"), favoritesIn(home))
        assertEquals(mapOf(wonderwall to nowMs), home.state.shown().favorites.lastPlayed)
    }

    @Test
    fun aSongPlayedStaysWhereItIsAndSaysSoUntilTheListIsSortedAgain() = app.scenario {
        val (_, supersonic) = addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.NotPlayedRecently)
        val before = favoritesIn(home)

        play(supersonic)
        home.comeToFront()
        leaveAndReturn(home)
        assertEquals(before, favoritesIn(home))
        assertEquals(nowMs, home.state.shown().favorites.lastPlayed?.get(supersonic))

        // picking the order it's in sorts it again
        home.sortFavorites(SortBy.NotPlayedRecently)
        assertEquals(listOf("Slide Away", "Wonderwall", "Supersonic"), favoritesIn(home))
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

        assertEquals(listOf("Supersonic", "Wonderwall", "Slide Away"), favoritesIn(home))
        assertEquals(mapOf(wonderwall to 1, supersonic to 2, slideAway to 0), home.state.shown().favorites.timesPlayed)
        assertNull(home.state.shown().favorites.lastPlayed)
    }

    @Test
    fun byMostPlayedASongPlayedStaysWhereItIsUntilTheListIsSortedAgain() = app.scenario {
        val (_, supersonic) = addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.MostPlayed)
        assertEquals(listOf("Wonderwall", "Slide Away", "Supersonic"), favoritesIn(home))

        play(supersonic)
        home.comeToFront()
        assertEquals(listOf("Wonderwall", "Slide Away", "Supersonic"), favoritesIn(home))
        assertEquals(1, home.state.shown().favorites.timesPlayed?.get(supersonic))

        home.sortFavorites(SortBy.MostPlayed)
        assertEquals(listOf("Supersonic", "Wonderwall", "Slide Away"), favoritesIn(home))
    }

    @Test
    fun byMostPlayedNothingCountsOnceTheHistoryIsClearedOrOff() = app.scenario {
        addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.MostPlayed)
        assertEquals("Wonderwall", favoritesIn(home).first())

        newAdvancedSettings().clearPlayHistory()
        assertEquals(listOf("Slide Away", "Supersonic", "Wonderwall"), favoritesIn(home))
        assertEquals(setOf(0), home.state.shown().favorites.timesPlayed?.values?.toSet())

        newAdvancedSettings().setKeepPlayHistory(false)
        favoritesIn(home)
        assertEquals(SortBy.DateAdded, home.state.shown().favorites.sortBy)
        assertFalse(SortBy.MostPlayed in home.state.shown().favorites.sortOptions)
    }

    @Test
    fun comingBackHoursLaterSortsAgain() = app.scenario {
        val (_, supersonic) = addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.NotPlayedRecently)
        favoritesIn(home)
        play(supersonic)

        passHours(5)
        home.comeToFront()

        assertEquals(listOf("Slide Away", "Wonderwall", "Supersonic"), favoritesIn(home))
    }

    @Test
    fun itIsRememberedAndPopularKeepsItsOwnOrder() = app.scenario {
        addThreeAndPlayTheFirst()
        newHome().sortFavorites(SortBy.NotPlayedRecently)
        settle()

        restart()

        val home = newHome()
        assertEquals(listOf("Supersonic", "Slide Away", "Wonderwall"), favoritesIn(home))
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
        assertEquals(listOf("Slide Away", "Supersonic", "Wonderwall"), favoritesIn(home))
        val favorites = home.state.shown().favorites
        assertEquals(SortBy.DateAdded, favorites.sortBy)
        assertFalse(SortBy.NotPlayedRecently in favorites.sortOptions)
        assertNull(favorites.lastPlayed)

        newAdvancedSettings().setKeepPlayHistory(true)
        assertEquals(listOf("Supersonic", "Slide Away", "Wonderwall"), favoritesIn(home))
    }

    @Test
    fun clearingTheHistorySortsByWhenSongsWereAdded() = app.scenario {
        addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.NotPlayedRecently)
        assertEquals("Wonderwall", favoritesIn(home).last())

        newAdvancedSettings().clearPlayHistory()

        assertEquals(listOf("Wonderwall", "Supersonic", "Slide Away"), favoritesIn(home))
        assertEquals(emptyMap<String, Long>(), home.state.shown().favorites.lastPlayed)
    }

    @Test
    fun findingSongsKeepsTheOrderAndWhenTheyWerePlayed() = app.scenario {
        val (wonderwall) = addThreeAndPlayTheFirst()
        val home = newHome()
        home.sortFavorites(SortBy.NotPlayedRecently)
        home.favoritesFilter.openFilter()
        assertEquals(listOf("Supersonic", "Slide Away", "Wonderwall"), favoritesIn(home))

        home.favoritesFilter.setFilterText("s")

        assertEquals(listOf("Supersonic", "Slide Away"), favoritesIn(home))
        assertEquals(nowMs, home.state.shown().favorites.lastPlayed?.get(wonderwall))
    }
}
