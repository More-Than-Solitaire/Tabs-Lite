package com.gbros.tabslite.data.sync

import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

enum class SharingProblem {
    SignInNeeded,

    /** Creating invites needs Tabs Lite Pro */
    ProNeeded,

    /** It isn't private, it was taken down, or it isn't shared with the user any more */
    NotShareable,

    /** A playlist shared with a link can't also be shared with people */
    SharedWithLink,

    InviteExpired,

    /** Deleted, the link is wrong, or what it opens can't be joined any more */
    InviteNotWorking,
}

class SharingException(val problem: SharingProblem, message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Firestore holds writes made offline until the device reconnects, which can be much later.
 * @throws TabsBackend.NoInternetException if the server didn't answer in time
 */
internal suspend fun <T> withWriteTimeout(write: suspend () -> T): T = try {
    withTimeout(SERVER_WRITE_TIMEOUT_MS) { write() }
} catch (ex: TimeoutCancellationException) {
    throw TabsBackend.NoInternetException("The server didn't answer", ex)
}

/**
 * Firestore can't take back a write it has queued: it sends it once the device is back online, so the
 * user is told so, rather than that it failed, and the screen shows the change as made.
 */
class WriteQueuedException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * [write] must be one Firestore queues offline (not a transaction, which fails offline), and read anything
 * first from the server, which fails at once offline, so a timeout means the write was sent.
 */
internal suspend fun <T> withQueuedWriteTimeout(write: suspend () -> T): T = try {
    withTimeout(SERVER_WRITE_TIMEOUT_MS) { write() }
} catch (ex: TimeoutCancellationException) {
    throw WriteQueuedException("The server didn't confirm the write in time; it's sent once the device is back online", ex)
}

internal const val SERVER_WRITE_TIMEOUT_MS = 15_000L
