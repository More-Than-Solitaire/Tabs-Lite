package com.gbros.tabslite.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where joining something shared with an invite link stands */
sealed interface JoinStatus {
    /** Not joined: waiting for sign-in, or for the user to join */
    data object Idle : JoinStatus
    /** Checking whether the signed in user can already open it */
    data object Checking : JoinStatus

    /** Joining with the chosen name */
    data object Joining : JoinStatus

    /** The user can open it now: they joined, or already had access */
    data object Joined : JoinStatus

    /** Joining failed, with the [message] to show */
    data class Failed(val message: Message) : JoinStatus
}

/** What joining a tab or playlist from an invite link shows */
data class JoinUiState(
    /** Whether the invite is for a tab or a playlist */
    val target: SharingRules.Target = SharingRules.Target.Tab,
    /** Whether someone is signed in, which joining needs */
    val isSignedIn: Boolean = false,
    /** The name to join with, as the user typed it or suggested from their account's name */
    val name: String = "",
    /** Goes up when the ViewModel changes [name] itself, so the screen takes it into its text field */
    val nameRevision: Int = 0,
    /** Where joining stands */
    val status: JoinStatus = JoinStatus.Idle,
    /** Whether this edition has Pro */
    val proAvailable: Boolean = true,
) {
    /** True when signed in, with a valid name, and not checking, joining or joined */
    val canJoin: Boolean get() = isSignedIn && SharingRules.isValidName(name) && (status == JoinStatus.Idle || status is JoinStatus.Failed)

    /** Whether to say that a Pro user shared this; an edition without Pro doesn't mention it */
    val showSharedByPro: Boolean get() = proAvailable
}

/** Joins the signed in user to tab or playlist [id] with the invite [secret]; on sign-in, first checks whether they can already open it */
class JoinViewModel(
    /** Whether [id] is a tab or a playlist */
    private val target: SharingRules.Target,
    /** The tab's ID, or the playlist's share ID */
    private val id: String,
    /** The invite's secret */
    private val secret: String,
    /** Checks access to and joins a tab */
    private val tabs: TabRepository,
    /** Checks access to and joins a playlist */
    private val playlists: PlaylistRepository,
    /** The signed in user */
    private val account: AccountRepository,
) : ViewModel() {

    /** The name field and join status, which this screen keeps itself */
    private data class Form(val name: String = "", val nameRevision: Int = 0, val nameEdited: Boolean = false, val status: JoinStatus = JoinStatus.Idle)

    /** This screen's own [Form] */
    private val form = MutableStateFlow(Form())

    /** What the screen shows */
    val state: StateFlow<JoinUiState> = combine(account.signedInUid, form) { uid, form ->
        JoinUiState(target, isSignedIn = uid != null, name = form.name, nameRevision = form.nameRevision, status = form.status, proAvailable = account.proAvailable)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JoinUiState(target, proAvailable = account.proAvailable))

    init {
        viewModelScope.launch {
            account.currentUser.distinctUntilChanged { old, new -> old?.uid == new?.uid }.collect { user ->
                if (user == null) {
                    form.update { if (it.status == JoinStatus.Joined) it else it.copy(status = JoinStatus.Idle) }
                    return@collect
                }
                form.update { current ->
                    if (current.nameEdited) current else current.copy(name = SharingRules.suggestedName(user.displayName), nameRevision = current.nameRevision + 1)
                }
                checkAccess()
            }
        }
    }

    /** Sets the name, which then is no longer replaced by the account's name on sign-in */
    fun onNameChange(name: String) {
        form.update { it.copy(name = name, nameEdited = true) }
    }

    /** Sets the status to Joined if the user can already open it, else Idle (also when the check fails) */
    private suspend fun checkAccess() {
        form.update { it.copy(status = JoinStatus.Checking) }
        val hasAccess = try {
            when (target) {
                SharingRules.Target.Tab -> tabs.canRead(id)
                SharingRules.Target.Playlist -> playlists.hasAccess(id)
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.i(TAG, "Couldn't check access to a shared ${target.path} before joining", ex)
            false
        }
        form.update { it.copy(status = if (hasAccess) JoinStatus.Joined else JoinStatus.Idle) }
    }

    /** Joins with the name typed; does nothing unless [JoinUiState.canJoin] */
    fun join() {
        // the form rather than the state, which may not have caught up with what was just typed
        val current = form.value
        val uid = account.signedInUid.value ?: return
        if (!JoinUiState(target, isSignedIn = true, name = current.name, status = current.status).canJoin) return
        form.update { it.copy(status = JoinStatus.Joining) }
        viewModelScope.launch {
            val status = try {
                when (target) {
                    SharingRules.Target.Tab -> tabs.join(id, secret, current.name, uid)
                    SharingRules.Target.Playlist -> playlists.joinShared(id, secret, current.name)
                }
                JoinStatus.Joined
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val what = if (target == SharingRules.Target.Tab) "tab.join" else "playlist.join"
                JoinStatus.Failed(sharingFailureMessage(ex, TAG, "Couldn't join ${target.path} $id", what, Message.JoinFailed))
            }
            form.update { it.copy(status = status) }
        }
    }
}
