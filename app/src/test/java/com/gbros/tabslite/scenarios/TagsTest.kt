package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.data.tag.TagRepository.Change
import com.gbros.tabslite.data.tag.TagRepository.NewTag
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.testing.TestSearchScreen
import com.gbros.tabslite.ui.common.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The user's own tags on songs, on this device */
@RunWith(RobolectricTestRunner::class)
class TagsTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Adds a song called [name] and opens it, adding it to Favorites if it's a [favorite] and giving it the new or existing [tags]; returns its tab's ID */
    private fun TestApp.addSong(name: String, favorite: Boolean = true, vararg tags: String): String {
        val tab = backend.addTab(songName = name, artistName = "$name Band")
        val screen = newTabScreen(tab.tabId)
        settle()
        if (favorite) screen.tapFavorite()
        if (tags.isNotEmpty()) screen.changeTags(Change(create = tags.map { NewTag(it) }))
        settle()
        return tab.tabId
    }

    /** The names of the tags on the open tab [tabId] */
    private fun TestApp.tagsOf(tabId: String): List<String> {
        val screen = newTabScreen(tabId)
        settle()
        return screen.state.shown().tagChecklist.onAll.map { it.name }
    }

    /** The names of the favorites shown */
    private fun TestApp.shownIn(home: TestHomeScreen): List<String> {
        settle()
        return home.state.shown().favorites.songs.map { it.tab.songName }.sorted()
    }

    /** The ID of the tag called [name] */
    private fun TestApp.tagId(name: String): Int = newManageTags().also { settle() }.idOf(name)

    /** The names of the songs found */
    private fun TestApp.foundIn(search: TestSearchScreen): List<String> {
        settle()
        return search.state.shown().localResults.map { it.tab.songName }
    }

    @Test
    fun aSongIsTaggedAndUntagged() = app.scenario {
        val wonderwall = addSong("Wonderwall", true, "Campfire", "easy")
        assertEquals(listOf("Campfire", "easy"), tagsOf(wonderwall))

        // the same name in capitals is the same tag
        val creep = addSong("Creep", true, "CAMPFIRE")
        assertEquals(listOf("Campfire"), tagsOf(creep))

        newTabScreen(wonderwall).changeTags(Change(remove = setOf(tagId("Campfire"))))
        settle()
        assertEquals(listOf("easy"), tagsOf(wonderwall))
        assertEquals(mapOf(wonderwall to listOf("easy"), creep to listOf("Campfire")), newHome().also { settle() }.state.shown().tagsOfTabs.mapValues { (_, tags) -> tags.map { it.name } })
    }

    @Test
    fun favoritesAreFilteredByATagAndSearchFindsEveryTaggedSong() = app.scenario {
        addSong("Wonderwall", true, "Campfire")
        addSong("Creep", true)
        addSong("Yesterday", false, "Campfire", "Easy")
        val home = newHome()
        home.openFavoritesFilter()
        settle()
        assertTrue(FilterGroup.Tags in home.state.shown().favorites.filter!!.options)
        home.toggleFavoritesFilter(FilterValue.WithTag(tagId("Campfire")))
        assertEquals(listOf("Wonderwall"), shownIn(home))

        // only this device is searched
        backend.failure = FakeTabsBackend.Failure.Offline
        assertEquals(listOf("Wonderwall", "Yesterday"), foundIn(newSearch("", setOf(tagId("Campfire")))))
        assertEquals(listOf("Yesterday"), foundIn(newSearch("artist:yesterday", setOf(tagId("Campfire")))))
        assertEquals(listOf("Yesterday"), foundIn(newSearch("", setOf(tagId("Campfire"), tagId("Easy")))))
    }

    @Test
    fun theSearchBarSuggestsOnlyTaggedSongsWhileATagIsPicked() = app.scenario {
        addSong("Wonderwall", true, "Campfire")
        addSong("Creep", true)
        val home = newHome()
        settle()
        home.searchBar.tapTag("Campfire")
        settle()
        assertEquals(listOf("Wonderwall"), home.searchBar.suggestions.value.tabs.map { it.tab.songName })
        home.searchBar.type("creep")
        settle()
        assertEquals(emptyList<String>(), home.searchBar.suggestions.value.tabs.map { it.tab.songName })
    }

    @Test
    fun severalSongsAreTaggedTogether() = app.scenario {
        val wonderwall = addSong("Wonderwall", true, "Easy")
        val creep = addSong("Creep", true)
        val home = newHome()
        settle()
        home.state.shown()
        home.pickSong("Wonderwall")
        home.pickSong("Creep")
        settle()
        val easy = tagId("Easy")
        assertEquals(setOf(easy), home.state.shown().selection.tagChecklist.withSome)

        home.changePickedSongsTags(Change(add = setOf(easy), create = listOf(NewTag("Set 1"))))
        settle()
        assertEquals(Message.TagsChanged, home.state.shown().userMessage?.message)
        assertFalse(home.state.shown().selection.isSelecting)
        assertEquals(listOf("Easy", "Set 1"), tagsOf(wonderwall))
        assertEquals(listOf("Easy", "Set 1"), tagsOf(creep))
    }

    @Test
    fun aTagStaysOnASongThatIsNoLongerAFavorite() = app.scenario {
        val wonderwall = addSong("Wonderwall", true, "Campfire")
        newTabScreen(wonderwall).also { settle() }.tapFavorite()
        settle()
        assertEquals(emptyList<String>(), shownIn(newHome()))
        assertEquals(listOf("Wonderwall"), foundIn(newSearch("", setOf(tagId("Campfire")))))
    }

    @Test
    fun tagsAreRenamedMergedAndDeleted() = app.scenario {
        val wonderwall = addSong("Wonderwall", true, "Campfire", "Easy")
        val creep = addSong("Creep", true, "Simple")
        val manage = newManageTags()
        settle()
        assertEquals(listOf("Campfire" to 1, "Easy" to 1, "Simple" to 1), manage.state.shown().tags.map { it.tag.name to it.songCount })

        manage.update("Campfire", "Bonfire")
        settle()
        manage.update("Simple", "easy")
        settle()
        assertEquals(listOf("Bonfire" to 1, "Easy" to 2), manage.state.shown().tags.map { it.tag.name to it.songCount })
        assertEquals(listOf("Easy"), tagsOf(creep))

        manage.delete("Easy")
        settle()
        assertEquals(listOf("Bonfire"), tagsOf(wonderwall))
        assertEquals(listOf("Creep", "Wonderwall"), shownIn(newHome()))
    }

    @Test
    fun aTagHasTheColorItWasGiven() = app.scenario {
        val wonderwall = addSong("Wonderwall", true)
        newTabScreen(wonderwall).changeTags(Change(create = listOf(NewTag("Campfire", "#123abc"), NewTag("Easy"), NewTag("Sad", "blue"))))
        settle()
        val manage = newManageTags()
        settle()
        fun colors() = manage.state.shown().tags.associate { it.tag.name to it.tag.color }
        // one without a color that can be read gets one the others don't have
        assertEquals(mapOf("Campfire" to "#123ABC", "Easy" to TagColor.Red.hex, "Sad" to TagColor.Orange.hex), colors())

        manage.update("Easy", "Easy", TagColor.Teal.hex)
        settle()
        assertEquals(TagColor.Teal.hex, colors()["Easy"])

        // the tag that stays keeps its color
        manage.update("Sad", "Campfire", TagColor.Gray.hex)
        settle()
        assertEquals(mapOf("Campfire" to "#123ABC", "Easy" to TagColor.Teal.hex), colors())
    }

    @Test
    fun aBackupKeepsColorsButDoesNotChangeOnesHere() = app.scenario {
        val tab = backend.addTab(songName = "Yesterday", artistName = "The Beatles").tabId
        addSong("Wonderwall", true, "Easy")
        newHome().also { settle() }.importPlaylists(
            """{"formatVersion":1,"playlists":[],"tags":[{"name":"easy","color":"#123ABC","tabIds":["$tab"]},{"name":"Sad","color":"#123ABC","tabIds":["$tab"]}]}"""
        )
        settle()
        assertEquals(
            mapOf("Easy" to TagColor.Red.hex, "Sad" to "#123ABC"),
            newManageTags().also { settle() }.state.shown().tags.associate { it.tag.name to it.tag.color },
        )
    }

    @Test
    fun deletingATagStopsFilteringByIt() = app.scenario {
        addSong("Wonderwall", true, "Campfire")
        addSong("Creep", true)
        val home = newHome()
        home.openFavoritesFilter()
        settle()
        home.toggleFavoritesFilter(FilterValue.WithTag(tagId("Campfire")))
        assertEquals(listOf("Wonderwall"), shownIn(home))
        newManageTags().also { settle() }.delete("Campfire")
        assertEquals(listOf("Creep", "Wonderwall"), shownIn(home))
        assertTrue(home.state.shown().favorites.filter!!.picked.isEmpty())
    }

    @Test
    fun aBackupBringsTagsBackAndMergesThemByName() = app.scenario {
        val wonderwall = addSong("Wonderwall", true, "Campfire")
        val yesterday = addSong("Yesterday", false, "Campfire")
        val home = newHome()
        settle()
        val file = home.exportPlaylists()
        settle()
        val backup = documents.text(file)!!

        newManageTags().also { settle() }.delete("Campfire")
        settle()
        val creep = addSong("Creep", true, "campfire")
        home.importPlaylists(backup)
        settle()
        assertNull(home.state.shown().userMessage?.takeIf { it.isError })
        for (tabId in listOf(wonderwall, yesterday, creep)) assertEquals(listOf("campfire"), tagsOf(tabId))
    }

    @Test
    fun anImportedTagsSongsAreDownloaded() = app.scenario {
        val tab = backend.addTab(songName = "Yesterday", artistName = "The Beatles")
        newHome().also { settle() }.importPlaylists("""{"formatVersion":1,"playlists":[],"tags":[{"name":"Easy","tabIds":["${tab.tabId}"]}]}""")
        settle()
        assertEquals(listOf("Yesterday"), foundIn(newSearch("", setOf(tagId("Easy")))))
    }
}

/** Tags in the free software edition, which has no accounts */
@RunWith(RobolectricTestRunner::class)
class FossTagsTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp(Edition.FOSS)

    @Test
    fun songsCanBeTagged() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newTabScreen(tab.tabId)
        settle()
        screen.changeTags(Change(create = listOf(NewTag("Campfire"))))
        settle()
        assertEquals(listOf("Campfire"), screen.state.shown().tagChecklist.onAll.map { it.name })
    }
}
