package com.gbros.tabslite.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What sharing a private tab with people shows */
data class TabSharingUiState(
    /** Whether the signed in user wrote the tab */
    val isAuthor: Boolean = false,
    /** Whether the signed in user has Pro, which making an invite link needs */
    val isPro: Boolean = false,
    /** Whether Pro features are shown at all in this edition, locked or not */
    val proAvailable: Boolean = true,
    /** The number of uids in the tab's readers, or 0 before the tab loads */
    val readerCount: Int = 0,
    /** The invite link last made here, or null */
    val inviteLink: String? = null,
    /** Whether an invite link is being made */
    val isCreatingInvite: Boolean = false,

    /** For the screen to send once; call [TabSharingViewModel.onLinkSent] after sending it */
    val linkToSend: String? = null,
    /** Besides its author, for its author; null until loaded */
    val people: List<SharingRules.Access>? = null,
    /** Whether [people] is loading */
    val isLoadingPeople: Boolean = false,
    /** Why [people] couldn't be loaded, or null; [TabSharingViewModel.loadPeople] tries again */
    val peopleError: Message? = null,
    /** The uids of the people being removed */
    val removing: Set<String> = emptySet(),
    /** Asking before removing someone, or null */
    val confirmingRemoval: RemovePersonUiState? = null,
    /** Whether the user is leaving the tab */
    val isLeaving: Boolean = false,
    /** Whether the user left the tab from here, removing themselves from its readers */
    val hasLeft: Boolean = false,
    /** An error to show, or null; cleared by [TabSharingViewModel.onMessageShown] */
    val message: UserMessage? = null,
    /** Whether the author has no Pro, so nobody they shared the tab with can open it until they have it again */
    val isPaused: Boolean = false,
) {
    /** Whether to show who has access, and let the author remove them */
    val showsPeople: Boolean get() = isAuthor && !isPaused
    /** Whether making an invite link is marked as a Pro feature */
    val showProBadge: Boolean get() = proAvailable
}

