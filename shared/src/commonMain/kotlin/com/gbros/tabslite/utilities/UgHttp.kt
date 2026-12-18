package com.gbros.tabslite.utilities

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders

/**
 * Every request has a connect and read timeout, so a server that stops answering fails the request
 * instead of holding it (and the API key lock the handshake runs under) forever.
 */
internal object UgHttp {
    /** A response's status code and body */
    class Response(
        /** The HTTP status code */
        val status: Int,
        /** The body as text */
        val body: String,
    )

    /** How long a request waits to connect unless it says otherwise */
    const val DEFAULT_CONNECT_TIMEOUT_MS = 15_000L

    /** Between bytes of the response */
    const val DEFAULT_READ_TIMEOUT_MS = 30_000L

    /** The HTTP client every request goes through */
    private val client = platformHttpClient()

    /** GETs [url] with [headers], sending the platform's User-Agent unless [headers] has one */
    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Long = DEFAULT_READ_TIMEOUT_MS,
    ): Response {
        val response = client.get(url) {
            if (HttpHeaders.UserAgent !in headers) platformUserAgent?.let { header(HttpHeaders.UserAgent, it) }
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
 * Needs the [io.ktor.client.plugins.HttpTimeout] plugin for each request's timeouts, redirects
 * followed, and no exception for error statuses.
 */
internal expect fun platformHttpClient(): HttpClient

/** Sent by requests without a User-Agent of their own; null if the engine already sends it. */
internal expect val platformUserAgent: String?
