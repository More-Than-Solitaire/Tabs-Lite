package com.gbros.tabslite.data.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.fail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class RetryWithBackoffTest {
    @Test
    fun waitsTwiceAsLongEachTimeUpToFiveMinutes() = runTest {
        val waits = mutableListOf<Long>()
        var tries = 0

        val result = retryWithBackoff(onFailure = { _, waitMs -> waits += waitMs }) {
            if (tries++ < 8) throw IllegalStateException("try $tries")
            "done"
        }

        assertEquals("done", result)
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 80_000L, 160_000L, 300_000L, 300_000L), waits)
        assertEquals(waits.sum(), currentTime)
    }

    @Test
    fun cancellationIsntRetried() = runTest {
        assertFailsWith<CancellationException> {
            retryWithBackoff(onFailure = { _, _ -> fail("cancellation isn't a failure") }) { throw CancellationException("signed out") }
        }
        assertEquals(0, currentTime)
    }
}
