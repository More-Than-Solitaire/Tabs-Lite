package com.gbros.tabslite.data.proxy

import com.gbros.tabslite.data.filter.SearchScope
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.utilities.TabsBackend
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of search, suggestions, Popular and view counts from tabslite.com ([TabsLiteSearch], [TabViewBatch]) */
class TabsLiteSearchTest {
    /** A request the mock server got: its method, URL and body */
    private data class Request(val method: HttpMethod, val url: Url, val body: String?)

    /** Each request, in order */
    private val requests = mutableListOf<Request>()

    /** How the server answers a request: its status and JSON body */
    private var answer: (Url) -> Pair<HttpStatusCode, String> = { HttpStatusCode.OK to "{}" }

    /** Thrown instead of answering, if set */
    private var networkError: Exception? = null

    /** The [TabsLiteApi] over a mock engine that [answer] answers */
    private val api = TabsLiteApi(
        HttpClient(
            MockEngine { request ->
                requests += Request(request.method, request.url, (request.body as? TextContent)?.text)
                networkError?.let { throw it }
                val (status, body) = answer(request.url)
                respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ) { install(HttpTimeout) },
    )

    /** The search under test */
    private val search = TabsLiteSearch(api)

    /** JSON of one version, as the search API sends it */
    private fun versionJson(id: String, type: String = "Chords", instrument: String? = null, votes: Int = 0) =
        """{"id":"$id","type":"$type",""" + (instrument?.let { "\"instrument\":\"$it\"," } ?: "") +
            """"part":"","version":1,"votes":$votes,"rating":4.5,"difficulty":"intermediate","tonality_name":"G",""" +
            """"version_description":"Intro riff","verified":1,"date":1700000000,"status":"approved","tab_access_type":"public"}"""

    /** JSON of one song with [versions] */
    private fun songJson(id: String, name: String, vararg versions: String) =
        """{"song_id":"$id","song_name":"$name","artist_id":"a-$id","artist_name":"Artist $id","versions":[${versions.joinToString(",")}]}"""

    @Test
    fun searchResultsAreSongsInOrderWithTheirVersions() = runTest {
        answer = {
            HttpStatusCode.OK to """{"songs":[""" +
                songJson("s1", "Wonderwall", versionJson("7567-12345", votes = 9), versionJson("userTabAbc", "Tabs", "bass", votes = 2)) + "," +
                songJson("s2", "Wonder", versionJson("7567-777", "Chords", "ukulele")) +
                """],"hasMore":true,"fuzzy":false}"""
        }

        val page = search.search("wonder", artistId = null, page = 1, types = setOf(TabType.Chords))

        assertEquals(listOf("7567-12345", "userTabAbc", "7567-777"), page.getTabsInOrder().map { it.tabId })
        assertEquals(listOf("7567-12345", "7567-777"), page.getSongs().map { it.tabId })
        assertTrue(page.hasMore)
        assertFalse(page.fuzzy)
        val first = page.getTabsInOrder()[0]
        assertEquals("s1", first.songId)
        assertEquals("Wonderwall", first.songName)
        assertEquals("a-s1", first.artistId)
        assertEquals("Artist s1", first.artistName)
        assertEquals(2, first.versionsCount)
        assertEquals(9, first.votes)
        assertEquals(4.5, first.rating)
        assertEquals("intermediate", first.difficulty)
        assertEquals("G", first.tonalityName)
        assertEquals("Intro riff", first.versionDescription)
        assertTrue(first.isVerified)
        assertEquals(1700000000, first.date)
        assertEquals("", first.content)
        assertEquals(TabType.Bass, page.getTabsInOrder()[1].tabType)
        assertEquals(TabType.Ukulele, page.getTabsInOrder()[2].tabType)
        assertEquals(1, page.getTabsInOrder()[2].versionsCount)
    }

    @Test
    fun searchAsksForThePageKindsAndArtist() = runTest {
        answer = { HttpStatusCode.OK to """{"songs":[],"hasMore":false,"fuzzy":false}""" }

        search.search("guns & roses", artistId = "a 1", page = 2, types = setOf(TabType.Ukulele, TabType.Chords))
        search.search("", artistId = "0", page = 1, types = setOf(TabType.Chords))

        val url = requests[0].url
        assertEquals("/api/v1/search", url.encodedPath)
        assertEquals("guns & roses", url.parameters["q"])
        assertEquals("2", url.parameters["page"])
        assertEquals("Chords,Ukulele", url.parameters["kinds"])
        assertEquals("a 1", url.parameters["artist"])
        // "0" was ultimate-guitar.com's "any artist"
        assertNull(requests[1].url.parameters["artist"])
    }

    @Test
    fun fuzzyResultsSaySo() = runTest {
        answer = { HttpStatusCode.OK to """{"songs":[${songJson("s1", "Wonderwall", versionJson("t1"))}],"hasMore":false,"fuzzy":true}""" }

        val page = search.search("wonderwal", null, 1, TabType.DEFAULT_SEARCH_TYPES)

        assertTrue(page.fuzzy)
        assertFalse(page.hasMore)
        assertEquals(listOf("t1"), page.getTabsInOrder().map { it.tabId })
    }

    @Test
    fun anAnswerThatCantBeReadIsASearchError() = runTest {
        answer = { HttpStatusCode.OK to """{"results":[]}""" }
        assertFailsWith<TabsBackend.SearchException> { search.search("x", null, 1, TabType.DEFAULT_SEARCH_TYPES) }

        answer = { HttpStatusCode.BadRequest to """{"error":"bad kinds"}""" }
        assertFailsWith<TabsBackend.SearchException> { search.search("x", null, 1, TabType.DEFAULT_SEARCH_TYPES) }
    }

    @Test
    fun beingOfflineIsntASearchError() = runTest {
        networkError = IOException("offline")
        assertFailsWith<TabsBackend.NoInternetException> { search.search("x", null, 1, TabType.DEFAULT_SEARCH_TYPES) }
        assertFailsWith<TabsBackend.NoInternetException> { search.searchSuggest("x") }
    }

    @Test
    fun suggestionsAreKeyedByTheNormalizedQuery() = runTest {
        answer = { HttpStatusCode.OK to """{"suggestions":["Wonderwall","Oasis"]}""" }

        val suggestions = search.searchSuggest("  Oasis  Wonder ")

        assertEquals("oasis wonder", requests.single().url.parameters["q"])
        assertEquals("oasis wonder", suggestions?.query)
        assertEquals(listOf("Wonderwall", "Oasis"), suggestions?.suggestedSearches)
    }

    @Test
    fun onlyArtistsOrOnlyTitlesAreSuggestedForAKeyword() = runTest {
        answer = { HttpStatusCode.OK to """{"suggestions":["Oasis"]}""" }

        search.searchSuggest("oa", SearchScope.Artist)
        search.searchSuggest("oa", SearchScope.Song)
        search.searchSuggest("oa")

        assertEquals(listOf("artist", "song", null), requests.map { it.url.parameters["field"] })
    }

    @Test
    fun noSuggestionsAreStoredAsAnEmptyList() = runTest {
        answer = { HttpStatusCode.OK to """{"suggestions":[]}""" }

        assertEquals(emptyList(), search.searchSuggest("zzzz")?.suggestedSearches)
        assertNull(search.searchSuggest("   "))
        assertEquals(1, requests.size)
    }

    @Test
    fun popularIsTheMostVotedVersionOfEachSong() = runTest {
        answer = {
            HttpStatusCode.OK to """{"songs":[""" +
                songJson("s1", "Hallelujah", versionJson("t1", votes = 50), versionJson("t2", votes = 3)) + "," +
                songJson("s2", "Creep", versionJson("t3")) + "]}"
        }

        val page = search.fetchTopTabs(page = 1)
        val top = page.getSongs()

        assertEquals("/api/v1/top", requests.single().url.encodedPath)
        assertEquals("Chords", requests.single().url.parameters["kinds"])
        assertNull(requests.single().url.parameters["page"])
        assertEquals(listOf("t1", "t3"), top.map { it.tabId })
        assertEquals(2, top[0].versionsCount)
        assertFalse(page.hasMore)
    }

    @Test
    fun newlyAddedIsTheNewestSubmittedVersionOfEachSong() = runTest {
        answer = {
            HttpStatusCode.OK to """{"songs":[""" +
                songJson("s1", "Hallelujah", versionJson("t2", votes = 0), versionJson("t1", votes = 3)) + "," +
                songJson("s2", "Creep", versionJson("t3")) + """],"hasMore":true}"""
        }

        val page = search.fetchNewlyAddedTabs(page = 1)

        assertEquals("/api/v1/new", requests.single().url.encodedPath)
        assertEquals("Chords", requests.single().url.parameters["kinds"])
        assertEquals(listOf("t2", "t3"), page.getSongs().map { it.tabId })
        assertTrue(page.hasMore)
    }

    @Test
    fun laterPagesOfPopularAreAskedForByNumber() = runTest {
        answer = { HttpStatusCode.OK to """{"songs":[${songJson("s1", "Hallelujah", versionJson("t1"))}],"hasMore":true}""" }

        val page = search.fetchTopTabs(page = 2)

        assertEquals("2", requests.single().url.parameters["page"])
        assertTrue(page.hasMore)
    }

    @Test
    fun viewsAreSentInBatchesOf20() = runTest {
        val views = TabViewBatch(api)

        repeat(19) { views.add("s$it") }
        assertTrue(requests.isEmpty())
        views.add("s19")

        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/v1/views", request.url.encodedPath)
        assertEquals("""{"songIds":[${(0..19).joinToString(",") { "\"s$it\"" }}]}""", request.body)
    }

    @Test
    fun goingToTheBackgroundSendsTheViewsHeld() = runTest {
        val views = TabViewBatch(api)
        views.add("s1")
        views.add("")
        views.add("s1")

        views.flush()
        views.flush()

        assertEquals("""{"songIds":["s1","s1"]}""", requests.single().body)
    }

    @Test
    fun viewsThatCouldntBeSentAreSentLater() = runTest {
        val views = TabViewBatch(api)
        views.add("s1")
        networkError = IOException("offline")
        views.flush()

        networkError = null
        views.flush()

        assertEquals(2, requests.size)
        assertEquals("""{"songIds":["s1"]}""", requests[1].body)
    }

    @Test
    fun viewsTheServerRefusesAreDropped() = runTest {
        val views = TabViewBatch(api)
        answer = { HttpStatusCode.BadRequest to """{"error":"bad"}""" }
        views.add("s1")
        views.flush()

        answer = { HttpStatusCode.OK to "{}" }
        views.flush()

        assertEquals(1, requests.size)
    }
}
