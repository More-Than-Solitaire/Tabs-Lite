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

/**
 * Where joining something shared with an invite link stands
 */
sealed interface JoinStatus {
    /** Waiting for the user to sign in, or to choose their name and join */
    data object Idle : JoinStatus

    /** Checking whether the user can already open it */
    data object Checking : JoinStatus

    data object Joining : JoinStatus

    /** The user can open it now: they joined, or already had access */
    data object Joined : JoinStatus

    data class Failed(val message: Message) : JoinStatus
}

/**
 * What the join sheet shows, over a private tab or playlist opened from an invite link
 *
 * @property target What the invite opens
 * @property isSignedIn Whether someone is signed in; joining needs an account
 * @property name The name the owner will see, as the user last typed it
 * @property nameRevision Goes up when the ViewModel changes [name] itself (to the account's name
 * once someone signs in), so the screen takes it into its text field
 */
data class JoinUiState(
    val target: SharingRules.Target = SharingRules.Target.Tab,
    val isSignedIn: Boolean = false,
    val name: String = "",
    val nameRevision: Int = 0,
    val status: JoinStatus = JoinStatus.Idle,
) {
    /**
     * Whether the Join button works
     */
    val canJoin: Boolean get() = isSignedIn && SharingRules.isValidName(name) && (status == JoinStatus.Idle || status is JoinStatus.Failed)
}

/**
 * Joining a private tab or playlist with the invite [secret] from its link. Once someone is signed
 * in, it checks whether they can already open it (they joined before, or they own it); if not,
 * they choose the name the owner sees, which starts as their account's name, and join.
 */
class JoinViewModel(
    private val target: SharingRules.Target,
    private val id: String,
    private val secret: String,
    private val tabs: TabRepository,
    private val playlists: PlaylistRepository,
    private val account: AccountRepository,
) : ViewModel() {

    private data class Form(val name: String = "", val nameRevision: Int = 0, val nameEdited: Boolean = false, val status: JoinStatus = JoinStatus.Idle)

    private val form = MutableStateFlow(Form())

    val state: StateFlow<JoinUiState> = combine(account.signedInUid, form) { uid, form ->
        JoinUiState(target, isSignedIn = uid != null, name = form.name, nameRevision = form.nameRevision, status = form.status)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JoinUiState(target))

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

    fun onNameChange(name: String) {
        form.update { it.copy(name = name, nameEdited = true) }
    }

    /**
     * Whether the signed-in user can open it already, so they needn't join
     */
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

    /**
     * Join with the name the user chose
     */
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
