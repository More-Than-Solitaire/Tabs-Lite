package com.gbros.tabslite.utilities

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders

/**
 * HTTP GETs to ultimate-guitar.com. Each platform supplies the engine ([ugHttpClient]: OkHttp on
 * Android, Darwin on iOS); the rest of the client is multiplatform.
 *
 * Every request has a connect and read timeout ([DEFAULT_CONNECT_TIMEOUT_MS] and
 * [DEFAULT_READ_TIMEOUT_MS] unless it sets shorter ones), so a server that stops answering fails the
 * request instead of holding it (and the API key lock the handshake runs under) forever. Redirects are
 * followed, and the platform's default User-Agent is sent unless one is given.
 */
internal object UgHttp {
    /**
     * A response's status code and body, read as UTF-8 unless the server says otherwise
     */
    class Response(val status: Int, val body: String)

    /** How long a request waits to connect unless it says otherwise */
    const val DEFAULT_CONNECT_TIMEOUT_MS = 15_000L

    /** How long a request waits between bytes of the response unless it says otherwise */
    const val DEFAULT_READ_TIMEOUT_MS = 30_000L

    private val client = ugHttpClient()

    /**
     * The User-Agent HttpURLConnection sent by default, e.g. `Dalvik/2.1.0 (Linux; U; Android 16; ...)`
     */
    private val defaultUserAgent: String? = PlatformInfo.defaultUserAgent

    /**
     * GET [url] with [headers]
     *
     * @param connectTimeoutMs how long to wait to connect
     * @param readTimeoutMs how long to wait between bytes of the response
     * @throws kotlinx.io.IOException if the request couldn't be made (see [NetworkErrors])
     */
    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Long = DEFAULT_READ_TIMEOUT_MS,
    ): Response {
        val response = client.get(url) {
            if (HttpHeaders.UserAgent !in headers) defaultUserAgent?.let { header(HttpHeaders.UserAgent, it) }
            headers.forEach { (name, value) -> header(name, value) }
            timeout {
                connectTimeoutMillis = connectTimeoutMs
                socketTimeoutMillis = readTimeoutMs
            }
        }
        return Response(response.status.value, response.bodyAsText())
    }
}

/**
 * The HTTP client [UgHttp] uses, on the platform's engine: the [io.ktor.client.plugins.HttpTimeout]
 * plugin for each request's timeouts, redirects followed, and no exception for error statuses
 */
internal expect fun ugHttpClient(): HttpClient

/**
 * What the shared code needs to know about the device it runs on
 */
internal expect object PlatformInfo {
    /**
     * The User-Agent the platform's own HTTP stack sends, e.g. `Dalvik/2.1.0 (Linux; U; Android 16; ...)`
     */
    val defaultUserAgent: String?
}
