package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.AccountAction
import com.gbros.tabslite.data.AccountActions
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.note.NoteRepository
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The user's own rating of the tab and their note on it, in their account or signed out on this device, for the tab screen's
 * ViewModel. Its functions are called on the main thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class RatingAndNotes(
    /** The ViewModel's scope, which loading and saving run in */
    private val scope: CoroutineScope,
    /** Where ratings and the account's notes are loaded and saved */
    private val ioDispatcher: CoroutineDispatcher,
    /** The account's ratings and notes */
    private val tabs: TabRepository,
    /** The notes written without an account */
    private val notes: NoteRepository,
    /** Whether the user chose to keep notes on this device */
    private val settings: SettingsRepository,
    /** Whose rating and note they are */
    private val account: AccountRepository,
    /** The rating given signed out, which it sends once the user has signed in */
    private val accountActions: AccountActions,
    /** The tab shown, or null until it's loaded */
    private val currentTab: () -> Tab?,
    /** The ID of [currentTab] as it changes */
    private val currentTabId: Flow<String?>,
    /** Returns once the connection is back after it was lost */
    private val awaitReconnected: suspend () -> Unit,
    /** Whether the screen can show the store's review sheet */
    private val canAskForReview: Boolean,
    /** Shows the store's review sheet */
    private val askForReview: () -> Unit,
    /** Has the user sign in to give this rating */
    private val askToSignInToRate: (AccountAction.RateTab) -> Unit,
    /** Asks the user whether to sign in to have the note they just wrote on their other devices */
    private val askToSyncNote: () -> Unit,
    /** Shows a message to the user */
    private val showMessage: (UserMessage) -> Unit,
    /** How long the screen has been open, in seconds, for usage metrics */
    private val secondsOpen: () -> Double,
    /** Where the tab was opened from, for usage metrics; null if that isn't known */
    private val openedFrom: () -> UsageMetrics.TabSource?,
) {
    /** The account's rating and note, and this device's, from which the ones to show are picked */
    data class State(
        /** This device's note on this tab, or null; only known once [isDeviceNoteLoaded] */
        val deviceNote: String? = null,
        /** Whether [deviceNote] has been read */
        val isDeviceNoteLoaded: Boolean = false,
        /** The rating the user gave signed out, until they've signed in and it's saved; null for none */
        val ratingToSend: Int? = null,
        /** How many stars the signed-in user rated this tab with, if they have */
        val myRating: Int? = null,
        /** The signed-in user's note on this tab, or null; only known once [noteState] is Loaded */
        val myNote: String? = null,
        /** Whether [myNote] has loaded: unknown until the note's loader starts, which says Loaded if there's nobody to load it for */
        val noteState: NoteState = NoteState.Loading,
    ) {
        /** [TabUiState.myRating] */
        // not the one to send while it only waits for a link that was emailed, as it isn't saved
        fun shownRating(isSignedIn: Boolean, isAskingToSignIn: Boolean): Int? = ratingToSend?.takeIf { isSignedIn || isAskingToSignIn } ?: myRating

        /** [TabUiState.myNote] */
        fun shownNote(isSignedIn: Boolean): String? = if (isSignedIn) myNote else deviceNote

        /** [TabUiState.noteState] */
        fun shownNoteState(isSignedIn: Boolean): NoteState = when {
            isSignedIn -> noteState
            isDeviceNoteLoaded -> NoteState.Loaded
            else -> NoteState.Loading
        }

        /** [TabUiState.leftoverNote] */
        // while the account's note loads, this one is on its way there
        fun leftoverNote(isSignedIn: Boolean): String? = deviceNote?.takeIf { isSignedIn && noteState != NoteState.Loading }
    }

    /** The current [State] */
    private val _state = MutableStateFlow(State())

    /** The account's rating and note, and this device's */
    val state: StateFlow<State> = _state.asStateFlow()

    /** Whether the user rated the tab on this screen, for usage metrics */
    @Volatile var rated = false
        private set

    /** The user's rating of the tab; one that didn't load shows as none: rating again replaces it, which is what the user meant */
    private val myRating = ownValue("rating", tabs::myRating) { rating, _ -> _state.update { it.copy(myRating = rating) } }

    /** The signed-in user's note on the tab */
    private val myNote = ownValue("note", ::loadMyNote) { note, state -> _state.update { it.copy(myNote = note, noteState = state) } }

    /** The [OwnValue] called [name] in the logs, for the tab shown */
    private fun <T> ownValue(name: String, fetch: suspend (tabId: String) -> T?, show: (value: T?, state: NoteState) -> Unit) =
        OwnValue(scope, ioDispatcher, currentTabId, account.signedInUid, awaitReconnected, name, fetch, show)

    /** Loads the rating and notes, and again whenever the tab or the user changes */
    fun start() {
        myRating.keepLoaded()
        if (account.accountsAvailable) followRatingToSend()
        myNote.keepLoaded()
        followDeviceNote()
    }

    /** Rates this tab [stars] (1-5); shows the new rating right away, and puts the old one back if saving it fails. Signed out, it asks to sign in first. */
    fun onRate(stars: Int) {
        val tab = currentTab()
        if (tab == null || !account.accountsAvailable || stars !in 1..5) {
            AppLog.w(TAG, "Rating ignored: tab loaded ${tab != null}, stars $stars")
            return
        }
        if (account.signedInUid.value == null) return askToSignInToRate(AccountAction.RateTab(tab.tabId, stars))
        // a rating that's still loading would overwrite this one
        myRating.cancelLoad()
        val previous = _state.value.myRating
        _state.update { it.copy(myRating = stars) }
        val secondsViewed = secondsOpen()
        scope.launch(ioDispatcher) {
            var outcome = UsageMetrics.Outcome.ERROR
            try {
                val result = tabs.rateTab(tab.tabId, stars, canAskForReview)
                _state.update { it.copy(myRating = result.stars) }
                if (result.askForReview) askForReview()
                rated = true
                outcome = UsageMetrics.Outcome.SUCCESS
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't rate tab ${tab.tabId}", ex)
                if (ErrorReports.isExpected(ex)) outcome = UsageMetrics.Outcome.OFFLINE
                _state.update { it.copy(myRating = previous) }
                showMessage(UserMessage(Message.RatingFailed, isError = true))
            }
            UsageMetrics.tabRated(stars, previous, tab.votes, secondsViewed, openedFrom(), outcome)
        }
    }

    /** Shows the rating the user gave signed out while it waits for them to sign in, and how saving it went */
    private fun followRatingToSend() {
        scope.launch {
            combine(accountActions.pending, currentTabId.distinctUntilChanged()) { action, id ->
                (action as? AccountAction.RateTab)?.takeIf { it.tabId == id }?.stars
            }.collect { stars -> _state.update { it.copy(ratingToSend = stars) } }
        }
        scope.launch {
            accountActions.ratings.collect { sent ->
                val tab = currentTab()?.takeIf { it.tabId == sent.action.tabId } ?: return@collect
                val result = sent.result
                if (result != null) {
                    // one still loading may be from before it was saved
                    myRating.cancelLoad()
                    _state.update { it.copy(myRating = result.stars) }
                    rated = true
                } else {
                    showMessage(UserMessage(Message.RatingFailed, isError = true))
                }
                val outcome = if (result != null) UsageMetrics.Outcome.SUCCESS else UsageMetrics.Outcome.ERROR
                UsageMetrics.tabRated(sent.action.stars, null, tab.votes, secondsOpen(), openedFrom(), outcome)
            }
        }
    }

    /** The signed-in user's note on the tab [tabId], with this device's in it if there was one */
    private suspend fun loadMyNote(tabId: String): String? {
        moveDeviceNote(tabId)
        return tabs.myNote(tabId)
    }

    /** Adds this device's note on the tab [tabId] to the account's; if that fails it stays, and [TabUiState.leftoverNote] shows it */
    private suspend fun moveDeviceNote(tabId: String) {
        try {
            notes.moveToAccount(tabId)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't add this device's note on tab $tabId to the account", ex)
        }
    }

    /** Keeps this device's note on the tab up to date, and loads the account's again once this one has been added to it */
    private fun followDeviceNote() {
        scope.launch {
            currentTabId.distinctUntilChanged().flatMapLatest { id -> if (id == null) flowOf(null) else notes.observe(id).map { id to it } }.collect { found ->
                val before = _state.value
                _state.update { it.copy(deviceNote = found?.second, isDeviceNoteLoaded = found != null) }
                val wasMoved = before.deviceNote != null && found != null && found.second == null
                // even while it loads, as it may have been read just before this one was added
                if (wasMoved && account.signedInUid.value != null) myNote.retry()
            }
        }
    }

    /** Deletes the note that's only on this device ([TabUiState.leftoverNote]) */
    fun onDeleteLeftoverNote() {
        val tabId = currentTab()?.tabId ?: return
        scope.launch { notes.save(tabId, "") }
    }

    /** Saves the note on this device only; unless the user chose that before, asks whether to sign in to sync it */
    private fun saveNoteOnDevice(tabId: String, text: String) {
        scope.launch {
            try {
                notes.save(tabId, text)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't save the note on tab $tabId on this device", ex, "note.save_on_device")
                showMessage(UserMessage(Message.NoteFailed, isError = true))
                return@launch
            }
            if (text.isBlank() || !account.accountsAvailable || settings.current().savesNotesOnDevice) return@launch
            askToSyncNote()
        }
    }

    /** Loads the user's note again, after it failed to load */
    fun onRetryNote() {
        if (_state.value.noteState == NoteState.Failed) myNote.retry()
    }

    /**
     * A blank note deletes it. Ignored until the note has loaded, since saving would replace a note
     * the user can't see yet.
     */
    fun onSaveNote(text: String) {
        val tabId = currentTab()?.tabId
        val noteState = _state.value.noteState
        if (tabId != null && account.signedInUid.value == null) return saveNoteOnDevice(tabId, text)
        if (tabId == null || noteState != NoteState.Loaded) {
            AppLog.w(TAG, "Note ignored: tab loaded ${tabId != null}, note $noteState")
            return
        }
        val previous = _state.value.myNote
        val note = TabRepository.normalizeNote(text)
        if (note == previous) return
        _state.update { it.copy(myNote = note) }
        scope.launch(ioDispatcher) {
            try {
                tabs.saveNote(tabId, text)
                // there may be room for this device's note now
                if (_state.value.deviceNote != null) moveDeviceNote(tabId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't save the note on tab $tabId", ex)
                _state.update { it.copy(myNote = previous) }
                showMessage(UserMessage(Message.NoteFailed, isError = true))
            }
        }
    }
}
