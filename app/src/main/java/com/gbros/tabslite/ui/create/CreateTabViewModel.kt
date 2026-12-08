package com.gbros.tabslite.ui.create

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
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
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.data.tab.editor.EditorMode
import com.gbros.tabslite.data.tab.editor.TabMarkup
import com.gbros.tabslite.data.tab.editor.emptyTablatureStaff
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.data.tab.TabContent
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
 * What the create tab screen is for
 */
enum class CreateTabMode {
    /** A new tab, starting empty */
    NewTab,

    /** Another version of the song, starting from one of its tabs */
    NewVersion,

    /** A fix to an existing tab (typos, chord placement), which replaces it once a moderator approves it */
    SuggestFix,
}

/**
 * Something that stops the tab from being submitted, which the review sheet lists
 */
enum class SubmitProblem {
    /** The song's name and artist haven't loaded, or the song wasn't found */
    SongNotLoaded,
    NoContent,
    NoDifficulty,
    CapoOutOfRange,
    DescriptionTooLong,
    SummaryTooLong,

    /** Suggesting a fix, but nothing differs from the tab */
    NothingChanged,
}

/**
 * What the create tab screen shows, apart from the text the user is typing (the content in the text
 * editor, the version description and the summary of a fix), which [CreateTabViewModel] keeps as
 * Compose state
 */
data class CreateTabUiState(
    val mode: CreateTabMode = CreateTabMode.NewTab,
    val songName: String = "",
    val artistName: String = "",
    val difficulty: TabDifficulty = TabDifficulty.NotSet,
    val tuning: TabTuning = TabTuning.Standard,
    val capo: Int = 0,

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
     * Progress of submitting the tab. Once it succeeds, the screen offers to open [createdTabId].
     */
    val submissionStatus: LoadingState = LoadingState.NotStarted,

    val createdTabId: String? = null,

    /**
     * What still has to be done before the tab can be submitted, in the order the review sheet lists it
     */
    val problems: List<SubmitProblem> = listOf(SubmitProblem.SongNotLoaded, SubmitProblem.NoContent, SubmitProblem.NoDifficulty),

    /**
     * Whether someone is signed in. Tabs and fixes can only be submitted while signed in.
     */
    val isSignedIn: Boolean = false,

    /**
     * When suggesting a fix: the user's earlier fix to this tab is still waiting for review, and was
     * filled in instead of the tab
     */
    val hasPendingFix: Boolean = false,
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
    fun difficultyUpdated(difficulty: TabDifficulty)
    fun capoUpdated(capo: Int)
    fun contentUpdated(content: TextFieldValue)
    fun versionDescriptionUpdated(versionDescription: String)

    /**
     * What the user changed, when suggesting a fix
     */
    fun summaryUpdated(summary: String)
    fun tuningUpdated(tuning: TabTuning)

    /**
     * Insert a chord at the cursor in the text editor
     */
    fun insertChord(chord: String)
    fun editorModeUpdated(mode: EditorMode)
    fun submitTab()
}

/**
 * Writing a new version of a song, optionally starting from the content of [startingContentTabId],
 * or suggesting a fix to the tab with [editTabId]
 */
