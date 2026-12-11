package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.OwnTabStatus
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The iOS backend sends the queries and writes the Android app's `BackendConnection` does
 */
class BridgedTabsBackendTest {
    private val firestore = FakeFirestoreBridge()
    private val functions = object : FunctionsBridge {
        val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()

        override fun call(name: String, data: Map<String, Any?>?, callback: FunctionsCallback) {
            calls += name to data
            callback.onResult(mapOf("rating" to 4.5, "votes" to 2L, "stars" to 5L))
        }
    }
    private var uid: String? = null
    private val backend = BridgedTabsBackend(firestore, functions) { uid }

    private fun tabFields(id: String, status: String = "approved") = mapOf(
        "id" to id,
        "song_id" to "song",
        "song_name" to "Amazing Grace",
        "artist_name" to "Traditional",
        "type" to "Chords",
        "version" to 1L,
        "rating" to 4.0,
        "status" to status,
        "contributor" to mapOf("user_id" to "0", "username" to ""),
        "content" to "[ch]G[/ch] Amazing grace",
    )

    @AfterTest
    fun stopReporting() {
        ErrorReports.reporter = ErrorReporter.None
    }

    @Test
    fun chordsWithNoShapesAreReportedWithTheTabTheyreOn() = runTest {
        val warnings = mutableListOf<Map<String, String>>()
        ErrorReports.reporter = object : ErrorReporter {
            override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) = Unit

            override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) {
                warnings += tags
            }
        }
        val standard = ChordTuning.standard(Instrument.Guitar)!!
        val shapes = mapOf("chord" to "G", "variations" to listOf<Any>())
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("G", shapes)), isFromCache = false) }

        backend.fetchChordVariations(listOf("G", "Gadd9/F#"), standard, tabId = "t1")

        assertEquals(
            listOf(mapOf("instrument" to "guitar", "tuning" to "E A D G B E", "tab_id" to "t1", "chord" to "Gadd9/F#")),
            warnings,
        )
    }

    @Test
    fun signedOutTabFetchAsksTheServerForPublicTabs() = runTest {
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("t1", tabFields("t1"))), isFromCache = false) }

        val tabs = backend.fetchTabs(listOf("t1"))

        assertEquals(listOf("t1"), tabs.map { it.tabId })
        assertEquals("Amazing Grace", tabs.single().songName)
        val (query, serverOnly) = firestore.queries.single()
        assertTrue(serverOnly)
        assertEquals(
            FirestoreQuery(
                "tabs",
                FirestoreFilter.And(listOf(FirestoreFilter.InArray("status", listOf("approved", "pending")), FirestoreFilter.InArray("id", listOf("t1")))),
            ),
            query,
        )
    }

    @Test
    fun signedInTabFetchAlsoAsksForPrivateTabsTheUserCanRead() = runTest {
        uid = "u1"
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("t1", tabFields("t1", status = "private"))), isFromCache = false) }

        backend.fetchTabs(listOf("t1"))

        val filter = firestore.queries.first().first.filter as FirestoreFilter.And
        assertEquals(FirestoreFilter.InArray("id", listOf("t1")), filter.filters[0])
        val either = filter.filters[1] as FirestoreFilter.Or
        assertEquals(
            FirestoreFilter.And(listOf(FirestoreFilter.EqualTo("status", "private"), FirestoreFilter.ArrayContains("readers", "u1"))),
            either.filters[1],
        )
    }

    @Test
    fun offlineTabFetchIsNoInternet() = runTest {
        firestore.queryError = FirebaseBridgeError(FirebaseBridgeException.UNAVAILABLE, "offline")

        assertFailsWith<TabsBackend.NoInternetException> { backend.fetchTabs(listOf("t1")) }
    }

    @Test
    fun missingTabIsNotFound() = runTest {
        firestore.queryResult = { FirestoreQuerySnapshot(emptyList(), isFromCache = false) }

        assertFailsWith<NotFoundException> { backend.fetchTabs(listOf("t1")) }
    }

    @Test
    fun notesAreSavedUnderTheSignedInUser() = runTest {
        uid = "u1"

        backend.saveMyNote("t1", "Capo 2")
        backend.saveMyNote("t1", " ")

        assertEquals("notes/u1/tabs/t1", firestore.sets.single().first)
        assertEquals(FirestoreFieldValue.ServerTimestamp, firestore.sets.single().second["updatedAt"])
        assertEquals(listOf("notes/u1/tabs/t1"), firestore.deletes)
    }

    @Test
    fun makingOwnTabPrivateAddsTheAuthorAsReader() = runTest {
        uid = "u1"

        backend.setOwnTabStatus("t1", OwnTabStatus.Private)

        val (path, fields) = firestore.updates.single()
        assertEquals("tabs/t1", path)
        assertEquals("private", fields["status"])
        assertEquals(FirestoreFieldValue.ArrayUnion(listOf("u1")), fields["readers"])
    }

    @Test
    fun suggestedFixIsReadBack() = runTest {
        uid = "u1"
        firestore.documents["tabs/t1/edits/u1"] = mapOf("content" to "new", "capo" to 2L, "summary" to "fixed")

        val edit = backend.fetchMyTabEdit("t1")

        assertEquals(TabEditRequestType(tab_id = "t1", content = "new", capo = 2, summary = "fixed"), edit)
    }

    @Test
    fun joiningATabWritesTheAccessAndTheReaderTogether() = runTest {
        backend.joinTab("t1", "u2", mapOf("name" to "Sam"))

        val (access, readers) = firestore.batches.single()
        assertEquals("tabs/t1/access/u2", (access as FirestoreWrite.Set).path)
        assertEquals(FirestoreFieldValue.ServerTimestamp, access.fields["joinedAt"])
        assertEquals(FirestoreWrite.Update("tabs/t1", mapOf("readers" to FirestoreFieldValue.ArrayUnion(listOf("u2")))), readers)
    }

    @Test
    fun refusedInviteIsAccessDenied() = runTest {
        firestore.documentError = FirebaseBridgeError(FirebaseBridgeException.PERMISSION_DENIED, "no")

        assertFailsWith<AccessDeniedException> { backend.fetchTabInvite("t1", "secret") }
    }

    @Test
    fun ratingGoesThroughTheRateTabFunction() = runTest {
        val result = backend.rateTab("t1", 5)

        assertEquals("rateTab" to mapOf<String, Any?>("tabId" to "t1", "stars" to 5), functions.calls.single())
        assertEquals(4.5, result.rating)
        assertEquals(2, result.votes)
    }
}

