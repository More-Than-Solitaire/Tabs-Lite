package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.DeviceId
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.TabsBackend.SearchException
import com.gbros.tabslite.utilities.TabsBackend.UnavailableForLegalReasonsException
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException

/** The name of the query parameter that holds what the user searched for, in [ugSearchUrl] */
internal const val UG_SEARCH_QUERY_PARAMETER = "title"

/** The name of the query parameter that holds what the user typed, in [ugSuggestionUrl] */
internal const val UG_SUGGESTION_QUERY_PARAMETER = "q"

/** The base URL of the ultimate-guitar.com API */
private const val UG_API = "https://api.ultimate-guitar.com/api/v1"

/** [page] is 1-indexed. */
internal fun ugSearchUrl(title: String, artistId: String?, page: Int, types: Set<TabType>): String {
    require(types.isNotEmpty()) { "Search needs at least one tab type" }
    val artistQuery = artistId?.let {
        // search takes ultimate-guitar.com's own IDs, without the prefix they have here
        "&artist_id=${formUrlEncode(it.replace(Tab.UG_ID_PREFIX, ""))}"
    } ?: ""
    val typeQuery = types.sortedBy { it.ordinal }.joinToString("") { "&type[]=${it.ugId}" }
    return "$UG_API/tab/search?$UG_SEARCH_QUERY_PARAMETER=${ugEncode(title)}" +
        "&page=$page$artistQuery$typeQuery&official[]=0"
}

/** The ultimate-guitar.com search suggestions URL for [query], URL-encoded */
internal fun ugSuggestionUrl(query: String): String =
    "$UG_API/tab/suggestion?$UG_SUGGESTION_QUERY_PARAMETER=${ugEncode(query)}"

/** Spaces as `%20`: the suggestion endpoint returns nothing for a `+`. */
private fun ugEncode(value: String): String = formUrlEncode(value).replace("+", "%20")

/** The ultimate-guitar.com API: search, search suggestions and today's popular tabs, with an API key from the device ID */
object UltimateGuitarApi {
    /** The current API key, or null until one is fetched */
    @Volatile
    private var apiKey: String? = null

    /** Held while the API key is fetched, so one request fetches it at a time */
    private val apiKeyFetchLock: Mutex = Mutex(locked = false)

    /** Forgets the API key, as at the start of a run; for tests */
    internal fun forgetApiKeyForTesting() {
        apiKey = null
    }

    /** Tests replace it to fake the server. */
    internal var http: suspend (url: String, headers: Map<String, String>, connectTimeoutMs: Long, readTimeoutMs: Long) -> UgHttp.Response = { url, headers, connect, read ->
        UgHttp.get(url, headers, connect, read)
    }

    /** The app sets it to the one saved in the database; until then, one is made up for this run. */
    @Volatile
    var deviceIdSource: DeviceId = DeviceId(load = { null }, save = {})

    /**
     * Keyed by the first [MAX_SUGGESTION_QUERY_LENGTH] characters of [query] (the most the API
     * accepts), or null if no suggestions could be found.
     */
    suspend fun searchSuggest(query: String): SearchSuggestions? = withContext(Dispatchers.IO) {
        try {
            val apiQuery = query.take(MAX_SUGGESTION_QUERY_LENGTH)
            val response = UgHttp.get(ugSuggestionUrl(apiQuery))
            if (isNotFound(response.status)) {
                // no search suggestions for this query
                UsageMetrics.searchSuggestionsRequested(query.length, UsageMetrics.SearchOutcome.NO_RESULTS)
                return@withContext null
            }
            if (response.status >= 400) throw UgHttpException(response.status, "Server returned HTTP response code: ${response.status} for search suggestions")
            val suggestions = UgJson.searchSuggestions(response.body)
            UsageMetrics.searchSuggestionsRequested(
                query.length,
                if (suggestions.isNotEmpty()) UsageMetrics.SearchOutcome.RESULTS else UsageMetrics.SearchOutcome.NO_RESULTS,
            )

            return@withContext if (suggestions.isNotEmpty()) SearchSuggestions(query = apiQuery, suggestions) else null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            if (NetworkErrors.isUnknownHost(ex)) throw NoInternetException("No internet access to fetch search suggestions", ex)
            UsageMetrics.searchSuggestionsRequested(query.length, UsageMetrics.SearchOutcome.ERROR)
            val message = "SearchSuggest ${ex::class.simpleName} while finding search suggestions. Probably no internet; no search suggestions added"
            AppLog.e(TAG, message, ex)
            throw SearchException(message, ex)
        }
    }

    /** [page] is 1-indexed and [types] must not be empty. Past the last page the result is empty. */
    suspend fun search(title: String, artistId: String?, page: Int, types: Set<TabType>): SearchRequestType = withContext(Dispatchers.IO) {
        val body = try {
            authenticatedGet(ugSearchUrl(title, artistId, page, types))
        } catch (_: NotFoundException) {
            // end of search results
            return@withContext SearchRequestType()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: NoInternetException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Unexpected exception reading search results for page $page", ex)
            throw SearchException("Couldn't fetch search results for page $page", ex)
        }

        try {
            // when the exact query has no more results, UG may answer with a "did you mean" suggestion instead
            UgJson.searchPage(body).also { AppLog.v(TAG, "Search page $page success.") }
        } catch (ex: SerializationException) {
            val message = "Search results didn't parse!  Check SearchRequestType for consistency with data.  Page $page"
            AppLog.w(TAG, message, ex)
            throw SearchException(message, ex)
        }
    }

