package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.favoritesIn
import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.testing.TestApp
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
    private fun TestApp.addSongs(vararg names: String, notFavorite: Set<String> = emptySet()): Map<String, String> = names.associateWith { name ->
        val tab = backend.addTab(songName = name, artistName = "$name Band", type = if (name.startsWith("Tab")) "Tabs" else "Chords")
        if (name !in notFavorite) newTabScreen(tab.tabId).onFavoriteButtonClick() else newTabScreen(tab.tabId).state.shown()
        settle()
        tab.tabId
    }

    @Test
    fun typingFindsFavoritesAndClosingShowsThemAllAgain() = app.scenario {
        addSongs("Wonderwall", "Creep")
        val home = newHome()
        home.sortFavorites(SortBy.Name)
        home.favoritesFilter.openFilter()
        assertEquals(listOf("Creep", "Wonderwall"), favoritesIn(home))

        home.favoritesFilter.setFilterText("artist:wond")
        assertEquals(listOf("Wonderwall"), favoritesIn(home))
        val filter = home.state.shown().favorites.filter!!
        assertEquals(1 to 2, filter.shownCount to filter.totalCount)

        home.favoritesFilter.closeFilter()
        assertEquals(listOf("Creep", "Wonderwall"), favoritesIn(home))
        assertNull(home.state.shown().favorites.filter)

        // opened again, it starts empty
        home.favoritesFilter.openFilter()
        assertEquals(listOf("Creep", "Wonderwall"), favoritesIn(home))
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

        home.favoritesFilter.openFilter()
        home.favoritesFilter.toggleFilter(FilterValue.InPlaylist(campfire))
        assertEquals(listOf("Creep"), favoritesIn(home))
        val filter = home.state.shown().favorites.filter!!
        assertEquals("Campfire" to 1, filter.moreInPlaylist?.let { it.title to it.count })

        // a playlist that's deleted stops filtering, as it couldn't be unpicked
        home.deletePlaylist(home.state.shown().playlists.single())
        assertEquals(2, favoritesIn(home).size)
        assertTrue(home.state.shown().favorites.filter!!.picked.isEmpty())
    }

    @Test
    fun onlyWhatNarrowsFavoritesIsOffered() = app.scenario {
        addSongs("Wonderwall", "Tabbed", "Creep")
        val home = newHome()
        home.favoritesFilter.openFilter()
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
        home.favoritesFilter.openFilter()
        home.favoritesFilter.setFilterText("wonderwall")
        assertEquals(listOf("Wonderwall"), favoritesIn(home))
        assertTrue(home.state.shown().selection.canRemove)

        home.removeSelectedSongs()
        home.favoritesFilter.clearFilter()
        assertEquals(listOf("Wonderwall"), favoritesIn(home))
    }
}
