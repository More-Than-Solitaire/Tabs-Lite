package com.gbros.tabslite.data.sync

import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** Why sharing with a link, inviting someone, or joining with an invite can't be done, so the screen can say so */
enum class SharingProblem {
    /** Nobody is signed in */
    SignInNeeded,

    /** Sharing playlists and creating invites need Tabs Lite Pro */
    ProNeeded,

    /** A playlist that can't be shared, or a tab that isn't private, was taken down, or isn't shared with the user any more */
    NotShareable,

    /** A playlist shared with a link can't also be shared with people */
    SharedWithLink,

    /** A playlist shared with people can't also be shared with a link */
    SharedWithPeople,

    /** Anyone with the playlist's link could see the private tabs in it */
    PrivateTabs,

    /** The invite has expired */
    InviteExpired,

    /** Deleted, the link is wrong, or what it opens can't be joined any more */
    InviteNotWorking,
}

/** Sharing, inviting someone or joining can't be done, for the reason [problem]. The message is only for logs: the screen shows the text for [problem]. */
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

/**
 * Joins [target] ("tab x", for logs) by running [join], a write Firestore queues offline, if [invite], read with [secret], works at [nowMs].
 * @throws SharingException if the invite is missing or expired, or the server refuses it
 * @throws WriteQueuedException if the server didn't answer in time; they've joined once it does
 */
internal suspend fun joinWithInvite(target: String, secret: String, invite: SharingRules.Invite?, nowMs: Long, join: suspend (SharingRules.Via.Invite) -> Unit) {
    when (val check = SharingRules.checkInvite(invite, nowMs)) {
        SharingRules.InviteCheck.Missing -> throw SharingException(SharingProblem.InviteNotWorking, "No such invite to $target")
        SharingRules.InviteCheck.Expired -> throw SharingException(SharingProblem.InviteExpired, "The invite to $target expired")
        is SharingRules.InviteCheck.Live -> try {
            withQueuedWriteTimeout { join(SharingRules.Via.Invite(secret, check.by)) }
        } catch (ex: AccessDeniedException) {
            throw SharingException(SharingProblem.InviteNotWorking, "The server refused joining $target", ex)
        }
    }
}

/** How long a write waits for the server to answer before giving up, in milliseconds */
internal const val SERVER_WRITE_TIMEOUT_MS = 15_000L