/** Sharing private tab [tabId]: invite links, and for its author, who has access and removing them; others can leave it */
class TabSharingViewModel(
    /** The tab being shared */
    private val tabId: String,
    /** Makes invites and changes who can read the tab */
    private val tabs: TabRepository,
    playlists: PlaylistRepository,
    /** The signed in user and whether they have Pro */
    private val account: AccountRepository,
) : ViewModel() {

    /** What this screen keeps track of itself, rather than reading from the tab or account */
    private data class Progress(
        /** The invite link last made here, or null */
        val inviteLink: String? = null,
        /** Whether an invite link is being made */
        val isCreatingInvite: Boolean = false,
        /** An invite link the screen hasn't sent yet, or null */
        val linkToSend: String? = null,
        /** Who has access besides the author, or null until loaded */
        val people: List<SharingRules.Access>? = null,
        /** Whether [people] is loading */
        val isLoadingPeople: Boolean = false,
        /** Why [people] couldn't be loaded, or null */
        val peopleError: Message? = null,
        /** The uids of the people being removed */
        val removing: Set<String> = emptySet(),
        /** Asking before removing someone, or null */
        val confirmingRemoval: RemovePersonUiState? = null,
        /** Whether the user is leaving the tab */
        val isLeaving: Boolean = false,
        /** Whether the user left the tab from here */
        val hasLeft: Boolean = false,
        /** An error to show, or null */
        val message: UserMessage? = null,
    )

    /** This screen's own [Progress] */
    private val progress = MutableStateFlow(Progress())

    /** The tab as stored on this device, or null while there's none */
    private val tab: StateFlow<Tab?> = playlists.observeTabWithFavoriteTranspose(tabId).map { it?.tab }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What the screen shows */
    val state: StateFlow<TabSharingUiState> = combine(tab, account.signedInUid, account.isPlus, account.isSharingOn, progress) { tab, uid, isPro, isSharingOn, progress ->
        TabSharingUiState(
            isAuthor = tab?.isWrittenBy(uid) == true,
            isPro = isPro,
            proAvailable = account.proAvailable,
            readerCount = tab?.readers?.size ?: 0,
            inviteLink = progress.inviteLink,
            isCreatingInvite = progress.isCreatingInvite,
            linkToSend = progress.linkToSend,
            people = progress.people,
            isLoadingPeople = progress.isLoadingPeople,
            peopleError = progress.peopleError,
            removing = progress.removing,
            confirmingRemoval = progress.confirmingRemoval?.copy(canMakeNewLink = isPro),
            isLeaving = progress.isLeaving,
            hasLeft = progress.hasLeft,
            message = progress.message,
            isPaused = !isSharingOn,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TabSharingUiState(proAvailable = account.proAvailable))

    /** Each tap makes another, so a link can be sent to one person at a time. */
    fun createInvite() {
        val tab = tab.value ?: return
        if (progress.value.isCreatingInvite) return
        progress.update { it.copy(isCreatingInvite = true, message = null) }
        viewModelScope.launch {
            try {
                val link = tabs.invite(tab, account.signedInUid.value, account.isPlus.value)
                progress.update { it.copy(inviteLink = link, linkToSend = link, isCreatingInvite = false) }
                account.onProFeatureUsed()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't create an invite to tab $tabId", "tab.invite", Message.InviteFailed)
                progress.update { it.copy(isCreatingInvite = false, message = UserMessage(message, isError = true)) }
            }
        }
    }

    /** Loads who has access into [TabSharingUiState.people]; only for the tab's author */
    fun loadPeople() {
        val tab = tab.value ?: return
        if (!tab.isWrittenBy(account.signedInUid.value) || progress.value.isLoadingPeople) return
        progress.update { it.copy(isLoadingPeople = true, peopleError = null) }
        viewModelScope.launch {
            try {
                val people = tabs.peopleWithAccess(tab)
                progress.update { it.copy(people = people, isLoadingPeople = false) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't load who has access to tab $tabId", "access.list", Message.PeopleLoadFailed)
                progress.update { it.copy(isLoadingPeople = false, peopleError = message) }
            }
        }
    }

    /** Leaves the invite links as they are ([askToRemovePerson] asks first) */
    fun removePerson(uid: String) = removePerson(uid, InviteLinksChoice.Keep)

    /** Asks before removing [uid], checking for invite links that still work: [TabSharingUiState.confirmingRemoval] */
    fun askToRemovePerson(uid: String) {
        val tab = tab.value ?: return
        val person = progress.value.people?.firstOrNull { it.uid == uid } ?: return
        if (uid in progress.value.removing) return
        progress.update { it.copy(confirmingRemoval = RemovePersonUiState(person)) }
        viewModelScope.launch {
            val hasLinks = try {
                tabs.hasLiveInvites(tab)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't check for invites to tab $tabId", ex)
                null
            }
            progress.update { p ->
                val asking = p.confirmingRemoval?.takeIf { it.person.uid == uid } ?: return@update p
                p.copy(confirmingRemoval = asking.copy(hasLiveInvites = hasLinks, checkFailed = hasLinks == null))
            }
        }
    }

    /** Closes the question without removing anyone */
    fun onRemovePersonDismissed() {
        progress.update { it.copy(confirmingRemoval = null) }
    }

    /** Removes the person asked about, doing [links] with the live invite links (Keep if none are known to work) */
    fun onRemovePersonConfirmed(links: InviteLinksChoice) {
        val asking = progress.value.confirmingRemoval ?: return
        progress.update { it.copy(confirmingRemoval = null) }
        removePerson(asking.person.uid, if (asking.hasLiveInvites == true) links else InviteLinksChoice.Keep)
    }

    /**
     * Unless [links] is Keep, the invite links that still work are cancelled first: if removing them then
     * fails, they can't come back while it's tried again.
     */
    private fun removePerson(uid: String, links: InviteLinksChoice) {
        val tab = tab.value ?: return
        if (uid in progress.value.removing) return
        progress.update { it.copy(removing = it.removing + uid) }
        viewModelScope.launch {
            try {
                if (links != InviteLinksChoice.Keep) tabs.cancelInviteLinks(tab)
                tabs.removeReader(tab, uid)
                progress.update { it.copy(removing = it.removing - uid, people = it.people?.filter { person -> person.uid != uid }) }
                if (links == InviteLinksChoice.Replace) createInvite()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't remove someone from tab $tabId", "access.remove", Message.AccessRemoveFailed)
                progress.update { it.copy(removing = it.removing - uid, message = UserMessage(message, isError = true)) }
            }
        }
    }

    /** Removes the signed in user from the tab's readers; not for its author */
    fun leave() {
        val tab = tab.value ?: return
        val uid = account.signedInUid.value ?: return
        if (tab.isWrittenBy(uid) || progress.value.isLeaving) return
        progress.update { it.copy(isLeaving = true) }
        viewModelScope.launch {
            try {
                tabs.leave(tab, uid)
                progress.update { it.copy(isLeaving = false, hasLeft = true) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't leave tab $tabId", "access.remove", Message.AccessRemoveFailed)
                progress.update { it.copy(isLeaving = false, message = UserMessage(message, isError = true)) }
            }
        }
    }

    /** Clears [TabSharingUiState.message] */
    fun onMessageShown() {
        progress.update { it.copy(message = null) }
    }

    /** Clears [TabSharingUiState.linkToSend] once the screen has sent it */
    fun onLinkSent() {
        progress.update { it.copy(linkToSend = null) }
    }
}
