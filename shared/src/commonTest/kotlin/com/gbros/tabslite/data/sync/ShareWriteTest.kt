package com.gbros.tabslite.data.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Sharing writes ([shareWrite]) that fail or time out are shown to the user; a screen closing
 * (its coroutine being cancelled) isn't a failure
 */
class ShareWriteTest {
    @Test
    fun aWriteThatTimesOutIsAShareFailure() = runTest {
        val ex = assertFailsWith<ShareException> {
            shareWrite(TIMEOUT_MS, "log", "Couldn't share") { awaitCancellation() }
        }
        assertEquals("Couldn't share", ex.message)
    }

    @Test
    fun aWriteThatFailsIsAShareFailure() = runTest {
        assertFailsWith<ShareException> {
            shareWrite(TIMEOUT_MS, "log", "Couldn't share") { throw IllegalStateException("offline") }
        }
    }

    @Test
    fun cancellingTheCallerCancelsTheWriteRatherThanFailingIt() = runTest {
        val started = CompletableDeferred<Unit>()
        var thrown: Throwable? = null
        val job = launch {
            try {
                shareWrite(TIMEOUT_MS, "log", "Couldn't share") {
                    started.complete(Unit)
                    awaitCancellation()
                }
            } catch (ex: Throwable) {
                thrown = ex
                throw ex
            }
        }
        started.await()

        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertIs<CancellationException>(thrown)
    }

    @Test
    fun aWriteThatSucceedsReturnsItsResult() = runTest {
        assertEquals("done", shareWrite(TIMEOUT_MS, "log", "Couldn't share") { "done" })
    }

    private companion object {
        const val TIMEOUT_MS = 15_000L
    }
}
