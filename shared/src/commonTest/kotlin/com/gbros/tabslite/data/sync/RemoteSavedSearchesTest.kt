package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.search.SavedSearch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How saved searches are stored in the account. The website has the same tests in `web/src/model/remoteSavedSearches.test.ts`. */
class RemoteSavedSearchesTest {
    /** A saved search with everything set */
    private val search = SavedSearch(
        syncId = "id", name = "Campfire", query = "oasis", kinds = listOf("Chords", "Bass"), tags = listOf("b", "a"), recent = Recent.Played, dateCreated = 5, dateModified = 5,
    )

    @Test
    fun aSavedSearchIsReadAsItWasWritten() {
        val content = RemoteSavedSearches.contentOf(search)

        val fields = RemoteSavedSearches.document(dateCreated = 5, content)

        assertEquals(PlaylistSync.RemotePlaylist("id", dateCreated = 5, deleted = false, content), RemoteSavedSearches.parse("id", fields))
        assertEquals(
            mapOf("name" to "Campfire", "dateCreated" to 5L, "deleted" to false, "query" to "oasis", "kinds" to listOf("Bass", "Chords"), "tags" to listOf("a", "b"), "recent" to "played"),
            fields,
        )
        assertEquals(search.copy(kinds = listOf("Bass", "Chords"), tags = listOf("a", "b")), RemoteSavedSearches.apply(content, search.copy(name = "x", query = "", recent = null)))
    }

    @Test
    fun theOrderOfKindsAndTagsMakesNoDifference() {
        assertEquals(
            RemoteSavedSearches.contentOf(search).hash,
            RemoteSavedSearches.contentOf(search.copy(kinds = listOf("Bass", "Chords"), tags = listOf("a", "b", "a"))).hash,
        )
    }

    @Test
    fun recentlyPlayedHasNoNameUntilItsRenamed() {
        val content = RemoteSavedSearches.contentOf(SavedSearch.recentlyPlayed(now = 1))

        assertEquals("", RemoteSavedSearches.document(1, content)["name"])
        assertEquals(null, RemoteSavedSearches.apply(content, search).name)
    }

    @Test
    fun aDeletedSavedSearchHasEveryFieldTheRulesNeed() {
        val fields = RemoteSavedSearches.tombstone()

        assertTrue(RemoteSavedSearches.parse("id", fields).deleted)
        assertEquals(setOf("name", "deleted", "query", "kinds", "tags", "recent"), fields.keys)
    }

    @Test
    fun missingAndUnknownValuesAreLeftOut() {
        val content = RemoteSavedSearches.parse("id", mapOf("name" to "Odd", "kinds" to listOf(1L, "Bass"), "recent" to "sometime")).content

        val read = RemoteSavedSearches.apply(content, search)
        assertEquals(listOf("Bass"), read.kinds)
        assertEquals(null, read.recent)
        assertEquals("", read.query)
    }
}
