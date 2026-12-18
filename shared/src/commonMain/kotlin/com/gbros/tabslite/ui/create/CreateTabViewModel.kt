package com.gbros.tabslite.ui.create

import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.UserFeedback
import kotlinx.coroutines.withContext
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabFile
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.data.tab.editor.EditorMode
import com.gbros.tabslite.data.tab.editor.TabMarkup
import com.gbros.tabslite.data.tab.editor.EditorSection
import com.gbros.tabslite.data.tab.editor.StaffCursor
import com.gbros.tabslite.data.tab.editor.TabStaff
import com.gbros.tabslite.data.tab.editor.sanitizeChordName
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.data.tab.TabContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.data.tab.SongSearchResult
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

/**
 * What the create tab screen is for
 */
enum class CreateTabMode {
    /** A new tab, starting empty */
    NewTab,

    /** Another version of the song, starting from one of its tabs */
    NewVersion,

    /** A fix to an existing tab (typos, chord placement), which replaces it once a moderator approves it */
    SuggestFix,

    /** The user's own private or pending tab, changed in place */
    EditOwn,
}

/**
 * Something that stops the tab from being submitted, which the review sheet lists
 */
enum class SubmitProblem {
    /** The song's name and artist haven't loaded, or the song wasn't found */
    SongNotLoaded,
    NoContent,
    NoDifficulty,

    /** No tuning has been chosen */
    NoTuning,

    /** The tuning isn't one for the tab type's instrument, as a tab from elsewhere can have */
    TuningDoesNotFitType,
    CapoOutOfRange,
    DescriptionTooLong,
    SummaryTooLong,

    /** Suggesting a fix or editing the user's own tab, but nothing differs from the tab */
    NothingChanged,

    /**
     * Suggesting a fix or editing the user's own tab, which couldn't be loaded: what's sent would
     * replace the whole tab with what's in the editor
     */
    TabNotLoaded,

    /** A new tab, and no song has been picked for it yet */
    NoSong,
}

/**
 * What the create tab screen shows, including the text the user is typing (the content in the text
 * editor, the version description and the summary of a fix). The screen keeps what its text fields show
 * in its own Compose state, seeded from here, and takes this text again only when [contentRevision] or
 * [detailsRevision] goes up.
 */
data class CreateTabUiState(
    val mode: CreateTabMode = CreateTabMode.NewTab,
    /**
     * The song the tab is for, or empty while none has been picked (or its details haven't loaded)
     */
    val songName: String = "",
    val artistName: String = "",

    /**
     * The picked song is new: it's added (with its artist, if that's new too) when the tab is submitted
     */
    val songIsNew: Boolean = false,

    /**
     * The song can be picked or changed, with the song picker: a new tab, rather than a version of a song's tab or
     * a change to one
     */
    val canChangeSong: Boolean = false,

    /**
     * What the song picker shows
     */
    val songPicker: SongPickerState = SongPickerState(),

    /**
     * The kind of tab. Only a new tab or version can change it ([canChangeType]), to one of [TabType.CREATABLE].
     */
    val type: TabType = TabType.Chords,
    val canChangeType: Boolean = false,

    val difficulty: TabDifficulty = TabDifficulty.NotSet,
    /**
     * The tuning the tab is written for, or null until one is chosen
     */
    val tuning: TabTuning? = null,

    /**
     * The tunings the tab's [type] can have; empty for drums, which have no tuning to choose
     */
    val tunings: List<TabTuning> = TabTuning.forType(TabType.Chords),
    val capo: Int = 0,

    /**
     * The tuning sheet should open: tablature needs a tuning first, to name its strings
     */
    val askForTuning: Boolean = false,

    /**
     * Which editor the Content page shows
     */
    val editorMode: EditorMode = EditorMode.Visual,

    /**
     * The content as the Preview page shows it
     */
    val preview: List<TabContentBlock> = emptyList(),

    val fontStyle: FontStyle = FontStyle.Modern,

    /**
     * Progress of submitting the tab. Once it succeeds, the screen offers to open [createdTabId]. Before
     * anything is submitted it's also an error if the tab being changed or started from, or the file being
     * imported, couldn't be filled in.
     */
    val submissionStatus: LoadingState = LoadingState.NotStarted,

    val createdTabId: String? = null,

    /**
     * What still has to be done before the tab can be submitted, in the order the review sheet lists it
     */
    val problems: List<SubmitProblem> = listOf(SubmitProblem.SongNotLoaded, SubmitProblem.NoContent, SubmitProblem.NoDifficulty, SubmitProblem.NoTuning),

    /**
     * Whether someone is signed in. Tabs and fixes can only be submitted while signed in.
     */
    val isSignedIn: Boolean = false,

    /**
     * When suggesting a fix: the user's earlier fix to this tab is still waiting for review, and was
     * filled in instead of the tab
     */
    val hasPendingFix: Boolean = false,

    /**
     * For a new tab: keep it to the user (private) rather than submitting it for review. On by default.
     */
    val keepPrivate: Boolean = true,

    /**
     * The tab content markup (with `{ch:...}` chord tags and `[tab]` blocks), as the text editor shows it, and the
     * selection in it. This is the source of truth: the visual editor writes back to it on every edit, and the
     * preview and submission read from it.
     */
    val content: String = "",
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,

    /**
     * Goes up when the ViewModel changed [content] itself (a chord inserted, a tab or file filled in), rather than
     * taking in what was typed. The text field keeps what it shows itself, so typing shows at once, and takes
     * [content] again when this changes.
     */
    val contentRevision: Int = 0,

    val versionDescription: String = "",

    /**
     * What the user changed, when suggesting a fix
     */
    val summary: String = "",

    /**
     * Goes up when the ViewModel filled in [versionDescription] or [summary] itself, as [contentRevision] does
     */
    val detailsRevision: Int = 0,

    /**
     * What the visual editor shows
     */
    val editor: DocumentEditorState = DocumentEditorState(),

    /**
     * The user changed something that leaving the screen would lose, so leaving asks first
     */
    val hasUnsavedChanges: Boolean = false,

    /**
     * What's written carries on from a draft the user saved earlier, which the screen offers to discard
     */
    val isSavedDraft: Boolean = false,

    /**
     * The draft was just saved, so the screen closes
     */
    val draftSaved: Boolean = false,

    /**
     * The signed in account's email address, which the feedback form starts with, or null
     */
    val accountEmail: String? = null,

    /**
     * Whether the signed in account has Tabs Lite Pro, whose feedback is answered first
     */
    val isPlus: Boolean = false,

    /**
     * A message to show once, such as that the feedback was sent; the screen calls
     * [CreateTabActions.onUserMessageShown] when it has
     */
    val userMessage: UserMessage? = null,

    /**
     * The song's name and artist couldn't be loaded; loading them can be tried again
     */
    val songLoadFailed: Boolean = false,
) {
    /**
     * Whether everything needed to submit has been filled in (and, for a fix, something was changed)
     */
    val canSubmit: Boolean get() = problems.isEmpty()
}

/**
 * What the user can do on the create tab screen
 */