    /** Today's most popular tabs */
    suspend fun fetchTopTabs(): List<Tab> = withContext(Dispatchers.IO) {
        // 'order=hits_daily' is the most popular tabs today; 'hits' would be the most popular overall
        val body = authenticatedGet("$UG_API/tab/explore?date=0&genre=0&level=0&order=hits_daily&page=1&type=0&official=0")
        UgJson.topTabs(body).map { it.toTab() }
    }

    /** If the server says the API key has expired, it's refreshed and the request made once more. */
    private suspend fun authenticatedGet(url: String): String {
        val deviceId = deviceIdSource.get()
        try {
            // withLock only unlocks if it got the lock, so a coroutine cancelled while waiting
            // can't release another one's
            apiKeyFetchLock.withLock {
                if (apiKey == null) updateApiKey()
            }
        } catch (ex: NoInternetException) {
            throw NoInternetException("Can't fetch $url. No internet access.", ex)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            throw Exception("Unexpected API Key initialization failure while fetching $url! Maybe an internet issue?", ex)
        }

        val sentKey = apiKey
        var response = get(url, deviceId, sentKey)
        if (response.status == STATUS_API_KEY_EXPIRED) {
            AppLog.i(TAG, "ultimate-guitar.com refused the API key (498). Refreshing it")
            try {
                apiKeyFetchLock.withLock {
                    // another request may have refreshed the key while this one waited: reuse its key
                    if (apiKey == sentKey) updateApiKey()
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                throw Exception("Couldn't refresh the API key to fetch $url", ex)
            }
            response = get(url, deviceId, apiKey)
        }

        val status = response.status
        return when {
            status == STATUS_API_KEY_EXPIRED -> throw UgAuthenticationException("ultimate-guitar.com refused the refreshed API key too (498) for $url")
            status == STATUS_UNAVAILABLE_FOR_LEGAL_REASONS -> throw UnavailableForLegalReasonsException("Url '$url' unavailable for legal reasons: 451.")
            isNotFound(status) -> throw NotFoundException("NOT FOUND during fetch of url $url. Response code $status.")
            // the server answered, so unlike a network failure this isn't being offline
            status >= 400 -> throw UgHttpException(status, "Server returned HTTP response code: $status for URL: $url")
            else -> response.body
        }
    }

    /** GETs [url] with the client ID and [key]; throws [NoInternetException] if the request fails with an IO error */
    private suspend fun get(url: String, deviceId: String, key: String?): UgHttp.Response = try {
        http(
            url,
            mapOf(
                "Accept-Charset" to "utf-8",
                "Accept" to "application/json",
                "User-Agent" to USER_AGENT,
                "x-ug-client-id" to deviceId,
                "x-ug-api-key" to key.orEmpty(),
            ),
            5000,
            6000,
        )
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: IOException) {
        // includes not connecting, timeouts and unknown hosts (no internet access)
        throw NoInternetException("Could not fetch $url. IOException (no internet access). ${ex.message}", ex)
    } catch (ex: Exception) {
        // never quote the device ID or API key: this message can reach error reports
        throw Exception("Unexpected exception during fetch of url $url", ex)
    }

    /** Sets [apiKey] to the key for the server's current hour */
    private suspend fun updateApiKey() {
        apiKey = UgApiKey.apiKey(deviceIdSource.get(), fetchServerHour())
    }

    /** The server's current hour, as [UgApiKey.apiKey] takes it */
    private suspend fun fetchServerHour(): String {
        val headers = mapOf(
            "Accept" to "application/json",
            "User-Agent" to USER_AGENT,
            "x-ug-client-id" to deviceIdSource.get(),
        )

        val serverTimestamp = try {
            val response = http("$UG_API/common/hello", headers, UgHttp.DEFAULT_CONNECT_TIMEOUT_MS, UgHttp.DEFAULT_READ_TIMEOUT_MS)
            if (response.status >= 400) throw UgHttpException(response.status, "Server returned HTTP response code: ${response.status} for the hello handshake")
            UgJson.serverTimestamp(response.body)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: SerializationException) {
            throw IllegalStateException("Error converting types while performing hello handshake.", ex)
        } catch (ex: Exception) {
            if (NetworkErrors.isUnknownHost(ex)) throw NoInternetException("Unknown host while performing hello handshake. Probably not connected to the internet.", ex)
            throw Exception("Unexpected error getting hello handshake (server time). We may not be connected to the internet.", ex)
        }

        val serverHour = UgApiKey.formatServerTime(serverTimestamp.getServerTime())
        AppLog.i(TAG, "Fetched server time: $serverHour")
        return serverHour
    }

    /** Whether [status] means not found (404) or gone (410) */
    private fun isNotFound(status: Int): Boolean = status == 404 || status == 410

    /** The most characters the suggestion endpoint takes */
    private const val MAX_SUGGESTION_QUERY_LENGTH = 5

    /** The status ultimate-guitar.com answers with when it refuses the API key */
    private const val STATUS_API_KEY_EXPIRED = 498
    /** HTTP 451, Unavailable For Legal Reasons */
    private const val STATUS_UNAVAILABLE_FOR_LEGAL_REASONS = 451

    /**
     * The start of the official app's User-Agent, which in full looks like
     * `UGT_ANDROID/5.10.11 (ONEPLUS A3000; Android 10)`
     */
    private const val USER_AGENT = "UGT_ANDROID/5.10.12 ("
}

/**
 * The server was reached, so unlike a network failure it isn't an expected offline error, and
 * [ErrorReports] reports it.
 */
class UgHttpException(
    /** The HTTP status the server answered with */
    val status: Int,
    message: String,
) : Exception(message)

/** ultimate-guitar.com still refused the API key after it was refreshed (HTTP 498) */
class UgAuthenticationException(message: String) : Exception(message)
