package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.ui.common.SortBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Finding and filtering songs in Favorites */
@RunWith(RobolectricTestRunner::class)
class FavoritesFilterTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Adds a tab for each name and favorites it, except the ones in [notFavorite], returning their IDs by name */
    private suspend fun TestApp.addSongs(vararg names: String, notFavorite: Set<String> = emptySet()): Map<String, String> = names.associateWith { name ->
        val tab = backend.addTab(songName = name, artistName = "$name Band", type = if (name.startsWith("Tab")) "Tabs" else "Chords")
        if (name !in notFavorite) newTabScreen(tab.tabId).tapFavorite() else newTabScreen(tab.tabId).state.shown()
        settle()
        tab.tabId
    }

    /** The names of the favorites shown */
    private fun TestApp.shownIn(home: TestHomeScreen): List<String> {
        settle()
        return home.state.shown().favorites.songs.map { it.tab.songName }
    }

    @Test
    fun typingFindsFavoritesAndClosingShowsThemAllAgain() = app.scenario {
        addSongs("Wonderwall", "Creep")
        val home = newHome()
        home.sortFavorites(SortBy.Name)
        home.openFavoritesFilter()
        assertEquals(listOf("Creep", "Wonderwall"), shownIn(home))

        home.setFavoritesFilterText("artist:wond")
        assertEquals(listOf("Wonderwall"), shownIn(home))
        val filter = home.state.shown().favorites.filter!!
        assertEquals(1 to 2, filter.shownCount to filter.totalCount)

        home.closeFavoritesFilter()
        assertEquals(listOf("Creep", "Wonderwall"), shownIn(home))
        assertNull(home.state.shown().favorites.filter)

        // opened again, it starts empty
        home.openFavoritesFilter()
        assertEquals(listOf("Creep", "Wonderwall"), shownIn(home))
    }

    @Test
    fun aPlaylistShowsItsFavoritesAndSaysHowManyMoreItHas() = app.scenario {
        val ids = addSongs("Wonderwall", "Creep", "Yesterday", notFavorite = setOf("Yesterday"))
        val home = newHome()
        home.createPlaylist("Campfire", "")
        settle()
        val campfire = home.state.shown().playlists.single().playlistId
        storeInPlaylist(campfire, ids.getValue("Creep"))
        storeInPlaylist(campfire, ids.getValue("Yesterday"))

        home.openFavoritesFilter()
        home.toggleFavoritesFilter(FilterValue.InPlaylist(campfire))
        assertEquals(listOf("Creep"), shownIn(home))
        val filter = home.state.shown().favorites.filter!!
        assertEquals("Campfire" to 1, filter.moreInPlaylist?.let { it.title to it.count })

        // a playlist that's deleted stops filtering, as it couldn't be unpicked
        home.deletePlaylist(home.state.shown().playlists.single())
        assertEquals(2, shownIn(home).size)
        assertTrue(home.state.shown().favorites.filter!!.picked.isEmpty())
    }

    @Test
    fun onlyWhatNarrowsFavoritesIsOffered() = app.scenario {
        addSongs("Wonderwall", "Tabbed", "Creep")
        val home = newHome()
        home.openFavoritesFilter()
        settle()
        val options = home.state.shown().favorites.filter!!.options
        assertEquals(setOf(FilterGroup.Kind), options.keys)
        assertEquals(mapOf(FilterValue.OfKind(TabType.Chords) to 2, FilterValue.OfKind(TabType.Tabs) to 1), options.getValue(FilterGroup.Kind).associate { it.value to it.count })
    }

    @Test
    fun pickedSongsStayPickedWhileTheyAreFilteredOut() = app.scenario {
        addSongs("Wonderwall", "Creep")
        val home = newHome()
        settle()
        home.state.shown()
        home.pickSong("Creep")
        home.openFavoritesFilter()
        home.setFavoritesFilterText("wonderwall")
        assertEquals(listOf("Wonderwall"), shownIn(home))
        assertTrue(home.state.shown().selection.canRemove)

        home.removePickedSongs()
        home.clearFavoritesFilter()
        assertEquals(listOf("Wonderwall"), shownIn(home))
    }
}
