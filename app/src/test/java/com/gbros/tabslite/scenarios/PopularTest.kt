package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.SortBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Popular list: its order, and loading more of it at the end */
@RunWith(RobolectricTestRunner::class)
class PopularTest {
    /** The app under test */
    @get:Rule
    val app = TestApp()

    /** Puts the songs named [names] on the server in this order of popularity, two to a page, though the last has the most votes */
    private fun TestApp.popularSongs(vararg names: String) {
        backend.topTabsPageSize = 2
        backend.topTabIds = names.mapIndexed { index, name -> backend.addTab(songName = name, artistName = "Artist", votes = index).tabId }
    }

    /** The names of the songs Popular lists on [home] */
    private fun TestApp.popular(home: TestHomeScreen) = home.state.shown().popular.songs.map { it.tab.songName }

    @Test
    fun moreSongsGoAtTheEndUntilThereAreNoMore() = app.scenario {
        popularSongs("Wonderwall", "Creep", "Hallelujah", "Angie", "Zombie")
        refreshPopular()
        val home = newHome()
        assertEquals(listOf("Wonderwall", "Creep"), popular(home))
        assertTrue(home.state.shown().popular.more!!.loadsAtEnd)

        home.loadMorePopular()
        settle()
        assertEquals(listOf("Wonderwall", "Creep", "Hallelujah", "Angie"), popular(home))
        assertEquals(LoadingState.NotStarted, home.state.shown().popular.more?.loadingState)

        home.loadMorePopular()
        settle()
        assertEquals(listOf("Wonderwall", "Creep", "Hallelujah", "Angie", "Zombie"), popular(home))
        assertNull(home.state.shown().popular.more)
    }

    @Test
    fun aSongThatMovedToTheNextPageIsListedOnce() = app.scenario {
        popularSongs("Wonderwall", "Creep", "Hallelujah", "Angie", "Zombie")
        refreshPopular()
        val home = newHome()
        // the whole second page is songs already listed, so the third is fetched too
        val (wonderwall, creep, hallelujah, angie, zombie) = backend.topTabIds!!
        backend.topTabIds = listOf(hallelujah, angie, wonderwall, creep, zombie)

        home.loadMorePopular()
        settle()

        assertEquals(listOf("Wonderwall", "Creep", "Zombie"), popular(home))
        assertNull(home.state.shown().popular.more)
    }

    @Test
    fun loadingMoreOfflineSaysSoAndCanBeTriedAgain() = app.scenario {
        popularSongs("Wonderwall", "Creep", "Hallelujah")
        refreshPopular()
        val home = newHome()
        backend.failure = FakeTabsBackend.Failure.Offline

        home.loadMorePopular()
        settle()
        assertEquals(LoadingState.Error(Message.SearchNoInternet), home.state.shown().popular.more?.loadingState)
        assertEquals(listOf("Wonderwall", "Creep"), popular(home))

        backend.failure = null
        home.loadMorePopular()
        settle()
        assertEquals(listOf("Wonderwall", "Creep", "Hallelujah"), popular(home))
    }

    @Test
    fun refreshingStartsAgainFromTheFirstPage() = app.scenario {
        popularSongs("Wonderwall", "Creep", "Hallelujah", "Angie")
        refreshPopular()
        val home = newHome()
        home.loadMorePopular()
        settle()

        refreshPopular()

        assertEquals(listOf("Wonderwall", "Creep"), popular(home))
        assertNotNull(home.state.shown().popular.more)
    }

    @Test
    fun sortedByNameMoreSongsAreLoadedWithAButton() = app.scenario {
        popularSongs("Wonderwall", "Creep", "Hallelujah")
        refreshPopular()
        val home = newHome()
        home.sortPopular(SortBy.Name)
        settle()
        assertFalse(home.state.shown().popular.more!!.loadsAtEnd)

        home.loadMorePopular()
        settle()

        assertEquals(listOf("Creep", "Hallelujah", "Wonderwall"), popular(home))
    }

