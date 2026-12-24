package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.ReviewResponse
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests of [BridgedTabsBackend] over fake Firestore and functions bridges */
class BridgedTabsBackendTest {
    /** The fake Firestore under [backend] */
    private val firestore = FakeFirestoreBridge()
    /** A functions bridge that records each call's name and data and answers every call with [functionsResult] */
    private val functions = object : FunctionsBridge {
        val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()

        override fun call(name: String, data: Map<String, Any?>?, callback: FunctionsCallback) {
            calls += name to data
            callback.onResult(functionsResult)
        }
    }
    /** What every call to [functions] answers: a rating */
    private var functionsResult: Map<String, Any?> = mapOf("rating" to 4.5, "votes" to 2L, "stars" to 5L)
    /** The signed-in user's ID [backend] sees, null when signed out */
    private var uid: String? = null
    /** The [BridgedTabsBackend] under test */
    private val backend = BridgedTabsBackend(firestore, functions) { uid }

    /** The fields of a Chords tab document [id] for Amazing Grace, with [status] */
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

    /** Sets [ErrorReports.reporter] back to [ErrorReporter.None] after each test */
    @AfterTest
    fun stopReporting() {
        ErrorReports.reporter = ErrorReporter.None
    }

    @Test
    fun chordsWithNoShapesAreEmpty() = runTest {
        val standard = ChordTuning.standard(Instrument.Guitar)!!
        val shapes = mapOf("chord" to "G", "variations" to listOf<Any>())
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("G", shapes)), isFromCache = false) }

        val chords = backend.fetchChordVariations(listOf("G", "Gadd9/F#"), standard, tabId = "t1")

        // one has a document with no shapes, the other no document
        assertEquals(mapOf("G" to emptyList(), "Gadd9/F#" to emptyList()), chords)
    }

    @Test
    fun chordsAreAskedForByNameFromTheServerOnly() = runTest {
        // offline, Firestore's cache would answer that there are no such chords
        firestore.queryResult = { FirestoreQuerySnapshot(emptyList(), isFromCache = false) }

        backend.fetchChordVariations(listOf("G", "C#7"), ChordTuning.standard(Instrument.Guitar)!!)

        assertEquals(
            listOf(FirestoreQuery("chordVariations/guitar/E A D G B E", FirestoreFilter.InArray("chord", listOf("G", "C#7")), limit = 2) to true),
            firestore.queries,
        )
    }

    @Test
    fun chordsThatCouldntBeFetchedAreLeftOut() = runTest {
        firestore.queryError = FirebaseBridgeError(FirebaseBridgeException.UNAVAILABLE, "offline")

        assertTrue(backend.fetchChordVariations(listOf("G"), ChordTuning.standard(Instrument.Guitar)!!).isEmpty())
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
                limit = 1,
            ),
            query,
        )
    }

    @Test
    fun anUnreadableTabDoesntFailTheOthers() = runTest {
        val broken = FirestoreDocument("t2", tabFields("t2") + ("capo" to "second"))
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("t1", tabFields("t1")), broken), isFromCache = false) }
        assertEquals(listOf("t1"), backend.fetchTabs(listOf("t1", "t2")).map { it.tabId })

        firestore.queryResult = { FirestoreQuerySnapshot(listOf(broken), isFromCache = false) }
        assertFailsWith<TabsBackend.TabFetchException> { backend.fetchTabs(listOf("t2")) }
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

    /** Answers only the query for everyone's private and taken-down tabs, with a private tab `t1` */
    private fun onlyAdminsFindTheTab() {
        firestore.queryResult = { query ->
            val asksAsAdmin = FirestoreFilter.InArray("status", listOf("private", "takedown")) in (query.filter as FirestoreFilter.And).filters
            FirestoreQuerySnapshot(if (asksAsAdmin) listOf(FirestoreDocument("t1", tabFields("t1", status = "private"))) else emptyList(), isFromCache = false)
        }
    }

    @Test
    fun adminsCanFetchEveryonesPrivateAndTakenDownTabs() = runTest {
        uid = "boss"
        onlyAdminsFindTheTab()

        assertEquals("t1", backend.fetchTabAsAdmin("t1").tabId)
        assertEquals(1, firestore.queries.last().first.limit)
    }

    @Test
    fun adminsCanListASongsPrivateAndTakenDownTabs() = runTest {
        uid = "boss"
        onlyAdminsFindTheTab()

        assertEquals(listOf("t1"), backend.fetchHiddenTabsBySongId("s1").map { it.tabId })
        val query = firestore.queries.last().first
        assertTrue(FirestoreFilter.EqualTo("song_id", "s1") in (query.filter as FirestoreFilter.And).filters)
        assertTrue((query.limit ?: 0) > 0)

        // no longer an admin
        firestore.queryError = FirebaseBridgeError(FirebaseBridgeException.PERMISSION_DENIED, "refused")
        assertEquals(emptyList(), backend.fetchHiddenTabsBySongId("s1"))
    }

    @Test
    fun othersPrivateTabsAreOnlyFetchedWhenAskedForAsAnAdmin() = runTest {
        onlyAdminsFindTheTab()
        for (account in listOf(null, "boss")) {
            uid = account
            assertFailsWith<NotFoundException> { backend.fetchTabs(listOf("t1")) }
        }
    }

    @Test
    fun aTabRefusedToAnAdminNoLongerIsNotFound() = runTest {
        uid = "boss"
        firestore.queryError = FirebaseBridgeError(FirebaseBridgeException.PERMISSION_DENIED, "refused")
        assertFailsWith<NotFoundException> { backend.fetchTabAsAdmin("t1") }

        firestore.queryError = FirebaseBridgeError(FirebaseBridgeException.UNAVAILABLE, "offline")
        assertFailsWith<TabsBackend.NoInternetException> { backend.fetchTabAsAdmin("t1") }
    }

    @Test
    fun offlineTabFetchIsNoInternet() = runTest {
        firestore.queryError = FirebaseBridgeError(FirebaseBridgeException.UNAVAILABLE, "offline")

        assertFailsWith<TabsBackend.NoInternetException> { backend.fetchTabs(listOf("t1")) }
    }

    @Test
    fun aSongsTabsComeFromTheServerOnlySoOfflineIsNoInternet() = runTest {
        // offline, Firestore's cache would answer with only the versions opened before, or none
        firestore.queryResult = { FirestoreQuerySnapshot(emptyList(), isFromCache = false) }
        backend.fetchTabsBySongId("s1")
        backend.fetchTabsBySongName("Amazing Grace", allowPending = false)
        assertTrue(firestore.queries.all { (_, serverOnly) -> serverOnly })

        firestore.queryError = FirebaseBridgeError(FirebaseBridgeException.UNAVAILABLE, "offline")
        assertFailsWith<TabsBackend.NoInternetException> { backend.fetchTabsBySongId("s1") }
        firestore.queryError = FirebaseBridgeError("INTERNAL", "broken")
        assertFailsWith<TabsBackend.TabFetchException> { backend.fetchTabsBySongId("s1") }
    }

    @Test
    fun offlineNothingIsAddedForAnArtistSongOrTabThatCantBeLookedUp() = runTest {
        uid = "u1"
        val offline = FirebaseBridgeError(FirebaseBridgeException.UNAVAILABLE, "offline")
        firestore.queryError = offline
        firestore.documentError = offline
        val song = SongRequestType(song_name = "Wonderwall", artist_name = "Oasis", artist_id = "a1", song_genre = "rock")

        assertFailsWith<TabsBackend.NoInternetException> { backend.fetchArtistId("Oasis") }
        assertFailsWith<TabsBackend.NoInternetException> { backend.createSong(song) }
        assertFailsWith<TabsBackend.NoInternetException> { backend.createTab(TabRequestType(song_id = "s1", content = "G"), isPrivate = true) }

        // from the server: Firestore's cache would answer offline that there's no such artist or song
        assertEquals(listOf(true, true), firestore.queries.map { it.second })
        assertEquals(listOf("songs/s1" to true), firestore.reads)
        assertTrue(firestore.sets.isEmpty())
    }

    @Test
    fun tabsOfASongWithoutAGenreCanStillBeAddedAndChanged() = runTest {
        uid = "u1"
        // songs from before new ones needed a genre
        firestore.documents["songs/s1"] = mapOf("artist_id" to "a1", "artist_name" to "Oasis", "song_genre" to "", "song_name" to "Wonderwall")

        val created = backend.createTab(TabRequestType(song_id = "s1", content = "first"), isPrivate = false)
        // the rules want the song's own genre
        assertEquals("", firestore.sets.single().second["song_genre"])

        backend.updateOwnTab(TabEditRequestType(tab_id = created.tabId, content = "second"))
        assertEquals("second", firestore.updates.single().second["content"])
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

        val (update, delete) = firestore.batches.single()
        update as FirestoreWrite.Update
        assertEquals("tabs/t1", update.path)
        assertEquals("private", update.fields["status"])
        assertEquals(FirestoreFieldValue.ArrayUnion(listOf("u1")), update.fields["readers"])
        assertEquals(FirestoreWrite.Delete("tabs/t1/responses/author"), delete)
    }

    @Test
    fun submittingADeclinedTabAgainChangesItAndForgetsTheAnswerTogether() = runTest {
        uid = "u1"

        backend.updateOwnTab(TabEditRequestType(tab_id = "t1", content = "better"), resubmit = true)

        val (update, delete) = firestore.batches.single()
        update as FirestoreWrite.Update
        assertEquals("tabs/t1", update.path)
        assertEquals("pending", update.fields["status"])
        assertEquals("better", update.fields["content"])
        assertEquals(FirestoreWrite.Delete("tabs/t1/responses/author"), delete)
    }

    @Test
    fun changingATabThatWaitsForReviewForgetsThatItTakesLonger() = runTest {
        uid = "u1"

        backend.updateOwnTab(TabEditRequestType(tab_id = "t1", content = "better"), forgetAnswer = true)

        val (update, delete) = firestore.batches.single()
        assertFalse("status" in (update as FirestoreWrite.Update).fields)
        assertEquals(FirestoreWrite.Delete("tabs/t1/responses/author"), delete)
    }

    @Test
    fun suggestingAFixForgetsTheAnswerToAnEarlierOne() = runTest {
        uid = "u1"

        backend.submitTabEdit(TabEditRequestType(tab_id = "t1", content = "better"))

        val (set, delete) = firestore.batches.single()
        set as FirestoreWrite.Set
        assertEquals("tabs/t1/edits/u1", set.path)
        assertEquals("pending", set.fields["status"])
        assertFalse(set.merge)
        assertEquals(FirestoreWrite.Delete("tabs/t1/responses/u1"), delete)
    }

    @Test
    fun reviewResponsesAreReadWithADeclinedFix() = runTest {
        assertEquals(emptyList(), backend.fetchReviewResponses())
        assertEquals(emptyList(), firestore.queries)

        uid = "u1"
        val declined = mapOf(
            "tab_id" to "t1", "kind" to "fix", "decision" to "reject", "reason" to "Say why.", "reviewed_at" to 5L, "read" to true,
            "song_name" to "Wonderwall", "artist_name" to "Oasis", "fix" to mapOf("content" to "better", "capo" to 2L, "summary" to "typo"),
        )
        val approved = mapOf("tab_id" to "t2", "kind" to "tab", "decision" to "approve", "reason" to "", "reviewed_at" to 6L, "read" to false)
        val escalated = mapOf("tab_id" to "t3", "kind" to "fix", "decision" to "escalate", "reason" to "", "reviewed_at" to 7L, "read" to true)
        val documents = listOf(FirestoreDocument("u1", declined), FirestoreDocument("author", approved), FirestoreDocument("u1", escalated))
        firestore.queryResult = { FirestoreQuerySnapshot(documents, isFromCache = false) }

        val (fix, tab, waiting) = backend.fetchReviewResponses()

        assertEquals(
            ReviewResponse(
                tabId = "t1", accountUid = "u1", isFix = true, isApproved = false, reason = "Say why.", reviewedAt = 5, isRead = true,
                songName = "Wonderwall", artistName = "Oasis", fix = TabEditRequestType(tab_id = "t1", content = "better", capo = 2, summary = "typo"),
            ),
            fix,
        )
        assertEquals(ReviewResponse(tabId = "t2", accountUid = "u1", isFix = false, isApproved = true, reviewedAt = 6), tab)
        assertEquals(ReviewResponse(tabId = "t3", accountUid = "u1", isFix = true, isApproved = false, isEscalated = true, reviewedAt = 7, isRead = true), waiting)
        assertEquals(FirestoreQuery("responses", FirestoreFilter.EqualTo("uid", "u1"), limit = 50, isCollectionGroup = true) to true, firestore.queries.single())
    }

    @Test
    fun anAuthorsTabAndOwnFixShowOnlyTheLatestAnswer() = runTest {
        uid = "u1"
        val aboutTab = mapOf("tab_id" to "t1", "kind" to "tab", "decision" to "approve", "reviewed_at" to 5L)
        val aboutFix = mapOf("tab_id" to "t1", "kind" to "fix", "decision" to "reject", "reviewed_at" to 6L)
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("author", aboutTab), FirestoreDocument("u1", aboutFix)), isFromCache = false) }

        assertTrue(backend.fetchReviewResponses().single().isFix)

        backend.deleteReviewResponse("t1", isFix = true)
        backend.deleteReviewResponse("t1", isFix = false)
        assertEquals(listOf("tabs/t1/responses/u1", "tabs/t1/responses/author"), firestore.deletes)
    }

    @Test
    fun aTabSentAgainUpdatesTheOneThatArrived() = runTest {
        uid = "u1"
        firestore.documents["songs/s1"] = mapOf("artist_id" to "a1", "artist_name" to "Oasis", "song_genre" to "Rock", "song_name" to "Wonderwall")
        firestore.writeError = FirebaseBridgeError(FirebaseBridgeException.PERMISSION_DENIED, "refused")

        val refused = TabRequestType(song_id = "s1", content = "first")
        assertFailsWith<FirebaseBridgeException> { backend.createTab(refused, isPrivate = true) }
        assertEquals(emptyList(), firestore.updates)

        // refused when it's sent again: the rules don't create a tab twice, so it had arrived
        val created = backend.createTab(TabRequestType(id = refused.id, song_id = "s1", content = "second", type = "Tabs", instrument = "bass"), isPrivate = true)
        assertEquals(refused.id, created.tabId)
        val (path, fields) = firestore.updates.single()
        assertEquals("tabs/${refused.id}", path)
        assertEquals("second", fields["content"])
        assertEquals("Tabs", fields["type"])
        assertEquals("bass", fields["instrument"])

        // guitar tabs have no instrument
        backend.createTab(TabRequestType(id = refused.id, song_id = "s1", content = "third"), isPrivate = true)
        assertEquals(FirestoreFieldValue.Delete, firestore.updates.last().second["instrument"])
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
    fun claimingTabsGoesThroughTheClaimTabsFunction() = runTest {
        functionsResult = mapOf("claimed" to listOf("t1"))

        assertEquals(listOf("t1"), backend.claimTabs(listOf("t1", "t2")))
        assertEquals("claimTabs" to mapOf<String, Any?>("tabIds" to listOf("t1", "t2")), functions.calls.single())
    }

    @Test
    fun ratingGoesThroughTheRateTabFunction() = runTest {
        val result = backend.rateTab("t1", 5)

        assertEquals("rateTab" to mapOf<String, Any?>("tabId" to "t1", "stars" to 5), functions.calls.single())
        assertEquals(4.5, result.rating)
        assertEquals(2, result.votes)
        // a server older than the review prompt doesn't answer askForReview
        assertFalse(result.askForReview)
    }

    @Test
    fun publishingGoesThroughThePublishSubmissionFunction() = runTest {
        uid = "u1"
        functionsResult = mapOf("published" to true)
        assertTrue(backend.publishSubmission("t1", isFix = true))
        assertEquals("publishSubmission" to mapOf<String, Any?>("kind" to "fix", "tabId" to "t1"), functions.calls.single())

        // a fix to a tab that's waiting for review itself
        functionsResult = mapOf("published" to false)
        assertFalse(backend.publishSubmission("t1", isFix = true))
    }

    @Test
    fun ratingSaysWhenTheAppCanAskForAReviewAndPassesOnTheAnswer() = runTest {
        functionsResult = functionsResult + ("askForReview" to true)

        val result = backend.rateTab("t1", 5, canAskForReview = true)

        assertEquals(mapOf<String, Any?>("tabId" to "t1", "stars" to 5, "canAskForReview" to true), functions.calls.single().second)
        assertTrue(result.askForReview)
    }

    @Test
    fun tabQueriesAreLimitedToTheIdsAskedFor() = runTest {
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("t1", tabFields("t1"))), isFromCache = false) }
        backend.fetchTabs(listOf("t1", "t2", "t3"))

        // signed in: the combined query, then (once it's refused) the public and private ones apart,
        // and the user's own taken-down tabs
        uid = "u1"
        backend.fetchTabs(listOf("t1", "t2", "t3"))
        var refuseCombined = true
        firestore.queryResult = { query ->
            if (refuseCombined && (query.filter as? FirestoreFilter.And)?.filters?.any { it is FirestoreFilter.Or } == true) {
                refuseCombined = false
                throw FirebaseBridgeException(FirebaseBridgeException.PERMISSION_DENIED, "refused")
            }
            FirestoreQuerySnapshot(listOf(FirestoreDocument("t1", tabFields("t1"))), isFromCache = false)
        }
        backend.fetchTabs(listOf("t1", "t2", "t3"))

        assertTrue(firestore.queries.size >= 5, "${firestore.queries}")
        for ((query, _) in firestore.queries) {
            val ids = (query.filter as FirestoreFilter.And).filters.filterIsInstance<FirestoreFilter.InArray>().single { it.field == "id" }.values
            assertEquals(ids.size, query.limit, "$query")
        }
    }

    /** Whether [query]'s filter is an AND that includes an OR */
    private fun isCombinedQuery(query: FirestoreQuery) =
        (query.filter as? FirestoreFilter.And)?.filters?.any { it is FirestoreFilter.Or } == true

    @Test
    fun aPassingFailureOfTheCombinedQueryOnlyAffectsThatFetch() = runTest {
        uid = "u1"
        var failCombined = true
        firestore.queryResult = { query ->
            if (failCombined && isCombinedQuery(query)) {
                failCombined = false
                throw FirebaseBridgeException("DEADLINE_EXCEEDED", "timed out")
            }
            FirestoreQuerySnapshot(listOf(FirestoreDocument("t1", tabFields("t1"))), isFromCache = false)
        }
        val reported = mutableListOf<String>()
        ErrorReports.reporter = object : ErrorReporter {
            override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) { reported += error.toString() }
            override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) { reported += message }
        }

        assertEquals("t1", backend.fetchTabs(listOf("t1")).single().tabId)
        firestore.queries.clear()
        backend.fetchTabs(listOf("t1"))

        assertTrue(isCombinedQuery(firestore.queries.first().first), "the combined query is tried again: ${firestore.queries}")
        assertEquals(emptyList(), reported)
    }

    @Test
    fun aRefusedCombinedQueryIsntTriedAgain() = runTest {
        uid = "u1"
        firestore.queryResult = { query ->
            if (isCombinedQuery(query)) throw FirebaseBridgeException(FirebaseBridgeException.FAILED_PRECONDITION, "needs an index")
            FirestoreQuerySnapshot(listOf(FirestoreDocument("t1", tabFields("t1"))), isFromCache = false)
        }

        backend.fetchTabs(listOf("t1"))
        firestore.queries.clear()
        backend.fetchTabs(listOf("t1"))

        assertTrue(firestore.queries.none { isCombinedQuery(it.first) }, "${firestore.queries}")
    }

    @Test
    fun peopleWithAccessToATabAreReadUpToTheMostItCanHave() = runTest {
        uid = "u1"

        backend.fetchTabAccess("t1")

        assertEquals(FirestoreQuery("tabs/t1/access", FirestoreFilter.GreaterThan("joinedAt", FirestoreFieldValue.Timestamp(0)), limit = 50) to true, firestore.queries.single())
    }

    @Test
    fun deletingOwnTabDeletesItsInvitesAPageAtATime() = runTest {
        uid = "u1"
        val invitePages = ArrayDeque(listOf(100, 3))
        firestore.queryResult = { query ->
            val count = if (query.collectionPath.endsWith("/invites")) invitePages.removeFirstOrNull() ?: 0 else 2
            FirestoreQuerySnapshot((1..count).map { FirestoreDocument("d$it", emptyMap()) }, isFromCache = false)
        }

        backend.deleteOwnTab("t1")

        assertEquals(
            listOf(
                FirestoreQuery("tabs/t1/access", FirestoreFilter.GreaterThan("joinedAt", FirestoreFieldValue.Timestamp(0)), limit = 50),
                FirestoreQuery("tabs/t1/invites", FirestoreFilter.GreaterThan("expiresAt", FirestoreFieldValue.Timestamp(0)), limit = 100),
                FirestoreQuery("tabs/t1/invites", FirestoreFilter.GreaterThan("expiresAt", FirestoreFieldValue.Timestamp(0)), limit = 100),
            ),
            firestore.queries.map { it.first },
        )
        // the access records, 11 batches of invites (10 of 10, then 3), then the tab
        assertEquals(listOf(2) + List(10) { 10 } + listOf(3, 1), firestore.batches.map { it.size })
        assertEquals(listOf(FirestoreWrite.Delete("tabs/t1")), firestore.batches.last())
    }
}
