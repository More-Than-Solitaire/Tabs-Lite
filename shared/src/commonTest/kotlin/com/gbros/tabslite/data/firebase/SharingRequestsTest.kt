package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The exact Firestore requests sharing a private tab and sharing a playlist make. The backend's rules allow only
 * these paths, fields and limits, so a change here needs a change there.
 */
class SharingRequestsTest {
    /** The fake Firestore under [backend] and [playlists] */
    private val firestore = FakeFirestoreBridge()
    /** A functions bridge that fails the test if it's called, as sharing calls no functions */
    private val functions = object : FunctionsBridge {
        override fun call(name: String, data: Map<String, Any?>?, callback: FunctionsCallback): Unit = throw AssertionError("Called $name")
    }
    /** The signed-in user's ID, null when signed out */
    private var uid: String? = "author"
    /** Shares tabs */
    private val backend = BridgedTabsBackend(firestore, functions) { uid }
    /** Shares playlists */
    private val playlists = BridgedRemotePlaylistStore(firestore)
    /** An invite by `author` that expires at 5000 */
    private val invite = SharingRules.Invite(by = "author", expiresAtMs = 5000)

    /** Checks that nothing was sent or read except what the arguments list, in order; every read must be from the server only */
    private fun assertRequests(
        reads: List<String> = emptyList(),
        queries: List<FirestoreQuery> = emptyList(),
        sets: List<Triple<String, Map<String, Any?>, Boolean>> = emptyList(),
        updates: List<Pair<String, Map<String, Any?>>> = emptyList(),
        batches: List<List<FirestoreWrite>> = emptyList(),
    ) {
        assertEquals(reads.map { it to true }, firestore.reads)
        assertEquals(queries.map { it to true }, firestore.queries)
        assertEquals(sets, firestore.sets)
        assertEquals(updates, firestore.updates)
        assertEquals(batches, firestore.batches)
        assertEquals(emptyList(), firestore.deletes)
        assertEquals(emptyList(), firestore.queryListeners)
        assertTrue(firestore.documentListeners.isEmpty())
    }

    /** The query for the invites in [collection] that expire after [nowMs] */
    private fun liveInvites(collection: String, nowMs: Long, limit: Int) =
        FirestoreQuery(collection, FirestoreFilter.GreaterThan("expiresAt", FirestoreFieldValue.Timestamp(nowMs)), limit = limit)

    /** Makes successive queries answer documents `d1` up to `d<count>` for each of [counts], and none after that */
    private fun answerPages(vararg counts: Int) {
        val pages = ArrayDeque(counts.toList())
        firestore.queryResult = {
            FirestoreQuerySnapshot((1..(pages.removeFirstOrNull() ?: 0)).map { FirestoreDocument("d$it", emptyMap()) }, isFromCache = false)
        }
    }

    /** The batches that delete `d1` up to `d<count>` from [collection], 10 at a time */
    private fun deletions(collection: String, count: Int): List<List<FirestoreWrite>> =
        (1..count).map { FirestoreWrite.Delete("$collection/d$it") }.chunked(10)

    @Test
    fun creatingAnInviteSetsItsDocument() = runTest {
        val fields = mapOf("by" to "author", "expiresAt" to FirestoreFieldValue.Timestamp(5000))

        backend.createTabInvite("t1", "secret", invite)
        playlists.createInvite("p1", "secret", invite)

        assertRequests(sets = listOf(Triple("tabs/t1/invites/secret", fields, false), Triple("playlists/p1/invites/secret", fields, false)))
    }

    @Test
    fun anInviteIsReadFromTheServer() = runTest {
        firestore.documents["tabs/t1/invites/secret"] = mapOf("by" to "author", "expiresAt" to 5000L)
        firestore.documents["playlists/p1/invites/secret"] = mapOf("by" to "author", "expiresAt" to 5000L)

        assertEquals(invite, backend.fetchTabInvite("t1", "secret"))
        assertEquals(invite, playlists.readInvite("p1", "secret"))
        assertNull(backend.fetchTabInvite("t1", "other"))
        assertNull(playlists.readInvite("p1", "other"))

        assertRequests(reads = listOf("tabs/t1/invites/secret", "playlists/p1/invites/secret", "tabs/t1/invites/other", "playlists/p1/invites/other"))
    }

