package com.gbros.tabslite.utilities

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import java.util.concurrent.TimeUnit

internal actual fun ugHttpClient(): HttpClient = HttpClient(OkHttp) {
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

internal actual object PlatformInfo {
    actual val defaultUserAgent: String? = System.getProperty("http.agent")
}
