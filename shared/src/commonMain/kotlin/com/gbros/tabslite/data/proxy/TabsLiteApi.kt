package com.gbros.tabslite.data.proxy

import com.gbros.tabslite.data.filter.SearchScope
import com.gbros.tabslite.data.TABSLITE_ORIGIN
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.utilities.NetworkErrors
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.platformHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Documents are their Firestore fields, with timestamps as epoch milliseconds, so they're parsed exactly like Firestore's. */
internal class TabsLiteApi(
    /** Sends the requests; by default the platform's [platformHttpClient] */
    private val client: HttpClient = defaultClient,
    /** The API's root URL, [BASE_URL] by default */
    private val baseUrl: String = BASE_URL,
) {
    /** Only approved and pending tabs; ids with no readable tab are left out */
    suspend fun tabs(ids: List<String>): List<Map<String, Any?>> {
        require(ids.size <= MAX_TABS_PER_REQUEST) { "At most $MAX_TABS_PER_REQUEST tabs per request" }
        // sorted, so the same tabs are the same request, which the CDN can answer from its cache
        return get(url(listOf("tabs"), "ids" to ids.sorted().joinToString(",") { it.encodeURLParameter() })).documents("tabs")
    }

    /** Null if there's no such song */
    suspend fun song(id: String): Map<String, Any?>? = getOrNull(url(listOf("songs", id)))

    /** Approved tabs only */
    suspend fun songTabs(id: String): List<Map<String, Any?>> = get(url(listOf("songs", id, "tabs"))).documents("tabs")

    /** The tabs of songs named exactly [name], approved ones only unless [allowPending] */
    suspend fun tabsBySongName(name: String, allowPending: Boolean): List<Map<String, Any?>> =
        get(url(listOf("tabs-by-song-name"), "name" to name.encodeURLParameter(), "pending" to if (allowPending) "1" else "0")).documents("tabs")

    /**
     * [instrument] is its Firestore ID and [tuning] its notes, space-separated; chords with no shapes
     * are left out
     */
    suspend fun chords(instrument: String, tuning: String, names: List<String>): List<Map<String, Any?>> {
        require(names.size <= MAX_CHORDS_PER_REQUEST) { "At most $MAX_CHORDS_PER_REQUEST chords per request" }
        return get(url(listOf("chords", instrument, tuning), "names" to names.sorted().joinToString(",") { it.encodeURLParameter() })).documents("chords")
    }

    /** Null if there's no such playlist or it isn't shared with a link */
    suspend fun playlist(id: String): Map<String, Any?>? = getOrNull(url(listOf("playlists", id)))

    /**
     * Page [page] (1-based) of the songs matching [query] that have versions of [kinds], each with only those versions; [artistId] limits it
     * to one artist's songs. Throws [IllegalArgumentException] if the answer can't be read.
     */
    suspend fun search(query: String, page: Int, kinds: Set<TabType>, artistId: String?): SearchRequestType {
        require(kinds.isNotEmpty()) { "Search needs at least one tab type" }
        val parameters = buildList {
            add("q" to query.encodeURLParameter())
            add("page" to page.toString())
            add("kinds" to kindsParameter(kinds))
            if (!artistId.isNullOrBlank()) add("artist" to artistId.encodeURLParameter())
        }
        return SearchRequestType.fromFields(get(url(listOf("search"), *parameters.toTypedArray())))
    }

    /** Up to 10 song or artist names to suggest for [query], or only the ones of [scope]; throws [IllegalArgumentException] if the answer can't be read */
    suspend fun suggest(query: String, scope: SearchScope? = null): List<String> {
        val field = when (scope) {
            null -> null
            SearchScope.Song -> "song"
            SearchScope.Artist -> "artist"
            SearchScope.Lyrics -> throw IllegalArgumentException("Lyrics aren't suggested")
        }
        val suggestions = get(url(listOf("suggest"), *listOfNotNull("q" to query.encodeURLParameter(), field?.let { "field" to it }).toTypedArray()))["suggestions"] as? List<*>
            ?: throw IllegalArgumentException("Expected a list in 'suggestions' from tabslite.com")
        return suggestions.map { it as? String ?: throw IllegalArgumentException("Expected text in 'suggestions' from tabslite.com") }
    }

    /**
     * Page [page] (1-based) of the most viewed songs with versions of [kinds], most popular first, each with those versions; throws
     * [IllegalArgumentException] if the answer can't be read
     */
    suspend fun top(kinds: Set<TabType>, page: Int): SearchRequestType = songList("top", kinds, page)

    /**
     * Page [page] (1-based) of the songs with versions of [kinds] submitted to Tabs Lite, latest first, each with those versions, newest
     * first; throws [NotFoundException] if the API doesn't have the list yet, and [IllegalArgumentException] if the answer can't be read
     */
    suspend fun newlyAdded(kinds: Set<TabType>, page: Int): SearchRequestType = songList("new", kinds, page)

    /** Page [page] (1-based) of the song list at [path], with versions of [kinds] */
    private suspend fun songList(path: String, kinds: Set<TabType>, page: Int): SearchRequestType {
        require(kinds.isNotEmpty()) { "A song list needs at least one tab type" }
        val parameters = buildList {
            add("kinds" to kindsParameter(kinds))
            // left out for the first, so the CDN answers it from the same cache as older app versions
            if (page > 1) add("page" to page.toString())
        }
        return SearchRequestType.fromFields(get(url(listOf(path), *parameters.toTypedArray())))
    }

    /** Counts one anonymous view of each song in [songIds] (1 to [MAX_VIEWS_PER_REQUEST], repeats allowed) */
    suspend fun recordViews(songIds: List<String>) {
        require(songIds.size in 1..MAX_VIEWS_PER_REQUEST) { "1 to $MAX_VIEWS_PER_REQUEST song IDs per request" }
        val body = JsonObject(mapOf("songIds" to JsonArray(songIds.map { JsonPrimitive(it) })))
        send(url(listOf("views"))) {
            client.post(it) {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
                timeouts()
            }
        }
    }

    /** [kinds] as the API takes them, sorted so the same kinds are the same request for the CDN's cache */
    private fun kindsParameter(kinds: Set<TabType>): String = kinds.sortedBy { it.ordinal }.joinToString(",") { it.name }

    /** [query]'s values must already be encoded */
    private fun url(path: List<String>, vararg query: Pair<String, String>): String {
        val segments = path.joinToString("/") { it.encodeURLPathPart() }
        val parameters = if (query.isEmpty()) "" else query.joinToString("&", prefix = "?") { (name, value) -> "$name=$value" }
        return "$baseUrl/$segments$parameters"
    }

    /** The JSON object at [url], or null if the API answers 404 */
    private suspend fun getOrNull(url: String): Map<String, Any?>? = try {
        get(url)
    } catch (_: NotFoundException) {
        null
    }

    /**
     * 429 and 5xx throw [NoInternetException], so callers such as the playlist tab downloader try again later.
     * @throws TabsLiteApiException also for a non-JSON answer, as when the website answers `/api` with its HTML page
     */
    private suspend fun get(url: String): Map<String, Any?> = send(url) { client.get(it) { timeouts() } }

    /** Bounds a request, so a server that stops answering fails it instead of holding it */
    private fun HttpRequestBuilder.timeouts() {
        timeout {
            connectTimeoutMillis = CONNECT_TIMEOUT_MS
            requestTimeoutMillis = REQUEST_TIMEOUT_MS
        }
    }

    /** The JSON object [request] gets from [url], with the errors described at [get] */
    private suspend fun send(url: String, request: suspend (String) -> HttpResponse): Map<String, Any?> {
        val (status, contentType, body) = try {
            val response = request(url)
            Triple(response.status.value, response.contentType(), response.bodyAsText())
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            if (ex is IOException || NetworkErrors.isOffline(ex) || NetworkErrors.isUnknownHost(ex)) {
                throw NoInternetException("Couldn't reach tabslite.com", ex)
            }
            throw ex
        }
        if (status == 404) throw NotFoundException("tabslite.com has no ${url.removePrefix(baseUrl).substringBefore('?')}")
        if (status == 429 || status in 500..599) throw NoInternetException("tabslite.com is unavailable for now", TabsLiteApiException(status))
        if (status !in 200..299) throw TabsLiteApiException(status)
        if (contentType != null && !contentType.match(ContentType.Application.Json)) {
            throw TabsLiteApiException(status, "${contentType.withoutParameters()} instead of JSON")
        }
        val element = Json.parseToJsonElement(body)
        require(element is JsonObject) { "Expected a JSON object from tabslite.com" }
        return element.toPlain()
    }

    /** The objects in the list field [name]; throws [IllegalArgumentException] if it isn't a list of objects */
    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.documents(name: String): List<Map<String, Any?>> {
        val list = this[name] as? List<*> ?: throw IllegalArgumentException("Expected a list in '$name' from tabslite.com")
        return list.map { item -> item as? Map<String, Any?> ?: throw IllegalArgumentException("Expected objects in '$name' from tabslite.com") }
    }

    companion object {
        /** The root URL of tabslite.com's read-only API */
        const val BASE_URL = "$TABSLITE_ORIGIN/api/v1"

        /** The most IDs one [tabs] request may hold, as the API allows */
        const val MAX_TABS_PER_REQUEST = 15

        /** The most song IDs one [recordViews] request may hold, as the API allows */
        const val MAX_VIEWS_PER_REQUEST = 20

        /** The most names one [chords] request may hold, as the API allows */
        const val MAX_CHORDS_PER_REQUEST = 30

        /** How long to wait to connect, in milliseconds */
        private const val CONNECT_TIMEOUT_MS = 15_000L
        /** How long a whole request may take, in milliseconds */
        private const val REQUEST_TIMEOUT_MS = 30_000L

        /** The HTTP client used when none is given, created on first use */
        private val defaultClient: HttpClient by lazy { platformHttpClient() }

        /** This object as plain values (see the [JsonElement] overload) */
        private fun JsonObject.toPlain(): Map<String, Any?> = mapValues { (_, value) -> value.toPlain() }

        /** The plain values Firestore's own clients give: whole numbers as [Long] and others as [Double] */
        private fun JsonElement.toPlain(): Any? = when (this) {
            JsonNull -> null
            is JsonPrimitive -> if (isString) content else booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
            is JsonObject -> toPlain()
            is JsonArray -> map { it.toPlain() }
        }
    }
}

/** tabslite.com's API answered with HTTP error [status], or with something other than JSON */
class TabsLiteApiException(val status: Int, detail: String? = null) :
    Exception("tabslite.com answered HTTP $status" + (detail?.let { " with $it" } ?: ""))