    @Test
    fun joiningAddsTheAccessRecordAndTheMemberTogether() = runTest {
        val access = mapOf("uid" to "sam", "name" to "Sam", "invite" to "secret")
        val stored = access + ("joinedAt" to FirestoreFieldValue.ServerTimestamp)
        val added = FirestoreFieldValue.ArrayUnion(listOf("sam"))

        backend.joinTab("t1", "sam", access)
        playlists.join("p1", "sam", access)

        assertRequests(
            batches = listOf(
                listOf(FirestoreWrite.Set("tabs/t1/access/sam", stored, merge = false), FirestoreWrite.Update("tabs/t1", mapOf("readers" to added))),
                listOf(FirestoreWrite.Set("playlists/p1/access/sam", stored, merge = false), FirestoreWrite.Update("playlists/p1", mapOf("members" to added))),
            ),
        )
    }

    @Test
    fun removingSomeoneFromATabSaysWhenTheAuthorChangedIt() = runTest {
        backend.removeTabReader("t1", "sam")

        val change = mapOf("readers" to FirestoreFieldValue.ArrayRemove(listOf("sam")), "updated_at" to FirestoreFieldValue.ServerTimestamp)
        assertRequests(batches = listOf(listOf(FirestoreWrite.Update("tabs/t1", change), FirestoreWrite.Delete("tabs/t1/access/sam"))))
    }

    @Test
    fun leavingATabChangesOnlyItsReaders() = runTest {
        uid = "sam"

        backend.removeTabReader("t1", "sam")

        val change = mapOf("readers" to FirestoreFieldValue.ArrayRemove(listOf("sam")))
        assertRequests(batches = listOf(listOf(FirestoreWrite.Update("tabs/t1", change), FirestoreWrite.Delete("tabs/t1/access/sam"))))
    }

    @Test
    fun removingAPlaylistsMemberChangesOnlyItsMembers() = runTest {
        playlists.removeMember("p1", "sam")

        val change = mapOf("members" to FirestoreFieldValue.ArrayRemove(listOf("sam")))
        assertRequests(batches = listOf(listOf(FirestoreWrite.Update("playlists/p1", change), FirestoreWrite.Delete("playlists/p1/access/sam"))))
    }

    @Test
    fun oneLiveInviteIsEnoughToKnowThereAreSome() = runTest {
        answerPages(1, 1, 0, 0)

        assertTrue(backend.hasLiveTabInvites("t1", nowMs = 1000))
        assertTrue(playlists.hasLiveInvites("p1", nowMs = 1000))
        assertFalse(backend.hasLiveTabInvites("t1", nowMs = 1000))
        assertFalse(playlists.hasLiveInvites("p1", nowMs = 1000))

        val both = listOf(liveInvites("tabs/t1/invites", 1000, limit = 1), liveInvites("playlists/p1/invites", 1000, limit = 1))
        assertRequests(queries = both + both)
    }

    @Test
    fun aTabsLiveInvitesAreCancelledAPageAtATime() = runTest {
        answerPages(100, 13)

        backend.cancelTabInvites("t1", nowMs = 1000)

        assertRequests(
            queries = List(2) { liveInvites("tabs/t1/invites", 1000, limit = 100) },
            batches = deletions("tabs/t1/invites", 100) + deletions("tabs/t1/invites", 13),
        )
    }

    @Test
    fun aPlaylistsLiveInvitesAreCancelledAPageAtATime() = runTest {
        answerPages(100, 13)

        playlists.cancelLiveInvites("p1", nowMs = 1000)

        assertRequests(
            queries = List(2) { liveInvites("playlists/p1/invites", 1000, limit = 100) },
            batches = deletions("playlists/p1/invites", 100) + deletions("playlists/p1/invites", 13),
        )
    }

    @Test
    fun invitesToATabBySomeoneAreCancelledExpiredOrNot() = runTest {
        answerPages(100, 1)

        backend.cancelTabInvitesBy("t1", "sam")

        assertRequests(
            queries = List(2) { FirestoreQuery("tabs/t1/invites", FirestoreFilter.EqualTo("by", "sam"), limit = 100) },
            batches = deletions("tabs/t1/invites", 100) + deletions("tabs/t1/invites", 1),
        )
    }

