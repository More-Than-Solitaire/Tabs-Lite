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

data class TabSharingUiState(
    val isAuthor: Boolean = false,
    val isPro: Boolean = false,
    val proAvailable: Boolean = true,
    val readerCount: Int = 0,
    val inviteLink: String? = null,
    val isCreatingInvite: Boolean = false,

    /** For the screen to send once; call [TabSharingViewModel.onLinkSent] after sending it */
    val linkToSend: String? = null,
    /** Besides its author, for its author; null until loaded */
    val people: List<SharingRules.Access>? = null,
    val isLoadingPeople: Boolean = false,
    val removing: Set<String> = emptySet(),
    val confirmingRemoval: RemovePersonUiState? = null,
    val isLeaving: Boolean = false,
    val hasLeft: Boolean = false,
    val message: UserMessage? = null,
) {
    val showProBadge: Boolean get() = proAvailable
}

class TabSharingViewModel(
    private val tabId: String,
    private val tabs: TabRepository,
    playlists: PlaylistRepository,
    private val account: AccountRepository,
) : ViewModel() {

    private data class Progress(
        val inviteLink: String? = null,
        val isCreatingInvite: Boolean = false,
        val linkToSend: String? = null,
        val people: List<SharingRules.Access>? = null,
        val isLoadingPeople: Boolean = false,
        val removing: Set<String> = emptySet(),
        val confirmingRemoval: RemovePersonUiState? = null,
        val isLeaving: Boolean = false,
        val hasLeft: Boolean = false,
        val message: UserMessage? = null,
    )

    private val progress = MutableStateFlow(Progress())

    private val tab: StateFlow<Tab?> = playlists.observeTabWithFavoriteTranspose(tabId).map { it?.tab }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val state: StateFlow<TabSharingUiState> = combine(tab, account.signedInUid, account.isPlus, progress) { tab, uid, isPro, progress ->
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
            removing = progress.removing,
            confirmingRemoval = progress.confirmingRemoval?.copy(canMakeNewLink = isPro),
            isLeaving = progress.isLeaving,
            hasLeft = progress.hasLeft,
            message = progress.message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TabSharingUiState(proAvailable = account.proAvailable))

    /** Each tap makes another, so a link can be sent to one person at a time. */
    fun createInvite() {
        val tab = tab.value ?: return
        if (progress.value.isCreatingInvite) return
        progress.update { it.copy(isCreatingInvite = true) }
        viewModelScope.launch {
            try {
                val link = tabs.invite(tab, account.signedInUid.value, account.isPlus.value)
                progress.update { it.copy(inviteLink = link, linkToSend = link, isCreatingInvite = false) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't create an invite to tab $tabId", "tab.invite", Message.InviteFailed)
                progress.update { it.copy(isCreatingInvite = false, message = UserMessage(message, isError = true)) }
            }
        }
    }

    fun loadPeople() {
        val tab = tab.value ?: return
        if (!tab.isWrittenBy(account.signedInUid.value) || progress.value.isLoadingPeople) return
        progress.update { it.copy(isLoadingPeople = true) }
        viewModelScope.launch {
            try {
                val people = tabs.peopleWithAccess(tab)
                progress.update { it.copy(people = people, isLoadingPeople = false) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't load who has access to tab $tabId", "access.list", Message.PeopleLoadFailed)
                progress.update { it.copy(isLoadingPeople = false, message = UserMessage(message, isError = true)) }
            }
        }
    }

    /** Leaves the invite links as they are ([askToRemovePerson] asks first) */
    fun removePerson(uid: String) = removePerson(uid, InviteLinksChoice.Keep)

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

    fun onRemovePersonDismissed() {
        progress.update { it.copy(confirmingRemoval = null) }
    }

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

    fun onMessageShown() {
        progress.update { it.copy(message = null) }
    }

    fun onLinkSent() {
        progress.update { it.copy(linkToSend = null) }
    }
}
