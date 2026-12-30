package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.sync.SharingException
import com.gbros.tabslite.data.sync.SharingProblem
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TabsBackend

/**
 * What to tell the user about [ex]; unexpected failures are reported as [what], and shown as [fallback]. [logMessage] goes in the log, so
 * it's never a secret, uid or name. [withLink] is for sharing a playlist with a link, rather than with people.
 */
internal fun sharingFailureMessage(ex: Exception, logTag: String, logMessage: String, what: String, fallback: Message, withLink: Boolean = false): Message = when {
    ex is SharingException -> {
        AppLog.i(logTag, "$logMessage: ${ex.problem}")
        ex.problem.message(withLink)
    }
    ex is WriteQueuedException -> {
        AppLog.i(logTag, "$logMessage yet: it's sent once the device is back online")
        Message.SharingQueued
    }
    ex is TabsBackend.NoInternetException || ErrorReports.isExpected(ex) -> {
        AppLog.i(logTag, "$logMessage: offline", ex)
        // the messages about links say to check the connection themselves
        if (withLink) fallback else Message.SharingNoInternet
    }
    else -> {
        ErrorReports.unexpected(logTag, logMessage, ex, what)
        fallback
    }
}

/** What to tell the user about this problem with sharing a playlist with a link ([withLink]), or with inviting people or joining */
private fun SharingProblem.message(withLink: Boolean): Message = when (this) {
    SharingProblem.SignInNeeded -> if (withLink) Message.PlaylistShareSignInNeeded else Message.InviteProNeeded
    SharingProblem.ProNeeded -> if (withLink) Message.PlaylistShareProNeeded else Message.InviteProNeeded
    SharingProblem.NotShareable -> if (withLink) Message.PlaylistNotShareable else Message.InviteNotShareable
    SharingProblem.SharedWithLink -> Message.PlaylistSharedWithLink
    SharingProblem.SharedWithPeople -> Message.PlaylistSharedWithPeople
    SharingProblem.PrivateTabs -> Message.PrivateTabInSharedPlaylist
    SharingProblem.InviteExpired -> Message.InviteExpired
    SharingProblem.InviteNotWorking -> Message.InviteNotWorking
}
