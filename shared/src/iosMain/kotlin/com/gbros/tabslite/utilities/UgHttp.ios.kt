package com.gbros.tabslite.utilities

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout

internal actual fun platformHttpClient(): HttpClient = HttpClient(Darwin) {
    install(HttpTimeout)
    expectSuccess = false
}

// NSURLSession sends the app's own User-Agent
internal actual val platformUserAgent: String? = null
