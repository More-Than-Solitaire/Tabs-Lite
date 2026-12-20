package com.gbros.tabslite.utilities

import io.ktor.client.HttpClient

/** How long a request waits to connect unless it sets its own timeout, in milliseconds */
internal const val DEFAULT_CONNECT_TIMEOUT_MS = 15_000L

/** How long a request may wait between bytes unless it sets its own timeout, in milliseconds */
internal const val DEFAULT_READ_TIMEOUT_MS = 30_000L

/**
 * Needs the [io.ktor.client.plugins.HttpTimeout] plugin for each request's timeouts, redirects
 * followed, and no exception for error statuses.
 */
internal expect fun platformHttpClient(): HttpClient
