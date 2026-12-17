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

/**
 * What the share dialog of a private tab shows
 *
 * @property isAuthor Whether the signed-in user wrote the tab, so sees who has access and can
 * remove them
 * @property isPro Whether the signed-in user has Tabs Lite Pro, which inviting people needs
 * @property proAvailable Whether Pro features are shown at all; without Pro in this edition the Pro
 * badge is hidden
 * @property inviteLink The invite link made in this dialog, once it's made
 * @property people Who the tab is shared with (besides its author), for its author; null until loaded
 * @property removing The uids of the people being removed
 * @property confirmingRemoval Asking before removing someone, or null
 * @property hasLeft Whether the user stopped having access to the tab (someone else's) from here
 * @property message An error to show, cleared once shown
 */
data class TabSharingUiState(
    val isAuthor: Boolean = false,
    val isPro: Boolean = false,
    val proAvailable: Boolean = true,
    val readerCount: Int = 0,
    val inviteLink: String? = null,
    val isCreatingInvite: Boolean = false,

    /**
     * An invite link just made, for the screen to send once; call
     * [TabSharingViewModel.onLinkSent] after sending it
     */
    val linkToSend: String? = null,
    val people: List<SharingRules.Access>? = null,
    val isLoadingPeople: Boolean = false,
    val removing: Set<String> = emptySet(),
    val confirmingRemoval: RemovePersonUiState? = null,
    val isLeaving: Boolean = false,
    val hasLeft: Boolean = false,
    val message: UserMessage? = null,
) {
    /**
     * Whether inviting people is marked as a Pro feature
     */
    val showProBadge: Boolean get() = proAvailable
}

/**
 * Sharing a private tab with people: an invite link (Pro; its author and anyone it's shared with
 * can make one), and for its author, who has access, removing them one at a time. Someone it's
 * shared with can leave it.
 */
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

    /**
     * Make a new invite link. Each tap makes another, so a link can be sent to one person at a time.
     * The link is then in [TabSharingUiState.linkToSend] too, to send it.
     */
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

    /**
     * Load who has access, for the tab's author
     */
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

    /**
     * Stop sharing the tab with the person with [uid] right away (its author only), leaving the
     * invite links as they are ([askToRemovePerson] asks first)
     */
    fun removePerson(uid: String) = removePerson(uid, InviteLinksChoice.Keep)

    /**
     * Ask before removing the person with [uid] (its author only), checking for invite links that
     * still work: [TabSharingUiState.confirmingRemoval]
     */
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

    /**
     * Don't remove the person [askToRemovePerson] asked about
     */
    fun onRemovePersonDismissed() {
        progress.update { it.copy(confirmingRemoval = null) }
    }

    /**
     * Remove the person [askToRemovePerson] asked about, doing [links] with the invite links that
     * still work
     */
    fun onRemovePersonConfirmed(links: InviteLinksChoice) {
        val asking = progress.value.confirmingRemoval ?: return
        progress.update { it.copy(confirmingRemoval = null) }
        removePerson(asking.person.uid, if (asking.hasLiveInvites == true) links else InviteLinksChoice.Keep)
    }

    /**
     * Stop sharing the tab with the person with [uid] (its author only). With [links]
     * [InviteLinksChoice.Cancel] or [InviteLinksChoice.Replace], the invite links that still work
     * are cancelled first: if removing them then fails, they can't come back while it's tried again.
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

    /**
     * Stop having access to a tab someone else shared with the user
     */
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

    /**
     * The screen sent [TabSharingUiState.linkToSend]
     */
    fun onLinkSent() {
        progress.update { it.copy(linkToSend = null) }
    }
}
