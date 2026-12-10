package com.gbros.tabslite.utilities

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout

internal actual fun ugHttpClient(): HttpClient = HttpClient(Darwin) {
    install(HttpTimeout)
    expectSuccess = false
}

internal actual object PlatformInfo {
    // NSURLSession sends the app's own User-Agent
    actual val defaultUserAgent: String? = null
}
