package com.gbros.tabslite.data.sync

import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.TabsBackend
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

/** Tests of [withWriteTimeout], [withQueuedWriteTimeout] and [joinWithInvite] */
class SharingWritesTest {
    /** An invite that expires at 1000 ms */
    private val invite = SharingRules.Invite(by = "alice", expiresAtMs = 1000)

    @Test
    fun aWriteThatTimesOutIsANoInternetFailure() = runTest {
        assertFailsWith<TabsBackend.NoInternetException> { withWriteTimeout { awaitCancellation() } }
    }

    @Test
    fun aQueuedWriteThatTimesOutIsSentOnceBackOnlineRatherThanFailed() = runTest {
        assertFailsWith<WriteQueuedException> { withQueuedWriteTimeout { awaitCancellation() } }
    }

    @Test
    fun aWriteThatFailsKeepsItsOwnFailure() = runTest {
        assertFailsWith<IllegalStateException> { withWriteTimeout { throw IllegalStateException("refused") } }
        assertFailsWith<IllegalStateException> { withQueuedWriteTimeout { throw IllegalStateException("refused") } }
    }

    @Test
    fun cancellingTheCallerCancelsTheWriteRatherThanFailingIt() = runTest {
        val started = CompletableDeferred<Unit>()
        var thrown: Throwable? = null
        val job = launch {
            try {
                withQueuedWriteTimeout {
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
        assertEquals("done", withWriteTimeout { "done" })
        assertEquals("done", withQueuedWriteTimeout { "done" })
    }

    @Test
    fun aLiveInviteIsJoinedWithByWhoMadeIt() = runTest {
        var joined: SharingRules.Via.Invite? = null
        joinWithInvite("tab x", "secret", invite, nowMs = 999) { joined = it }
        assertEquals(SharingRules.Via.Invite("secret", "alice"), joined)
    }

    @Test
    fun aMissingExpiredOrRefusedInviteSaysWhy() = runTest {
        suspend fun problem(invite: SharingRules.Invite?, nowMs: Long, join: suspend () -> Unit = {}) =
            assertFailsWith<SharingException> { joinWithInvite("tab x", "secret", invite, nowMs) { join() } }.problem

        assertEquals(SharingProblem.InviteNotWorking, problem(invite = null, nowMs = 0))
        assertEquals(SharingProblem.InviteExpired, problem(invite, nowMs = 1000))
        assertEquals(SharingProblem.InviteNotWorking, problem(invite, nowMs = 0) { throw AccessDeniedException("refused") })
    }
}
