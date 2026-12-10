package com.gbros.tabslite.utilities

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import java.util.concurrent.TimeUnit

/**
 * HTTP GETs to ultimate-guitar.com. The OkHttp engine is the Android choice; the rest of the client
 * is multiplatform.
 *
 * Requests behave like the `HttpURLConnection` calls they replaced: no timeouts unless a request
 * sets them, redirects followed, and the platform's default User-Agent unless one is given.
 */
internal object UgHttp {
    /**
     * A response's status code and body, read as UTF-8 unless the server says otherwise
     */
    class Response(val status: Int, val body: String)

    private val client = HttpClient(OkHttp) {
        engine {
            config {
                // HttpURLConnection's defaults: wait as long as it takes
                connectTimeout(0, TimeUnit.MILLISECONDS)
                readTimeout(0, TimeUnit.MILLISECONDS)
                writeTimeout(0, TimeUnit.MILLISECONDS)
            }
        }
        install(HttpTimeout)
        expectSuccess = false
    }

    /**
     * The User-Agent HttpURLConnection sent by default, e.g. `Dalvik/2.1.0 (Linux; U; Android 16; ...)`
     */
    private val defaultUserAgent: String? = System.getProperty("http.agent")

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
