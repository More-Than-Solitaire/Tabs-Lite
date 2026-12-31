package com.gbros.tabslite.data.proxy

import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.AccountsUnavailableException
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.OwnTabStatus
import com.gbros.tabslite.utilities.TabsBackend
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of the FOSS edition's backend ([ProxyTabsBackend], [ProxyRemotePlaylistStore]) against a mock HTTP engine */
class ProxyBackendTest {
    /** Each request's URL, in order */
    private val requests = mutableListOf<Url>()

    /** How the server answers a request: its status and JSON body */
    private var answer: (Url) -> Pair<HttpStatusCode, String> = { HttpStatusCode.NotFound to """{"error":"not found"}""" }

    /** Thrown instead of answering, if set */
    private var networkError: Exception? = null

    /** The answers' Content-Type */
    private var contentType = "application/json; charset=utf-8"

    /** An HTTP client whose requests [answer] answers, or [networkError] fails */
    private val client = HttpClient(
        MockEngine { request ->
            requests += request.url
            networkError?.let { throw it }
            val (status, body) = answer(request.url)
            respond(body, status, headersOf(HttpHeaders.ContentType, contentType))
        },
    ) {
        install(HttpTimeout)
    }
    /** The [TabsLiteApi] over [client] */
    private val api = TabsLiteApi(client)
    /** The [ProxyTabsBackend] under test */
    private val backend = ProxyTabsBackend(api)
    /** The [ProxyRemotePlaylistStore] under test */
    private val playlists = ProxyRemotePlaylistStore(api)

    /** A 200 OK answer with [body] */
    private fun ok(body: String) = HttpStatusCode.OK to body

    /** JSON of an approved Chords tab [id] of [songName] with [content] */
    private fun tabJson(id: String, content: String = "[ch]G[/ch] Amazing grace", songName: String = "Amazing Grace") =
        """{"id":"$id","song_id":"song1","song_name":"$songName","artist_name":"Traditional","type":"Chords","version":1,""" +
            """"rating":4.5,"votes":12,"date":1733900000000,"status":"approved","capo":2,"contributor":{"user_id":"0","username":""},""" +
            """"content":"$content"}"""

    /** Tab ID [number] as `t01`, `t02`, …, so IDs up to 99 sort in number order */
    private fun tabId(number: Int) = "t" + number.toString().padStart(2, '0')

    /** A `tabs` answer with [tabJson] for each of [ids] */
    private fun tabsJson(vararg ids: String) = """{"tabs":[${ids.joinToString(",") { tabJson(it) }}]}"""

    @Test
    fun tabsAreFetchedInSortedChunksOf15() = runTest {
        answer = { url -> ok(tabsJson(*url.parameters["ids"]!!.split(",").toTypedArray())) }
        val ids = (20 downTo 1).map { tabId(it) } + "t05"

        val tabs = backend.fetchTabs(ids)

        assertEquals(2, requests.size)
        requests.forEach { assertEquals("/api/v1/tabs", it.encodedPath) }
        assertEquals((1..15).joinToString(",") { tabId(it) }, requests[0].parameters["ids"])
        assertEquals((16..20).joinToString(",") { tabId(it) }, requests[1].parameters["ids"])
        assertEquals((1..20).map { tabId(it) }, tabs.map { it.tabId })
    }

    @Test
    fun fetchedTabsAreParsedLikeFirestoreDocuments() = runTest {
        answer = { ok(tabsJson("t1")) }

        val tab = backend.fetchTab("t1")

        assertEquals("https://tabslite.com/api/v1/tabs?ids=t1", requests.single().toString())
        assertEquals("Amazing Grace", tab.songName)
        assertEquals("Traditional", tab.artistName)
        assertEquals(4.5, tab.rating)
        assertEquals(12, tab.votes)
        assertEquals(2, tab.capo)
        assertEquals(1733900000000, tab.date)
        assertEquals("[ch]G[/ch] Amazing grace", tab.content)
    }

    @Test
    fun noReadableTabsIsNotFound() = runTest {
        answer = { ok("""{"tabs":[]}""") }

        assertFailsWith<NotFoundException> { backend.fetchTabs(listOf("private1")) }
    }

    @Test
    fun unreachableServerIsNoInternet() = runTest {
        networkError = IOException("Connection reset")

        val error = assertFailsWith<TabsBackend.NoInternetException> { backend.fetchTabs(listOf("t1")) }
        assertTrue(ErrorReports.isExpected(error))
    }

