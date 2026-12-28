package com.gbros.tabslite.scenarios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.search.SearchScreen
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Searching for songs: results, paging, failures, an artist's songs and the search bar's suggestions. */
@RunWith(RobolectricTestRunner::class)
class SearchTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Draws the search screen from a state the app produced. */
    @get:Rule
    val compose = createComposeRule()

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

        assertEquals(LoadingState.Error(Message.SearchNoInternet), newSearch("Wonderwall").state.shown().loadingState)
    }

    @Test
    fun aSearchThatNeverAnswersGivesUp() = app.scenario {
        backend.failure = FakeTabsBackend.Failure.Timeout

        assertEquals(LoadingState.Error(Message.SearchTimeout), newSearch("Wonderwall").state.shown().loadingState)
    }

    @Test
    fun aFailedPageKeepsTheResultsSoFarAndWaitsForTryAgain() = app.scenario {
        repeat(FakeTabsBackend.SEARCH_PAGE_SIZE + 10) { backend.addTab(songName = "Song $it", artistName = "Artist $it") }
        val search = newSearch("Song")
        assertEquals(FakeTabsBackend.SEARCH_PAGE_SIZE, search.state.shown().results.size)

        backend.failure = FakeTabsBackend.Failure.Offline
        metrics.clear()
        search.scrollToEnd()
        assertEquals(LoadingState.Error(Message.SearchNoInternet), search.state.shown().loadingState)
        assertEquals(FakeTabsBackend.SEARCH_PAGE_SIZE, search.state.shown().results.size)

        // the screen still sits at the end of the list, but doesn't keep asking the network
        repeat(3) { search.scrollToEnd() }
        assertEquals(LoadingState.Error(Message.SearchNoInternet), search.state.shown().loadingState)
        assertEquals(1, metrics.named("search.page.requested").size)

        // the page that failed is fetched, not skipped
        backend.failure = null
        search.tapTryAgain()
        assertEquals(LoadingState.Success, search.state.shown().loadingState)
        assertEquals(FakeTabsBackend.SEARCH_PAGE_SIZE + 10, search.state.shown().results.size)
    }

    @Test
    fun theScreenShowsAFailedPageAfterTheResultsWithTryAgain() = app.scenario {
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.addTab(songName = "Wonderwall", artistName = "Ryan Adams")
        backend.searchPageSize = 1
        val search = newSearch("Wonderwall")
        search.state.shown()
        backend.failure = FakeTabsBackend.Failure.Offline
        search.scrollToEnd()
        val state = search.state.shown()

        var pagesRequested = 0
        var retries = 0
        compose.setContent {
            AppTheme {
                SearchScreen(
                    state = state,
                    searchBar = TabsSearchBarState(query = "Wonderwall"),
                    onMoreSearchResultsNeeded = { pagesRequested++ },
                    onRetry = { retries++ },
                    onNavigateToSongVersions = { _, _ -> },
                    onNavigateBack = {},
                    onNavigateToSearch = { _, _ -> },
                    onNavigateToTab = {},
                    onNavigateToPlaylistEntry = {},
                )
            }
        }
        compose.waitForIdle()

        assertEquals(0, pagesRequested)
        compose.onNodeWithText("Oasis").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, retries)
        assertEquals(0, pagesRequested)
    }

    @Test
    fun aPageThatTimedOutIsFetchedAgainOnTryAgain() = app.scenario {
        repeat(FakeTabsBackend.SEARCH_PAGE_SIZE + 10) { backend.addTab(songName = "Song $it", artistName = "Artist $it") }
        val search = newSearch("Song")
        assertEquals(FakeTabsBackend.SEARCH_PAGE_SIZE, search.state.shown().results.size)

        backend.failure = FakeTabsBackend.Failure.Timeout
        search.scrollToEnd()
        assertEquals(LoadingState.Error(Message.SearchTimeout), search.state.shown().loadingState)

        backend.failure = null
        search.tapTryAgain()
        assertEquals(FakeTabsBackend.SEARCH_PAGE_SIZE + 10, search.state.shown().results.size)
        search.scrollToEnd()
        assertTrue(search.state.shown().allResultsLoaded)
    }

    @Test
    fun aFirstPageThatFailedLoadsOnTryAgain() = app.scenario {
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.failure = FakeTabsBackend.Failure.Unexpected
        val search = newSearch("Wonderwall")
        assertEquals(LoadingState.Error(Message.SearchUnexpectedError), search.state.shown().loadingState)

        backend.failure = null
        search.tapTryAgain()

        assertEquals(listOf("Oasis"), search.state.shown().results.map { it.song.artistName })
    }

    @Test
    fun anArtistsSongsShowTheArtistNameInTheSearchBar() = app.scenario {
        val oasis = backend.addTab(songName = "Wonderwall", artistName = "Oasis")

        val screen = newArtistSongs(oasis.artistId, oasis.artistName)

        assertEquals("Oasis", screen.searchBar.query)
    }

    @Test
    fun anArtistsSongsLeaveOutOtherSongsWithNoName() = app.scenario {
        val oasis = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.addTab(songName = "", artistName = "Someone Else")

        val results = newArtistSongs(oasis.artistId).state.shown().results

        assertEquals(listOf("Wonderwall"), results.map { it.song.songName })
    }

    @Test
    fun theSearchBarSuggestsSearches() = app.scenario {
        backend.setSearchSuggestions("wonderw", listOf("Wonderwall", "Oasis"))
        val searchBar = newSearch("Creep").searchBar

        searchBar.type("wonderw")

        assertEquals("wonderw", searchBar.query)
        assertEquals(listOf("Wonderwall", "Oasis"), searchBar.suggestions.shown().searches)
    }

    @Test
    fun suggestionsAreOnlyFetchedOnceTheUserPausesTyping() = app.scenario {
        val searchBar = newSearch("Creep").searchBar
        settle()
        assertEquals(emptyList<String>(), backend.suggestionRequests)

        for (text in listOf("w", "wo", "won")) {
            searchBar.type(text)
            settleFor(100)
        }
        settle()
        assertEquals(listOf("won"), backend.suggestionRequests)
    }

    @Test
    fun aMisspelledSearchShowsWhatTheTypoTolerantSearchFound() = app.scenario {
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.setTypoCorrection("Wondrwall", "Wonderwall")

        val results = newSearch("Wondrwall").state.shown().results

        assertEquals(listOf("Wonderwall"), results.map { it.song.songName })
    }

    @Test
    fun openingATabCountsAViewOfItsSong() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")

        newTabScreen(wonderwall.tabId).state.shown()

        assertEquals(listOf(wonderwall.songId), backend.viewedSongIds)
    }

    @Test
    fun aTabThatDidntOpenIsntCounted() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.failure = FakeTabsBackend.Failure.NotFound

        newTabScreen(wonderwall.tabId).state.shown()

        assertEquals(emptyList<String>(), backend.viewedSongIds)
    }

    @Test
    fun theSearchBarSuggestsTheBestDownloadedSongsAndTheVersionInAPlaylist() = app.scenario {
        // eight downloaded songs, more than the search bar suggests, the least popular added first
        val songs = (1..8).map { n -> backend.addTab(songName = "Love Song $n", votes = n) }
        songs.forEach { newTabScreen(it.tabId).state.shown() }
        // a less popular version of the most popular song, which the user likes better
        val favoriteVersion = backend.addTab(songName = "Love Song 8", version = 2, votes = 0)
        newTabScreen(favoriteVersion.tabId).apply { state.shown(); tapFavorite(); state.shown() }
        val searchBar = newSearch("Creep").searchBar

        searchBar.type("love")

        val suggested = searchBar.suggestions.shown().tabs
        assertEquals(
            "the most popular songs first, after those in a playlist",
            listOf(8, 7, 6, 5, 4, 3, 2).map { "Love Song $it" },
            suggested.map { it.tab.songName },
        )
        assertEquals(favoriteVersion.tabId, suggested.first().tab.tabId)
    }
}
