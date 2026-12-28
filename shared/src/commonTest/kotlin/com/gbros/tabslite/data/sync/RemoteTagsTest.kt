package com.gbros.tabslite.data.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** How tags are stored in the account. The website has the same tests in `web/test/remoteTags.test.ts`. */
class RemoteTagsTest {
    /** The song [tabId] as sync sees it */
    private fun entry(tabId: String, dateAdded: Long = 0) = PlaylistSync.Entry(tabId, transpose = 0, dateAdded = dateAdded)

    @Test
    fun aTagIsReadAsItWasWritten() {
        val content = RemoteTags.contentOf("Campfire", "#F76B15", listOf(entry("b", 2), entry("a", 1)))

        val tag = RemoteTags.parse("id", RemoteTags.document(dateCreated = 5, content))

        assertEquals(PlaylistSync.RemotePlaylist("id", dateCreated = 5, deleted = false, content), tag)
        assertEquals(setOf("name", "color", "dateCreated", "deleted", "entries"), RemoteTags.document(5, content).keys)
    }

    @Test
    fun theOrderSongsWereTaggedInMakesNoDifference() {
        assertEquals(
            RemoteTags.contentOf("Campfire", "#F76B15", listOf(entry("a"), entry("b"))).hash,
            RemoteTags.contentOf("Campfire", "#F76B15", listOf(entry("b"), entry("a"), entry("b"))).hash,
        )
    }

    @Test
    fun aColorIsPartOfTheTag() {
        val red = RemoteTags.contentOf("Campfire", "#E5484D", emptyList())
        val blue = RemoteTags.contentOf("Campfire", "#0090FF", emptyList())
        assertNotEquals(red.hash, blue.hash)
        // the side that changed it wins
        assertEquals("#0090FF", RemoteTags.colorOf(PlaylistSync.merge(local = red, remote = blue, base = red)))
        assertEquals("#0090FF", RemoteTags.colorOf(PlaylistSync.merge(local = blue, remote = red, base = red)))
    }

    @Test
    fun aColorThatCantBeReadIsTheDefault() {
        for (color in listOf(null, "orange", "#F76", 5)) {
            assertEquals("#0090FF", RemoteTags.colorOf(RemoteTags.parse("id", mapOf("name" to "Campfire", "color" to color)).content))
        }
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