    @Test
    fun aBusyOrFailingServerIsRetriedLaterLikeNoInternet() = runTest {
        for (status in listOf(HttpStatusCode.TooManyRequests, HttpStatusCode.InternalServerError, HttpStatusCode.ServiceUnavailable)) {
            answer = { status to """{"error":"unavailable"}""" }

            val error = assertFailsWith<TabsBackend.NoInternetException> { backend.fetchTabs(listOf("t1")) }
            assertEquals(status.value, generateSequence<Throwable>(error) { it.cause }.filterIsInstance<TabsLiteApiException>().single().status)
        }
    }

    @Test
    fun aBadRequestIsItsOwnError() = runTest {
        answer = { HttpStatusCode.BadRequest to """{"error":"bad ids"}""" }

        assertEquals(400, assertFailsWith<TabsLiteApiException> { backend.fetchTabs(listOf("t1")) }.status)
    }

    @Test
    fun bugsAndBadResponsesAreNotMistakenForNoInternet() = runTest {
        networkError = IllegalStateException("a bug")
        assertFailsWith<IllegalStateException> { playlists.read("0123456789abcdef0123456789abcdef") }

        networkError = null
        answer = { ok("<html>not json</html>") }
        assertFailsWith<SerializationException> { playlists.read("0123456789abcdef0123456789abcdef") }
    }

    @Test
    fun aWebPageInsteadOfJsonIsAnApiError() = runTest {
        // what tabslite.com answers for /api/... when the API isn't deployed behind it: its web app
        contentType = "text/html; charset=utf-8"
        answer = { ok("<!doctype html><html lang=\"en\"><head></head></html>") }

        val tabsError = assertFailsWith<TabsLiteApiException> { backend.fetchTabs(listOf("t1")) }
        assertEquals(200, tabsError.status)
        assertEquals("tabslite.com answered HTTP 200 with text/html instead of JSON", tabsError.message)
        assertEquals(200, assertFailsWith<TabsLiteApiException> { playlists.read("0123456789abcdef0123456789abcdef") }.status)
    }

    @Test
    fun blankTabIdsAreNotRequested() = runTest {
        answer = { ok(tabsJson("t1")) }

        backend.fetchTabs(listOf("", "t1", " "))
        assertEquals("t1", requests.single().parameters["ids"])

        assertFailsWith<NotFoundException> { backend.fetchTabs(listOf(" ")) }
        assertEquals(1, requests.size)
    }

    @Test
    fun aSongsTabsLeaveOutThoseWithNoContent() = runTest {
        answer = { ok("""{"tabs":[${tabJson("t1")},${tabJson("t2", content = " ")}]}""") }

        val tabs = backend.fetchTabsBySongId("song1")

        assertEquals("/api/v1/songs/song1/tabs", requests.single().encodedPath)
        assertEquals(listOf("t1"), tabs.map { it.tabId })
    }

    @Test
    fun anErrorFetchingASongsTabsIsATabFetchException() = runTest {
        answer = { HttpStatusCode.BadRequest to """{"error":"bad id"}""" }

        val error = assertFailsWith<TabsBackend.TabFetchException> { backend.fetchTabsBySongId("song1") }
        assertEquals("Error fetching tabs for songId song1 from tabslite.com.", error.message)
        assertEquals(400, (error.cause as TabsLiteApiException).status)
    }

    @Test
    fun fetchingASongsTabsOfflineIsNoInternet() = runTest {
        networkError = IOException("Connection reset")

        assertFailsWith<TabsBackend.NoInternetException> { backend.fetchTabsBySongId("song1") }
    }

    @Test
    fun tabsBySongNameSendTheNameEncoded() = runTest {
        answer = { ok(tabsJson("t1")) }

        backend.fetchTabsBySongName("Rock & Roll #9 + more", allowPending = true)
        backend.fetchTabsBySongName("Amazing Grace")

        assertEquals("/api/v1/tabs-by-song-name", requests[0].encodedPath)
        assertEquals("Rock & Roll #9 + more", requests[0].parameters["name"])
        assertEquals("1", requests[0].parameters["pending"])
        assertEquals("Amazing Grace", requests[1].parameters["name"])
        assertEquals("0", requests[1].parameters["pending"])
    }

