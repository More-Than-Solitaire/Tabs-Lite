package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.playlist.Playlist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePlaylistsTest {
    private val ids = RemotePlaylists.Ids(favoritesId = "f".repeat(32))

    private fun content(vararg entries: PlaylistSync.Entry) = PlaylistSync.Content("Gig", "Friday", entries.toList())

    @Test
    fun newIdsAreThirtyTwoHexCharacters() {
        val id = RemotePlaylists.newId()
        assertTrue(RemotePlaylists.isId(id))
        assertEquals(32, id.length)
    }

    @Test
    fun appSyncIdsAreValidIds() {
        assertTrue(RemotePlaylists.isId(Playlist.newSyncId(5)))
    }

    @Test
    fun isIdRejectsOtherShapes() {
        assertFalse(RemotePlaylists.isId("favorites"))
        assertFalse(RemotePlaylists.isId("AbCdEfGhIjKlMnOpQrSt")) // an old 20 character share ID
        assertFalse(RemotePlaylists.isId("0123456789abcdef0123456789ABCDEF"))
        assertFalse(RemotePlaylists.isId("01234567-89ab-cdef-0123-456789abcdef"))
    }

    @Test
    fun favoritesMapsToTheAccountsFavoritesDocument() {
        assertEquals(ids.favoritesId, ids.toRemote(PlaylistSync.FAVORITES_SYNC_ID))
        assertEquals(PlaylistSync.FAVORITES_SYNC_ID, ids.toLocal(ids.favoritesId))
    }

    @Test
    fun otherPlaylistsKeepTheirIds() {
        val id = "a".repeat(32)
        assertEquals(id, ids.toRemote(id))
        assertEquals(id, ids.toLocal(id))
    }

    @Test
    fun documentHasOwnerContentAndNamesButNoVisibility() {
        val document = RemotePlaylists.document(
            ownerUid = "alice",
            dateCreated = 42L,
            content = content(PlaylistSync.Entry("1", 2, 100L), PlaylistSync.Entry("2", 0, 200L)),
            names = mapOf("1" to ("Wonderwall" to "Oasis")),
        )
        assertEquals("alice", document["ownerUid"])
        assertEquals("Gig", document["title"])
        assertEquals("Friday", document["description"])
        assertEquals(42L, document["dateCreated"])
        assertEquals(false, document["deleted"])
        assertFalse("visibility" in document) // merged, so sync never changes whether it's shared
        assertEquals(
            listOf(
                mapOf("tabId" to "1", "transpose" to 2, "dateAdded" to 100L, "songName" to "Wonderwall", "artistName" to "Oasis"),
                mapOf("tabId" to "2", "transpose" to 0, "dateAdded" to 200L, "songName" to "", "artistName" to ""),
            ),
            document["entries"],
        )
    }

    @Test
    fun tombstoneIsDeletedAndPrivate() {
        val tombstone = RemotePlaylists.tombstone("alice")
        assertEquals(true, tombstone["deleted"])
        assertEquals("private", tombstone["visibility"])
        assertEquals("alice", tombstone["ownerUid"])
        assertEquals(emptyList<Any>(), tombstone["entries"])
    }

    @Test
    fun documentParsesBackToTheSameContent() {
        val written = content(PlaylistSync.Entry("1", 2, 100L), PlaylistSync.Entry("2", -1, 200L))
        val document = RemotePlaylists.document("alice", 42L, written, emptyMap()) + ("visibility" to "link")
        val parsed = RemotePlaylists.parseRemote("p1", document)
        assertEquals("p1", parsed.syncId)
        assertEquals(42L, parsed.dateCreated)
        assertFalse(parsed.deleted)
        assertEquals(written, parsed.content)
    }

    @Test
    fun parseRemoteDefaultsMissingFields() {
        val parsed = RemotePlaylists.parseRemote("p1", mapOf("entries" to listOf(mapOf("tabId" to "1"), "junk", mapOf("transpose" to 1))))
        assertEquals(0L, parsed.dateCreated)
        assertFalse(parsed.deleted)
        assertEquals(listOf(PlaylistSync.Entry("1", 0, 0L)), parsed.content.entries)
    }

    @Test
    fun parseRemoteReadsTombstones() {
        assertTrue(RemotePlaylists.parseRemote("p1", RemotePlaylists.tombstone("alice")).deleted)
    }

    @Test
    fun sharedPlaylistsParseWithNames() {
        val document = RemotePlaylists.document("alice", 0L, content(PlaylistSync.Entry("1", 2, 0L)), mapOf("1" to ("Wonderwall" to "Oasis"))) +
            ("visibility" to "link")
        assertEquals(
            SharedPlaylist.Snapshot("Gig", "Friday", listOf(SharedPlaylist.Entry("1", 2, "Wonderwall", "Oasis"))),
            RemotePlaylists.parseShared(document),
        )
    }

    @Test
    fun privateOrDeletedPlaylistsArentShared() {
        val document = RemotePlaylists.document("alice", 0L, content(), emptyMap())
        assertNull(RemotePlaylists.parseShared(document))
        assertNull(RemotePlaylists.parseShared(document + ("visibility" to "private")))
        assertNull(RemotePlaylists.parseShared(RemotePlaylists.tombstone("alice") + ("visibility" to "link")))
    }
}
