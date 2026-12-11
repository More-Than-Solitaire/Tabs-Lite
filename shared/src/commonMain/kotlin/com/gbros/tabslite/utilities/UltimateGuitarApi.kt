package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.DeviceId
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.ServerTimestampType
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

/**
 * The ultimate-guitar.com search URL for [title], optionally limited to the artist [artistId], on
 * the 1-indexed [page], returning only [types]. The title and artist ID are URL-encoded, so a query
 * containing `&`, `#` or `+` is sent as typed.
 */
internal fun ugSearchUrl(title: String, artistId: String?, page: Int, types: Set<TabType>): String {
    require(types.isNotEmpty()) { "Search needs at least one tab type" }
    val artistQuery = artistId?.let {
        // search can't handle prefixed ids
        "&artist_id=${formUrlEncode(it.replace("7567-", ""))}"
    } ?: ""
    val typeQuery = types.sortedBy { it.ordinal }.joinToString("") { "&type[]=${it.ugId}" }
    return "https://api.ultimate-guitar.com/api/v1/tab/search?title=${ugEncode(title)}" +
        "&page=$page$artistQuery$typeQuery&official[]=0"
}

/** The ultimate-guitar.com search suggestions URL for [query], URL-encoded. */
internal fun ugSuggestionUrl(query: String): String =
    "https://api.ultimate-guitar.com/api/v1/tab/suggestion?q=${ugEncode(query)}"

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
    private var apiKey: String? = null

    private val apiKeyFetchLock: Mutex = Mutex(locked = false)

    /**
     * The client ID sent to ultimate-guitar.com. The app sets it to the one saved in the
     * database; until then, one is made up for this run.
     */
    @Volatile
    var deviceIdSource: DeviceId = DeviceId(load = { null }, save = {})

    /**
     * Get search suggestions for the given query.
     *
     * @param [query]: The query to fetch search suggestions for
     *
     * @return The suggested searches, keyed by the first 5 characters of [query] (the most the API
     * accepts), or null if no suggestions could be found.
     */
    suspend fun searchSuggest(query: String): SearchSuggestions? = withContext(Dispatchers.IO) {
        val q = query
        // fetch search suggestions from the internet
        try {
            var apiQuery = q
            if (q.length > 5) { // ug api only allows a max of 5 chars for search suggestion requests.  rest of processing is done in app
                apiQuery = q.slice(0 until 5)
            }

            val response = UgHttp.get(ugSuggestionUrl(apiQuery))
            if (response.status == 404 || response.status == 410) {
                // no search suggestions for this query
                UsageMetrics.searchSuggestionsRequested(q.length, UsageMetrics.SearchOutcome.NO_RESULTS)
                return@withContext null
            }
            if (response.status >= 400) throw UgHttpException(response.status, "Server returned HTTP response code: ${response.status} for search suggestions")
            val suggestions = response.body.let { body ->
                UgJson.searchSuggestions(body)
            }
            UsageMetrics.searchSuggestionsRequested(
                q.length,
                if (suggestions.isNotEmpty()) UsageMetrics.SearchOutcome.RESULTS else UsageMetrics.SearchOutcome.NO_RESULTS,
            )

            return@withContext if (suggestions.isNotEmpty()) SearchSuggestions(query = apiQuery, suggestions) else null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // no internet access
            if (NetworkErrors.isUnknownHost(ex)) throw NoInternetException("No internet access to fetch search suggestions", ex)
            UsageMetrics.searchSuggestionsRequested(q.length, UsageMetrics.SearchOutcome.ERROR)
            val message = "SearchSuggest ${ex::class.simpleName} while finding search suggestions. Probably no internet; no search suggestions added"
            AppLog.e(TAG, message, ex)
            throw SearchException(message, ex)
        }
    }

    /**
     * Perform a search for the given query, and get the tabs that match that search query.
     *
     * @param [title] The search term to find
     * @param [artistId] (Optional) The ID of the artist to filter search results to. Can be paired with the [title] set to an empty string to perform an artist song list. If null or 0, this parameter will be ignored
     * @param [page] The 1-indexed page of the search results to fetch
     *
     * @return A [SearchRequestType] with the search results, or an empty [SearchRequestType] if there are no search results on that page
     */
    suspend fun search(title: String, artistId: String?, page: Int, types: Set<TabType>): SearchRequestType = withContext(Dispatchers.IO) {
        val url = ugSearchUrl(title, artistId, page, types)

        val body: String
        try {
            body = authenticatedGet(url)
        } catch (_: NotFoundException) {
            // end of search results
            return@withContext SearchRequestType()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: NoInternetException) {
            throw ex  // pass through NoInternetExceptions
        } catch (ex: Exception) {
            AppLog.w(TAG, "Unexpected exception reading search results for page $page", ex)
            throw SearchException("Couldn't fetch search results for page $page", ex)
        }

        val result: SearchRequestType
        try {
            // when the exact query has no more results, UG may answer with a "did you mean" suggestion instead
            result = UgJson.searchPage(body)
            AppLog.v(TAG, "Search page $page success.")
        } catch (ex: SerializationException) {
            val message = "Search results didn't parse!  Check SearchRequestType for consistency with data.  Page $page"
            AppLog.w(TAG, message, ex)
            throw SearchException(message, ex)
        }

        return@withContext result
    }

    /**
     * Today's most popular tabs
     */
    suspend fun fetchTopTabs(): List<Tab> = withContext(Dispatchers.IO) {
        // 'type[]=300' means just chords (all instruments? use 300, 400, 700, and 800)
        // 'order=hits_daily' means get top tabs today not overall.  For overall use 'hits'
        val topTabSearchResults = authenticatedGet("https://api.ultimate-guitar.com/api/v1/tab/explore?date=0&genre=0&level=0&order=hits_daily&page=1&type=0&official=0").let { body ->
            UgJson.topTabs(body)
        }
        return@withContext topTabSearchResults.map { t -> t.toTab() }
    }

    /**
     * Gets the body of the passed API URL with an authenticated request, updating the API key if needed
     *
     * @param url: The UG API url to fetch
     *
     * @return The response body, fetched with a valid API key
     *
     * @throws NoInternetException if no internet access
     * @throws NotFoundException if the server answers 404 or 410
     * @throws Exception if an unknown error occurs (could still be an internet access issue)
     */
    private suspend fun authenticatedGet(url: String): String = withContext(Dispatchers.IO) {
        AppLog.v(TAG, "Getting authenticated stream for url: $url.")
        val deviceId = deviceIdSource.get()
        try {
            // withLock only unlocks if it got the lock, so a coroutine cancelled while waiting
            // can't release another one's
            apiKeyFetchLock.withLock {
                if (apiKey == null) {
                    updateApiKey()
                }
            }
        } catch (ex: NoInternetException) {
            throw NoInternetException("Can't fetch $url. No internet access.", ex)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            throw Exception("Unexpected API Key initialization failure while fetching $url! Maybe an internet issue?", ex)
        }

        var responseCode = 0
        try {
            var numTries = 0
            do {
                numTries++
                val response = UgHttp.get(
                    url,
                    headers = mapOf(
                        "Accept-Charset" to "utf-8",
                        "Accept" to "application/json",
                        "User-Agent" to "UGT_ANDROID/5.10.12 (",  // actual value UGT_ANDROID/5.10.11 (ONEPLUS A3000; Android 10)
                        "x-ug-client-id" to deviceId,  // stays constant over time; api key and client id are related to each other.
                        "x-ug-api-key" to apiKey.orEmpty(),  // updates periodically.
                    ),
                    connectTimeoutMs = 5000,  // timeout of 5 seconds
                    readTimeoutMs = 6000,
                )
                responseCode = response.status
                AppLog.v(TAG, "Retrieved URL with response code $responseCode.")

                if (responseCode == 498 && numTries == 1) {  // don't bother the second time through
                    AppLog.i(TAG, "498 response code for the old api key.  Refreshing api key")

                    try {
                        apiKeyFetchLock.withLock { updateApiKey() }
                        AppLog.v(TAG, "Got new api key")
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (ex: Exception) {
                        // we don't have an internet connection.  Strange, because we shouldn't have gotten a 498 error code if we had no internet.
                        val msg =
                            "498 response code, but api key update returned null! Generally this means we don't have an internet connection.  Strange, because we shouldn't have gotten a 498 error code if we had no internet.  Either precisely perfect timing or something's wrong."
                        throw Exception(msg, ex)
                    }
                } else {
                    AppLog.v(TAG, "Fetch attempt $numTries - valid token or max retries reached.")
                    AppLog.v(TAG, "Response code $responseCode on try $numTries for url $url (GET).")

                    when {
                        responseCode == 498 -> throw UgAuthenticationException("Couldn't fetch authenticated stream (498: bad token).  Response code: $responseCode")
                        responseCode == 451 -> {
                            AppLog.i(TAG, "Url not available (451: unavailable for legal reasons).")
                            throw UnavailableForLegalReasonsException("Url '$url' unavailable for legal reasons: 451.")
                        }
                        // HttpURLConnection reported these as FileNotFoundException
                        responseCode == 404 || responseCode == 410 -> throw NotFoundException("NOT FOUND during fetch of url $url. Response code $responseCode.")
                        // the server answered, so unlike a network failure this isn't being offline
                        responseCode >= 400 -> throw UgHttpException(responseCode, "Server returned HTTP response code: $responseCode for URL: $url")
                        else -> return@withContext response.body
                    }
                }
            } while (true)

            @Suppress("UNREACHABLE_CODE")
            throw Exception("Unreachable: Could not create authenticated stream.")  // shouldn't get here
        } catch (ex: UnavailableForLegalReasonsException) {
            throw ex  // pass through UnavailableForLegalReasonsExceptions
        } catch (ex: NotFoundException) {
            throw ex
        } catch (ex: UgHttpException) {
            throw ex
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: NoInternetException) {
            throw NoInternetException("Could not fetch $url. No internet.", ex)
        } catch (ex: IOException) {
            // includes not connecting, timeouts and unknown hosts (no internet access)
            throw NoInternetException("Could not fetch $url. IOException (no internet access). ${ex.message}", ex)
        } catch (ex: Exception) {
            // never quote the device ID or API key: this message can reach error reports
            throw Exception("Unexpected exception during fetch of url $url.  Response code $responseCode", ex)
        }
    }

    /**
     * Sets an updated [apiKey], based on the most recent server time.  This needs to be called
     * whenever we get a 498 response code
     *
     * @throws NoInternetException if no internet access
     * @throws Exception if api key could not be updated for an unknown reason
     */
    private suspend fun updateApiKey() {
        apiKey = null
        val serverTime = fetchServerTime()
        apiKey = UgApiKey.apiKey(deviceIdSource.get(), serverTime)

        if (apiKey.isNullOrBlank()) {
            throw Exception("API key update completed without fetching API key.  Server time: $serverTime")
        }
    }

    /**
     * Gets the current server time, for use in API calls
     *
     * @return The current time according to the server
     *
     * @throws NoInternetException if not connected to the internet
     * @throws Exception if time fetch could not be completed for an unknown reason
     */
    private suspend fun fetchServerTime(): String = withContext(Dispatchers.IO) {
        val devId = deviceIdSource.get()
        val lastResult: ServerTimestampType
        val headers = mapOf(
            "Accept" to "application/json",
            "User-Agent" to "UGT_ANDROID/5.10.12 (",  // actual value "UGT_ANDROID/5.10.11 (ONEPLUS A3000; Android 10)". 5.10.11 is the app version.
            "x-ug-client-id" to devId,                // stays constant over time; api key and client id are related to each other.
        )

        val serverTimestamp = try {
            val response = UgHttp.get("https://api.ultimate-guitar.com/api/v1/common/hello", headers)
            if (response.status >= 400) throw UgHttpException(response.status, "Server returned HTTP response code: ${response.status} for the hello handshake")
            response.body.let { body ->
                lastResult = UgJson.serverTimestamp(body)
                lastResult
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: IllegalStateException) {
            throw IllegalStateException("Error converting types while performing hello handshake. Check proguard rules.", ex)
        } catch (ex: SerializationException) {
            throw IllegalStateException("Error converting types while performing hello handshake.", ex)
        } catch (ex: Exception) {
            if (NetworkErrors.isUnknownHost(ex)) throw NoInternetException("Unknown host while performing hello handshake. Probably not connected to the internet.", ex)
            throw Exception( "Unexpected error getting hello handshake (server time). We may not be connected to the internet.", ex)
        }

        // read server time into our date type of choice
        val formattedDateString = UgApiKey.formatServerTime(serverTimestamp.getServerTime())

        AppLog.i(TAG, "Fetched server time: $formattedDateString}")
        return@withContext formattedDateString
    }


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