    @Test
    fun aSongFromALaterPageCanBePickedAndAddedToFavorites() = app.scenario {
        popularSongs("Wonderwall", "Creep", "Hallelujah")
        refreshPopular()
        val home = newHome()
        home.loadMorePopular()
        settle()

        home.pickSong("Hallelujah")
        settle()
        home.addSelectedSongsToFavorites()
        settle()

        assertEquals(listOf("Hallelujah"), home.state.shown().favorites.songs.map { it.tab.songName })
    }

    /** Puts the songs named [names] on the server in this order of when they were submitted, two to a page */
    private fun TestApp.newlyAddedSongs(vararg names: String) {
        backend.topTabsPageSize = 2
        backend.newlyAddedTabIds = names.map { backend.addTab(songName = it, artistName = "Artist").tabId }
    }

    @Test
    fun newlyAddedIsAnotherListThatLoadsMoreAtItsEnd() = app.scenario {
        popularSongs("Wonderwall", "Creep")
        newlyAddedSongs("Zombie", "Angie", "Hallelujah")
        refreshPopular()
        val home = newHome()

        home.sortPopular(SortBy.NewlyAdded)
        settle()
        assertEquals(listOf("Zombie", "Angie"), popular(home))
        assertTrue(home.state.shown().popular.more!!.loadsAtEnd)

        home.loadMorePopular()
        settle()
        assertEquals(listOf("Zombie", "Angie", "Hallelujah"), popular(home))
        assertNull(home.state.shown().popular.more)

        home.sortPopular(SortBy.Popularity)
        settle()
        assertEquals(listOf("Wonderwall", "Creep"), popular(home))
    }

    @Test
    fun newlyAddedOfflineSaysSoAndCanBeTriedAgain() = app.scenario {
        newlyAddedSongs("Zombie", "Angie")
        val home = newHome()
        backend.failure = FakeTabsBackend.Failure.Offline

        home.sortPopular(SortBy.NewlyAdded)
        settle()
        assertEquals(emptyList<String>(), popular(home))
        assertEquals(LoadingState.Error(Message.SearchNoInternet), home.state.shown().popular.more?.loadingState)

        backend.failure = null
        home.loadMorePopular()
        settle()
        assertEquals(listOf("Zombie", "Angie"), popular(home))
    }

    @Test
    fun aServerWithoutNewlyAddedIsAnErrorNotAnotherList() = app.scenario {
        popularSongs("Wonderwall", "Creep")
        refreshPopular()
        val home = newHome()

        for (ids in listOf(null, emptyList<String>())) {
            backend.newlyAddedTabIds = ids
            home.sortPopular(SortBy.NewlyAdded)
            home.loadMorePopular()
            settle()
            assertEquals(emptyList<String>(), popular(home))
            assertEquals(LoadingState.Error(Message.SharingNoInternet), home.state.shown().popular.more?.loadingState)
        }
    }

    @Test
    fun newlyAddedLoadsWhenTheAppStartsSortedByIt() = app.scenario {
        newlyAddedSongs("Zombie", "Angie")
        newHome().sortPopular(SortBy.NewlyAdded)
        settle()

        restart()

        assertEquals(listOf("Zombie", "Angie"), popular(newHome()))
    }

    @Test
    fun aPickedSongDoesNotTurnIntoAnotherWhenPopularShowsTheNewlyAddedOnes() = app.scenario {
        popularSongs("Wonderwall", "Creep", "Hallelujah")
        newlyAddedSongs("Zombie", "Angie", "Yesterday")
        refreshPopular()
        val home = newHome()
        home.loadMorePopular()
        settle()
        home.pickSong("Hallelujah")
        settle()

        home.sortPopular(SortBy.NewlyAdded)
        settle()

        assertEquals(emptySet<Int>(), home.state.shown().selection.selectedEntryIds)
    }

    /** Every tab in a stored playlist is downloaded, so storing later pages would download each song scrolled past */
    @Test
    fun onlyTheFirstPageIsStored() = app.scenario {
        popularSongs("Wonderwall", "Creep", "Hallelujah")
        refreshPopular()
        val home = newHome()
        home.loadMorePopular()
        settle()
        assertEquals(3, popular(home).size)

        // offline, so starting again doesn't replace what's stored
        restart(whileClosed = { backend.failure = FakeTabsBackend.Failure.Offline })

        assertEquals(listOf("Wonderwall", "Creep"), popular(newHome()))
    }
}
