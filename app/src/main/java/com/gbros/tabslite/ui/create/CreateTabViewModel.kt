package com.gbros.tabslite.ui.create

import android.util.Log
import androidx.compose.runtime.getValue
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
import com.gbros.tabslite.data.tab.editor.ChordLine
import com.gbros.tabslite.data.tab.editor.EditorMode
import com.gbros.tabslite.data.tab.editor.LineAddress
import com.gbros.tabslite.data.tab.editor.TabDocument
import com.gbros.tabslite.data.tab.editor.TabMarkup
import com.gbros.tabslite.data.tab.editor.addChord
import com.gbros.tabslite.data.tab.editor.appendBlock
import com.gbros.tabslite.data.tab.editor.appendEmptyLine
import com.gbros.tabslite.data.tab.editor.deleteLine
import com.gbros.tabslite.data.tab.editor.editLineText
import com.gbros.tabslite.data.tab.editor.emptyTablatureBlock
import com.gbros.tabslite.data.tab.editor.insertLineAfter
import com.gbros.tabslite.data.tab.editor.insertSectionAfter
import com.gbros.tabslite.data.tab.editor.mergeWithPrevious
import com.gbros.tabslite.data.tab.editor.moveChord
import com.gbros.tabslite.data.tab.editor.removeChord
import com.gbros.tabslite.data.tab.editor.renameChord
import com.gbros.tabslite.data.tab.editor.splitLine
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
     * The structured content edited by the visual editor
     */
    val document: TabDocument = TabDocument.empty(),

    /**
     * Chord names already used in this tab, offered first in the chord picker
     */
    val usedChords: List<String> = emptyList(),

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
interface CreateTabActions : IVisualTabEditorActions {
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
        val document: TabDocument = TabDocument.empty(),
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
            document = form.document,
            usedChords = form.document.usedChords,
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

    override fun editorModeUpdated(mode: EditorMode) = form.update { current ->
        if (mode == EditorMode.Visual && current.editorMode != EditorMode.Visual) {
            current.copy(editorMode = mode, document = TabMarkup.parse(content.text))
        } else {
            current.copy(editorMode = mode)
        }
    }

    override fun addChord(address: LineAddress, offset: Int, name: String) = editDocument { it.addChord(address, offset, name) }

    override fun renameChord(address: LineAddress, chordIndex: Int, name: String) = editDocument { it.renameChord(address, chordIndex, name) }

    override fun moveChord(address: LineAddress, chordIndex: Int, delta: Int) = editDocument { it.moveChord(address, chordIndex, delta) }

    override fun removeChord(address: LineAddress, chordIndex: Int) = editDocument { it.removeChord(address, chordIndex) }

    override fun lineTextUpdated(address: LineAddress, text: String) = editDocument { it.editLineText(address, text) }

    override fun splitLine(address: LineAddress, offset: Int) = editDocument { it.splitLine(address, offset) }

    override fun mergeLineWithPrevious(address: LineAddress) = editDocument { it.mergeWithPrevious(address) }

    override fun insertLineAfter(address: LineAddress) = editDocument { it.insertLineAfter(address, ChordLine("")) }

    override fun deleteLine(address: LineAddress) = editDocument { it.deleteLine(address) }

    override fun insertSectionAfter(address: LineAddress, sectionName: String) = editDocument { it.insertSectionAfter(address, sectionName) }

    override fun appendLine() = editDocument { it.appendEmptyLine() }

    override fun appendTablature() = editDocument { it.appendBlock(emptyTablatureBlock()) }

    private fun editDocument(edit: (TabDocument) -> TabDocument) {
        val newDocument = edit(form.value.document)
        form.update { it.copy(document = newDocument) }
        contentUpdated(TextFieldValue(TabMarkup.serialize(newDocument)))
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
        form.update {
            it.copy(
                document = TabMarkup.parse(start.content),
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
                    form.update { it.copy(document = TabMarkup.parse(startingTab.content), capo = startingTab.capo, tuning = TabTuning.fromString(startingTab.tuning)) }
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
