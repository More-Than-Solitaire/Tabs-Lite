package com.gbros.tabslite.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.data.tab.Tab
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
    /** Whether the signed in user wrote the tab, rather than it being shared with them; null until that's known, or if nobody is signed in */
    val isAuthor: Boolean? = null,
    /** Whether the signed in user has Pro, which making an invite link needs */
    val isPro: Boolean = false,
    /** Whether it's still unknown if the user has Pro, so [isPro] being false means nothing yet */
    val isCheckingPro: Boolean = false,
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
    val showsPeople: Boolean get() = isAuthor == true && !isPaused
    /** Whether to offer leaving the tab, to someone it's shared with */
    val showsLeave: Boolean get() = isAuthor == false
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

    /** What this screen keeps track of itself, besides [people]'s work */
    private data class Progress(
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

    /** Inviting people, and for the author listing and removing them */
    private val people = PeopleSharing(
        viewModelScope,
        account,
        showMessage = { message -> progress.update { it.copy(message = message) } },
        target = { tab.value?.let(::TabTarget) },
    )

    /** What the screen shows */
    val state: StateFlow<TabSharingUiState> = combine(
        tab,
        account.signedInUid,
        combine(account.isPlus, account.isCheckingPro, ::Pair),
        account.isSharingOn,
        combine(progress, people.progress, ::Pair),
    ) { tab, uid, (isPro, isCheckingPro), isSharingOn, (progress, people) ->
        TabSharingUiState(
            isAuthor = if (uid == null) null else tab?.isWrittenBy(uid),
            isPro = isPro,
            // without the tab yet, the account may not have been restored either
            isCheckingPro = isCheckingPro || tab == null,
            proAvailable = account.proAvailable,
            readerCount = tab?.readers?.size ?: 0,
            inviteLink = people.inviteLink,
            isCreatingInvite = people.isCreatingInvite,
            linkToSend = people.linkToSend,
            people = people.people,
            isLoadingPeople = people.isLoadingPeople,
            peopleError = people.peopleError,
            removing = people.removing,
            confirmingRemoval = people.confirmingRemoval?.copy(canMakeNewLink = isPro),
            isLeaving = progress.isLeaving,
            hasLeft = progress.hasLeft,
            message = progress.message,
            isPaused = !isSharingOn,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TabSharingUiState(isCheckingPro = true, proAvailable = account.proAvailable))

    /** The dialog offers Pro, which inviting people needs */
    fun onProNeeded() = people.onProNeeded()

    /** Each tap makes another, so a link can be sent to one person at a time. */
    fun createInvite() = people.invite()

    /** Loads who has access into [TabSharingUiState.people]; only for the tab's author */
    fun loadPeople() {
        if (tab.value?.isWrittenBy(account.signedInUid.value) == true) people.loadPeople()
    }

    /** Asks before removing [uid], checking for invite links that still work: [TabSharingUiState.confirmingRemoval] */
    fun askToRemovePerson(uid: String) = people.askToRemove(uid)

    /** Closes the question without removing anyone */
    fun onRemovePersonDismissed() = people.onRemoveDismissed()

    /** Removes the person asked about, doing [links] with the live invite links (Keep if none are known to work) */
    fun onRemovePersonConfirmed(links: InviteLinksChoice) = people.onRemoveConfirmed(links)

    /** Removes the signed in user from the tab's readers; not for its author */
    fun leave() {
        val tab = tab.value ?: return
        val uid = account.signedInUid.value ?: return
        if (tab.isWrittenBy(uid) || progress.value.isLeaving) return
        progress.update { it.copy(isLeaving = true) }
        viewModelScope.launch {
            try {
                // also when the server only answers later, while the screen is still open
                tabs.leave(tab, uid) { progress.update { it.copy(hasLeft = true, message = null) } }
                progress.update { it.copy(isLeaving = false) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val message = sharingFailureMessage(ex, TAG, "Couldn't leave tab $tabId", "access.remove", Message.AccessRemoveFailed)
                progress.update { it.copy(isLeaving = false, message = UserMessage(message, isError = ex !is WriteQueuedException)) }
            }
        }
    }

    /** Clears [TabSharingUiState.message] */
    fun onMessageShown() {
        progress.update { it.copy(message = null) }
    }

    /** Clears [TabSharingUiState.linkToSend] once the screen has sent it */
    fun onLinkSent() = people.onLinkSent()

    /** [tab], for [people] to share */
    private inner class TabTarget(private val tab: Tab) : PeopleSharing.Target {
        override val logName = "tab ${tab.tabId}"
        override val inviteReport = "tab.invite"

        override suspend fun invite() = tabs.invite(tab, account.signedInUid.value, account.isPlus.value)

        override suspend fun peopleWithAccess() = tabs.peopleWithAccess(tab)

        override suspend fun hasLiveInvites() = tabs.hasLiveInvites(tab)

        override suspend fun cancelInviteLinks() = tabs.cancelInviteLinks(tab)

        override suspend fun remove(uid: String) = tabs.removeReader(tab, uid)
    }
}
