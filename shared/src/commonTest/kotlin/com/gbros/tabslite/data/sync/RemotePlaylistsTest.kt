package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.playlist.Playlist
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [RemotePlaylists] */
class RemotePlaylistsTest {
    /** The ID mapping for an account whose Favorites document ID is 32 `f`s */
    private val ids = RemotePlaylists.Ids(favoritesId = "f".repeat(32))

    /** Content of a playlist titled Gig, described as Friday, with [entries] */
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
    fun oldDashedIdsLoseTheirDashes() {
        assertEquals("3f2b8c1e4d5a4b6c9e7f0a1b2c3d4e5f", RemotePlaylists.upgradeId("3F2B8C1E-4D5A-4B6C-9E7F-0A1B2C3D4E5F"))
        assertEquals("ce7a899a21954574803b3033bd130daa", RemotePlaylists.upgradeId("ce7a899a-2195-4574-803b-3033bd130daa"))
    }

    @Test
    fun validIdsAreNotUpgraded() {
        val id = RemotePlaylists.newId()
        assertEquals(id, RemotePlaylists.upgradeId(id))
    }

    @Test
    fun otherIdsAreUpgradedLikeTheWebDoes() {
        // the start of sha256("imported-1"), as upgradePlaylistId in web/src/model/playlists.ts gives
        assertEquals("04ad2f0e095e49acb5547fa28dfed155", RemotePlaylists.upgradeId("imported-1"))
        assertTrue(RemotePlaylists.isId(RemotePlaylists.upgradeId("favorites-old")))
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
        val document = RemotePlaylists.document("alice", 0L, content(PlaylistSync.Entry("1", 2, 5L)), mapOf("1" to ("Wonderwall" to "Oasis"))) +
            ("visibility" to "link")
        assertEquals(
            SharedPlaylist.Snapshot("Gig", "Friday", listOf(SharedPlaylist.Entry("1", 2, "Wonderwall", "Oasis", dateAdded = 5L))),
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

    @Test
    fun membersOpenAPrivatePlaylistSharedWithThem() {
        val document = RemotePlaylists.document("alice", 0L, content(PlaylistSync.Entry("1", 0, 0L)), emptyMap()) + ("members" to listOf("bob"))
        assertEquals(true, RemotePlaylists.parseShared(document, viewerUid = "bob")?.isMember)
        assertNull(RemotePlaylists.parseShared(document, viewerUid = "mallory"))
        assertNull(RemotePlaylists.parseShared(document))
        assertNull(RemotePlaylists.parseShared(document + ("deleted" to true), viewerUid = "bob"))
        assertEquals(listOf("bob"), RemotePlaylists.membersOf(document))
    }

    @Test
    fun writingAPlaylistLeavesItsMembersAlone() {
        val document = RemotePlaylists.document("alice", 0L, content(), emptyMap())
        assertFalse("members" in document)
        assertFalse("members" in RemotePlaylists.tombstone("alice"))
    }
}