class CreateTabViewModel(
    private val selectedSongId: String,
    private val startingContentTabId: String?,
    private val editTabId: String?,
    private val tabs: TabRepository,
    private val playlists: PlaylistRepository,
    settings: SettingsRepository,
    account: AccountRepository,
) : ViewModel(), CreateTabActions {

    private val mode = when {
        editTabId != null -> CreateTabMode.SuggestFix
        startingContentTabId != null -> CreateTabMode.NewVersion
        else -> CreateTabMode.NewTab
    }

    /**
     * The fields a fix can change, as the tab has them, to tell whether the user changed anything
     */
    private data class Original(
        val content: String,
        val versionDescription: String,
        val difficulty: TabDifficulty,
        val tuning: TabTuning,
        val capo: Int,
    )

    private data class Form(
        val songName: String = "",
        val artistName: String = "",
        val difficulty: TabDifficulty = TabDifficulty.NotSet,
        val tuning: TabTuning = TabTuning.Standard,
        val capo: Int = 0,
        val editorMode: EditorMode = EditorMode.Visual,
        val submissionStatus: LoadingState = LoadingState.NotStarted,
        val createdTabId: String? = null,
        val original: Original? = null,
        val hasPendingFix: Boolean = false,
    )

    private val form = MutableStateFlow(Form())

    /**
     * The tab content markup. This is the source of truth: the visual editor's document writes back
     * to it on every edit, and the preview and submission read from it. Compose state rather than a
     * flow, so the text editor always shows what was just typed.
     */
    var content: TextFieldValue by mutableStateOf(TextFieldValue(""))
        private set

    /**
     * The content as the visual editor shows it, kept in step with [content]
     */
    var editor: EditorContent by mutableStateOf(EditorContent.fromMarkup(""))
        private set

    /**
     * Where the cursor is in the visual editor, or null before it has been placed
     */
    var editorSelection: DocSelection? by mutableStateOf(null)
        private set

    /**
     * The text the keyboard is still composing in the section with the cursor, kept so autocorrect and
     * suggestions work across edits
     */
    var editorComposition: TextRange? by mutableStateOf(null)
        private set

    /**
     * Goes up each time the editor moves the cursor itself (to a new heading, or into tablature), so the screen
     * moves the focus there
     */
    var editorFocusRequest: Int by mutableIntStateOf(0)
        private set

    var versionDescription: String by mutableStateOf("")
        private set

    var summary: String by mutableStateOf("")
        private set

    // the text above, as flows for the state that depends on it
    private val contentText = MutableStateFlow("")
    private val versionDescriptionText = MutableStateFlow("")
    private val summaryLength = MutableStateFlow(0)

    private data class Texts(val content: String, val versionDescription: String, val summaryLength: Int)

    private val texts = combine(contentText, versionDescriptionText, summaryLength) { content, description, summaryLength ->
        Texts(content, description, summaryLength)
    }

    private val preview = contentText.map { text -> TabContent(text).contentBlocks }

    val state: StateFlow<CreateTabUiState> = combine(
        form,
        texts,
        preview,
        settings.observe { it.fontStyle },
        account.signedInUid,
    ) { form, texts, preview, fontStyle, uid ->
        val changed = form.original == null || form.original != Original(texts.content, texts.versionDescription, form.difficulty, form.tuning, form.capo)
        val problems = buildList {
            if (form.songName.isEmpty() || form.artistName.isEmpty()) add(SubmitProblem.SongNotLoaded)
            if (texts.content.isBlank()) add(SubmitProblem.NoContent)
            if (form.difficulty == TabDifficulty.NotSet) add(SubmitProblem.NoDifficulty)
            if (form.capo !in CAPO_RANGE) add(SubmitProblem.CapoOutOfRange)
            if (texts.versionDescription.length > MAX_DESCRIPTION_LENGTH) add(SubmitProblem.DescriptionTooLong)
            if (texts.summaryLength > MAX_SUMMARY_LENGTH) add(SubmitProblem.SummaryTooLong)
            if (mode == CreateTabMode.SuggestFix && !changed) add(SubmitProblem.NothingChanged)
        }
        CreateTabUiState(
            mode = mode,
            songName = form.songName,
            artistName = form.artistName,
            difficulty = form.difficulty,
            tuning = form.tuning,
            capo = form.capo,
            editorMode = form.editorMode,
            preview = preview,
            fontStyle = fontStyle,
            submissionStatus = form.submissionStatus,
            createdTabId = form.createdTabId,
            problems = problems,
            isSignedIn = uid != null,
            hasPendingFix = form.hasPendingFix,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreateTabUiState())

    //#region actions

    override fun difficultyUpdated(difficulty: TabDifficulty) = form.update { it.copy(difficulty = difficulty) }

    override fun capoUpdated(capo: Int) = form.update { it.copy(capo = capo) }

    override fun contentUpdated(content: TextFieldValue) {
        this.content = content
        contentText.value = content.text
    }

    override fun versionDescriptionUpdated(versionDescription: String) {
        this.versionDescription = versionDescription
        versionDescriptionText.value = versionDescription
    }

    override fun summaryUpdated(summary: String) {
        this.summary = summary
        summaryLength.value = summary.length
    }

    override fun tuningUpdated(tuning: TabTuning) = form.update { it.copy(tuning = tuning) }

    override fun insertChord(chord: String) {
        if (chord.isEmpty()) return

        val textToInsert = "{ch:$chord}"
        val selection = content.selection
        val newText = content.text.replaceRange(selection.start, selection.end, textToInsert)
        contentUpdated(TextFieldValue(newText, selection = TextRange(selection.start + textToInsert.length)))
    }

    override fun editorModeUpdated(mode: EditorMode) {
        if (mode == EditorMode.Visual && form.value.editorMode != EditorMode.Visual) startEditing(content.text)
        form.update { it.copy(editorMode = mode) }
    }

    override fun sectionTextChanged(sectionIndex: Int, value: TextFieldValue) {
        val section = editor.sections.getOrNull(sectionIndex) ?: return
        val textChanged = value.text != editor.textOf(section)
        if (textChanged) editor = editor.editSection(sectionIndex, value.text)
        // the edited section's lines start where they did, so the field's selection maps onto them directly
        val start = EditorContent.positionIn(value.text, section.start, value.selection.min)
        editorSelection = DocSelection(start, EditorContent.positionIn(value.text, section.start, value.selection.max))
        editorComposition = value.composition
        if (textChanged) {
            writeEditorContent()
            // typing a line of tablature moves it into a staff of its own; the cursor goes with it
            if (editor.sectionIndexOf(start) != sectionIndex) {
                editorComposition = null
                editorFocusRequest++
            }
        }
    }

    override fun addChord(line: Int, column: Int, name: String) = editEditor { it.addChord(line, column, name) }

    override fun addChordAtCursor(name: String) {
        val cursor = cursorOrEnd()
        editEditor { it.addChord(cursor.line, cursor.column, name) }
    }

    override fun renameChord(line: Int, chordIndex: Int, name: String) = editEditor { it.renameChord(line, chordIndex, name) }

    override fun moveChord(line: Int, chordIndex: Int, delta: Int) = editEditor { it.moveChord(line, chordIndex, delta) }

    override fun removeChord(line: Int, chordIndex: Int) = editEditor { it.removeChord(line, chordIndex) }

    override fun insertSectionHeader(name: String) {
        val (newContent, cursor) = editor.insertSectionHeader(cursorOrEnd().line, name)
        moveCursorAfterEdit(newContent, cursor)
    }

    override fun insertTablature() {
        val (newContent, cursor) = editor.insertStaff(cursorOrEnd().line, emptyTablatureStaff())
        moveCursorAfterEdit(newContent, cursor)
    }

    /** The cursor in the visual editor, or the end of the content if it hasn't been placed */
    private fun cursorOrEnd(): DocPosition = editorSelection?.start ?: editor.lines.lastIndex.coerceAtLeast(0).let { line ->
        DocPosition(line, editor.lines.getOrNull(line)?.line?.text?.length ?: 0)
    }

    private fun moveCursorAfterEdit(newContent: EditorContent, cursor: DocPosition) {
        editor = newContent
        editorSelection = DocSelection(cursor)
        editorComposition = null
        editorFocusRequest++
        writeEditorContent()
    }

    private fun editEditor(edit: (EditorContent) -> EditorContent) {
        editor = edit(editor)
        writeEditorContent()
    }

    /** Show [markup] in the visual editor */
    private fun startEditing(markup: String) {
        editor = EditorContent.fromMarkup(markup)
        editorSelection = null
        editorComposition = null
    }

    private fun writeEditorContent() {
        contentUpdated(TextFieldValue(TabMarkup.serialize(editor.toDocument())))
    }

    override fun submitTab() {
        val current = form.value
        val problem = when {
            content.text.isBlank() -> "Content is empty"
            current.songName.isEmpty() -> "Song name is empty"
            current.artistName.isEmpty() -> "Artist name is empty"
            current.difficulty == TabDifficulty.NotSet -> "Difficulty is not set"
            versionDescription.length > MAX_DESCRIPTION_LENGTH -> "Version description is too long"
            current.capo !in CAPO_RANGE -> "Capo must be between 0 and 30"
            summary.length > MAX_SUMMARY_LENGTH -> "Summary is too long"
            else -> null
        }
        if (problem != null) {
            Log.e(TAG, "Missing or invalid data in CreateTabViewModel.submitTab() ($problem); the app shouldn't have let the user click Submit")
            form.update { it.copy(submissionStatus = LoadingState.Error(messageStringRef = R.string.message_tab_creation_failed_missing_arguments)) }
            return
        }

        if (editTabId != null) {
            submitFix(editTabId, current)
            return
        }

        val newTab = TabRequestType(
            song_id = selectedSongId,
            content = content.text,
            version_description = versionDescription,
            difficulty = current.difficulty.name,
            tuning = current.tuning.toString(),
            capo = current.capo,
        )

        form.update { it.copy(submissionStatus = LoadingState.Loading) }
        viewModelScope.launch {
            try {
                val completedTab = tabs.createTab(newTab)
                playlists.edit { addToFavorites(completedTab.tabId, 0) }
                form.update { it.copy(createdTabId = completedTab.tabId, submissionStatus = LoadingState.Success) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.e(TAG, "Error submitting tab", ex)
                form.update { it.copy(submissionStatus = LoadingState.Error(messageStringRef = R.string.message_tab_creation_failed, errorDetails = ex.message ?: "")) }
            }
        }
    }

    private fun submitFix(tabId: String, current: Form) {
        val fix = TabEditRequestType(
            tab_id = tabId,
            content = content.text,
            version_description = versionDescription,
            difficulty = current.difficulty.name,
            tuning = current.tuning.toString(),
            capo = current.capo,
            summary = summary,
        )

        form.update { it.copy(submissionStatus = LoadingState.Loading) }
        viewModelScope.launch {
            try {
                tabs.submitEdit(fix)
                form.update { it.copy(submissionStatus = LoadingState.Success) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.e(TAG, "Error submitting a fix to tab $tabId", ex)
                form.update { it.copy(submissionStatus = LoadingState.Error(messageStringRef = R.string.message_fix_failed, errorDetails = ex.message ?: "")) }
            }
        }
    }

    //#endregion

    /**
     * Fill in the fix the user already suggested to [tab] if it's still waiting for review, or
     * otherwise the tab itself
     */
    private suspend fun prefillFix(tab: Tab) {
        val pendingFix = try {
            tabs.fetchMyEdit(tab.tabId)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't check for an earlier fix to tab ${tab.tabId}", ex)
            null
        }
        val original = Original(tab.content, tab.versionDescription, difficultyOf(tab.difficulty), TabTuning.fromString(tab.tuning), tab.capo)
        val start = pendingFix?.let { Original(it.content, it.version_description, difficultyOf(it.difficulty), TabTuning.fromString(it.tuning), it.capo) } ?: original
        contentUpdated(TextFieldValue(start.content))
        versionDescriptionUpdated(start.versionDescription)
        summaryUpdated(pendingFix?.summary.orEmpty())
        startEditing(start.content)
        form.update {
            it.copy(
                difficulty = start.difficulty,
                tuning = start.tuning,
                capo = start.capo,
                original = original,
                hasPendingFix = pendingFix != null,
            )
        }
    }

    private fun difficultyOf(name: String) = TabDifficulty.entries.firstOrNull { it != TabDifficulty.NotSet && it.name == name } ?: TabDifficulty.NotSet

    init {
        if (editTabId != null) {
            viewModelScope.launch {
                try {
                    prefillFix(tabs.load(editTabId))
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Log.e(TAG, "Error loading tab $editTabId to fix", ex)
                    form.update { it.copy(submissionStatus = LoadingState.Error(messageStringRef = R.string.message_prefilling_tab_failed, errorDetails = ex.message ?: "Unknown error")) }
                }
            }
        } else if (startingContentTabId != null) {
            viewModelScope.launch {
                try {
                    val startingTab = tabs.load(startingContentTabId)
                    contentUpdated(TextFieldValue(startingTab.content))
                    versionDescriptionUpdated(startingTab.versionDescription)
                    startEditing(startingTab.content)
                    form.update { it.copy(capo = startingTab.capo, tuning = TabTuning.fromString(startingTab.tuning)) }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Log.e(TAG, "Error prefilling tab content", ex)
                    form.update { it.copy(submissionStatus = LoadingState.Error(messageStringRef = R.string.message_prefilling_tab_failed, errorDetails = ex.message ?: "Unknown error")) }
                }
            }
        }

        // fetch the song's name and artist to show
        viewModelScope.launch {
            val songDetails = try {
                tabs.fetchSongDetails(selectedSongId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.e(TAG, "Error fetching song details for tab creation", ex)
                null
            }
            if (songDetails == null) {
                Log.e(TAG, "Couldn't find song $selectedSongId for tab creation")
                form.update { it.copy(songName = "", artistName = "") }
            } else {
                form.update { it.copy(songName = songDetails.song_name, artistName = songDetails.artist_name) }
            }
        }
    }

    companion object {
        private const val MAX_DESCRIPTION_LENGTH = 10000
        private const val MAX_SUMMARY_LENGTH = 500
        val CAPO_RANGE = 0..30
    }
}
