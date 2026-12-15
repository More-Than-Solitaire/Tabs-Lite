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

private const val UG_API = "https://api.ultimate-guitar.com/api/v1"

/**
 * The ultimate-guitar.com search URL for [title], optionally limited to the artist [artistId], on
 * the 1-indexed [page], returning only [types]. The title and artist ID are URL-encoded, so a query
 * containing `&`, `#` or `+` is sent as typed.
 */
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

/** The ultimate-guitar.com search suggestions URL for [query], URL-encoded. */
internal fun ugSuggestionUrl(query: String): String =
    "$UG_API/tab/suggestion?$UG_SUGGESTION_QUERY_PARAMETER=${ugEncode(query)}"

/**
 * URL-encodes [value] with spaces as `%20`: the suggestion endpoint returns nothing for a `+`.
 * A `+` the user typed is still sent, as `%2B`.
 */
private fun ugEncode(value: String): String = formUrlEncode(value).replace("+", "%20")

/**
 * The ultimate-guitar.com API: search, search suggestions and today's popular tabs, with the
 * device ID and the API key derived from it. The app's [TabsBackend] uses it for those calls.
 */
object UltimateGuitarApi {
    @Volatile
    private var apiKey: String? = null

    private val apiKeyFetchLock: Mutex = Mutex(locked = false)

    /** Forget the API key, as at the start of a run; for tests */
    internal fun forgetApiKeyForTesting() {
        apiKey = null
    }

    /**
     * How requests are made; tests replace it to fake the server
     */
    internal var http: suspend (url: String, headers: Map<String, String>, connectTimeoutMs: Long, readTimeoutMs: Long) -> UgHttp.Response = { url, headers, connect, read ->
        UgHttp.get(url, headers, connect, read)
    }

    /**
     * The client ID sent to ultimate-guitar.com. The app sets it to the one saved in the
     * database; until then, one is made up for this run.
     */
    @Volatile
    var deviceIdSource: DeviceId = DeviceId(load = { null }, save = {})

    /**
     * Get search suggestions for the given query.
     *
     * @return The suggested searches, keyed by the first [MAX_SUGGESTION_QUERY_LENGTH] characters
     * of [query] (the most the API accepts; the app narrows them to the whole query), or null if
     * no suggestions could be found.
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

    /**
     * Perform a search for the given query, and get the tabs that match that search query.
     *
     * @param [title] The search term to find
     * @param [artistId] (Optional) The ID of the artist to filter search results to. Can be paired with the [title] set to an empty string to perform an artist song list. If null, this parameter will be ignored
     * @param [page] The 1-indexed page of the search results to fetch
     * @param [types] Only tabs of these types are returned. Must not be empty.
     *
     * @return A [SearchRequestType] with the search results, or an empty [SearchRequestType] if there are no search results on that page
     */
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

    /**
     * Today's most popular tabs
     */
    suspend fun fetchTopTabs(): List<Tab> = withContext(Dispatchers.IO) {
        // 'order=hits_daily' is the most popular tabs today; 'hits' would be the most popular overall
        val body = authenticatedGet("$UG_API/tab/explore?date=0&genre=0&level=0&order=hits_daily&page=1&type=0&official=0")
        UgJson.topTabs(body).map { it.toTab() }
    }

    /**
     * Gets the body of the passed API URL with an authenticated request. If the server says the
     * API key has expired, the key is refreshed and the request is made once more.
     *
     * @throws NoInternetException if no internet access
     * @throws NotFoundException if the server answers 404 or 410
     * @throws UgAuthenticationException if the server refuses the refreshed API key too
     * @throws UgHttpException if the server answers with another error
     * @throws Exception if an unknown error occurs (could still be an internet access issue)
     */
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
                // odd, since the server has just answered: the connection dropped right then, or something's wrong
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

    /**
     * GET [url] with the client ID and the current API key
     *
     * @throws NoInternetException if the server couldn't be reached
     */
    private suspend fun get(url: String, deviceId: String, key: String?): UgHttp.Response = try {
        http(
            url,
            mapOf(
                "Accept-Charset" to "utf-8",
                "Accept" to "application/json",
                "User-Agent" to USER_AGENT,
                "x-ug-client-id" to deviceId, // stays the same; the API key is derived from it
                "x-ug-api-key" to key.orEmpty(), // changes every hour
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

    /**
     * Sets [apiKey] to the key for the server's current hour. Call it when there's no key yet, or
     * the server says the key has expired (498).
     *
     * @throws NoInternetException if no internet access
     * @throws Exception if api key could not be updated for an unknown reason
     */
    private suspend fun updateApiKey() {
        apiKey = UgApiKey.apiKey(deviceIdSource.get(), fetchServerHour())
    }

    /**
     * The server's current hour, as [UgApiKey.apiKey] takes it
     *
     * @throws NoInternetException if not connected to the internet
     * @throws Exception if time fetch could not be completed for an unknown reason
     */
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

    private fun isNotFound(status: Int): Boolean = status == 404 || status == 410

    /** The most characters the suggestion endpoint takes */
    private const val MAX_SUGGESTION_QUERY_LENGTH = 5

    /** The status ultimate-guitar.com answers with when the API key is from an earlier hour */
    private const val STATUS_API_KEY_EXPIRED = 498
    private const val STATUS_UNAVAILABLE_FOR_LEGAL_REASONS = 451

    /**
     * The start of the official app's User-Agent, which in full looks like
     * `UGT_ANDROID/5.10.11 (ONEPLUS A3000; Android 10)`
     */
    private const val USER_AGENT = "UGT_ANDROID/5.10.12 ("
}

/**
 * ultimate-guitar.com answered with an error status other than not found, 451 or 498 (e.g. 403, 429
 * or a 5xx). The server was reached, so unlike a network failure it isn't an expected offline error,
 * and [ErrorReports] reports it.
 */
class UgHttpException(val status: Int, message: String) : Exception(message)

/**
 * ultimate-guitar.com still refused the API key after it was refreshed (HTTP 498)
 */
class UgAuthenticationException(message: String) : Exception(message)
