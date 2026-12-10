package com.gbros.tabslite.utilities

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders

/**
 * HTTP GETs to ultimate-guitar.com. Each platform supplies the engine ([ugHttpClient]: OkHttp on
 * Android); the rest of the client is multiplatform.
 *
 * Requests behave like the `HttpURLConnection` calls they replaced: no timeouts unless a request
 * sets them, redirects followed, and the platform's default User-Agent unless one is given.
 */
internal object UgHttp {
    /**
     * A response's status code and body, read as UTF-8 unless the server says otherwise
     */
    class Response(val status: Int, val body: String)

    private val client = ugHttpClient()

    /**
     * The User-Agent HttpURLConnection sent by default, e.g. `Dalvik/2.1.0 (Linux; U; Android 16; ...)`
     */
    private val defaultUserAgent: String? = PlatformInfo.defaultUserAgent

    /**
     * GET [url] with [headers]
     *
     * @param connectTimeoutMs how long to wait to connect, or null for no limit
     * @param readTimeoutMs how long to wait between bytes of the response, or null for no limit
     * @throws kotlinx.io.IOException if the request couldn't be made (see [NetworkErrors])
     */
    suspend fun get(url: String, headers: Map<String, String> = emptyMap(), connectTimeoutMs: Long? = null, readTimeoutMs: Long? = null): Response {
        val response = client.get(url) {
            if (HttpHeaders.UserAgent !in headers) defaultUserAgent?.let { header(HttpHeaders.UserAgent, it) }
            headers.forEach { (name, value) -> header(name, value) }
            if (connectTimeoutMs != null || readTimeoutMs != null) {
                timeout {
                    connectTimeoutMs?.let { connectTimeoutMillis = it }
                    readTimeoutMs?.let { socketTimeoutMillis = it }
                }
            }
        }
        return Response(response.status.value, response.bodyAsText())
    }
}

/**
 * The HTTP client [UgHttp] uses, on the platform's engine: no timeouts unless a request sets them
 * (it has the [io.ktor.client.plugins.HttpTimeout] plugin for that), redirects followed, and no
 * exception for error statuses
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