interface CreateTabActions : IDocumentEditorActions {
    /**
     * Send the feedback the user wrote on this screen, with [screenshot] of it if they kept it
     */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?)
    fun onUserMessageShown()
    fun difficultyUpdated(difficulty: TabDifficulty)

    /**
     * The kind of a new tab; types not in [TabType.CREATABLE] are ignored
     */
    fun typeUpdated(type: TabType)
    fun capoUpdated(capo: Int)
    /**
     * The text editor's content or selection changed
     */
    fun contentUpdated(content: String, selectionStart: Int, selectionEnd: Int)
    fun versionDescriptionUpdated(versionDescription: String)

    /**
     * What the user changed, when suggesting a fix
     */
    fun summaryUpdated(summary: String)

    /**
     * The Keep private switch, for a new tab
     */
    fun keepPrivateUpdated(keepPrivate: Boolean)
    fun tuningUpdated(tuning: TabTuning)

    /**
     * The tuning sheet closed, whether or not a tuning was chosen
     */
    fun tuningSheetClosed()

    /**
     * Insert a chord at the cursor in the text editor, leaving out characters that would break its markup
     */
    fun insertChord(chord: String)
    fun editorModeUpdated(mode: EditorMode)

    /**
     * What's typed in the song picker's search field changed; songs are searched for once the typing pauses
     */
    fun songQueryUpdated(query: String)

    /**
     * Write the tab for [song], one the song picker found
     */
    fun songPicked(song: SongChoice)

    /**
     * The song picker's new song fields changed. The artist is looked up once the typing pauses.
     */
    fun newSongUpdated(songName: String, artistName: String, genre: SongGenre)

    /**
     * Write the tab for the new song described in the song picker. Nothing is added until the tab is submitted.
     */
    fun newSongPicked()

    /**
     * Try loading the song's name and artist again, after it failed
     */
    fun retrySongDetails()

    fun submitTab()

    /**
     * Keep what's written on this device, for the next time the screen is opened for the same thing
     */
    fun saveDraft()

    /**
     * Forget what's written as the screen closes, and the draft it was saved in, if any
     */
    fun discardDraft()
}

/**
 * Writing a new tab, for the song with [selectedSongId] or (if that's null) one the user picks with the song
 * picker, optionally starting from the content of [startingContentTabId]; suggesting a fix to the tab with
 * [editTabId]; or (if [editOwn]) changing that tab in place, when it's the user's own private or pending tab.
 *
 * What the user writes is kept in [savedState] as they write it, so a ViewModel built again after the app's process
 * was stopped carries on from it, rather than loading the tab or importing the file over it again.
 */
