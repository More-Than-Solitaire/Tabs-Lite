package com.gbros.tabslite.utilities

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UltimateGuitarApiKeyTest {
    private val originalHttp = UltimateGuitarApi.http
    private val lock = Mutex()
    private var serverEpochSeconds = 0L
    private var helloCalls = 0
    private var staleArrivals = 0
    private var staleKey: String? = null
    private val keysSent = mutableListOf<String>()
    private val bothRefused = CompletableDeferred<Unit>()

    @BeforeTest
    fun setUp() {
        UltimateGuitarApi.forgetApiKeyForTesting()
        UltimateGuitarApi.http = { url, headers, _, _ ->
            if (url.endsWith("/common/hello")) {
                lock.withLock { helloCalls++ }
                UgHttp.Response(200, """{"timestamp": $serverEpochSeconds}""")
            } else {
                val key = headers.getValue("x-ug-api-key")
                lock.withLock { keysSent += key }
                if (key == staleKey) {
                    // hold the refusal until both requests have been sent, so both see the key as expired
                    if (lock.withLock { ++staleArrivals } == 2) bothRefused.complete(Unit)
                    bothRefused.await()
                    UgHttp.Response(498, "")
                } else {
                    UgHttp.Response(200, "[]")
                }
            }
        }
    }

    @AfterTest
    fun tearDown() {
        UltimateGuitarApi.http = originalHttp
        UltimateGuitarApi.forgetApiKeyForTesting()
    }

    @Test
    fun twoRequestsThatFindTheKeyExpiredRefreshItOnce() = runTest {
        UltimateGuitarApi.fetchTopTabs()
        assertEquals(1, helloCalls)
        staleKey = keysSent.single()

        // an hour later the server refuses that key; two requests are in flight with it
        serverEpochSeconds += 3600
        listOf(async { UltimateGuitarApi.fetchTopTabs() }, async { UltimateGuitarApi.fetchTopTabs() }).awaitAll()

        assertEquals(2, helloCalls, "one handshake at the start and one refresh, not one per request")
        assertTrue(keysSent.none { it.isEmpty() }, "no request goes out without a key")
    }
}
