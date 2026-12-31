package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Sharing a private tab or a playlist with people, for the ViewModel of its share dialog: making invite links, listing
 * who has access and removing them.
 */
internal class PeopleSharing(
    /** Where the work runs: the ViewModel's scope */
    private val scope: CoroutineScope,
    /** Told when the user uses Pro to invite someone */
    private val account: AccountRepository,
    /** Shows a message to the user, or clears the one shown (null) */
    private val showMessage: (UserMessage?) -> Unit,
    /** What's shared, or null while it can't be yet, when nothing here does anything */
    private val target: () -> Target?,
) {
    /** The tab or playlist being shared */
    interface Target {
        /** What it is, for the log, with its ID but nothing private */
        val logName: String

        /** What a failed invite is reported as */
        val inviteReport: String

        /** Makes an invite link and returns it */
        suspend fun invite(): String

        /** Who it's shared with, besides its author or owner */
        suspend fun peopleWithAccess(): List<SharingRules.Access>

        /** Whether any of its invite links still work */
        suspend fun hasLiveInvites(): Boolean

        /** Cancels its invite links that still work */
        suspend fun cancelInviteLinks()

        /** Takes away the access of the person with [uid] */
        suspend fun remove(uid: String)
    }

    /** The work in progress and its results */
    data class Progress(
        /** The invite link last made here, or null */
        val inviteLink: String? = null,
        /** Whether an invite link is being made */
        val isCreatingInvite: Boolean = false,
        /** A link the screen hasn't sent yet, or null */
        val linkToSend: String? = null,
        /** Who has access, or null until loaded */
        val people: List<SharingRules.Access>? = null,
        /** Whether [people] is loading */
        val isLoadingPeople: Boolean = false,
        /** Why [people] couldn't be loaded, or null */
        val peopleError: Message? = null,
        /** The uids of the people being removed */
        val removing: Set<String> = emptySet(),
        /** Asking before removing someone, or null */
        val confirmingRemoval: RemovePersonUiState? = null,
    )

    /** The current [Progress] */
    private val _progress = MutableStateFlow(Progress())

    /** The work in progress and its results */
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    /** Asks the screen to send [link] */
    fun send(link: String) {
        _progress.update { it.copy(linkToSend = link) }
    }

    /** The screen sent [Progress.linkToSend], so it isn't sent again */
    fun onLinkSent() {
        _progress.update { it.copy(linkToSend = null) }
    }

    /** The dialog says that inviting people needs Pro */
    fun onProNeeded() = account.onProPromptShown(ProFeature.Invite)

    /** Each call makes another, so a link can be sent to one person at a time. */
    fun invite() {
        val target = target() ?: return
        if (_progress.value.isCreatingInvite) return
        _progress.update { it.copy(isCreatingInvite = true) }
        showMessage(null)  // the share dialog shows the last try's error until now
        scope.launch {
            try {
                val link = target.invite()
                _progress.update { it.copy(isCreatingInvite = false, inviteLink = link, linkToSend = link) }
                account.onProFeatureUsed(ProFeature.Invite)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't create an invite to ${target.logName}", target.inviteReport, Message.InviteFailed)
                _progress.update { it.copy(isCreatingInvite = false) }
                showMessage(UserMessage(message, isError = true))
            }
        }
    }

    /** Loads who has access into [Progress.people] */
    fun loadPeople() {
        val target = target() ?: return
        if (_progress.value.isLoadingPeople) return
        _progress.update { it.copy(isLoadingPeople = true, peopleError = null) }
        scope.launch {
            try {
                val people = target.peopleWithAccess()
                _progress.update { it.copy(isLoadingPeople = false, people = people) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't load who has access to ${target.logName}", "access.list", Message.PeopleLoadFailed)
                _progress.update { it.copy(isLoadingPeople = false, peopleError = message) }
            }
        }
    }

    /** Asks before removing the person with [uid] ([Progress.confirmingRemoval]), checking for invite links that still work */
    fun askToRemove(uid: String) {
        val target = target() ?: return
        val person = _progress.value.people?.firstOrNull { it.uid == uid } ?: return
        if (uid in _progress.value.removing) return
        _progress.update { it.copy(confirmingRemoval = RemovePersonUiState(person)) }
        scope.launch {
            val hasLinks = try {
                target.hasLiveInvites()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't check for invites to ${target.logName}", ex)
                null
            }
            _progress.update { p ->
                val asking = p.confirmingRemoval?.takeIf { it.person.uid == uid } ?: return@update p
                p.copy(confirmingRemoval = asking.copy(hasLiveInvites = hasLinks, checkFailed = hasLinks == null))
            }
        }
    }

    /** Closes the question without removing anyone */
    fun onRemoveDismissed() {
        _progress.update { it.copy(confirmingRemoval = null) }
    }

    /** Removes the person asked about, doing [links] with the live invite links (Keep if none are known to work) */
    fun onRemoveConfirmed(links: InviteLinksChoice) {
        val asking = _progress.value.confirmingRemoval ?: return
        _progress.update { it.copy(confirmingRemoval = null) }
        remove(asking.person.uid, if (asking.hasLiveInvites == true) links else InviteLinksChoice.Keep)
    }

    /**
     * Unless [links] is Keep, the invite links that still work are cancelled first: if removing them then
     * fails, they can't come back while it's tried again.
     */
    private fun remove(uid: String, links: InviteLinksChoice) {
        val target = target() ?: return
        if (uid in _progress.value.removing) return
        _progress.update { it.copy(removing = it.removing + uid) }
        scope.launch {
            try {
                // cancelling the links may only reach the server once back online; removing them still goes on
                val linksQueued = links != InviteLinksChoice.Keep && queued { target.cancelInviteLinks() }
                val removalQueued = queued { target.remove(uid) }
                _progress.update { it.copy(removing = it.removing - uid, people = it.people?.filter { person -> person.uid != uid }) }
                if (linksQueued || removalQueued) {
                    // shown as done, which it will be once the device is back online
                    showMessage(UserMessage(Message.SharingQueued))
                } else if (links == InviteLinksChoice.Replace) {
                    invite()
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't remove someone from ${target.logName}", "access.remove", Message.AccessRemoveFailed)
                _progress.update { it.copy(removing = it.removing - uid) }
                showMessage(UserMessage(message, isError = true))
            }
        }
    }

    /** Whether [write] only reaches the server once the device is back online ([WriteQueuedException]) */
    private suspend fun queued(write: suspend () -> Unit): Boolean = try {
        write()
        false
    } catch (ex: WriteQueuedException) {
        true
    }
}