    @Test
    fun songDetailsAreRead() = runTest {
        answer = { ok("""{"song_id":"song1","song_name":"Amazing Grace","artist_name":"Traditional","artist_id":"a1","song_genre":"Gospel","total_votes":3,"versions_count":2,"status":"approved","created_by":"0"}""") }

        val song = backend.fetchSongDetails("song1")

        assertEquals("/api/v1/songs/song1", requests.single().encodedPath)
        assertEquals(
            SongRequestType(
                song_id = "song1",
                song_name = "Amazing Grace",
                artist_name = "Traditional",
                artist_id = "a1",
                song_genre = "Gospel",
                total_votes = 3,
                versions_count = 2,
                status = "approved",
                created_by = "0",
            ),
            song,
        )
    }

    @Test
    fun aMissingSongIsNull() = runTest {
        assertNull(backend.fetchSongDetails("nope"))
        assertNull(backend.fetchSongDetails(" "))
        assertEquals(1, requests.size)
    }

    @Test
    fun chordsAreRequestedForTheInstrumentAndTuningEncoded() = runTest {
        answer = { ok("""{"chords":[{"chord":"Am","variations":[]},{"chord":"C#m7/G","variations":[]}]}""") }
        val openD = ChordTuning.find(Instrument.Guitar, "D A D F# A D")!!

        val chords = backend.fetchChordVariations(listOf("C#m7/G", "Am", "Am", "Xyz"), openD)

        val url = requests.single()
        assertEquals("/api/v1/chords/guitar/D%20A%20D%20F%23%20A%20D", url.encodedPath)
        assertEquals("Am,C#m7/G,Xyz", url.parameters["names"])
        // none has shapes, whether or not it has a document
        assertEquals(listOf("Am", "C#m7/G", "Xyz").associateWith { emptyList() }, chords)
    }

    @Test
    fun chordShapesAreParsed() = runTest {
        answer = {
            ok(
                """{"chords":[{"chord":"G","variations":[{"id":"g1","listCapos":[],"noteIndex":0,"notes":[],""" +
                    """"frets":[3,2,0,0,0,3],"fingers":[2,1,0,0,0,3],"fret":0}]}]}""",
            )
        }

        val chords = backend.fetchChordVariations(listOf("G"), ChordTuning.standard(Instrument.Guitar)!!)

        val shape = chords.getValue("G").single()
        assertEquals("G", shape.chordId)
        assertEquals("g1", shape.varId)
    }

    @Test
    fun anInstrumentNameWithASpaceIsOnePathSegment() = runTest {
        answer = { ok("""{"chords":[]}""") }

        backend.fetchChordVariations(listOf("Am"), ChordTuning.standard(Instrument.SevenStringGuitar)!!)

        assertEquals("/api/v1/chords/7-string%20guitar/B%20E%20A%20D%20G%20B%20E", requests.single().encodedPath)
    }

    @Test
    fun chordsAreRequestedInChunksOf30() = runTest {
        answer = { ok("""{"chords":[]}""") }

        backend.fetchChordVariations((1..31).map { "C$it" }, ChordTuning.standard(Instrument.Guitar)!!)

        assertEquals(listOf(30, 1), requests.map { it.parameters["names"]!!.split(",").size })
    }

    @Test
    fun pianoChordsAreNeverRequested() = runTest {
        val chords = backend.fetchChordVariations(listOf("Am"), ChordTuning(Instrument.Piano, "", isPlus = false))

        assertTrue(chords.isEmpty())
        assertTrue(requests.isEmpty())
    }

    @Test
    fun chordNamesTheServerCantBeAskedForAreNotFoundWithoutARequest() = runTest {
        answer = { ok("""{"chords":[{"chord":"Am","variations":[]}]}""") }
        val standard = ChordTuning.standard(Instrument.Guitar)!!

        val chords = backend.fetchChordVariations(listOf("Am", "", " ", " G", "C ", "A,B"), standard)

        assertEquals("Am", requests.single().parameters["names"])
        assertEquals(listOf("Am", "", " ", " G", "C ", "A,B").associateWith { emptyList() }, chords)

        backend.fetchChordVariations(listOf(" "), standard)
        assertEquals(1, requests.size)
    }

    @Test
    fun chordsThatCouldntBeFetchedAreLeftOut() = runTest {
        networkError = IOException("offline")

        assertTrue(backend.fetchChordVariations(listOf("Am"), ChordTuning.standard(Instrument.Guitar)!!).isEmpty())
    }

