package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun searchShowsEachMatchingSongOnce() = app.scenario {
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2)
        backend.addTab(songName = "Wonderwall", artistName = "Ryan Adams")
        backend.addTab(songName = "Creep", artistName = "Radiohead")

        val results = newSearch("Wonderwall").state.shown().results

        assertEquals(listOf("Oasis", "Ryan Adams"), results.map { it.song.artistName }.sorted())
    }

    @Test
    fun scrollingToTheEndLoadsTheNextPage() = app.scenario {
        repeat(FakeTabsBackend.SEARCH_PAGE_SIZE + 10) { backend.addTab(songName = "Song $it", artistName = "Artist $it") }
        val search = newSearch("Song")
        assertEquals(FakeTabsBackend.SEARCH_PAGE_SIZE, search.state.shown().results.size)

        search.scrollToEnd()
        assertEquals(FakeTabsBackend.SEARCH_PAGE_SIZE + 10, search.state.shown().results.size)
        assertFalse(search.state.shown().allResultsLoaded)

        search.scrollToEnd()
        assertTrue(search.state.shown().allResultsLoaded)
    }

    @Test
    fun searchingOfflineShowsWhy() = app.scenario {
        backend.failure = FakeTabsBackend.Failure.Offline

        assertEquals(LoadingState.Error(R.string.message_search_no_internet), newSearch("Wonderwall").state.shown().loadingState)
    }

    @Test
    fun aSearchThatNeverAnswersGivesUp() = app.scenario {
        backend.failure = FakeTabsBackend.Failure.Timeout

        assertEquals(LoadingState.Error(R.string.message_search_timeout), newSearch("Wonderwall").state.shown().loadingState)
    }

    @Test
    fun theSearchBarSuggestsSearches() = app.scenario {
        backend.setSearchSuggestions("wonde", listOf("wonderwall", "wonderful tonight"))
        val searchBar = newSearch("Creep").searchBar

        searchBar.type("wonderw")

        assertEquals("wonderw", searchBar.query)
        assertEquals(listOf("wonderwall"), searchBar.suggestions.shown().searches)
    }
}