class CreateTabViewModel(
    private val selectedSongId: String?,
    private val startingContentTabId: String?,
    private val editTabId: String?,
    private val tabs: TabRepository,
    private val playlists: PlaylistRepository,
    settings: SettingsRepository,
    private val account: AccountRepository,
    private val feedback: FeedbackSender,
    /** The time in milliseconds, for telling a two-digit fret from two notes */
    private val clock: () -> Long = TimeSource.Monotonic.markNow().let { start -> { start.elapsedNow().inWholeMilliseconds } },
    /**
     * Reads a file the user picked to import (ChordPro or Ultimate Guitar), whose content and capo
     * replace the tab's; null if nothing is being imported
     */
    importFile: (suspend () -> String)? = null,
    /**
     * Change the tab with [editTabId] in place rather than suggesting a fix to it
     */
    editOwn: Boolean = false,
    /**
     * What the song picker searches for to start with (the search the user came from), if no song is picked
     */
    initialSongQuery: String? = null,
    /**
     * Where the draft is kept while the screen is open, which outlives the app's process on Android
     */
    private val savedState: SavedStateHandle = SavedStateHandle(),
    /**
     * Where the content is parsed for the preview
     */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel(), CreateTabActions {

    private val mode = when {
        editTabId != null && editOwn -> CreateTabMode.EditOwn
        editTabId != null -> CreateTabMode.SuggestFix
        startingContentTabId != null -> CreateTabMode.NewVersion
        else -> CreateTabMode.NewTab
    }

    /**
     * The fields a fix can change, as the tab has them, to tell whether the user changed anything
     */
    @Serializable
    private data class Original(
        val content: String,
        val versionDescription: String,
        val difficulty: TabDifficulty,
        val tuning: TabTuning?,
        val capo: Int,
    )

    /**
     * Why the tuning sheet was opened without the user asking
     */
    private enum class TuningRequest {
        /** To insert a staff of tablature once a tuning is chosen */
        InsertTablature,

        /** Tablature was typed or pasted */
        Tablature,
    }

    /**
     * The fields the user can change, to tell whether they changed anything since the screen filled them in.
     * Picking a song counts too. A field added here is also read in [snapshotOf], filled in by [fillIn] and
     * [restore], and goes in [toOriginal] if a fix can change it.
     */
    @Serializable
    private data class Snapshot(
        val content: String = "",
        val versionDescription: String = "",
        val summary: String = "",
        val type: TabType = TabType.Chords,
        val difficulty: TabDifficulty = TabDifficulty.NotSet,
        val tuning: TabTuning? = null,
        val capo: Int = 0,
        val songId: String? = null,
        val newSongGenre: SongGenre? = null,
        val newSongName: String? = null,
        val newSongArtist: String? = null,
    )

    /**
     * What's kept in [savedState]. Tabs can be long, so each content is only stored where it differs.
     */
    @Serializable
    private data class Draft(
        val editing: Snapshot,
        /** [baseline], whose content is [baselineContent], or [editing]'s if that's null */
        val baseline: Snapshot,
        val baselineContent: String?,
        /** [Form.original], whose content is [originalContent], or the baseline's if that's null */
        val original: Original?,
        val originalContent: String?,
        val songName: String,
        val artistName: String,
        val newSongArtistId: String?,
        val editorMode: EditorMode,
        val keepPrivate: Boolean,
        val hasPendingFix: Boolean,
        val submitted: Boolean,
        val createdTabId: String?,
        /** [Form.isSavedDraft] */
        val isSavedDraft: Boolean = false,
    )

    private data class Form(
        /**
         * The song the tab is for, or null while none is picked, or the picked song is new and not added yet
         */
        val songId: String? = null,
        val songName: String = "",
        val artistName: String = "",

        /**
         * The genre of the picked song if it's new, to add it with when the tab is submitted; null otherwise
         */
        val newSongGenre: SongGenre? = null,

        /**
         * The ID of the new song's artist, once known: found by the song picker, or added on submitting
         */
        val newSongArtistId: String? = null,
        val type: TabType = TabType.Chords,
        val difficulty: TabDifficulty = TabDifficulty.NotSet,
        val tuning: TabTuning? = null,
        val tuningRequest: TuningRequest? = null,
        val capo: Int = 0,
        val editorMode: EditorMode = EditorMode.Visual,
        val submissionStatus: LoadingState = LoadingState.NotStarted,
        val createdTabId: String? = null,
        val original: Original? = null,
        val hasPendingFix: Boolean = false,
        val keepPrivate: Boolean = true,
        val songLoadFailed: Boolean = false,
        val isSavedDraft: Boolean = false,
        val draftSaved: Boolean = false,

        /**
         * The fields as they are in the draft the user saved, which leaving doesn't lose
         */
        val saved: Snapshot? = null,
    )

    private val form = MutableStateFlow(Form(songId = selectedSongId))

    private val picker = MutableStateFlow(SongPickerState())

    /** The ID of the artist [SongPickerState.newSongArtist] names, once found */
    private var pickerArtistId: String? = null

    private var songSearchJob: Job? = null
    private var artistLookupJob: Job? = null
    private var songSearchCounted = false

    /** The song an imported file names, to pick once the search for it finds it */
    private var pickWhenFound: TabFile.Song? = null

    /** The content markup and the selection in it; [CreateTabUiState.content] */
    private data class Markup(val text: String = "", val selection: TextSelection = TextSelection(0), val revision: Int = 0)

    private val markup = MutableStateFlow(Markup())

    private data class Details(val versionDescription: String = "", val summary: String = "", val revision: Int = 0)

    private val details = MutableStateFlow(Details())

    /**
     * The fields as the screen filled them in (from the tab being changed or started from), before the user changed
     * anything. A file imported over them counts as a change, since leaving would lose it.
     */
    private val baseline = MutableStateFlow(Snapshot(songId = selectedSongId))

    private fun snapshotOf(form: Form, markup: Markup, details: Details) = Snapshot(
        content = markup.text,
        versionDescription = details.versionDescription,
        summary = details.summary,
        type = form.type,
        difficulty = form.difficulty,
        tuning = form.tuning,
        capo = form.capo,
        songId = form.songId,
        newSongGenre = form.newSongGenre,
        newSongName = form.songName.takeIf { form.newSongGenre != null },
        newSongArtist = form.artistName.takeIf { form.newSongGenre != null },
    )

    /** The part of these fields that a fix can change */
    private fun Snapshot.toOriginal() = Original(
        content = content,
        versionDescription = versionDescription,
        difficulty = difficulty,
        tuning = tuning,
        capo = capo,
    )

    /** A fix, or a change to the user's own tab: it keeps the tab's song, and doesn't send it */
    private val changesExistingTab = mode == CreateTabMode.SuggestFix || mode == CreateTabMode.EditOwn

    /** Fixes and changes to the user's own tab keep its type: neither sends one */
    private val canChangeType = !changesExistingTab

    private data class Editing(val form: Form, val markup: Markup, val details: Details, val baseline: Snapshot)

    /**
     * What the visual editor shows, kept in step with [markup]
     */
    private val editorState = MutableStateFlow(DocumentEditorState())

    /**
     * Change what the visual editor shows. The change goes up a revision, so the screen's fields take it in.
     */
    private fun updateEditor(change: (DocumentEditorState) -> DocumentEditorState) = editorState.update { current ->
        val changed = change(current)
        if (changed == current) changed else changed.copy(revision = current.revision + 1)
    }

    /** The content as the visual editor shows it */
    private val editor: EditorContent get() = editorState.value.content

    /** Where the cursor is in the visual editor, or null before it has been placed */
    private val editorSelection: DocSelection? get() = editorState.value.selection

    /** The last digit written with the fret pad, which a second digit can join to make a two-digit fret */
    private data class LastDigit(val cursor: StaffCursor, val digit: Int, val time: Long)

    private var lastDigit: LastDigit? = null

    private val content: String get() = markup.value.text
    private val versionDescription: String get() = details.value.versionDescription
    private val summary: String get() = details.value.summary

    private val preview = markup.map { it.text }.distinctUntilChanged().map { text -> TabContent(text).contentBlocks }.flowOn(ioDispatcher)

    private val feedbackMessage = MutableStateFlow<UserMessage?>(null)

    private data class AccountPart(val uid: String?, val user: AccountUser?, val isPlus: Boolean, val userMessage: UserMessage?)

    val state: StateFlow<CreateTabUiState> = combine(
        combine(form, markup, details, baseline, ::Editing),
        preview,
        combine(editorState, picker, ::Pair),
        settings.observe { it.fontStyle },
        combine(account.signedInUid, account.currentUser, account.isPlus, feedbackMessage, ::AccountPart),
    ) { (form, markup, details, baseline), preview, (editorState, picker), fontStyle, accountPart ->
        val uid = accountPart.uid
        CreateTabUiState(
            mode = mode,
            songName = form.songName,
            artistName = form.artistName,
            songIsNew = form.newSongGenre != null,
            canChangeSong = mode == CreateTabMode.NewTab,
            songPicker = picker,
            type = form.type,
            canChangeType = canChangeType,
            difficulty = form.difficulty,
            tuning = form.tuning,
            tunings = TabTuning.forType(form.type),
            capo = form.capo,
            askForTuning = form.tuningRequest != null,
            editorMode = form.editorMode,
            preview = preview,
            fontStyle = fontStyle,
            submissionStatus = form.submissionStatus,
            createdTabId = form.createdTabId,
            problems = problemsOf(form, markup, details),
            isSignedIn = uid != null,
            hasPendingFix = form.hasPendingFix,
            keepPrivate = form.keepPrivate,
            content = markup.text,
            selectionStart = markup.selection.start,
            selectionEnd = markup.selection.end,
            contentRevision = markup.revision,
            versionDescription = details.versionDescription,
            summary = details.summary,
            detailsRevision = details.revision,
            editor = editorState,
            hasUnsavedChanges = form.submissionStatus !is LoadingState.Success &&
                snapshotOf(form, markup, details).let { it != baseline && it != form.saved },
            isSavedDraft = form.isSavedDraft,
            draftSaved = form.draftSaved,
            songLoadFailed = form.songLoadFailed,
            accountEmail = accountPart.user?.email,
            isPlus = accountPart.isPlus,
            userMessage = accountPart.userMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreateTabUiState())

    override fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) {
        if (message.isBlank()) return
        val tags = UserFeedback.tags(signedIn = account.signedInUid.value != null, pro = account.isPlus.value, "screen" to "create_tab")
        viewModelScope.launch {
            val sent = withContext(ioDispatcher) { feedback.send(UserFeedback(message, email, tags), screenshot) }
            feedbackMessage.value = UserMessage(if (sent) Message.FeedbackSent else Message.FeedbackFailed)
        }
    }

    override fun onUserMessageShown() {
        feedbackMessage.value = null
    }

    /**
     * What stops the tab from being submitted, in the order the review sheet lists it
     */
    private fun problemsOf(form: Form, markup: Markup, details: Details): List<SubmitProblem> = buildList {
        if (form.songId == null && form.newSongGenre == null) {
            add(SubmitProblem.NoSong)
        } else if (!changesExistingTab && (form.songName.isEmpty() || form.artistName.isEmpty())) {
            // a fix or change to the user's own tab is sent without the song
            add(SubmitProblem.SongNotLoaded)
        }
        if (markup.text.isBlank()) add(SubmitProblem.NoContent)
        if (form.difficulty == TabDifficulty.NotSet) add(SubmitProblem.NoDifficulty)
        val tunings = TabTuning.forType(form.type)
        if (tunings.isNotEmpty() && form.tuning == null) add(SubmitProblem.NoTuning)
        if (form.tuning != null && form.tuning !in tunings) add(SubmitProblem.TuningDoesNotFitType)
        if (form.capo !in CAPO_RANGE) add(SubmitProblem.CapoOutOfRange)
        if (details.versionDescription.length > MAX_DESCRIPTION_LENGTH) add(SubmitProblem.DescriptionTooLong)
        if (details.summary.length > MAX_SUMMARY_LENGTH) add(SubmitProblem.SummaryTooLong)
        // until the tab has loaded there's nothing to compare with, or to send changes to
        val unchanged = form.original != null && form.original == snapshotOf(form, markup, details).toOriginal()
        if (changesExistingTab && unchanged) add(SubmitProblem.NothingChanged)
        if (changesExistingTab && prefillFailed && form.original == null) add(SubmitProblem.TabNotLoaded)
    }

    //#region actions

    override fun difficultyUpdated(difficulty: TabDifficulty) = form.update { it.copy(difficulty = difficulty) }

    override fun typeUpdated(type: TabType) {
        if (canChangeType && type in TabType.CREATABLE) {
            form.update { it.copy(type = type, tuning = it.tuning?.takeIf { tuning -> tuning in TabTuning.forType(type) }) }
        }
    }

    override fun capoUpdated(capo: Int) = form.update { it.copy(capo = capo) }

    override fun contentUpdated(content: String, selectionStart: Int, selectionEnd: Int) {
        markup.update { it.copy(text = content, selection = TextSelection(selectionStart, selectionEnd)) }
    }

    /**
     * Replace the content with [text], with the cursor at [cursor], so the text editor shows it
     */
    private fun setContent(text: String, cursor: Int = 0) {
        markup.update { Markup(text, TextSelection(cursor), it.revision + 1) }
    }

    override fun versionDescriptionUpdated(versionDescription: String) {
        details.update { it.copy(versionDescription = versionDescription) }
    }

    override fun summaryUpdated(summary: String) {
        details.update { it.copy(summary = summary) }
    }

    override fun keepPrivateUpdated(keepPrivate: Boolean) = form.update { it.copy(keepPrivate = keepPrivate) }

    /**
     * Fill in the version description, so its field shows it
     */
    private fun setVersionDescription(versionDescription: String) {
        details.update { it.copy(versionDescription = versionDescription, revision = it.revision + 1) }
    }

    override fun tuningUpdated(tuning: TabTuning) {
        if (tuning !in TabTuning.forType(form.value.type)) return
        val request = form.value.tuningRequest
        form.update { it.copy(tuning = tuning, tuningRequest = null) }
        if (request == TuningRequest.InsertTablature) insertTablature()
    }

    override fun tuningSheetClosed() = form.update { it.copy(tuningRequest = null) }

    override fun insertChord(chord: String) {
        // braces or line breaks in the name would break its markup (`{ch:A}}`)
        val name = sanitizeChordName(chord)
        if (name.isEmpty()) return

        val textToInsert = "{ch:$name}"
        val selection = markup.value.selection
        val newText = content.replaceRange(selection.min, selection.max, textToInsert)
        setContent(newText, cursor = selection.min + textToInsert.length)
    }

    override fun editorModeUpdated(mode: EditorMode) {
        if (mode == EditorMode.Visual && form.value.editorMode != EditorMode.Visual) startEditing(content)
        form.update { it.copy(editorMode = mode) }
    }

    override fun songQueryUpdated(query: String) {
        if (query == picker.value.query) return
        pickWhenFound = null
        picker.update { it.copy(query = query) }
        searchSongs(query, wait = true)
    }

    /**
     * Search for songs named [query], after a pause if [wait] (so typing doesn't search for every letter)
     */
    private fun searchSongs(query: String, wait: Boolean) {
        songSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < MIN_SONG_QUERY_LENGTH) {
            picker.update { it.copy(results = emptyList(), searchState = LoadingState.NotStarted) }
            return
        }
        picker.update { it.copy(searchState = LoadingState.Loading) }
        songSearchJob = viewModelScope.launch {
            if (wait) delay(SONG_SEARCH_DELAY)
            if (!songSearchCounted) {
                songSearchCounted = true
                UsageMetrics.searchScreenOpened("song_selection")
            }
            val (results, searchState) = try {
                val found = withTimeoutOrNull(SONG_SEARCH_TIMEOUT) { findSongs(trimmed) }
                if (found == null) emptyList<SongChoice>() to LoadingState.Error(Message.SearchTimeout) else found to LoadingState.Success
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: TabsBackend.NoInternetException) {
                emptyList<SongChoice>() to LoadingState.Error(Message.SearchNoInternet)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error searching for the song of a new tab", ex, "create_tab.song_search")
                emptyList<SongChoice>() to LoadingState.Error(Message.SearchUnexpectedError)
            }
            picker.update { it.copy(results = results, searchState = searchState) }
            pickWhenFound?.let { song ->
                pickWhenFound = null
                pickImportedSong(song, results)
            }
        }
    }

    /**
     * The songs named [query]: the first page of search results, and songs users added that are named exactly that
     * (which search doesn't return)
     */
    private suspend fun findSongs(query: String): List<SongChoice> {
        val exactMatches = try {
            tabs.refreshExactMatches(query, allowPending = true)
            tabs.observeExactMatches(query, allowPending = true).first()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // best effort: the search results don't depend on this
            AppLog.w(TAG, "Couldn't fetch exact song name matches", ex)
            emptyList()
        }
        val found = tabs.search(query, artistId = null, types = TabType.entries.toSet()).nextPage()
        return SongSearchResult.groupBySong(exactMatches + found).map { SongChoice(it.song.songId, it.song.songName, it.song.artistName) }
    }

    override fun songPicked(song: SongChoice) {
        if (mode != CreateTabMode.NewTab) return
        form.update { it.copy(songId = song.songId, songName = song.songName, artistName = song.artistName, newSongGenre = null, newSongArtistId = null) }
    }

    override fun newSongUpdated(songName: String, artistName: String, genre: SongGenre) {
        val artistChanged = artistName.trim() != picker.value.newSongArtist.trim()
        picker.update { it.copy(newSongName = songName, newSongArtist = artistName, newSongGenre = genre) }
        if (artistChanged) lookUpArtist(artistName.trim(), wait = true)
    }

    /**
     * Find out whether an artist named [artistName] exists, after a pause if [wait] (so typing doesn't look up every
     * letter)
     */
    private fun lookUpArtist(artistName: String, wait: Boolean) {
        artistLookupJob?.cancel()
        pickerArtistId = null
        if (artistName.isEmpty()) {
            picker.update { it.copy(artistMatch = ArtistMatch.Unknown) }
            return
        }
        picker.update { it.copy(artistMatch = ArtistMatch.Checking) }
        artistLookupJob = viewModelScope.launch {
            if (wait) delay(ARTIST_LOOKUP_DELAY)
            val match = try {
                pickerArtistId = tabs.findArtistId(artistName)
                ArtistMatch.Existing
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: NotFoundException) {
                ArtistMatch.New
            } catch (ex: Exception) {
                // it's looked up again when the tab is submitted
                AppLog.w(TAG, "Couldn't look up the artist of a new song", ex)
                ArtistMatch.Unknown
            }
            picker.update { it.copy(artistMatch = match) }
        }
    }

    override fun newSongPicked() {
        val new = picker.value
        if (mode != CreateTabMode.NewTab || !new.canPickNewSong) return
        val artistId = pickerArtistId.takeIf { new.artistMatch == ArtistMatch.Existing }
        form.update {
            it.copy(
                songId = null,
                songName = new.newSongName.trim(),
                artistName = new.newSongArtist.trim(),
                newSongGenre = new.newSongGenre,
                newSongArtistId = artistId,
            )
        }
    }

    /**
     * Fill in the song picker from the song an imported file names: search for it, and describe it as the new song
     * in case it isn't found
     */
    private fun prefillSongPicker(song: TabFile.Song) {
        picker.update {
            it.copy(query = song.title, newSongName = song.title, newSongArtist = song.artist.orEmpty(), revision = it.revision + 1)
        }
        song.artist?.let { lookUpArtist(it.trim(), wait = false) }
        pickWhenFound = song
        searchSongs(song.title, wait = false)
    }

    /**
     * Pick the one song found that's the imported file's [song], unless the user already picked one
     */
    private fun pickImportedSong(song: TabFile.Song, results: List<SongChoice>) {
        val current = form.value
        if (current.songId != null || current.newSongGenre != null) return
        results.filter { found ->
            found.songName.equals(song.title.trim(), ignoreCase = true) &&
                (song.artist == null || found.artistName.equals(song.artist.trim(), ignoreCase = true))
        }.singleOrNull()?.let(::songPicked)
    }

    override fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?) {
        val before = editorState.value
        val section = before.content.sections.getOrNull(sectionIndex) ?: return
        val textsBefore = before.content.sections.map(before.content::textOf)
        val textChanged = text != textsBefore[sectionIndex]
        val content = if (textChanged) before.content.editSection(sectionIndex, text) else before.content
        // the edited section's lines start where they did, so the field's selection maps onto them directly
        val start = EditorContent.positionIn(text, section.start, selection.min)
        val cursorLeftSection = content.sectionIndexOf(start) != sectionIndex
        // typing a line of tablature moves it into a staff of its own; the cursor goes with it, to keep typing
        val movedIntoStaff = textChanged && cursorLeftSection
        // the edit reshaped the sections (tablature moved into a staff, say): every field shows the new content
        val expectedTexts = textsBefore.toMutableList().also { it[sectionIndex] = text }
        val reshaped = content.sections.map(content::textOf) != expectedTexts || cursorLeftSection
        editorState.value = before.copy(
            content = content,
            selection = DocSelection(start, EditorContent.positionIn(text, section.start, selection.max)),
            composition = if (movedIntoStaff) null else composition,
            focusRequest = if (movedIntoStaff) before.focusRequest + 1 else before.focusRequest,
            fretPadOpen = false,
            staffAsText = when {
                movedIntoStaff -> true
                section.kind == EditorSection.Kind.Text -> false
                else -> before.staffAsText
            },
            // what the field reported is what it already shows, so it needs no new revision unless the edit changed more
            revision = if (reshaped) before.revision + 1 else before.revision,
        )
        if (textChanged) {
            writeEditorContent()
            val stavesBefore = before.content.sections.count { it.kind == EditorSection.Kind.Staff }
            val stavesAfter = content.sections.count { it.kind == EditorSection.Kind.Staff }
            if (stavesAfter > stavesBefore && form.value.tuning == null && TabTuning.forType(form.value.type).isNotEmpty()) {
                form.update { if (it.tuningRequest == null) it.copy(tuningRequest = TuningRequest.Tablature) else it }
            }
        }
    }

    override fun staffCellTapped(sectionIndex: Int, line: Int, column: Int) {
        val section = editor.sections.getOrNull(sectionIndex)?.takeIf { it.kind == EditorSection.Kind.Staff } ?: return
        val lines = staffLines(section)
        lastDigit = null
        if (lines.getOrNull(line)?.let(TabStaff::isStringLine) != true) {
            // a line that isn't a string of a staff can only be edited as text
            editStaffAsText(sectionIndex)
            return
        }
        val cursor = TabStaff.clamp(lines, StaffCursor(line, column))
        updateEditor {
            it.copy(
                selection = DocSelection(DocPosition(section.start + cursor.line, cursor.column)),
                composition = null,
                staffAsText = false,
                fretPadOpen = true,
            )
        }
    }

    override fun fretPadKey(key: FretPadKey) {
        val position = editorSelection?.start ?: return
        val section = editor.sectionIndexOf(position)?.let { editor.sections[it] }?.takeIf { it.kind == EditorSection.Kind.Staff } ?: return
        val lines = staffLines(section)
        val cursor = StaffCursor(position.line - section.start, position.column)
        val edit = when (key) {
            is FretPadKey.Digit -> {
                val now = clock()
                val previous = lastDigit
                // a second digit tapped quickly on the same cell makes a two-digit fret
                val twoDigits = previous != null && previous.cursor == cursor && now - previous.time < TWO_DIGIT_WINDOW_MS && previous.digit in 1..2
                lastDigit = if (twoDigits) null else LastDigit(cursor, key.digit, now)
                TabStaff.writeFret(lines, cursor, if (twoDigits) previous.digit * 10 + key.digit else key.digit)
            }
            is FretPadKey.Symbol -> TabStaff.writeSymbol(lines, cursor, key.symbol)
            FretPadKey.Clear -> TabStaff.clear(lines, cursor)
            FretPadKey.Left -> TabStaff.move(lines, cursor, columns = -1)
            FretPadKey.Right -> TabStaff.move(lines, cursor, columns = 1)
            FretPadKey.Up -> TabStaff.move(lines, cursor, columns = 0, strings = -1)
            FretPadKey.Down -> TabStaff.move(lines, cursor, columns = 0, strings = 1)
            FretPadKey.InsertColumn -> TabStaff.insertColumn(lines, cursor)
            FretPadKey.DeleteColumn -> TabStaff.deleteColumn(lines, cursor)
            FretPadKey.Bar -> TabStaff.addBar(lines, cursor)
        }
        if (key !is FretPadKey.Digit) lastDigit = null
        val linesChanged = edit.lines != lines
        updateEditor {
            it.copy(
                content = if (linesChanged) it.content.replaceLines(section.start, edit.lines) else it.content,
                selection = DocSelection(DocPosition(section.start + edit.cursor.line, edit.cursor.column)),
            )
        }
        if (linesChanged) writeEditorContent()
    }

    override fun closeFretPad() {
        updateEditor { it.copy(fretPadOpen = false) }
        lastDigit = null
    }

    override fun editStaffAsText(sectionIndex: Int) {
        val section = editor.sections.getOrNull(sectionIndex) ?: return
        val position = editorSelection?.start
        val cursorIsElsewhere = position == null || editor.sectionIndexOf(position) != sectionIndex
        updateEditor {
            it.copy(
                selection = if (cursorIsElsewhere) DocSelection(DocPosition(section.start, 0)) else it.selection,
                composition = null,
                fretPadOpen = false,
                staffAsText = true,
                focusRequest = it.focusRequest + 1,
            )
        }
    }

    override fun deleteStaff(sectionIndex: Int) {
        val section = editor.sections.getOrNull(sectionIndex)?.takeIf { it.kind == EditorSection.Kind.Staff } ?: return
        updateEditor {
            it.copy(
                content = it.content.removeLines(section.start, section.end),
                selection = null,
                composition = null,
                fretPadOpen = false,
                staffAsText = false,
            )
        }
        writeEditorContent()
    }

    private fun staffLines(section: EditorSection): List<String> = (section.start until section.end).map { editor.lines[it].line.text }

    override fun addChord(line: Int, column: Int, name: String) = editEditor { it.addChord(line, column, name) }

    override fun addChordAtCursor(name: String) {
        val cursor = cursorOrEnd()
        editEditor { it.addChord(cursor.line, cursor.column, name) }
    }

    override fun renameChord(line: Int, chordIndex: Int, name: String) = editEditor { it.renameChord(line, chordIndex, name) }

    override fun moveChord(line: Int, chordIndex: Int, delta: Int) = editEditor { it.moveChord(line, chordIndex, delta) }

    override fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition) = editEditor { it.moveChordTo(line, chordIndex, to) }

    override fun removeChord(line: Int, chordIndex: Int) = editEditor { it.removeChord(line, chordIndex) }

    override fun insertSectionHeader(name: String) {
        val (newContent, cursor) = editor.insertSectionHeader(cursorOrEnd().line, name)
        updateEditor { it.withCursorMovedTo(cursor, newContent) }
        writeEditorContent()
    }

    override fun insertTablature() {
        // the staff's strings are named after the tuning, so choose that first; drums have none, so their lines are the kit's
        val lines = if (TabTuning.forType(form.value.type).isEmpty()) {
            DRUM_LINES
        } else {
            (form.value.tuning ?: return form.update { it.copy(tuningRequest = TuningRequest.InsertTablature) }).strings
        }
        val staff = TabStaff.emptyStaff(TabStaff.stringNames(lines))
        val (newContent, cursor) = editor.insertStaff(cursorOrEnd().line, staff)
        val firstCell = cursor.copy(column = TabStaff.firstColumn(staff.first()))
        updateEditor { it.withCursorMovedTo(firstCell, newContent).copy(staffAsText = false, fretPadOpen = true) }
        writeEditorContent()
        lastDigit = null
    }

    /**
     * The editor showing [newContent] with the cursor moved to [cursor], which takes the focus
     */
    private fun DocumentEditorState.withCursorMovedTo(cursor: DocPosition, newContent: EditorContent) =
        copy(content = newContent, selection = DocSelection(cursor), composition = null, focusRequest = focusRequest + 1)

    /** The cursor in the visual editor, or the end of the content if it hasn't been placed */
    private fun cursorOrEnd(): DocPosition = editorSelection?.start ?: editor.lines.lastIndex.coerceAtLeast(0).let { line ->
        DocPosition(line, editor.lines.getOrNull(line)?.line?.text?.length ?: 0)
    }

    private fun editEditor(edit: (EditorContent) -> EditorContent) {
        updateEditor { it.copy(content = edit(it.content)) }
        writeEditorContent()
    }

    /** Show [markup] in the visual editor */
    private fun startEditing(markup: String) {
        updateEditor { it.copy(content = EditorContent.fromMarkup(markup), selection = null, composition = null) }
    }

    private fun writeEditorContent() {
        setContent(TabMarkup.serialize(editor.toDocument()))
    }

    override fun submitTab() {
        val current = form.value
        // tapped again before the first submission finished, or after it succeeded
        if (current.submissionStatus is LoadingState.Loading || current.submissionStatus is LoadingState.Success) return
        val problem = problemsOf(current, markup.value, details.value).firstOrNull()
        if (problem != null) {
            ErrorReports.problem(TAG, "Missing or invalid data in CreateTabViewModel.submitTab() (${problem.name}); the app shouldn't have let the user click Submit", "create_tab.invalid_submit")
            form.update { it.copy(submissionStatus = LoadingState.Error(message = Message.TabCreationFailedMissingArguments)) }
            return
        }

        if (editTabId != null) {
            submitChanges(editTabId, current)
            return
        }

        // adding a new song and artist needs an account too: add nothing that can't be finished
        if (account.signedInUid.value == null) {
            form.update { it.copy(submissionStatus = LoadingState.Error(message = Message.TabCreationFailed, errorDetails = "Not signed in")) }
            return
        }

        form.update { it.copy(submissionStatus = LoadingState.Loading) }
        viewModelScope.launch {
            val songId = current.songId ?: try {
                addNewSong(current)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Error adding the new song of a new tab", ex, "create_tab.add_song")
                form.update { it.copy(submissionStatus = submissionError(ex, Message.ErrorCreatingSong)) }
                return@launch
            }
            // sent again: the same tab, so the server doesn't get it twice. Its ID is kept before
            // it's sent, in case the app is closed in the background before it's answered.
            val unanswered = unansweredTab?.takeIf { it.songId == songId && it.isPrivate == current.keepPrivate }
                ?: UnansweredTab(id = newTabId(), songId = songId, isPrivate = current.keepPrivate)
            unansweredTab = unanswered
            val newTab = TabRequestType(
                id = unanswered.id,
                song_id = songId,
                type = current.type.serverName,
                content = content,
                version_description = versionDescription,
                difficulty = current.difficulty.name,
                tuning = tuningToSend(current),
                capo = current.capo,
            )
            try {
                val completedTab = tabs.createTab(newTab, isPrivate = current.keepPrivate)
                // search shows neither private nor pending tabs, so Favorites is where the user finds it again
                playlists.edit { addToFavorites(completedTab.tabId, 0) }
                unansweredTab = null
                form.update { it.copy(createdTabId = completedTab.tabId, submissionStatus = LoadingState.Success) }
                deleteSavedDraft()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Error submitting tab (private ${current.keepPrivate})", ex, if (current.keepPrivate) "tab.save_private" else "create_tab.submit")
                // only a tab that wasn't answered may have arrived
                if (ex !is TabsBackend.NoInternetException) unansweredTab = null
                form.update { it.copy(submissionStatus = submissionError(ex, Message.TabCreationFailed)) }
            }
        }
    }

    /**
     * A new tab that was sent but not answered (yet). The server may still get it, so submitting again sends it with
     * the same ID rather than adding another.
     */
    @Serializable
    private data class UnansweredTab(val id: String, val songId: String, val isPrivate: Boolean)

    /** Kept in the saved state, so it outlives the app being closed in the background while it's sent */
    private var unansweredTab: UnansweredTab?
        get() = savedState.get<String>(UNANSWERED_TAB_KEY)?.let { saved ->
            try {
                draftJson.decodeFromString(UnansweredTab.serializer(), saved)
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't read the tab that was sent without an answer", ex)
                null
            }
        }
        set(value) {
            if (value == null) savedState.remove<String>(UNANSWERED_TAB_KEY)
            else savedState[UNANSWERED_TAB_KEY] = draftJson.encodeToString(UnansweredTab.serializer(), value)
        }

    /** An ID for a new tab, like the ones the server makes up (20 letters and digits) */
    private fun newTabId(): String = (1..20).map { ID_CHARACTERS[Random.nextInt(ID_CHARACTERS.length)] }.joinToString("")

    /** What to show when submitting failed with [ex]: that the server couldn't be reached, or else [message] */
    private fun submissionError(ex: Exception, message: Message) =
        if (ex is TabsBackend.NoInternetException) LoadingState.Error(Message.SharingNoInternet)
        else LoadingState.Error(message = message, errorDetails = ex.message ?: "")

    /**
     * Add the picked new song, and its artist if they don't exist yet, as the tab is submitted. What's added is
     * remembered, so trying again after the tab fails doesn't add them twice.
     *
     * @return the new song's ID
     */
    private suspend fun addNewSong(current: Form): String {
        val genre = requireNotNull(current.newSongGenre)
        val artistId = current.newSongArtistId ?: try {
            tabs.findArtistId(current.artistName)
        } catch (ex: NotFoundException) {
            tabs.createArtist(current.artistName)
        }
        form.update { if (it.artistName == current.artistName) it.copy(newSongArtistId = artistId) else it }
        val songId = tabs.createSong(
            SongRequestType(
                song_name = current.songName,
                artist_name = current.artistName,
                artist_id = artistId,
                song_genre = genre.toString(),
            )
        )
        // unless the user picked another song meanwhile
        form.update {
            if (it.songId == null && it.songName == current.songName && it.artistName == current.artistName && it.newSongGenre == genre) {
                it.copy(songId = songId, newSongGenre = null)
            } else it
        }
        return songId
    }

    /**
     * Send the changes to the tab with [tabId]: saved in place if it's the user's own tab, and otherwise
     * suggested as a fix
     */
    private fun submitChanges(tabId: String, current: Form) {
        val editOwn = mode == CreateTabMode.EditOwn
        val changes = TabEditRequestType(
            tab_id = tabId,
            content = content,
            version_description = versionDescription,
            difficulty = current.difficulty.name,
            tuning = tuningToSend(current),
            capo = current.capo,
            // only a suggested fix has a summary, which is for the moderator
            summary = if (editOwn) "" else summary,
        )

        form.update { it.copy(submissionStatus = LoadingState.Loading) }
        viewModelScope.launch {
            try {
                if (editOwn) tabs.updateOwnTab(changes) else tabs.submitEdit(changes)
                form.update { it.copy(submissionStatus = LoadingState.Success) }
                deleteSavedDraft()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val tags = ErrorReports.tags("tab_id" to tabId)
                if (editOwn) {
                    ErrorReports.unexpected(TAG, "Error saving changes to own tab $tabId", ex, "tab.save_private", tags)
                } else {
                    ErrorReports.unexpected(TAG, "Error submitting a fix to tab $tabId", ex, "create_tab.submit_fix", tags)
                }
                val message = if (editOwn) Message.TabSaveFailed else Message.FixFailed
                form.update { it.copy(submissionStatus = submissionError(ex, message)) }
            }
        }
    }

    //#endregion

    override fun retrySongDetails() {
        if (!form.value.songLoadFailed) return
        form.update { it.copy(songLoadFailed = false) }
        loadSongDetails()
    }

    /**
     * Fill in [filled] (the tab being changed or started from), except in the fields the user already changed while
     * it loaded, and take it as what the user starts from
     */
    private fun fillIn(filled: Snapshot) {
        val before = baseline.value
        if (content == before.content) {
            setContent(filled.content)
            startEditing(filled.content)
        }
        details.update {
            Details(
                versionDescription = if (it.versionDescription == before.versionDescription) filled.versionDescription else it.versionDescription,
                summary = if (it.summary == before.summary) filled.summary else it.summary,
                revision = it.revision + 1,
            )
        }
        form.update {
            it.copy(
                type = if (it.type == before.type) filled.type else it.type,
                difficulty = if (it.difficulty == before.difficulty) filled.difficulty else it.difficulty,
                tuning = if (it.tuning == before.tuning) filled.tuning else it.tuning,
                capo = if (it.capo == before.capo) filled.capo else it.capo,
            )
        }
        baseline.value = filled
    }

    /**
     * Fill in the fix the user already suggested to [tab] if it's still waiting for review, or
     * otherwise the tab itself. The user's own tab, changed in place, is filled in as it is.
     */
    private suspend fun prefillFix(tab: Tab) {
        val pendingFix = if (mode == CreateTabMode.EditOwn) null else try {
            tabs.fetchMyEdit(tab.tabId)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't check for an earlier fix to tab ${tab.tabId}", ex)
            null
        }
        val asTheTabIs = baseline.value.copy(
            content = tab.content,
            versionDescription = tab.versionDescription,
            summary = "",
            type = tab.tabType ?: TabType.Chords,
            difficulty = difficultyOf(tab.difficulty),
            tuning = tuningOf(tab.tabType ?: TabType.Chords, tab.tuning),
            capo = tab.capo,
        )
        val asTheFixIs = pendingFix?.let {
            asTheTabIs.copy(
                content = it.content,
                versionDescription = it.version_description,
                summary = it.summary,
                difficulty = difficultyOf(it.difficulty),
                tuning = tuningOf(asTheTabIs.type, it.tuning),
                capo = it.capo,
            )
        }
        form.update { it.copy(original = asTheTabIs.toOriginal(), hasPendingFix = pendingFix != null) }
        fillIn(asTheFixIs ?: asTheTabIs)
    }

    /**
     * The tuning stored as [notes] on a tab of [type]: kept if it doesn't fit the type, so the review sheet says
     * so, but never one for drums, which have none (stored tabs say `E A D G B E` when the server gave none)
     */
    private fun tuningOf(type: TabType, notes: String): TabTuning? =
        if (TabTuning.forType(type).isEmpty()) null else TabTuning.fromStringOrNull(notes)

    private fun tuningToSend(current: Form): String =
        if (TabTuning.forType(current.type).isEmpty()) TabTuning.NO_TUNING else requireNotNull(current.tuning).notes

    private fun difficultyOf(name: String) = TabDifficulty.entries.firstOrNull { it != TabDifficulty.NotSet && it.name == name } ?: TabDifficulty.NotSet

    /**
     * Fill in the content and capo from the imported file, over whatever was filled in from the tab (but not over
     * what the user already changed)
     */
    private suspend fun prefillImport(readFile: suspend () -> String) {
        try {
            val text = readFile()
            if (form.value.songId == null) TabFile.songOf(text)?.let(::prefillSongPicker)
            val imported = TabFile.read(text)
            val before = baseline.value
            if (content == before.content) {
                setContent(imported.content)
                startEditing(imported.content)
            }
            form.update { current ->
                if (current.capo != before.capo) current else current.copy(capo = imported.capo?.takeIf { it in CAPO_RANGE } ?: current.capo)
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't import a tab file", ex)
            form.update { it.copy(submissionStatus = LoadingState.Error(message = Message.ImportFailed, errorDetails = ex.message ?: "Unknown error")) }
        }
    }

    /**
     * Fill in the tab being changed or started from, and then the imported file
     */
    private suspend fun prefill(importFile: (suspend () -> String)?) {
        try {
            if (editTabId != null) {
                prefillFix(tabs.loadLatest(editTabId))
            } else if (startingContentTabId != null) {
                val startingTab = tabs.load(startingContentTabId)
                val type = startingTab.tabType?.takeIf { it in TabType.CREATABLE } ?: TabType.Chords
                fillIn(
                    baseline.value.copy(
                        content = startingTab.content,
                        versionDescription = startingTab.versionDescription,
                        capo = startingTab.capo,
                        tuning = TabTuning.fromStringOrNull(startingTab.tuning)?.takeIf { it in TabTuning.forType(type) },
                        type = type,
                    )
                )
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            if (editTabId != null) {
                ErrorReports.unexpected(TAG, "Error loading tab $editTabId to fix", ex, "create_tab.load_fix", ErrorReports.tags("tab_id" to editTabId))
            } else {
                ErrorReports.unexpected(TAG, "Error prefilling tab content", ex, "create_tab.prefill")
            }
            prefillFailed = true
            form.update { it.copy(submissionStatus = LoadingState.Error(message = Message.PrefillingTabFailed, errorDetails = ex.message ?: "Unknown error")) }
        }

        // after the tab, so the file's content replaces the tab's
        if (importFile != null) prefillImport(importFile)
    }

    /**
     * Fetch the song's name and artist to show
     */
    private fun loadSongDetails() {
        val songId = selectedSongId ?: return
        viewModelScope.launch {
            val songDetails = try {
                tabs.fetchSongDetails(songId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Error fetching song details for tab creation", ex, "create_tab.song_details")
                null
            }
            if (songDetails == null) {
                AppLog.w(TAG, "Couldn't find song $songId for tab creation")
                form.update { if (it.songId == songId) it.copy(songName = "", artistName = "", songLoadFailed = true) else it }
            } else {
                form.update { if (it.songId == songId) it.copy(songName = songDetails.song_name, artistName = songDetails.artist_name, songLoadFailed = false) else it }
            }
        }
    }

    //#region draft

    private fun draftOf(form: Form, markup: Markup, details: Details, baseline: Snapshot): Draft {
        val editing = snapshotOf(form, markup, details)
        val baselineContent = baseline.content.takeIf { it != editing.content }
        return Draft(
            editing = editing,
            baseline = baseline.copy(content = ""),
            baselineContent = baselineContent,
            original = form.original?.copy(content = ""),
            originalContent = form.original?.content?.takeIf { it != baseline.content },
            songName = form.songName,
            artistName = form.artistName,
            newSongArtistId = form.newSongArtistId,
            editorMode = form.editorMode,
            keepPrivate = form.keepPrivate,
            hasPendingFix = form.hasPendingFix,
            submitted = form.submissionStatus is LoadingState.Success,
            createdTabId = form.createdTabId,
            isSavedDraft = form.isSavedDraft,
        )
    }

    /**
     * What the screen is open for, which a saved draft is kept under
     */
    private val draftEditor: String = when (mode) {
        CreateTabMode.NewTab -> if (selectedSongId == null) "new" else "new:$selectedSongId"
        CreateTabMode.NewVersion -> "version:$startingContentTabId"
        CreateTabMode.SuggestFix -> "fix:$editTabId"
        CreateTabMode.EditOwn -> "own:$editTabId"
    }

    override fun saveDraft() {
        val draft = draftOf(form.value, markup.value, details.value, baseline.value).copy(isSavedDraft = true)
        viewModelScope.launch {
            try {
                tabs.saveDraft(draftEditor, draftJson.encodeToString(Draft.serializer(), draft))
                form.update { it.copy(isSavedDraft = true, draftSaved = true, saved = draft.editing) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't save the draft of a tab", ex, "create_tab.save_draft")
                feedbackMessage.value = UserMessage(Message.TabSaveFailed, listOf(""), isError = true)
            }
        }
    }

    override fun discardDraft() {
        // the screen is closing, which would cancel it
        viewModelScope.launch { withContext(NonCancellable) { deleteSavedDraft() } }
    }

    private suspend fun deleteSavedDraft() {
        try {
            tabs.deleteDraft(draftEditor)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't delete the draft of a tab", ex, "create_tab.delete_draft")
        }
    }

    /**
     * Carry on from the draft the user saved for this, if any
     *
     * @return whether there was one
     */
    private suspend fun restoreSavedDraft(): Boolean {
        val draft = try {
            tabs.draft(draftEditor)?.let { draftJson.decodeFromString(Draft.serializer(), it) }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't read the saved draft of a tab", ex, "create_tab.read_draft")
            null
        } ?: return false
        restore(draft)
        form.update { it.copy(saved = draft.editing) }
        return true
    }

    /**
     * Carry on from [draft], which an earlier ViewModel for this screen saved
     */
    private fun restore(draft: Draft) {
        val editing = draft.editing
        val baselineContent = draft.baselineContent ?: editing.content
        baseline.value = draft.baseline.copy(content = baselineContent)
        form.value = Form(
            songId = editing.songId,
            songName = draft.songName,
            artistName = draft.artistName,
            newSongGenre = editing.newSongGenre,
            newSongArtistId = draft.newSongArtistId,
            type = editing.type,
            difficulty = editing.difficulty,
            tuning = editing.tuning,
            capo = editing.capo,
            editorMode = draft.editorMode,
            submissionStatus = if (draft.submitted) LoadingState.Success else LoadingState.NotStarted,
            createdTabId = draft.createdTabId,
            original = draft.original?.copy(content = draft.originalContent ?: baselineContent),
            hasPendingFix = draft.hasPendingFix,
            keepPrivate = draft.keepPrivate,
            isSavedDraft = draft.isSavedDraft,
        )
        markup.value = Markup(editing.content, TextSelection(0), revision = 1)
        details.value = Details(editing.versionDescription, editing.summary, revision = 1)
        startEditing(editing.content)
    }

    /**
     * The tab being changed or started from couldn't be loaded. No draft is kept then, so a ViewModel built again
     * after the process was stopped tries loading it again, rather than carrying on without it.
     */
    private var prefillFailed = false

    /**
     * Keep the draft in [savedState] as it changes, while it has something to keep: changes the user made, or a
     * submitted tab. Otherwise the screen starts again as it opened.
     */
    private suspend fun saveDraftAsItChanges() {
        combine(form, markup, details, baseline) { form, markup, details, baseline ->
            val worthKeeping = form.submissionStatus is LoadingState.Success || snapshotOf(form, markup, details) != baseline
            if (prefillFailed || !worthKeeping) null else draftOf(form, markup, details, baseline)
        }.distinctUntilChanged().collect { draft ->
            val encoded = draft?.let { draftJson.encodeToString(Draft.serializer(), it) }
            // a draft too big for the saved state would crash the app as it's saved: leave it out instead
            if (encoded != null && encoded.length <= MAX_DRAFT_LENGTH) savedState[DRAFT_KEY] = encoded else savedState.remove<String>(DRAFT_KEY)
        }
    }

    //#endregion

    init {
        val draft = savedState.get<String>(DRAFT_KEY)?.let { saved ->
            try {
                draftJson.decodeFromString(Draft.serializer(), saved)
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't read the saved draft of a tab", ex)
                null
            }
        }
        if (draft != null) restore(draft)

        viewModelScope.launch {
            // the draft already has the tab and the file, and maybe changes to them. A file picked to import is
            // what the user wants now, rather than what they saved earlier.
            if (draft == null && (importFile != null || !restoreSavedDraft())) {
                initialSongQuery?.takeIf { selectedSongId == null && it.isNotBlank() }?.let { query ->
                    picker.update { it.copy(query = query, newSongName = query, revision = it.revision + 1) }
                    searchSongs(query, wait = false)
                }
                prefill(importFile)
            }
            saveDraftAsItChanges()
        }

        if (selectedSongId != null && (form.value.songName.isEmpty() || form.value.artistName.isEmpty())) loadSongDetails()
    }

    companion object {
        // The server rejects anything over these limits, and the website has the same ones: they're also in
        // the backend's firestore.rules and in web/src/model/newTab.ts, so change all three together.
        private const val MAX_DESCRIPTION_LENGTH = 10000
        private const val MAX_SUMMARY_LENGTH = 500
        val CAPO_RANGE = 0..30

        /** Where the draft is kept in the saved state */
        private const val DRAFT_KEY = "create_tab_draft"

        /** Where [unansweredTab] is kept in the saved state */
        private const val UNANSWERED_TAB_KEY = "create_tab_unanswered"

        private const val ID_CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

        /**
         * The longest draft kept in the saved state, in characters. Android keeps the saved state in a buffer of 1 MB
         * shared by the whole app, two bytes a character.
         */
        private const val MAX_DRAFT_LENGTH = 100_000

        private val draftJson = Json { ignoreUnknownKeys = true }

        /** How soon a second digit has to follow the first to make a two-digit fret */
        private const val TWO_DIGIT_WINDOW_MS = 1000L

        /**
         * The lines of a new drum staff, lowest first like a tuning's strings: bass drum, snare, hi-hat, crash
         */
        private val DRUM_LINES = listOf("B", "S", "HH", "C")

        /** Song names shorter than this aren't searched for */
        private const val MIN_SONG_QUERY_LENGTH = 2

        /** How long typing pauses before the song picker searches */
        private val SONG_SEARCH_DELAY = 400.milliseconds
        private val SONG_SEARCH_TIMEOUT = 15.seconds

        /** How long typing pauses before the new song's artist is looked up */
        private val ARTIST_LOOKUP_DELAY = 600.milliseconds
    }
}