    @Test
    fun everyonesAccessIsReadUpToTheMostPeopleAllowed() = runTest {
        val fields = mapOf("name" to "Sam", "invitedBy" to "author", "joinedAt" to 2000L)
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("sam", fields)), isFromCache = false) }

        assertEquals(listOf(SharingRules.parseAccess("sam", fields)), backend.fetchTabAccess("t1"))
        assertEquals(listOf(SharingRules.parseAccess("sam", fields)), playlists.readAccess("p1"))

        val all = FirestoreFilter.GreaterThan("joinedAt", FirestoreFieldValue.Timestamp(0))
        assertRequests(
            queries = listOf(
                FirestoreQuery("tabs/t1/access", all, limit = 50),
                FirestoreQuery("playlists/p1/access", all, limit = 50),
            ),
        )
    }

    @Test
    fun onePersonsAccessIsReadByTheirId() = runTest {
        val fields = mapOf("name" to "Sam", "playlist" to "p1", "joinedAt" to 2000L)
        firestore.documents["tabs/t1/access/sam"] = fields
        firestore.documents["playlists/p1/access/sam"] = fields

        assertEquals(SharingRules.parseAccess("sam", fields), backend.fetchTabAccess("t1", "sam"))
        assertEquals(SharingRules.parseAccess("sam", fields), playlists.readAccess("p1", "sam"))
        assertNull(backend.fetchTabAccess("t1", "kim"))
        assertNull(playlists.readAccess("p1", "kim"))

        assertRequests(reads = listOf("tabs/t1/access/sam", "playlists/p1/access/sam", "tabs/t1/access/kim", "playlists/p1/access/kim"))
    }

    @Test
    fun sharingATabThroughAPlaylistSaysWhenItChanged() = runTest {
        backend.shareTabVia("t1", "p1")

        val change = mapOf("shared_via" to FirestoreFieldValue.ArrayUnion(listOf("p1")), "updated_at" to FirestoreFieldValue.ServerTimestamp)
        assertRequests(updates = listOf("tabs/t1" to change))
    }

    @Test
    fun removingReadersAndSharingThroughPlaylistsNeedSomeoneSignedIn() = runTest {
        uid = null

        assertFailsWith<IllegalStateException> { backend.removeTabReader("t1", "sam") }
        assertFailsWith<IllegalStateException> { backend.shareTabVia("t1", "p1") }

        assertRequests()
    }

    @Test
    fun refusedAndOfflineRequestsAreToldApart() = runTest {
        val calls: List<suspend () -> Any?> = listOf(
            { backend.createTabInvite("t1", "secret", invite) },
            { backend.fetchTabInvite("t1", "secret") },
            { backend.joinTab("t1", "sam", emptyMap()) },
            { backend.removeTabReader("t1", "sam") },
            { backend.hasLiveTabInvites("t1", 1000) },
            { backend.cancelTabInvites("t1", 1000) },
            { backend.cancelTabInvitesBy("t1", "sam") },
            { backend.fetchTabAccess("t1") },
            { backend.fetchTabAccess("t1", "sam") },
            { backend.shareTabVia("t1", "p1") },
            { playlists.createInvite("p1", "secret", invite) },
            { playlists.readInvite("p1", "secret") },
            { playlists.join("p1", "sam", emptyMap()) },
            { playlists.removeMember("p1", "sam") },
            { playlists.hasLiveInvites("p1", 1000) },
            { playlists.cancelLiveInvites("p1", 1000) },
            { playlists.readAccess("p1") },
            { playlists.readAccess("p1", "sam") },
        )

        failEverythingWith(FirebaseBridgeException.PERMISSION_DENIED)
        for (call in calls) assertFailsWith<AccessDeniedException> { call() }
        failEverythingWith(FirebaseBridgeException.UNAVAILABLE)
        for (call in calls) assertFailsWith<TabsBackend.NoInternetException> { call() }
    }

    /** Makes every read, query and write fail with [code] */
    private fun failEverythingWith(code: String) {
        val error = FirebaseBridgeError(code, "failed")
        firestore.documentError = error
        firestore.queryError = error
        firestore.writeError = error
        firestore.changeError = error
    }
}
