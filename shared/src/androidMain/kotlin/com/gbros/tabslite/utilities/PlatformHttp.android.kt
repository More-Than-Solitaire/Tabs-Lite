package com.gbros.tabslite.utilities

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import java.util.concurrent.TimeUnit

internal actual fun platformHttpClient(): HttpClient = HttpClient(OkHttp) {
    engine {
        config {
            // requests set their own with HttpTimeout; these only bound one that doesn't
            connectTimeout(DEFAULT_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            readTimeout(DEFAULT_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            writeTimeout(DEFAULT_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }
    }
    install(HttpTimeout)
    expectSuccess = false
}