    @Test
    fun theUsersOwnDataIsAlwaysEmpty() = runTest {
        assertNull(backend.fetchMyRating("t1"))
        assertNull(backend.fetchMyNote("t1"))
        assertNull(backend.fetchMyTabEdit("t1"))
        assertTrue(requests.isEmpty())
    }

    @Test
    fun anythingNeedingAnAccountThrows() = runTest {
        val invite = SharingRules.Invite(by = "u1", expiresAtMs = 0)
        val calls: List<suspend () -> Any?> = listOf(
            { backend.createSong(SongRequestType()) },
            { backend.fetchArtistId("Traditional") },
            { backend.createArtist("Traditional") },
            { backend.updateOwnTab(TabEditRequestType(tab_id = "t1")) },
            { backend.setOwnTabStatus("t1", OwnTabStatus.Pending) },
            { backend.claimTabs(listOf("t1")) },
            { backend.fetchTabAsAdmin("t1") },
            { backend.fetchHiddenTabsBySongId("s1") },
            { backend.rateTab("t1", 5) },
            { backend.saveMyNote("t1", "Capo 2") },
            { backend.mergeNote("u1", "t1") { "Capo 2" } },
            { backend.submitTabEdit(TabEditRequestType(tab_id = "t1")) },
            { backend.sharing.createTabInvite("t1", "secret", invite) },
            { backend.sharing.fetchTabInvite("t1", "secret") },
            { backend.sharing.joinTab("t1", "u1", emptyMap()) },
            { backend.sharing.removeTabReader("t1", "u1") },
            { backend.sharing.hasLiveTabInvites("t1", 0) },
            { backend.sharing.cancelTabInvites("t1", 0) },
            { backend.sharing.cancelTabInvitesBy("t1", "u1") },
            { backend.sharing.fetchTabAccess("t1") },
            { backend.sharing.fetchTabAccess("t1", "u1") },
            { backend.sharing.shareTabVia("t1", "p1") },
            { playlists.getOrCreateFavoritesId("u1") { "new" } },
            { playlists.mergeIfUnchanged("p1", emptyMap()) { true } },
            { playlists.mergeAndWait("p1", emptyMap()) },
            { playlists.update("p1", "title", "Hymns") },
            { playlists.readInvite("p1", "secret") },
            { playlists.createInvite("p1", "secret", invite) },
            { playlists.join("p1", "u1", emptyMap()) },
            { playlists.removeMember("p1", "u1") },
            { playlists.readAccess("p1") },
            { playlists.readAccess("p1", "u1") },
        )
        calls.forEach { call ->
            val error = assertFailsWith<AccountsUnavailableException> { call() }
            assertTrue(ErrorReports.isExpected(error))
        }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun aLinkSharedPlaylistIsRead() = runTest {
        val id = "0123456789abcdef0123456789abcdef"
        answer = {
            ok(
                """{"title":"Hymns","description":"","visibility":"link","updatedAt":1733900000000,""" +
                    """"entries":[{"tabId":"t1","transpose":-2,"songName":"Amazing Grace","artistName":"Traditional"}]}""",
            )
        }

        val fields = playlists.read(id)!!

        assertEquals("/api/v1/playlists/$id", requests.single().encodedPath)
        assertEquals("Hymns", fields["title"])
        assertEquals(1733900000000, fields["updatedAt"])
        val entry = (fields["entries"] as List<*>).single() as Map<*, *>
        assertEquals(-2L, entry["transpose"])
    }

    @Test
    fun aPlaylistThatIsntSharedIsNull() = runTest {
        assertNull(playlists.read("0123456789abcdef0123456789abcdef"))
    }

    @Test
    fun aPlaylistReadOfflineIsNoInternet() = runTest {
        networkError = IOException("offline")

        assertFailsWith<TabsBackend.NoInternetException> { playlists.read("0123456789abcdef0123456789abcdef") }
    }

    @Test
    fun nobodyOwnsAnyPlaylists() = runTest {
        val snapshot = playlists.observeOwned("u1").first()

        assertTrue(snapshot.documents.isEmpty())
        assertEquals(false, snapshot.isFromCache)
        assertEquals(false, playlists.existsOnServer("p1"))
        assertTrue(requests.isEmpty())
    }
}
