package com.gbros.tabslite.data.proxy

import com.gbros.tabslite.data.TABSLITE_ORIGIN
import com.gbros.tabslite.utilities.NetworkErrors
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.platformHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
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

/**
 * The read-only API at tabslite.com/api/v1 (the backend's `publicApi` function, behind a Firebase
 * Hosting rewrite): what a signed-out reader may read from Firestore, for the FOSS edition, which
 * has no Firebase SDK. Every route answers a GET with JSON: documents are their Firestore fields,
 * with timestamps as epoch milliseconds, so they're parsed exactly like Firestore's.
 *
 * @param client sends the requests; by default the platform's engine that ultimate-guitar.com
 * requests use (OkHttp on Android, Darwin on iOS)
 */
internal class TabsLiteApi(
    private val client: HttpClient = defaultClient,
    private val baseUrl: String = BASE_URL,
) {
    /**
     * The approved and pending tabs among [ids] (at most [MAX_TABS_PER_REQUEST]); ids with no
     * readable tab are left out
     */
    suspend fun tabs(ids: List<String>): List<Map<String, Any?>> {
        require(ids.size <= MAX_TABS_PER_REQUEST) { "At most $MAX_TABS_PER_REQUEST tabs per request" }
        // sorted, so the same tabs are the same request, which the CDN can answer from its cache
        return get(url(listOf("tabs"), "ids" to ids.sorted().joinToString(",") { it.encodeURLParameter() })).documents("tabs")
    }

    /**
     * The song [id], or null if there's no such song
     */
    suspend fun song(id: String): Map<String, Any?>? = getOrNull(url(listOf("songs", id)))

    /**
     * The approved tabs of the song [id]
     */
    suspend fun songTabs(id: String): List<Map<String, Any?>> = get(url(listOf("songs", id, "tabs"))).documents("tabs")

    /**
     * The tabs of songs named exactly [name], approved ones only unless [allowPending]
     */
    suspend fun tabsBySongName(name: String, allowPending: Boolean): List<Map<String, Any?>> =
        get(url(listOf("tabs-by-song-name"), "name" to name.encodeURLParameter(), "pending" to if (allowPending) "1" else "0")).documents("tabs")

    /**
     * The fingerings documents (`chord`, `variations`) of [names] on [instrument] (its Firestore
     * ID) in [tuning] (its notes, space-separated); chords with no shapes are left out
     */
    suspend fun chords(instrument: String, tuning: String, names: List<String>): List<Map<String, Any?>> {
        require(names.size <= MAX_CHORDS_PER_REQUEST) { "At most $MAX_CHORDS_PER_REQUEST chords per request" }
        return get(url(listOf("chords", instrument, tuning), "names" to names.sorted().joinToString(",") { it.encodeURLParameter() })).documents("chords")
    }

    /**
     * The playlist [id], or null if there's no such playlist or it isn't shared with a link
     */
    suspend fun playlist(id: String): Map<String, Any?>? = getOrNull(url(listOf("playlists", id)))

    /**
     * [baseUrl] followed by each of [path] as a path segment, and [query] (whose values are
     * already encoded)
     */
    private fun url(path: List<String>, vararg query: Pair<String, String>): String {
        val segments = path.joinToString("/") { it.encodeURLPathPart() }
        val parameters = if (query.isEmpty()) "" else query.joinToString("&", prefix = "?") { (name, value) -> "$name=$value" }
        return "$baseUrl/$segments$parameters"
    }

    private suspend fun getOrNull(url: String): Map<String, Any?>? = try {
        get(url)
    } catch (_: NotFoundException) {
        null
    }

    /**
     * GET [url] and read the JSON object it returns
     *
     * @throws NotFoundException if the server answers 404
     * @throws NoInternetException if the server couldn't be reached, or answered that it's busy or
     * failing for now (429 or 5xx), so callers such as the playlist tab downloader try again later
     * @throws TabsLiteApiException if the server answers with any other error, or with something
     * other than JSON (as when the website answers `/api` itself with its HTML page, because the
     * API isn't deployed behind it)
     * @throws kotlinx.serialization.SerializationException if a JSON response can't be parsed
     * @throws IllegalArgumentException if the response isn't a JSON object
     */
    private suspend fun get(url: String): Map<String, Any?> {
        val (status, contentType, body) = try {
            val response = client.get(url) {
                timeout {
                    connectTimeoutMillis = CONNECT_TIMEOUT_MS
                    requestTimeoutMillis = REQUEST_TIMEOUT_MS
                }
            }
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

    /**
     * The objects in the list [name] of a response
     */
    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.documents(name: String): List<Map<String, Any?>> {
        val list = this[name] as? List<*> ?: throw IllegalArgumentException("Expected a list in '$name' from tabslite.com")
        return list.map { item -> item as? Map<String, Any?> ?: throw IllegalArgumentException("Expected objects in '$name' from tabslite.com") }
    }

    companion object {
        const val BASE_URL = "$TABSLITE_ORIGIN/api/v1"

        /** The most tabs [tabs] takes at once */
        const val MAX_TABS_PER_REQUEST = 15

        /** The most chords [chords] takes at once */
        const val MAX_CHORDS_PER_REQUEST = 30

        private const val CONNECT_TIMEOUT_MS = 15_000L
        private const val REQUEST_TIMEOUT_MS = 30_000L

        private val defaultClient: HttpClient by lazy { platformHttpClient() }

        private fun JsonObject.toPlain(): Map<String, Any?> = mapValues { (_, value) -> value.toPlain() }

        /**
         * [this] as the plain values Firestore's own clients give: strings, booleans, whole
         * numbers as [Long] and others as [Double], lists and maps
         */
        private fun JsonElement.toPlain(): Any? = when (this) {
            JsonNull -> null
            is JsonPrimitive -> if (isString) content else booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
            is JsonObject -> toPlain()
            is JsonArray -> map { it.toPlain() }
        }
    }
}

/**
 * tabslite.com answered a request with an error other than 404, or with something other than JSON
 *
 * @param detail what was wrong with an answer whose [status] was fine, or null
 */
class TabsLiteApiException(val status: Int, detail: String? = null) :
    Exception("tabslite.com answered HTTP $status" + (detail?.let { " with $it" } ?: ""))