/**
 * Answers right away from [documents], [queryResult] and [queryError], and records what was asked
 */
private class FakeFirestoreBridge : FirestoreBridge {
    val documents = mutableMapOf<String, Map<String, Any?>>()
    var queryResult: (FirestoreQuery) -> FirestoreQuerySnapshot = { FirestoreQuerySnapshot(emptyList(), isFromCache = false) }
    var queryError: FirebaseBridgeError? = null
    val queries = mutableListOf<Pair<FirestoreQuery, Boolean>>()
    val sets = mutableListOf<Pair<String, Map<String, Any?>>>()
    val updates = mutableListOf<Pair<String, Map<String, Any?>>>()
    val deletes = mutableListOf<String>()
    private var nextId = 0

    override fun autoId(collectionPath: String): String = "id${nextId++}"

    var documentError: FirebaseBridgeError? = null

    override fun getDocument(path: String, serverOnly: Boolean, callback: FirestoreDocumentCallback) =
        documentError?.let { callback.onError(it) } ?: callback.onDocument(documents[path]?.let { FirestoreDocument(path.substringAfterLast('/'), it) })

    override fun getQuery(query: FirestoreQuery, serverOnly: Boolean, callback: FirestoreQueryCallback) {
        queries += query to serverOnly
        queryError?.let { return callback.onError(it) }
        callback.onSnapshot(queryResult(query))
    }

    override fun setDocument(path: String, fields: Map<String, Any?>, merge: Boolean, callback: FirestoreWriteCallback) {
        sets += path to fields
        callback.onDone()
    }

    override fun updateDocument(path: String, fields: Map<String, Any?>, callback: FirestoreWriteCallback) {
        updates += path to fields
        callback.onDone()
    }

    override fun deleteDocument(path: String, callback: FirestoreWriteCallback) {
        deletes += path
        callback.onDone()
    }

    val batches = mutableListOf<List<FirestoreWrite>>()

    override fun commitBatch(writes: List<FirestoreWrite>, callback: FirestoreWriteCallback) {
        batches += writes
        callback.onDone()
    }

    override fun listenDocument(path: String, callback: FirestoreDocumentCallback): FirestoreListener = throw UnsupportedOperationException()

    override fun listenQuery(query: FirestoreQuery, includeMetadataChanges: Boolean, callback: FirestoreQueryCallback): FirestoreListener = throw UnsupportedOperationException()

    override fun runTransaction(path: String, update: FirestoreTransactionUpdate, callback: FirestoreTransactionCallback) = throw UnsupportedOperationException()
}
