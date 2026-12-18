package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.sync.ShareProblem
import com.gbros.tabslite.data.sync.SharingException
import com.gbros.tabslite.data.sync.SharingProblem
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TabsBackend

/**
 * What to tell the user when inviting people, joining with an invite, or changing who has access
 * failed with [ex]. Failures the user can't act on are reported, as [what].
 *
 * @param logMessage what failed, for the log; never a secret, uid or name
 * @param fallback the message for an unexpected failure
 */
internal fun sharingFailureMessage(ex: Exception, logTag: String, logMessage: String, what: String, fallback: Message): Message = when {
    ex is SharingException -> {
        AppLog.i(logTag, "$logMessage: ${ex.problem}")
        when (ex.problem) {
            SharingProblem.SignInNeeded, SharingProblem.ProNeeded -> Message.InviteProNeeded
            SharingProblem.NotShareable -> Message.InviteNotShareable
            SharingProblem.SharedWithLink -> Message.PlaylistSharedWithLink
            SharingProblem.InviteExpired -> Message.InviteExpired
            SharingProblem.InviteNotWorking -> Message.InviteNotWorking
        }
    }
    ex is WriteQueuedException -> {
        AppLog.i(logTag, "$logMessage yet: it's sent once the device is back online")
        Message.SharingQueued
    }
    ex is TabsBackend.NoInternetException || ErrorReports.isExpected(ex) -> {
        AppLog.i(logTag, "$logMessage: offline", ex)
        Message.SharingNoInternet
    }
    else -> {
        ErrorReports.unexpected(logTag, logMessage, ex, what)
        fallback
    }
}

/**
 * What to tell the user when a playlist couldn't be shared or unshared because of this problem
 */
internal fun ShareProblem.message(): Message = when (this) {
    ShareProblem.SignInNeeded -> Message.PlaylistShareSignInNeeded
    ShareProblem.ProNeeded -> Message.PlaylistShareProNeeded
    ShareProblem.NotShareable -> Message.PlaylistNotShareable
    ShareProblem.ShareFailed -> Message.PlaylistShareFailed
    ShareProblem.UnshareFailed -> Message.PlaylistUnshareFailed
    ShareProblem.PrivateTabs -> Message.PrivateTabInSharedPlaylist
    ShareProblem.SharedWithPeople -> Message.PlaylistSharedWithPeople
}
