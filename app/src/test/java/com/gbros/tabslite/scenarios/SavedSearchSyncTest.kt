package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.tag.TagRepository.Change
import com.gbros.tabslite.data.tag.TagRepository.NewTag
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestSearchScreen
import com.gbros.tabslite.ui.home.PlaylistsItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Syncing saved searches with a Tabs Lite Pro account */
@RunWith(RobolectricTestRunner::class)
class SavedSearchSyncTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** The sync ID "Recently played" has on every device */
    private val default = SavedSearch.RECENTLY_PLAYED_SYNC_ID

    /** The saved searches on this device */
    private fun TestApp.here(): List<SavedSearch> {
        val home = newHome().also { settle() }
        return home.state.shown().playlistItems.filterIsInstance<PlaylistsItem.OfSearch>().map { it.details.search }
    }

    /** The names of the saved searches on this device, null for "Recently played" until it's renamed */
    private fun TestApp.namesHere(): Set<String?> = here().mapTo(mutableSetOf()) { it.name }

    /** The names of [uid]'s saved searches in the account */
    private fun TestApp.namesInAccount(uid: String = "pro-user"): Set<String?> {
        settle()
        return remoteSavedSearches.searches(uid).values.mapTo(mutableSetOf()) { it.name }
    }

    /** Saves a search for [query] as [name] here, and returns its screen */
    private fun TestApp.save(name: String, query: String = "oasis"): TestSearchScreen {
        val search = newSearch(query).also { settle() }
        search.save(name)
        settle()
        return search
    }

    @Test
    fun searchesSavedHereReachTheAccountWithPro() = app.scenario {
        save("Oasis songs")
        signIn("player")
        assertEquals("Without Pro, they stay on the device", emptySet<String?>(), namesInAccount("player"))

        signInWithPro("pro-user")
        assertEquals(setOf(null, "Oasis songs"), namesInAccount())
        assertEquals("oasis", remoteSavedSearches.searches("pro-user").values.first { it.name == "Oasis songs" }.query)
    }

    @Test
    fun changesOnAnotherDeviceShowUpHere() = app.scenario {
        signInWithPro("pro-user")
        val search = SavedSearch(name = "Lately", query = "creep", recent = Recent.Opened, dateCreated = 1)

        remoteSavedSearches.saveOnAnotherDevice("pro-user", search)
        assertEquals("creep" to Recent.Opened, here().first { it.name == "Lately" }.let { it.query to it.recent })
        remoteSavedSearches.saveOnAnotherDevice("pro-user", search.copy(name = "Radiohead"))
        assertEquals(setOf(null, "Radiohead"), namesHere())
        remoteSavedSearches.deleteOnAnotherDevice("pro-user", search.syncId)
        assertEquals(setOf<String?>(null), namesHere())
        assertEquals("It isn't uploaded again", setOf<String?>(null), namesInAccount())
    }

    @Test
    fun renamingAndDeletingHereReachTheAccount() = app.scenario {
        signInWithPro("pro-user")
        val saved = save("Oasis songs")
        settle()

        saved.rename("Britpop")
        assertEquals(setOf(null, "Britpop"), namesInAccount())
        saved.delete()
        assertEquals(setOf<String?>(null), namesInAccount())
    }

    @Test
    fun undoingADeletionTheAccountAlreadyHasKeepsTheSearch() = app.scenario {
        signInWithPro("pro-user")
        val saved = save("Oasis songs")
        settle()
        val home = newHome()
        saved.delete()
        assertEquals(setOf<String?>(null), namesInAccount())

        home.tapUndo()
        assertEquals(setOf(null, "Oasis songs"), namesInAccount())
        assertEquals(setOf(null, "Oasis songs"), namesHere())
    }

    @Test
    fun recentlyPlayedRenamedOnAnotherDeviceIsRenamedHere() = app.scenario {
        remoteSavedSearches.saveOnAnotherDevice("pro-user", SavedSearch.recentlyPlayed(now = 1).copy(name = "Lately"))
        signInWithPro("pro-user")

        assertEquals(setOf("Lately"), namesHere())
        assertEquals(setOf("Lately"), namesInAccount())
    }

    @Test
    fun recentlyPlayedDeletedOnAnotherDeviceIsDeletedHere() = app.scenario {
        remoteSavedSearches.saveOnAnotherDevice("pro-user", SavedSearch.recentlyPlayed(now = 1))
        remoteSavedSearches.deleteOnAnotherDevice("pro-user", default)
        signInWithPro("pro-user")

        assertEquals(emptySet<String?>(), namesHere())
        assertEquals(emptySet<String?>(), namesInAccount())
    }

    @Test
    fun recentlyPlayedDeletedHereBeforeSigningInIsDeletedFromTheAccount() = app.scenario {
        newSavedSearch(here().single().id).delete()
        remoteSavedSearches.saveOnAnotherDevice("pro-user", SavedSearch.recentlyPlayed(now = 1))
        signInWithPro("pro-user")

        assertEquals(emptySet<String?>(), namesHere())
        assertEquals(emptySet<String?>(), namesInAccount())
    }

    @Test
    fun aSearchChangedOnTwoDevicesAtOnceKeepsBothChanges() = app.scenario {
        signInWithPro("pro-user")
        val saved = save("Oasis songs")
        settle()
        val search = here().first { it.name == "Oasis songs" }

        remoteSavedSearches.refuseWrites = true
        saved.rename("Britpop")
        settle()
        remoteSavedSearches.refuseWrites = false
        remoteSavedSearches.saveOnAnotherDevice("pro-user", search.copy(query = "blur"))
        settle()

        assertEquals("Britpop" to "blur", here().first { it.syncId == search.syncId }.let { it.name to it.query })
        assertEquals("Britpop" to "blur", remoteSavedSearches.searches("pro-user").getValue(search.syncId).let { it.name to it.query })
    }

    @Test
    fun switchingToAnotherAccountAndBackDoesntDuplicateSearches() = app.scenario {
        signInWithPro("first")
        save("Oasis songs")
        settle()

        signInWithPro("second")
        signInWithPro("first")

        assertEquals(2, here().size)
        assertEquals(2, remoteSavedSearches.searches("first").size)
        assertEquals(2, remoteSavedSearches.searches("second").size)
    }

    @Test
    fun aSearchKeepsItsTagWhenAnotherAccountGivesTheTagANewId() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId
        newTabScreen(tab).onTagsChanged(Change(create = listOf(NewTag("Campfire"))))
        settle()
        signInWithPro("first")
        val tags = newManageTags().also { settle() }
        newSearch("", setOf(tags.idOf("Campfire"))).also { settle() }.save("Campfire songs")
        settle()

        signInWithPro("second")
        settle()

        assertEquals(remoteTags.ids("second"), here().first { it.name == "Campfire songs" }.tags.toSet())
        assertEquals(remoteTags.ids("second"), remoteSavedSearches.searches("second").values.first { it.name == "Campfire songs" }.tags.toSet())
    }

    @Test
    fun savedSearchesStayHereWhenSignedOut() = app.scenario {
        signInWithPro("pro-user")
        save("Oasis songs")
        settle()

        newAccountScreen().signOut()

        assertEquals(setOf(null, "Oasis songs"), namesHere())
        assertEquals(setOf(null, "Oasis songs"), namesInAccount())
        assertNull(here().first { it.syncId == default }.name)
    }
}
