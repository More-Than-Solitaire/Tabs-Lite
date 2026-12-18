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

/** Tests of how [UltimateGuitarApi] gets and refreshes its API key */
class UltimateGuitarApiKeyTest {
    /** The real [UltimateGuitarApi.http], put back after each test */
    private val originalHttp = UltimateGuitarApi.http
    /** Guards the fake server's counters and lists against concurrent requests */
    private val lock = Mutex()
    /** The time the fake server's `/common/hello` answers with, in epoch seconds */
    private var serverEpochSeconds = 0L
    /** How many `/common/hello` requests the fake server has had */
    private var helloCalls = 0
    /** How many requests have arrived with [staleKey] */
    private var staleArrivals = 0
    /** The key the fake server refuses with status 498, or null to accept every key */
    private var staleKey: String? = null
    /** The API key of each request other than `/common/hello`, in order */
    private val keysSent = mutableListOf<String>()
    /** Completes once two requests with [staleKey] have arrived, releasing their refusals */
    private val bothRefused = CompletableDeferred<Unit>()

    /** Forgets the API key and puts the fake server in place of [UltimateGuitarApi.http] */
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

    /** Puts back the real [UltimateGuitarApi.http] and forgets the API key the fake server gave */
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
