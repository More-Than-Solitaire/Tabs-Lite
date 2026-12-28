package com.gbros.tabslite.ui.drafts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the list of drafts shows */
data class DraftsUiState(
    /** Last edited first; those from before their date was kept are last */
    val drafts: List<DraftSummary> = emptyList(),
    /** Whether [drafts] hasn't been read yet, so the screen shows nothing rather than an empty list */
    val isLoading: Boolean = false,
    /** That a draft was deleted, which can be undone, or null; [DraftsViewModel.onUserMessageShown] once it's been shown */
    val userMessage: UserMessage? = null,
)

/** The list of every unfinished tab on this device, each opening the editor where the user left off */
class DraftsViewModel(
    /** Where the drafts are kept */
    private val tabs: TabRepository,
) : ViewModel() {
    /** [DraftsUiState.userMessage] */
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /** The draft deleted last, which undo puts back; null if none was, or it's back */
    private var deleted: TabDraft? = null

    /** What the screen shows */
    val state: StateFlow<DraftsUiState> = combine(tabs.drafts, userMessage) { drafts, message -> DraftsUiState(drafts, userMessage = message) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DraftsUiState(isLoading = true))

    /** Deletes the draft saved under [editor], and offers to undo it */
    fun delete(editor: String) = edit("Couldn't delete a draft", "drafts.delete") {
        val draft = tabs.draft(editor) ?: return@edit
        tabs.deleteDraft(editor)
        deleted = draft
        userMessage.value = UserMessage(Message.DraftDeleted, action = UserMessage.Action.UndoDelete)
    }

    /** Clears [DraftsUiState.userMessage] */
    fun onUserMessageShown() {
        userMessage.value = null
    }

    /** Does what the button on [DraftsUiState.userMessage] says */
    fun onUserMessageAction(action: UserMessage.Action) {
        if (action != UserMessage.Action.UndoDelete) return
        val draft = deleted ?: return
        deleted = null
        edit("Couldn't put back a deleted draft", "drafts.undo_delete") { tabs.restoreDraft(draft) }
    }

    /** Runs [change] in the background; if it fails, reports [problem] under [operation] */
    private fun edit(problem: String, operation: String, change: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                change()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, problem, ex, operation)
            }
        }
    }
}
