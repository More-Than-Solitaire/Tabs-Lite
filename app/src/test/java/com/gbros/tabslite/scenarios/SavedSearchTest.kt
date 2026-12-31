package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.search.SavedSearchDetails
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tag.TagRepository.Change
import com.gbros.tabslite.data.tag.TagRepository.NewTag
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.testing.TestSearchScreen
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.home.PlaylistsItem
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Searching the songs opened and played, and saving searches, of which everyone starts with Recently played */
@RunWith(RobolectricTestRunner::class)
class SavedSearchTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Adds a tab of a song named [name] to the backend, and returns its ID */
    private fun TestApp.addSong(name: String, artist: String = "Oasis"): String = backend.addTab(songName = name, artistName = artist).tabId

    /** Opens the tab [tabId], and leaves it after [minutes] */
    private fun TestApp.openFor(tabId: String, minutes: Int) {
        val screen = newTabScreen(tabId)
        if (minutes > 0) passMinutesWhileOpen(minutes)
        close(screen)
        passHours(1)
    }

    /** The saved searches the Playlists tab lists */
    private fun TestApp.searchesIn(home: TestHomeScreen): List<SavedSearchDetails> {
        settle()
        return home.state.shown().playlistItems.filterIsInstance<PlaylistsItem.OfSearch>().map { it.details }
    }

    /** Opens the saved search called [name], or Recently played for null */
    private fun TestApp.openSaved(name: String? = null): TestSearchScreen =
        newSavedSearch(searchesIn(newHome()).first { it.search.name == name }.id).also { settle() }

    /** The names of the songs found on this device */
    private fun TestApp.found(search: TestSearchScreen): List<String> {
        settle()
        return search.state.shown().localResults.map { it.tab.songName }
    }

    @Test
    fun recentlyPlayedIsThereFromTheStartAndListsTheSongsPlayedLast() = app.scenario {
        val search = openSaved()
        assertEquals(emptyList<String>(), found(search))
        openFor(addSong("Wonderwall"), minutes = 1)
        openFor(addSong("Supersonic"), minutes = 1)
        openFor(addSong("Creep"), minutes = 0)

        backend.failure = FakeTabsBackend.Failure.Offline
        assertEquals(listOf("Supersonic", "Wonderwall"), found(search))
        assertNotNull(search.state.shown().localResults.first().at)
        assertFalse(search.state.shown().canSave)
        assertEquals(listOf("Creep", "Supersonic", "Wonderwall"), found(newSearch("", recent = Recent.Opened)))
        assertEquals(listOf("Wonderwall"), found(newSearch("wonder", recent = Recent.Opened)))
    }

    @Test
    fun aSongIsListedOnceWithTheVersionPlayedLast() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val second = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        openFor(first.tabId, minutes = 1)
        openFor(second.tabId, minutes = 1)

        val search = openSaved()
        assertEquals(listOf(second.tabId), search.state.shown().localResults.map { it.tab.tabId })
        search.removeFromHistory("Wonderwall")
        assertEquals(emptyList<String>(), found(search))
    }

    @Test
    fun moreSongsShowOnceTheEndIsReached() = app.scenario {
        repeat(25) { openFor(addSong("Song $it"), minutes = 1) }

        val search = openSaved()
        assertEquals(20, found(search).size)
        assertFalse(search.state.shown().allResultsLoaded)
        search.scrollToEnd()
        assertEquals(25, found(search).size)
        assertTrue(search.state.shown().allResultsLoaded)
    }

    @Test
    fun whatSavedSearchesAreIsExplainedOnce() = app.scenario {
        val search = openSaved()
        assertTrue(search.state.shown().explainSavedSearches)
        search.closeExplanation()
        settle()
        assertFalse(search.state.shown().explainSavedSearches)
        assertFalse(openSaved().state.shown().explainSavedSearches)
    }

    @Test
    fun aSearchIsSavedAndFindsNewSongsLater() = app.scenario {
        addSong("Wonderwall")
        val search = newSearch("wonder")
        settle()
        assertTrue(search.state.shown().canSave)
        search.save("  My  Oasis ")
        settle()
        assertEquals(Message.SearchSaved, search.state.shown().userMessage?.message)
        assertEquals("My Oasis", search.state.shown().saved?.name)
        assertFalse(search.state.shown().canSave)

        addSong("Wonderful Tonight")
        val saved = openSaved("My Oasis")
        assertEquals(setOf("Wonderwall", "Wonderful Tonight"), saved.state.shown().results.map { it.song.songName }.toSet())
        assertEquals("wonder", saved.searchBar.query)
    }

    @Test
    fun kindsChangedInASavedSearchAreItsOwn() = app.scenario {
        val search = newSearch("oasis")
        settle()
        search.save("Oasis")
        settle()
        val saved = openSaved("Oasis")
        saved.tapTypeChip(TabType.Bass)
        settle()
        assertTrue(saved.state.shown().saved!!.isChanged)
        assertEquals(TabType.DEFAULT_SEARCH_TYPES, newSearch("x").also { settle() }.state.shown().selectedTypes)
        assertFalse(openSaved("Oasis").state.shown().saved!!.isChanged)

        saved.updateSaved()
        settle()
        assertFalse(saved.state.shown().saved!!.isChanged)
        assertEquals(TabType.DEFAULT_SEARCH_TYPES + TabType.Bass, openSaved("Oasis").state.shown().selectedTypes)
    }

    @Test
    fun aChangedSearchIsSavedAsAnother() = app.scenario {
        val recent = openSaved()
        recent.searchFor(SearchDefinition("oasis", recent = Recent.Played))
        settle()
        assertTrue(recent.state.shown().saved!!.isChanged)

        recent.save("Played Oasis")
        settle()
        assertEquals("Played Oasis", recent.state.shown().saved?.name)
        assertEquals(setOf(null to "", "Played Oasis" to "oasis"), searchesIn(newHome()).map { it.search.name to it.search.query }.toSet())
    }

    @Test
    fun aDeletedSearchCanBeBroughtBackAndIsNotAddedAgain() = app.scenario {
        val home = newHome()
        val search = openSaved()
        search.delete()
        settle()
        assertTrue(search.state.shown().isDeleted)
        assertEquals(Message.SavedSearchDeleted, home.state.shown().userMessage?.message)
        assertEquals(0, searchesIn(home).size)

        home.tapUndo()
        assertEquals(listOf(null to Recent.Played), searchesIn(home).map { it.search.name to it.search.recent })
        assertNull(home.state.shown().userMessage)

        openSaved().delete()
        settle()
        restart()
        assertEquals(0, searchesIn(newHome()).size)
    }

    /** iOS reports a message shown when it appears, not when it goes away as Android does */
    @Test
    fun aDeletedSearchCanBeBroughtBackAfterItsMessageWasShown() = app.scenario {
        val home = newHome()
        openSaved().delete()
        settle()
        assertEquals(Message.SavedSearchDeleted, home.state.shown().userMessage?.message)
        home.messageShown()
        assertNull(home.state.shown().userMessage)

        home.tapUndo()
        assertEquals(listOf(null to Recent.Played), searchesIn(home).map { it.search.name to it.search.recent })
    }

    @Test
    fun savedSearchesAreSortedAndFoundWithThePlaylists() = app.scenario {
        val home = newHome()
        home.createPlaylist("Zebra")
        home.createPlaylist("Alpha")
        settle()
        home.sortPlaylists(PlaylistsSortBy.Name)
        settle()
        assertEquals(listOf("Alpha", null, "Zebra"), home.state.shown().playlistItems.map {
            when (it) {
                is PlaylistsItem.OfPlaylist -> it.playlist.title
                is PlaylistsItem.OfSearch -> it.details.search.name
            }
        })
        home.searchPlaylists("recently")
        settle()
        assertEquals(1, home.state.shown().playlistItems.size)
    }

    @Test
    fun aSearchWhoseTagIsDeletedSaysSoAndNeverListsEverySong() = app.scenario {
        val tab = newTabScreen(addSong("Wonderwall"))
        settle()
        tab.onTagsChanged(Change(create = listOf(NewTag("Campfire"))))
        settle()
        val tags = newManageTags().also { settle() }
        val search = newSearch("", setOf(tags.idOf("Campfire")))
        assertEquals(listOf("Wonderwall"), found(search))
        search.save("Around the fire")
        settle()
        assertEquals(listOf("Campfire"), searchesIn(newHome()).first { it.search.name != null }.tagNames)

        tags.delete("Campfire")
        settle()
        val saved = openSaved("Around the fire").state.shown()
        assertTrue(saved.saved!!.hasMissingTag)
        assertTrue(saved.hasNothingToFind)
        assertEquals(emptyList<Any>(), saved.results + saved.localResults)
    }

    @Test
    fun aMergedTagIsStillSearchedFor() = app.scenario {
        val tab = newTabScreen(addSong("Wonderwall"))
        settle()
        tab.onTagsChanged(Change(create = listOf(NewTag("Easy"), NewTag("Simple"))))
        settle()
        val tags = newManageTags().also { settle() }
        newSearch("", setOf(tags.idOf("Simple"))).also { settle() }.save("Simple ones")
        settle()

        tags.update("Simple", "Easy")
        settle()
        val saved = openSaved("Simple ones")
        assertFalse(saved.state.shown().saved!!.hasMissingTag)
        assertEquals(listOf("Easy"), saved.state.shown().tags.map { it.name })
    }

    @Test
    fun theHistoryIsTurnedBackOnFromASavedSearch() = app.scenario {
        openFor(addSong("Wonderwall"), minutes = 1)
        val search = openSaved()
        newAdvancedSettings().setKeepPlayHistory(false)
        openFor(addSong("Supersonic"), minutes = 1)
        assertEquals(listOf("Wonderwall"), found(search))
        assertFalse(search.state.shown().keepPlayHistory)

        search.turnHistoryOn()
        openFor(addSong("Live Forever"), minutes = 1)
        assertEquals(listOf("Live Forever", "Wonderwall"), found(search))
        assertTrue(search.state.shown().keepPlayHistory)
    }

    @Test
    fun theSearchBarSuggestsOnlyPlayedSongsWhilePlayedIsPicked() = app.scenario {
        openFor(addSong("Wonderwall"), minutes = 1)
        val home = newHome()
        home.searchBar.tapRecent(Recent.Played)
        settle()
        assertEquals(listOf("Wonderwall"), home.searchBar.suggestions.value.tabs.map { it.tab.songName })
        home.searchBar.type("creep")
        settle()
        assertEquals(emptyList<String>(), home.searchBar.suggestions.value.tabs.map { it.tab.songName })
    }

    @Test
    fun removingTheRecentFilterSearchesEverySongWithTheUsersKinds() = app.scenario {
        addSong("Wonderwall")
        val search = newSearch("wonder", recent = Recent.Played)
        assertEquals(emptyList<String>(), found(search))
        assertEquals(TabType.entries.toSet(), search.state.shown().selectedTypes)
        search.removeRecent()
        settle()
        assertEquals(listOf("Wonderwall"), search.state.shown().results.map { it.song.songName })
        assertEquals(TabType.DEFAULT_SEARCH_TYPES, search.state.shown().selectedTypes)
    }

    @Test
    fun aBackupHasTheSavedSearchesWithTheirTagsByName() = app.scenario {
        val tab = newTabScreen(addSong("Wonderwall"))
        settle()
        tab.onTagsChanged(Change(create = listOf(NewTag("Campfire"))))
        settle()
        newSearch("oasis", setOf(newManageTags().also { settle() }.idOf("Campfire")), Recent.Opened).also { settle() }.save("Mix")
        settle()
        val home = newHome()
        val backup = home.exportBackup()
        settle()
        openSaved("Mix").delete()
        newManageTags().also { settle() }.delete("Campfire")
        settle()

        home.importPlaylists(backup)
        settle()
        val restored = searchesIn(home).single { it.search.name == "Mix" }
        assertEquals("oasis", restored.definition.query)
        assertEquals(Recent.Opened, restored.definition.recent)
        assertEquals(listOf("Campfire"), restored.tagNames)
        // importing it again, or a file with Recently played in it, adds nothing
        home.importPlaylists(backup)
        passHours(1)
        assertEquals(2, searchesIn(home).size)
    }
}

/** The edition without accounts, which has saved searches and the play history too */
@RunWith(RobolectricTestRunner::class)
class FossSavedSearchTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp(Edition.FOSS)

    @Test
    fun recentlyPlayedIsThere() = app.scenario {
        val home = newHome()
        settle()
        assertEquals(1, home.state.shown().savedSearchCount)
    }
}
