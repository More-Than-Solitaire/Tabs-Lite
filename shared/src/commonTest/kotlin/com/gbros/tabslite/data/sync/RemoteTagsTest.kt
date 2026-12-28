package com.gbros.tabslite.data.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How tags are stored in the account. The website has the same tests in `web/src/model/remoteTags.test.ts`. */
class RemoteTagsTest {
    /** The song [tabId] as sync sees it */
    private fun entry(tabId: String, dateAdded: Long = 0) = PlaylistSync.Entry(tabId, transpose = 0, dateAdded = dateAdded)

    @Test
    fun aTagIsReadAsItWasWritten() {
        val content = RemoteTags.contentOf("Campfire", listOf(entry("b", 2), entry("a", 1)))

        val tag = RemoteTags.parse("id", RemoteTags.document(dateCreated = 5, content))

        assertEquals(PlaylistSync.RemotePlaylist("id", dateCreated = 5, deleted = false, content), tag)
        assertEquals(setOf("name", "dateCreated", "deleted", "entries"), RemoteTags.document(5, content).keys)
    }

    @Test
    fun theOrderSongsWereTaggedInMakesNoDifference() {
        assertEquals(
            RemoteTags.contentOf("Campfire", listOf(entry("a"), entry("b"))).hash,
            RemoteTags.contentOf("Campfire", listOf(entry("b"), entry("a"), entry("b"))).hash,
        )
    }

    @Test
    fun aDeletedTagKeepsANameSinceTheRulesNeedOne() {
        val fields = RemoteTags.tombstone()

        assertTrue(RemoteTags.parse("id", fields).deleted)
        assertTrue((fields["name"] as String).isNotEmpty())
    }

    @Test
    fun songsWithoutATabIdAreLeftOut() {
        val tag = RemoteTags.parse("id", mapOf("name" to "Campfire", "entries" to listOf(mapOf("dateAdded" to 1L), "x", mapOf("tabId" to "a"))))

        assertEquals(listOf("a"), tag.content.entries.map { it.tabId })
    }
}
