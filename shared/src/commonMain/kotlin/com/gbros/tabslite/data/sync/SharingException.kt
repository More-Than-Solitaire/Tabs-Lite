package com.gbros.tabslite.data.sync

import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Why inviting someone, or joining with an invite, didn't happen, so the screen can say so
 */
enum class SharingProblem {
    /** Nobody is signed in */
    SignInNeeded,

    /** Creating invites needs Tabs Lite Pro */
    ProNeeded,

    /** This can't be shared with people: it isn't private, it was taken down, or it isn't shared with the user any more */
    NotShareable,

    /** The playlist is shared with a link, so it can't also be shared with people */
    SharedWithLink,

    /** The invite has expired */
    InviteExpired,

    /** The invite was deleted, the link is wrong, or what it opens can't be joined any more */
    InviteNotWorking,
}

/**
 * Inviting someone or joining with an invite didn't happen, for a reason the user can act on
 */
class SharingException(val problem: SharingProblem, message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Run a write that waits for the server, giving up after [SERVER_WRITE_TIMEOUT_MS]: Firestore holds
 * writes made offline until the device reconnects, which can be much later
 *
 * @throws TabsBackend.NoInternetException if the server didn't answer in time
 */
internal suspend fun <T> withWriteTimeout(write: suspend () -> T): T = try {
    withTimeout(SERVER_WRITE_TIMEOUT_MS) { write() }
} catch (ex: TimeoutCancellationException) {
    throw TabsBackend.NoInternetException("The server didn't answer", ex)
}

/**
 * A write was sent, but the server didn't confirm it in time, most likely because the device is
 * offline. Firestore can't take back a write it has queued: it keeps it and sends it once the
 * device is back online, so the change takes effect then (unless the server refuses it). The user
 * is told so, rather than that it failed, and the screen shows the change as made.
 */
class WriteQueuedException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Run [write], a Firestore write that Firestore queues while offline (not a transaction, which
 * fails offline), waiting at most [SERVER_WRITE_TIMEOUT_MS] for the server to confirm it. Anything
 * it reads first must be read from the server, which fails at once offline, so a timeout means the
 * write was sent.
 *
 * @throws WriteQueuedException if the server didn't confirm it in time
 */
internal suspend fun <T> withQueuedWriteTimeout(write: suspend () -> T): T = try {
    withTimeout(SERVER_WRITE_TIMEOUT_MS) { write() }
} catch (ex: TimeoutCancellationException) {
    throw WriteQueuedException("The server didn't confirm the write in time; it's sent once the device is back online", ex)
}

/** How long a write to share something waits for the server to accept it */
internal const val SERVER_WRITE_TIMEOUT_MS = 15_000L
