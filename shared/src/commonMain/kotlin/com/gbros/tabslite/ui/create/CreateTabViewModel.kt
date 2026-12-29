package com.gbros.tabslite.ui.create

import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.launchFeedback
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.UserFeedback
import kotlinx.coroutines.withContext
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.ReviewResponseRepository
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tab.DRUMS
import com.gbros.tabslite.data.tab.GUITAR
import com.gbros.tabslite.data.tab.instrumentId
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.tab.TabFile
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.editor.ChordPlace
import com.gbros.tabslite.data.tab.editor.ClipState
import com.gbros.tabslite.data.tab.editor.DocLine
import com.gbros.tabslite.data.tab.editor.FixLimit
import com.gbros.tabslite.data.tab.editor.FixSize
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorClipboard
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.data.tab.editor.EditorHistory
import com.gbros.tabslite.data.tab.editor.EditorSnapshot
import com.gbros.tabslite.data.tab.editor.TabInstrument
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.time.TimeSource

/** What the create tab screen is for */
enum class CreateTabMode {
    NewTab,
    NewVersion,
    SuggestFix,

    /** The user's own private or pending tab, changed in place */
    EditOwn,
}

/**
 * What a new tab is, as the create screen offers it: chords, or tablature for an instrument. Chords are only for guitar:
 * Ukulele Chords is being retired. Piano isn't here, since it has no tablature.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
enum class NewTabKind(
    val type: TabType,
    /** The instrument's ID, as in [com.gbros.tabslite.data.tab.instrumentId] */
    val instrumentId: String,
) {
    /** Chords above the lyrics */
    Chords(TabType.Chords, GUITAR),

    /** Guitar tablature. Drafts from before 5.0.9 could be for another instrument, which was saved as guitar. */
    @JsonNames("OtherTabs")
    GuitarTabs(TabType.Tabs, GUITAR),

    SevenStringGuitarTabs(TabType.Tabs, "7-string guitar"),

    BassTabs(TabType.Bass, "bass"),

    UkuleleTabs(TabType.Tabs, "ukulele"),

    BanjoTabs(TabType.Tabs, "banjo"),

    TenorBanjoTabs(TabType.Tabs, "tenor banjo"),

    DrumTabs(TabType.Drums, DRUMS),
    ;

    /** Whether it's tablature, for which the Type picker also asks the instrument */
    val isTabs: Boolean get() = this != Chords

    /** The instrument, as chords are shown for it; null for drums */
    val instrument: Instrument? get() = Instrument.entries.firstOrNull { it.firestoreId == instrumentId }

    /** The tunings it can have, the standard one first; empty for drums */
    val tunings: List<TabTuning> get() = TabTuning.forInstrument(instrumentId)

    /** Picks the kind from a tab's type and instrument */
    companion object {
        /** The kind a new tab starts as when it's based on a tab of [type] for [instrumentId]; Chords for Ukulele Chords or none */
        fun of(type: TabType?, instrumentId: String = type?.instrument ?: GUITAR): NewTabKind = when (type) {
            TabType.Chords, TabType.Ukulele, null -> Chords
            TabType.Tabs, TabType.Bass, TabType.Drums -> entries.firstOrNull { it.isTabs && it.instrumentId == instrumentId } ?: GuitarTabs
        }
    }
}

/**
 * Where a fix went on as a new version: the song with [songId], starting from the tab with [tabId], on its review sheet if
 * [openReview]. It's in the draft saved under [draft], or null if nothing was changed yet.
 */
data class NewVersionOf(val songId: String, val tabId: String, val openReview: Boolean = true, val draft: String? = null)

/** Something that stops the tab from being submitted, which the review sheet lists */
enum class SubmitProblem {
    /** The song's name and artist haven't loaded, or the song wasn't found */
    SongNotLoaded,
    NoContent,
    NoDifficulty,

    NoTuning,

    /** The tuning isn't one for the tab type's instrument, as a tab from elsewhere can have */
    TuningDoesNotFitType,
    CapoOutOfRange,

    /** A new version has to say what makes it different */
    NoDescription,
    DescriptionTooLong,
    SummaryTooLong,
    NothingChanged,

    /**
     * Suggesting a fix or editing the user's own tab, which couldn't be loaded: what's sent would
     * replace the whole tab with what's in the editor
     */
    TabNotLoaded,
    NoSong,
}

/** Whether the tab being changed or started from is filled in yet: written in before that, the editor would replace the tab instead of changing it */
enum class TabLoad {
    /** It's filled in, or there's none to fill in */
    Done,
    /** It's being loaded, and nothing can be written */
    Loading,
    /** It couldn't be loaded, and nothing can be written until [CreateTabActions.retryTabLoad] has */
    Failed,
}

/**
 * The screen keeps what its text fields show in its own Compose state, seeded from here, and takes this
 * text again only when [contentRevision] or [detailsRevision] goes up.
 */
data class CreateTabUiState(
    /** What the screen is for */
    val mode: CreateTabMode = CreateTabMode.NewTab,
    /** Empty while no song has been picked (or its details haven't loaded) */
    val songName: String = "",
    /** The picked song's artist, or empty like [songName] */
    val artistName: String = "",

    /** The picked song is added (with its artist, if that's new too) when the tab is submitted */
    val songIsNew: Boolean = false,
    /** Whether a song can be picked or changed with the song picker: only for a new tab */
    val canChangeSong: Boolean = false,
    /** What the song picker shows */
    val songPicker: SongPickerState = SongPickerState(),
    /** The type the tab is saved as: [kind]'s for a new tab or version, and the tab's own for a fix or a change to it */
    val type: TabType = TabType.Chords,
    /** What the user picked a new tab or version to be, when [canChangeType] */
    val kind: NewTabKind = NewTabKind.Chords,
    /** Whether [kind] can be changed: a new tab or version, not a fix or a change to the user's own tab */
    val canChangeType: Boolean = false,
    /** The tab's difficulty, [TabDifficulty.NotSet] until one is chosen or filled in */
    val difficulty: TabDifficulty = TabDifficulty.NotSet,
    /** The tuning the tab is written for, or null until one is chosen or filled in */
    val tuning: TabTuning? = null,
    /** The instrument the tab is for, as in [com.gbros.tabslite.data.tab.instrumentId] */
    val instrumentId: String = GUITAR,
    /** The tunings a tab for [instrumentId] can have; empty for drums, which have no tuning to choose */
    val tunings: List<TabTuning> = TabTuning.forType(TabType.Chords),
    /** The capo fret; outside [CreateTabViewModel.CAPO_RANGE] it's a [SubmitProblem.CapoOutOfRange] */
    val capo: Int = 0,

    /** The tuning sheet should open: tablature needs a tuning first, to name its strings */
    val askForTuning: Boolean = false,
    /** [content] parsed into blocks, as the preview shows it */
    val preview: List<TabContentBlock> = emptyList(),
    /** The font setting the preview is shown in */
    val fontStyle: FontStyle = FontStyle.Modern,
    /** Whether to offer the guide to writing tabs: until the user closes the card, and only for a new tab or version (a fix shows [fixLimit] there) */
    val showTabGuideCard: Boolean = false,

    /**
     * Before anything is submitted it's also an error if the tab being changed or started from, or the file
     * being imported, couldn't be filled in.
     */
    val submissionStatus: LoadingState = LoadingState.NotStarted,
    /** The new tab's ID once it's been created, which the screen can open; null when changing an existing tab */
    val createdTabId: String? = null,

    /** In the order the review sheet lists them */
    val problems: List<SubmitProblem> = listOf(SubmitProblem.SongNotLoaded, SubmitProblem.NoContent, SubmitProblem.NoDifficulty, SubmitProblem.NoTuning),
    /** Whether an account is signed in */
    val isSignedIn: Boolean = false,

    /** The user's earlier fix to this tab is still waiting for review, and was filled in instead of the tab */
    val hasPendingFix: Boolean = false,
    /** The user has an earlier fix to this tab, waiting for review or declined, that isn't filled in here: submitting replaces it */
    val replacesEarlierFix: Boolean = false,
    /**
     * Why moderators declined the user's tab or fix being changed here (a declined fix was filled in instead of the tab);
     * empty if they gave no reason, and null if it wasn't declined
     */
    val declinedReason: String? = null,
    /** For a new tab, whether it's saved as private; on by default */
    val keepPrivate: Boolean = true,
    /** Whether [keepPrivate] can be changed: not while the tab is being sent, or once the server has it */
    val canChangePrivacy: Boolean = true,

    /** The tab's markup: the editor writes back to it on every edit, and the preview and submission read from it */
    val content: String = "",
    /** The version description the user wrote */
    val versionDescription: String = "",
    /** What the user changed, when suggesting a fix */
    val summary: String = "",

    /** Goes up when the ViewModel filled in [versionDescription] or [summary] itself, rather than taking in what was typed */
    val detailsRevision: Int = 0,
    /** What the editor shows */
    val editor: DocumentEditorState = DocumentEditorState(),
    /** The editor only shows once this is [TabLoad.Done] */
    val tabLoad: TabLoad = TabLoad.Done,

    /** Leaving the screen would lose something, so leaving asks first */
    val hasUnsavedChanges: Boolean = false,
    /** What's written is in a draft the user saved, which the screen offers to discard */
    val isSavedDraft: Boolean = false,
    /** How many drafts to offer instead of a new tab: 0 once something is written, and for anything but a new tab */
    val draftsToOffer: Int = 0,

    /** The tab has changed since the draft was written; [CreateTabActions.loadLatestVersion] starts again from it as it is now */
    val tabChangedSinceDraft: Boolean = false,

    /** The draft was just saved, so the screen closes */
    val draftSaved: Boolean = false,
    /** The signed in account's email address, which the feedback form starts with, or null */
    val accountEmail: String? = null,
    /** Whether the signed in account has Tabs Lite Pro */
    val isPlus: Boolean = false,

    /** The screen calls [CreateTabActions.onUserMessageShown] once it has shown it */
    val userMessage: UserMessage? = null,
    /** The song's name and artist couldn't be loaded; [CreateTabActions.retrySongDetails] tries again */
    val songLoadFailed: Boolean = false,

    /** The fix changes so much of the tab that moderators may decline it, so the review offers [CreateTabActions.makeNewVersion] */
    val isBigFix: Boolean = false,
    /** What moderators approve in a fix to this tab, or null until the tab has loaded, and when this isn't a fix */
    val fixLimit: FixLimit? = null,
    /** Whether what the signed in account submits is published without review, as an admin's */
    val isAdmin: Boolean = false,
    /** Whether the user's own tab being changed is private (or hasn't loaded yet), so saving it publishes nothing */
    val isOwnTabPrivate: Boolean = false,
    /** Once submitted, whether it's public already, rather than private or waiting for review */
    val wasPublished: Boolean = false,

    /** Set once [CreateTabActions.makeNewVersion] has kept the draft: the screen goes on in the new version's editor, opening [NewVersionOf.draft] */
    val newVersionOf: NewVersionOf? = null,
) {
    /** Whether submitting sends the user's own declined tab for review again, rather than just saving the change */
    val isResubmission: Boolean get() = mode == CreateTabMode.EditOwn && declinedReason != null

    /** Whether submitting publishes this at once, without review */
    val publishes: Boolean get() = isAdmin && when (mode) {
        CreateTabMode.NewTab, CreateTabMode.NewVersion -> !keepPrivate
        CreateTabMode.SuggestFix -> true
        CreateTabMode.EditOwn -> !isOwnTabPrivate
    }

    /** Whether the tab can't be submitted without a description */
    val needsDescription: Boolean get() = mode == CreateTabMode.NewVersion

    /** Whether nothing in [problems] stops the tab from being submitted */
    val canSubmit: Boolean get() = problems.isEmpty()
}

/** What the user can do on the create tab screen */
interface CreateTabActions : IDocumentEditorActions {
    /** Sends the feedback the user wrote on this screen, with [screenshot] if given; ignored if [message] is blank */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?)
    /** Clears [CreateTabUiState.userMessage] */
    fun onUserMessageShown()
    /** Does what the button on [CreateTabUiState.userMessage] says */
    fun onUserMessageAction(action: UserMessage.Action)
    /** Closes the card that offers the guide to writing tabs, for good */
    fun dismissTabGuideCard()
    /** Tries again to load the tab being changed, after [TabLoad.Failed] */
    fun retryTabLoad()
    /** Sets the tab's difficulty */
    fun difficultyUpdated(difficulty: TabDifficulty)
    /** Sets what a new tab or version is, dropping a tuning that doesn't fit it; ignored for a fix or a change to the user's own tab */
    fun kindUpdated(kind: NewTabKind)
    /** Sets the capo fret */
    fun capoUpdated(capo: Int)
    /** Takes in the version description as typed */
    fun versionDescriptionUpdated(versionDescription: String)
    /** Takes in the summary of a fix as typed */
    fun summaryUpdated(summary: String)
    /** Sets whether a new tab is saved as private */
    fun keepPrivateUpdated(keepPrivate: Boolean)
    /** Sets the tuning, then inserts the staff of tablature that asked for it, if any */
    fun tuningUpdated(tuning: TabTuning)

    /** Whether or not a tuning was chosen */
    fun tuningSheetClosed()

    /** Songs are searched for once the typing pauses */
    fun songQueryUpdated(query: String)
    /** Picks [song], one the song picker found; ignored unless writing a new tab */
    fun songPicked(song: SongChoice)

    /** The artist is looked up once the typing pauses. */
    fun newSongUpdated(songName: String, artistName: String, genre: SongGenre)

    /** Nothing is added until the tab is submitted. */
    fun newSongPicked()
    /** Tries loading the song's name and artist again, after it failed */
    fun retrySongDetails()
    /** Creates the tab, or sends the changes to an existing one; [CreateTabUiState.submissionStatus] shows how it went */
    fun submitTab()

    /**
     * Turns a fix into a public new version with the same changes, by way of a draft; see [CreateTabUiState.newVersionOf].
     * Without [openReview] it goes on in the editor, as an ordinary new version if nothing was changed yet.
     */
    fun makeNewVersion(openReview: Boolean = true)

    /** Keeps what's written on this device, in the list of drafts, and closes the screen */
    fun saveDraft()

    /** Saves what's written as a draft, if anything is, and says so, leaving the screen open */
    fun saveDraftInPlace()

    /** Saves what's written as a draft, if anything is, without closing the screen: call it before leaving to sign in */
    fun keepDraftForSignIn()

    /** Forgets what's written as the screen closes, and the draft it was saved in, if any */
    fun discardDraft()

    /** Replaces the draft with the tab as it is now; ignored unless [CreateTabUiState.tabChangedSinceDraft] */
    fun loadLatestVersion()
}

/**
 * What the user writes is kept in [savedState] as they write it, so a ViewModel built again after the app's process
 * was stopped carries on from it, rather than loading the tab or importing the file over it again.
 */
class CreateTabViewModel(
    /** The song the tab is for, or null if none was given */
    private val selectedSongId: String?,
    /** The tab a new version starts from, or null */
    private val startingContentTabId: String?,
    /** The tab to suggest a fix to, or to change in place if [editOwn]; null for a new tab */
    private val editTabId: String?,
    /** Loads, searches and creates tabs, songs and artists, and keeps saved drafts */
    private val tabs: TabRepository,
    /** Where a created tab is added to Favorites */
    private val playlists: PlaylistRepository,
    /** The preview's font, and whether the guide's card was closed */
    private val settings: SettingsRepository,
    /** The signed in account, for submitting and feedback */
    private val account: AccountRepository,
    /** Sends the user's feedback */
    private val feedback: FeedbackSender,
    /** What moderators answered about the user's tabs and fixes, to start again from a declined one */
    private val reviews: ReviewResponseRepository,
    /** The chords of what was copied last, in any editor */
    private val clipboard: EditorClipboard,
    /** The time in milliseconds, for telling a two-digit fret from two notes */
    private val clock: () -> Long = TimeSource.Monotonic.markNow().let { start -> { start.elapsedNow().inWholeMilliseconds } },
    /** A file's content and capo replace the tab's */
    importFile: (suspend () -> String)? = null,
    editOwn: Boolean = false,
    /** Only used if no song is picked */
    initialSongQuery: String? = null,
    /**
     * The editor of the draft to carry on from ([com.gbros.tabslite.data.tab.DraftSummary.editor]). With null, a new tab
     * or version starts fresh, and a fix or a change to the user's own tab carries on from its last edited draft.
     */
    private val draftToOpen: String? = null,
    /** Outlives the app's process on Android */
    private val savedState: SavedStateHandle = SavedStateHandle(),
    /** Where the preview is parsed and feedback is sent */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel(), CreateTabActions {

    /** What the screen is for, from which tab IDs it was given */
    private val mode = when {
        editTabId != null && editOwn -> CreateTabMode.EditOwn
        editTabId != null -> CreateTabMode.SuggestFix
        startingContentTabId != null -> CreateTabMode.NewVersion
        else -> CreateTabMode.NewTab
    }

    /** As the tab has them, to tell whether the user changed anything */
    @Serializable
    private data class Original(
        /** The content markup */
        val content: String,
        /** The version description */
        val versionDescription: String,
        /** The difficulty */
        val difficulty: TabDifficulty,
        /** The tuning, or null if there's none */
        val tuning: TabTuning?,
        /** The capo fret */
        val capo: Int,
    )

    /** Why the tuning sheet was opened without the user asking */
    private enum class TuningRequest {
        InsertTablature,
        Tablature,
    }

    /** The tab's details that the form, the drafts and what the screen filled in all have, so they're copied as one */
    @Serializable
    private data class TabFields(
        /** As [CreateTabUiState.type] */
        val type: TabType = TabType.Chords,
        /** As [CreateTabUiState.kind] */
        val kind: NewTabKind = NewTabKind.Chords,
        /** As [CreateTabUiState.instrumentId]; empty only in drafts from before it was kept, until [withInstrument] fills it in */
        val instrumentId: String = "",
        /** As [CreateTabUiState.difficulty] */
        val difficulty: TabDifficulty = TabDifficulty.NotSet,
        /** As [CreateTabUiState.tuning] */
        val tuning: TabTuning? = null,
        /** As [CreateTabUiState.capo] */
        val capo: Int = 0,
    ) {
        /** As [CreateTabUiState.tunings] */
        val tunings: List<TabTuning> get() = TabTuning.forInstrument(instrumentId)

        /** What the tab is written for */
        val instrument: TabInstrument get() = TabInstrument(kind, type, instrumentId, tuning)

        /** These for another [instrument] */
        fun writtenFor(instrument: TabInstrument) =
            copy(kind = instrument.kind, type = instrument.type, instrumentId = instrument.instrumentId, tuning = instrument.tuning)

        /** These with their instrument, which a draft without one has from its type */
        fun withInstrument() = if (instrumentId.isEmpty()) copy(instrumentId = if (kind.isTabs) kind.instrumentId else type.instrument ?: GUITAR) else this

        /** [filled], except in the fields that were changed since they were as [before] */
        fun filledIn(before: TabFields, filled: TabFields) = TabFields(
            type = if (type == before.type) filled.type else type,
            kind = if (kind == before.kind) filled.kind else kind,
            instrumentId = if (instrumentId == before.instrumentId) filled.instrumentId else instrumentId,
            difficulty = if (difficulty == before.difficulty) filled.difficulty else difficulty,
            tuning = if (tuning == before.tuning) filled.tuning else tuning,
            capo = if (capo == before.capo) filled.capo else capo,
        )
    }

    /**
     * A field added here is also read in [snapshotOf], filled in by [fillIn] and [restore], and goes in
     * [toOriginal] if a fix can change it. One added to [TabFields] only needs [toOriginal], and its line in [TabFields.filledIn].
     */
    @Serializable
    private data class Snapshot(
        /** The content markup */
        val content: String = "",
        /** The version description */
        val versionDescription: String = "",
        /** The summary of a fix */
        val summary: String = "",
        /** The type, tuning and so on; in a stored draft they're beside the others ([FlatSnapshotSerializer]) */
        val fields: TabFields = TabFields(),
        /** The picked song, or null while none is picked or it's new */
        val songId: String? = null,
        /** Null unless the picked song is new */
        val newSongGenre: SongGenre? = null,
        /** The new song's name; null unless the picked song is new */
        val newSongName: String? = null,
        /** The new song's artist; null unless the picked song is new */
        val newSongArtist: String? = null,
    )

    /** Stores [Snapshot.fields] beside the snapshot's other fields, as drafts had them before they were grouped: saved ones must still open */
    private object FlatSnapshotSerializer : JsonTransformingSerializer<Snapshot>(Snapshot.serializer()) {
        /** The name [Snapshot.fields] has in the JSON */
        private const val FIELDS = "fields"

        override fun transformSerialize(element: JsonElement) = buildJsonObject {
            for ((name, value) in element.jsonObject) {
                if (name == FIELDS) value.jsonObject.forEach { (field, fieldValue) -> put(field, fieldValue) } else put(name, value)
            }
        }

        // each side ignores the fields it doesn't know, so both can read the whole object
        override fun transformDeserialize(element: JsonElement) = JsonObject(element.jsonObject + (FIELDS to element))
    }

    /** Tabs can be long, so each content is only stored where it differs. */
    @Serializable
    private data class Draft(
        /** The fields as they are now */
        @Serializable(with = FlatSnapshotSerializer::class)
        val editing: Snapshot,
        /** [baseline], whose content is [baselineContent], or [editing]'s if that's null */
        @Serializable(with = FlatSnapshotSerializer::class)
        val baseline: Snapshot,
        /** [baseline]'s content, or null if it's the same as [editing]'s */
        val baselineContent: String?,
        /** [Form.original], whose content is [originalContent], or the baseline's if that's null */
        val original: Original?,
        /** [original]'s content, or null if it's the same as the baseline's */
        val originalContent: String?,
        /** [Form.songName] */
        val songName: String,
        /** [Form.artistName] */
        val artistName: String,
        /** [Form.newSongArtistId] */
        val newSongArtistId: String?,
        /** [Form.keepPrivate] */
        val keepPrivate: Boolean,
        /** [Form.hasPendingFix] */
        val hasPendingFix: Boolean,
        /** [Form.replacesEarlierFix] */
        val replacesEarlierFix: Boolean = false,
        /** [Form.declinedReason] */
        val declinedReason: String? = null,
        /** [Form.isOwnTabPrivate] */
        val isOwnTabPrivate: Boolean = false,
        /** [Form.wasPublished] */
        val wasPublished: Boolean = false,
        /** Whether the tab was submitted successfully */
        val submitted: Boolean,
        /** [Form.createdTabId] */
        val createdTabId: String?,
        /** [Form.isSavedDraft] */
        val isSavedDraft: Boolean = false,
        /** [CreateTabViewModel.unansweredTab], read only from a draft the user saved */
        val unansweredTab: UnansweredTab? = null,
        /** [Form.savedDraftEditor]; null in drafts from before there could be several, which are [draftEditor]'s */
        val savedDraftEditor: String? = null,
        /** [Form.partlySent] */
        val partlySent: Boolean = false,
        /** Whether [editing] is as in the draft the user saved ([Form.saved]) */
        val asSaved: Boolean = false,
    )

    /** The form's fields and progress, apart from the text ([markup], [details]), the editor and the song picker */
    private data class Form(
        /** Null while none is picked, or the picked song is new and not added yet */
        val songId: String? = null,
        /** The picked song's name, or empty */
        val songName: String = "",
        /** The picked song's artist, or empty */
        val artistName: String = "",

        /** Null unless the picked song is new */
        val newSongGenre: SongGenre? = null,

        /** Once known: found by the song picker, or added on submitting */
        val newSongArtistId: String? = null,
        /** The type, tuning and so on */
        val fields: TabFields = TabFields(instrumentId = GUITAR),
        /** Why the tuning sheet is open, or null if it isn't asked for */
        val tuningRequest: TuningRequest? = null,
        /** As [CreateTabUiState.submissionStatus] */
        val submissionStatus: LoadingState = LoadingState.NotStarted,
        /** As [CreateTabUiState.createdTabId] */
        val createdTabId: String? = null,
        /** The fields as the tab being changed has them; null until it's loaded, and for a new tab */
        val original: Original? = null,
        /** As [CreateTabUiState.hasPendingFix] */
        val hasPendingFix: Boolean = false,
        /** As [CreateTabUiState.replacesEarlierFix] */
        val replacesEarlierFix: Boolean = false,
        /** As [CreateTabUiState.declinedReason] */
        val declinedReason: String? = null,
        /** As [CreateTabUiState.isOwnTabPrivate] */
        val isOwnTabPrivate: Boolean = false,
        /** As [CreateTabUiState.wasPublished] */
        val wasPublished: Boolean = false,
        /** As [CreateTabUiState.keepPrivate] */
        val keepPrivate: Boolean = true,
        /** As [CreateTabUiState.songLoadFailed] */
        val songLoadFailed: Boolean = false,
        /** The editor the draft the user saved of this is under, or null if this isn't in a saved draft */
        val savedDraftEditor: String? = null,
        /** Whether the server has this new tab, but not the latest changes: submitting them updates that tab */
        val partlySent: Boolean = false,
        /** As [CreateTabUiState.draftSaved] */
        val draftSaved: Boolean = false,

        /** As in the draft the user saved, which leaving doesn't lose */
        val saved: Snapshot? = null,

        /** As [CreateTabUiState.tabLoad] */
        val tabLoad: TabLoad = TabLoad.Done,

        /** As [CreateTabUiState.newVersionOf] */
        val newVersionOf: NewVersionOf? = null,

        /** The tab as it is now, if it's not as it was in [original] when the draft was written; otherwise null */
        val changedTab: Tab? = null,
        /** The tab being changed as it was last loaded, for how much people rely on it */
        val baseTab: Tab? = null,
    ) {
        /** As [CreateTabUiState.isSavedDraft] */
        val isSavedDraft: Boolean get() = savedDraftEditor != null

        /** Whether the song, kind and privacy must stay as they were sent: updating a tab can't change them, so it'd add another */
        val keepsWhatWasSent: Boolean get() = partlySent || submissionStatus is LoadingState.Loading
    }

    /** The form's fields and progress */
    private val form = MutableStateFlow(
        Form(
            songId = selectedSongId,
            isOwnTabPrivate = mode == CreateTabMode.EditOwn,
            tabLoad = if (editTabId != null || startingContentTabId != null) TabLoad.Loading else TabLoad.Done,
        )
    )

    /** Changes the tab's type, tuning and so on */
    private fun updateFields(change: (TabFields) -> TabFields) = form.update { it.copy(fields = change(it.fields)) }

    /** What the song picker shows */
    private val picker = MutableStateFlow(SongPickerState())

    /** The ID of the artist [SongPickerState.newSongArtist] names, once found */
    private var pickerArtistId: String? = null

    /** The running song search, which the next one cancels */
    private var songSearchJob: Job? = null
    /** The running artist lookup, which the next one cancels */
    private var artistLookupJob: Job? = null
    /** Whether a song search was already counted with [UsageMetrics.searchScreenOpened] */
    private var songSearchCounted = false

    /** The song an imported file names, to pick once the search for it finds it */
    private var pickWhenFound: TabFile.Song? = null

    /** [CreateTabUiState.content] */
    private val markup = MutableStateFlow("")

    /** The version description and fix summary; [revision] goes up when the ViewModel filled them in */
    private data class Details(val versionDescription: String = "", val summary: String = "", val revision: Int = 0)

    /** The version description and fix summary, as [Details] */
    private val details = MutableStateFlow(Details())

    /**
     * As the screen filled them in, before the user changed anything. A file imported over them counts as a
     * change, since leaving would lose it.
     */
    private val baseline = MutableStateFlow(Snapshot(fields = TabFields(instrumentId = GUITAR), songId = selectedSongId))

    /** The fields the user can change, as they are in [form], [markup] and [details] */
    private fun snapshotOf(form: Form, markup: String, details: Details) = Snapshot(
        content = markup,
        versionDescription = details.versionDescription,
        summary = details.summary,
        fields = form.fields,
        songId = form.songId,
        newSongGenre = form.newSongGenre,
        newSongName = form.songName.takeIf { form.newSongGenre != null },
        newSongArtist = form.artistName.takeIf { form.newSongGenre != null },
    )

    /** The part of these fields that a fix can change */
    private fun Snapshot.toOriginal() = Original(
        content = content,
        versionDescription = versionDescription,
        difficulty = fields.difficulty,
        tuning = fields.tuning,
        capo = fields.capo,
    )

    /** Whether the screen changes an existing tab (a fix, or the user's own tab) rather than creating one */
    private val changesExistingTab = mode == CreateTabMode.SuggestFix || mode == CreateTabMode.EditOwn

    /** Fixes and changes to the user's own tab keep its type: neither sends one */
    private val canChangeType = !changesExistingTab

    /** [form], [markup], [details] and [baseline] together, as [state] combines them */
    private data class Editing(val form: Form, val markup: String, val details: Details, val baseline: Snapshot)

    /** What the editor shows; [writeEditorContent] copies its edits to [markup] */
    private val editorState = MutableStateFlow(DocumentEditorState())

    /** The change goes up a revision, so the screen's fields take it in. Only [selectedChord] is selected after it. */
    private fun updateEditor(selectedChord: ChordPlace? = null, change: (DocumentEditorState) -> DocumentEditorState) = editorState.update { current ->
        val changed = change(current).copy(selectedChord = selectedChord)
        if (changed == current) changed else changed.copy(revision = current.revision + 1)
    }

    /** The content as the editor shows it */
    private val editor: EditorContent get() = editorState.value.content

    /** Where the cursor is in the editor, or null when it isn't placed */
    private val editorSelection: DocSelection? get() = editorState.value.selection

    /** What undo and redo go back to; [setHistory] shows whether there's anything */
    private var history = EditorHistory()

    /** Changes what can be undone and redone, which the fields don't show, so it needs no new revision */
    private fun setHistory(changed: EditorHistory) {
        history = changed
        editorState.update { it.copy(canUndo = changed.canUndo, canRedo = changed.canRedo) }
    }

    /** The editor as it is now, for [history] */
    private fun editorSnapshot() = EditorSnapshot(editor, editorSelection, content, editorState.value.staffAsText)

    /** The last digit written with the fret pad, which a second digit can join to make a two-digit fret */
    private data class LastDigit(val cursor: StaffCursor, val digit: Int, val time: Long)

    /** The last fret pad digit, or null when the next digit can't join it */
    private var lastDigit: LastDigit? = null

    /** The content markup */
    private val content: String get() = markup.value
    /** The version description */
    private val versionDescription: String get() = details.value.versionDescription
    /** The summary of a fix */
    private val summary: String get() = details.value.summary

    /** [content] parsed into blocks, as [CreateTabUiState.preview] */
    private val preview = markup.map { text -> TabContent(text).contentBlocks }.flowOn(ioDispatcher)

    /** As [CreateTabUiState.isBigFix] */
    private val isBigFix = combine(
        markup,
        details.map { it.versionDescription }.distinctUntilChanged(),
        form.map { it.original?.content }.distinctUntilChanged(),
    ) { content, description, original ->
        mode == CreateTabMode.SuggestFix && original != null && FixSize.isBigChange(original, content, description)
    }.flowOn(ioDispatcher)

    /** As [CreateTabUiState.draftsToOffer], whatever is written */
    private val draftsToOffer = if (mode == CreateTabMode.NewTab && draftToOpen == null) tabs.drafts.map { it.size }.distinctUntilChanged() else flowOf(0)

    /** The message for [CreateTabUiState.userMessage], or null */
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /** The signed in account's parts of [state], and the message to show */
    private data class AccountPart(val uid: String?, val user: AccountUser?, val isPlus: Boolean, val isAdmin: Boolean, val userMessage: UserMessage?)

    /** What the screen shows */
    val state: StateFlow<CreateTabUiState> = combine(
        combine(form, markup, details, baseline, ::Editing),
        combine(preview, isBigFix, ::Pair),
        combine(editorState, picker, ::Pair),
        combine(settings.observe { it.fontStyle to it.tabGuideCardDismissed }, draftsToOffer, ::Pair),
        combine(account.signedInUid, account.currentUser, account.isPlus, account.isAdmin, userMessage, ::AccountPart),
    ) { (form, markup, details, baseline), (preview, isBigFix), (editorState, picker), (settingsPart, draftsToOffer), accountPart ->
        val (fontStyle, tabGuideCardDismissed) = settingsPart
        val uid = accountPart.uid
        val written = snapshotOf(form, markup, details)
        CreateTabUiState(
            mode = mode,
            songName = form.songName,
            artistName = form.artistName,
            songIsNew = form.newSongGenre != null,
            canChangeSong = mode == CreateTabMode.NewTab && !form.partlySent,
            songPicker = picker,
            type = form.fields.type,
            kind = form.fields.kind,
            canChangeType = canChangeType && !form.partlySent,
            difficulty = form.fields.difficulty,
            tuning = form.fields.tuning,
            instrumentId = form.fields.instrumentId,
            tunings = form.fields.tunings,
            capo = form.fields.capo,
            askForTuning = form.tuningRequest != null,
            preview = preview,
            fontStyle = fontStyle,
            showTabGuideCard = !tabGuideCardDismissed && canChangeType,
            submissionStatus = form.submissionStatus,
            createdTabId = form.createdTabId,
            problems = problemsOf(form, markup, details),
            isSignedIn = uid != null,
            hasPendingFix = form.hasPendingFix,
            replacesEarlierFix = form.replacesEarlierFix,
            declinedReason = form.declinedReason,
            keepPrivate = form.keepPrivate,
            canChangePrivacy = !form.keepsWhatWasSent,
            content = markup,
            versionDescription = details.versionDescription,
            summary = details.summary,
            detailsRevision = details.revision,
            editor = editorState,
            tabLoad = form.tabLoad,
            hasUnsavedChanges = form.submissionStatus !is LoadingState.Success &&
                written != baseline && written != form.saved,
            isSavedDraft = form.isSavedDraft,
            draftsToOffer = if (form.isSavedDraft || written != baseline || form.submissionStatus is LoadingState.Success) 0 else draftsToOffer,
            tabChangedSinceDraft = form.changedTab != null,
            draftSaved = form.draftSaved,
            songLoadFailed = form.songLoadFailed,
            isBigFix = isBigFix,
            fixLimit = form.baseTab?.takeIf { mode == CreateTabMode.SuggestFix }?.let { FixLimit.of(it, uid, accountPart.isAdmin) },
            isAdmin = accountPart.isAdmin,
            isOwnTabPrivate = form.isOwnTabPrivate,
            wasPublished = form.wasPublished,
            newVersionOf = form.newVersionOf,
            accountEmail = accountPart.user?.email,
            isPlus = accountPart.isPlus,
            userMessage = accountPart.userMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreateTabUiState(mode = mode, tabLoad = form.value.tabLoad))

    override fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) =
        viewModelScope.launchFeedback(feedback, account, ioDispatcher, message, email, screenshot, "screen" to "create_tab") { userMessage.value = it }

    override fun dismissTabGuideCard() {
        viewModelScope.launch { settings.setTabGuideCardDismissed(true) }
    }

    override fun onUserMessageShown() {
        userMessage.value = null
    }

    override fun onUserMessageAction(action: UserMessage.Action) {
        when (action) {
            UserMessage.Action.UndoDelete -> if (lastEditIsImport) undo() else restoreDeletedStaff()
            // the tab screen's
            UserMessage.Action.CalibrateChordFollowing, UserMessage.Action.UndoReloadReset, UserMessage.Action.TurnOffVolumeKeys,
            UserMessage.Action.GetPro, UserMessage.Action.TurnOffPageTurner -> Unit
        }
    }

    /** What stops the tab from being submitted, in the order the review sheet lists it */
    private fun problemsOf(form: Form, markup: String, details: Details): List<SubmitProblem> = buildList {
        if (form.songId == null && form.newSongGenre == null) {
            add(SubmitProblem.NoSong)
        } else if (!changesExistingTab && (form.songName.isEmpty() || form.artistName.isEmpty())) {
            // a fix or change to the user's own tab is sent without the song
            add(SubmitProblem.SongNotLoaded)
        }
        if (markup.isBlank()) add(SubmitProblem.NoContent)
        val fields = form.fields
        if (fields.difficulty == TabDifficulty.NotSet) add(SubmitProblem.NoDifficulty)
        val tunings = fields.tunings
        if (tunings.isNotEmpty() && fields.tuning == null) add(SubmitProblem.NoTuning)
        if (fields.tuning != null && fields.tuning !in tunings) add(SubmitProblem.TuningDoesNotFitType)
        if (fields.capo !in CAPO_RANGE) add(SubmitProblem.CapoOutOfRange)
        if (mode == CreateTabMode.NewVersion && details.versionDescription.isBlank()) add(SubmitProblem.NoDescription)
        if (details.versionDescription.length > MAX_DESCRIPTION_LENGTH) add(SubmitProblem.DescriptionTooLong)
        if (details.summary.length > MAX_SUMMARY_LENGTH) add(SubmitProblem.SummaryTooLong)
        // until the tab has loaded there's nothing to compare with, or to send changes to
        val unchanged = form.original != null && form.original == snapshotOf(form, markup, details).toOriginal()
        if (changesExistingTab && unchanged) add(SubmitProblem.NothingChanged)
        if (changesExistingTab && form.original == null) add(SubmitProblem.TabNotLoaded)
    }

    override fun difficultyUpdated(difficulty: TabDifficulty) = updateFields { it.copy(difficulty = difficulty) }

    override fun kindUpdated(kind: NewTabKind) {
        if (canChangeType && !form.value.keepsWhatWasSent) {
            updateFields { it.copy(kind = kind, type = kind.type, instrumentId = kind.instrumentId, tuning = it.tuning?.takeIf(kind.tunings::contains)) }
        }
    }

    override fun capoUpdated(capo: Int) = updateFields { it.copy(capo = capo) }

    override fun versionDescriptionUpdated(versionDescription: String) {
        details.update { it.copy(versionDescription = versionDescription) }
    }

    override fun summaryUpdated(summary: String) {
        details.update { it.copy(summary = summary) }
    }

    override fun keepPrivateUpdated(keepPrivate: Boolean) = form.update { if (it.keepsWhatWasSent) it else it.copy(keepPrivate = keepPrivate) }

    /** Fills in the version description, so its field shows it */
    private fun setVersionDescription(versionDescription: String) {
        details.update { it.copy(versionDescription = versionDescription, revision = it.revision + 1) }
    }

    override fun tuningUpdated(tuning: TabTuning) {
        if (tuning !in form.value.fields.tunings) return
        val request = form.value.tuningRequest
        form.update { it.copy(fields = it.fields.copy(tuning = tuning), tuningRequest = null) }
        if (request == TuningRequest.InsertTablature) insertTablature()
    }

    override fun tuningSheetClosed() = form.update { it.copy(tuningRequest = null) }

    override fun songQueryUpdated(query: String) {
        if (query == picker.value.query) return
        pickWhenFound = null
        picker.update { it.copy(query = query) }
        searchSongs(query, wait = true)
    }

    /** The pause if [wait] is so typing doesn't search for every letter. */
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

    /** Also songs users added that are named exactly [query], which search doesn't return */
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
        if (mode != CreateTabMode.NewTab || form.value.keepsWhatWasSent) return
        form.update { it.copy(songId = song.songId, songName = song.songName, artistName = song.artistName, newSongGenre = null, newSongArtistId = null) }
    }

    override fun newSongUpdated(songName: String, artistName: String, genre: SongGenre) {
        val artistChanged = artistName.trim() != picker.value.newSongArtist.trim()
        picker.update { it.copy(newSongName = songName, newSongArtist = artistName, newSongGenre = genre) }
        if (artistChanged) lookUpArtist(artistName.trim(), wait = true)
    }

    /** The pause if [wait] is so typing doesn't look up every letter. */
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
        if (mode != CreateTabMode.NewTab || !new.canPickNewSong || form.value.keepsWhatWasSent) return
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

    /** Also describes it as the new song, in case it isn't found */
    private fun prefillSongPicker(song: TabFile.Song) {
        picker.update {
            it.copy(query = song.title, newSongName = song.title, newSongArtist = song.artist.orEmpty(), revision = it.revision + 1)
        }
        song.artist?.let { lookUpArtist(it.trim(), wait = false) }
        pickWhenFound = song
        searchSongs(song.title, wait = false)
    }

    /** Unless the user already picked one */
    private fun pickImportedSong(song: TabFile.Song, results: List<SongChoice>) {
        val current = form.value
        if (current.songId != null || current.newSongGenre != null) return
        results.filter { found ->
            found.songName.equals(song.title.trim(), ignoreCase = true) &&
                (song.artist == null || found.artistName.equals(song.artist.trim(), ignoreCase = true))
        }.singleOrNull()?.let(::songPicked)
    }

    override fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?) {
        if (form.value.tabLoad != TabLoad.Done) return
        val before = editorState.value
        val snapshotBefore = editorSnapshot()
        val section = before.content.sections.getOrNull(sectionIndex) ?: return
        val textsBefore = before.content.sections.map(before.content::textOf)
        val textChanged = text != textsBefore[sectionIndex]
        if (textChanged) {
            before.content.backspaceChord(sectionIndex, text, before.selection, selection.max)?.let { (content, cursor) ->
                // the field deleted a character instead, so it needs a new revision even if the content's text is the same
                editorState.value = before.copy(content = content, selection = DocSelection(cursor), selectedChord = null, composition = null, revision = before.revision + 1)
                onEdited(snapshotBefore)
                return
            }
        } else if (selection.min == selection.max && composition == null && section.kind == EditorSection.Kind.Text) {
            val (content, cursor) = before.content.spreadChordRow(EditorContent.positionIn(text, section.start, selection.min))
            if (content != before.content) {
                // not written to the markup: moving the cursor isn't an edit
                updateEditor(content.chordAt(cursor)) {
                    it.copy(content = content, selection = DocSelection(cursor), composition = null, fretPadOpen = false, staffAsText = false)
                }
                return
            }
        }
        // a word the keyboard is still composing was typed, even if it's the one that was copied
        val clip = clipboard.copied?.takeIf { composition == null }?.let { ClipState(it, before.selection, selection.max) }
        val deletedChord = before.selectedChord?.takeIf { textChanged && before.content.deletesLetterUnder(it, section, text, selection.max) }
        val source = deletedChord?.let { before.content.removeChord(it.line, it.chordIndex) } ?: before.content
        val content = if (textChanged) source.editSection(sectionIndex, text, clip, selection.max) else source
        // the edited section's lines start where they did, so the field's selection maps onto them directly
        val start = EditorContent.positionIn(text, section.start, selection.min)
        val newSelection = DocSelection(start, EditorContent.positionIn(text, section.start, selection.max))
        val cursorLeftSection = content.sectionIndexOf(start) != sectionIndex
        // typing a line of tablature moves it into a staff of its own; the cursor goes with it, to keep typing
        val movedIntoStaff = textChanged && cursorLeftSection
        // the edit reshaped the sections (tablature moved into a staff, say): every field shows the new content
        val expectedTexts = textsBefore.toMutableList().also { it[sectionIndex] = text }
        val reshaped = content.sections.map(content::textOf) != expectedTexts || cursorLeftSection
        editorState.value = before.copy(
            content = content,
            selection = newSelection,
            selectedChord = when {
                // the chord bar would take the place of the chords to insert while writing
                textChanged -> null
                // the keyboard reports the same cursor again as it starts composing the word there
                newSelection == before.selection -> before.selectedChord
                newSelection.start == newSelection.end -> content.chordAt(start)
                else -> null
            },
            composition = if (movedIntoStaff) null else composition,
            focusRequest = if (movedIntoStaff) before.focusRequest + 1 else before.focusRequest,
            cursorFromHistory = before.cursorFromHistory && !movedIntoStaff,
            fretPadOpen = false,
            staffAsText = when {
                movedIntoStaff -> true
                section.kind == EditorSection.Kind.Text -> false
                else -> before.staffAsText
            },
            // what the field reported is what it already shows, so it needs no new revision unless the edit changed more
            revision = if (reshaped) before.revision + 1 else before.revision,
        )
        editorState.value.selection?.takeIf { it.start != it.end }?.let { lastSelected = content to it }
        if (textChanged) {
            onEdited(snapshotBefore) { typed(snapshotBefore, editorSnapshot(), isComposing = composition != null || before.composition != null) }
            val stavesBefore = before.content.sections.count { it.kind == EditorSection.Kind.Staff }
            val stavesAfter = content.sections.count { it.kind == EditorSection.Kind.Staff }
            if (stavesAfter > stavesBefore && form.value.fields.tuning == null && form.value.fields.tunings.isNotEmpty()) {
                form.update { if (it.tuningRequest == null) it.copy(tuningRequest = TuningRequest.Tablature) else it }
            }
        }
    }

    /** The last text that was selected, and the content it was in: a copy or cut may be reported once nothing is selected any more */
    private var lastSelected: Pair<EditorContent, DocSelection>? = null

    override fun textCopied() {
        val (content, selection) = lastSelected ?: return
        val text = content.copyText(selection)
        clipboard.copied = text
        // a cut reported afterwards was taken for deleting the text, which leaves its chords
        if (text != null && editor == content.withoutText(selection)) {
            editorState.update { it.copy(content = content.withoutText(selection, text)) }
            writeEditorContent()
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
        val before = editorSnapshot()
        var joinsLastEdit = false
        val edit = when (key) {
            is FretPadKey.Digit -> {
                val now = clock()
                val previous = lastDigit
                // a second digit tapped quickly on the same cell makes a two-digit fret
                val twoDigits = previous != null && previous.cursor == cursor && now - previous.time < TWO_DIGIT_WINDOW_MS && previous.digit in 1..2
                joinsLastEdit = twoDigits
                TabStaff.writeFret(lines, cursor, if (twoDigits) previous.digit * 10 + key.digit else key.digit).also { edit ->
                    // where the digit went: making room for it beside another fret moves it
                    lastDigit = if (twoDigits) null else LastDigit(edit.cursor, key.digit, now)
                }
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
        if (linesChanged) onEdited(before) { if (joinsLastEdit) joined() else edited(before) }
    }

    override fun closeFretPad() {
        // the field calls this whenever it takes the focus, as when a chord in it is tapped
        updateEditor(editorState.value.selectedChord) { it.copy(fretPadOpen = false) }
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
                cursorFromHistory = false,
            )
        }
    }

    override fun deleteStaff(sectionIndex: Int) {
        val section = editor.sections.getOrNull(sectionIndex)?.takeIf { it.kind == EditorSection.Kind.Staff } ?: return
        val removed = editor.lines.subList(section.start, section.end)
        val remaining = editor.removeLines(section.start, section.end)
        val before = editorSnapshot()
        updateEditor {
            it.copy(
                content = remaining,
                selection = null,
                composition = null,
                fretPadOpen = false,
                staffAsText = false,
            )
        }
        onEdited(before)
        deletedStaff = DeletedStaff(section.start, removed, remaining)
        userMessage.value = UserMessage(Message.TablatureDeleted, action = UserMessage.Action.UndoDelete)
    }

    override fun changeStaffTuning(sectionIndex: Int, kind: NewTabKind, tuning: TabTuning?, wholeTab: Boolean) {
        val current = form.value
        // a chords tab with a staff in it is for guitar already
        val fields = current.fields
        val newKind = if (kind == NewTabKind.GuitarTabs && fields.kind == NewTabKind.Chords) fields.kind else kind
        val changesKind = newKind != fields.kind
        val type = if (changesKind) newKind.type else fields.type
        val instrumentId = if (changesKind) newKind.instrumentId else fields.instrumentId
        if (wholeTab && changesKind && (!canChangeType || current.keepsWhatWasSent)) return
        if (editor.sections.getOrNull(sectionIndex)?.kind != EditorSection.Kind.Staff) return
        val tunings = TabTuning.forInstrument(instrumentId)
        if (tunings.isNotEmpty() && tuning !in tunings) return
        val newTuning = tuning?.takeIf { it in tunings }

        val renamed = editor.renameStrings(staffStrings(fields.instrumentId, fields.tuning), staffStrings(instrumentId, newTuning), sectionIndex.takeUnless { wholeTab })
        val before = editorSnapshot().let { if (wholeTab) it.copy(instrument = fields.instrument) else it }
        if (wholeTab) updateFields { it.writtenFor(TabInstrument(newKind, type, instrumentId, newTuning)) }
        updateEditor { it.copy(content = renamed, selection = null, composition = null, fretPadOpen = false, staffAsText = false) }
        lastDigit = null
        onEdited(before)
    }

    /** The strings of a staff in a tab for [instrumentId], lowest first: the kit's lines for drums, and none until there's a [tuning] */
    private fun staffStrings(instrumentId: String, tuning: TabTuning?): List<String> =
        if (TabTuning.forInstrument(instrumentId).isEmpty()) TabStaff.DRUM_LINES else tuning?.strings.orEmpty()

    /** [lines] that were at [index], and the content without them, to tell where they go if it's edited since */
    private data class DeletedStaff(val index: Int, val lines: List<DocLine>, val remaining: EditorContent)

    /** The staff deleted last, or null once it's back */
    private var deletedStaff: DeletedStaff? = null

    /** Puts [deletedStaff] back, keeping any edits made since it was deleted */
    private fun restoreDeletedStaff() {
        val deleted = deletedStaff ?: return
        deletedStaff = null
        val before = editorSnapshot()
        val (restored, at) = editor.restoreLines(deleted.index, deleted.lines, deleted.remaining)
        fun moved(position: DocPosition) = if (position.line >= at) position.copy(line = position.line + deleted.lines.size) else position
        updateEditor { it.copy(content = restored, selection = it.selection?.let { cursor -> DocSelection(moved(cursor.start), moved(cursor.end)) }) }
        onEdited(before)
    }

    /** The text of each line of [section] */
    private fun staffLines(section: EditorSection): List<String> = (section.start until section.end).map { editor.lines[it].line.text }

    override fun addChordAtCursor(name: String) {
        if (form.value.tabLoad != TabLoad.Done || sanitizeChordName(name).isEmpty()) return
        val snapshotBefore = editorSnapshot()
        val before = cursorOrEnd()
        val (withLine, at) = editor.withTextLineAt(before)
        val (content, cursor) = withLine.addChordAtCursor(at, name)
        updateEditor {
            when {
                cursor == before -> it.copy(content = content)
                // still on its line, past the chord
                at == before -> it.copy(content = content, selection = DocSelection(cursor))
                // the cursor goes along to the line below the staff, so the next chord goes there too
                else -> it.copy(content = content, selection = DocSelection(cursor), composition = null, staffAsText = false)
            }
        }
        onEdited(snapshotBefore)
    }

    override fun placeCursorAtEnd() {
        updateEditor {
            val (content, cursor) = it.content.spreadChordRow(it.content.end())
            it.withCursorMovedTo(cursor, content).copy(fretPadOpen = false, staffAsText = false)
        }
        lastDigit = null
    }

    // the fields don't show which chord is selected, so it needs no new revision
    override fun selectChord(line: Int, chordIndex: Int) = editorState.update {
        val chord = ChordPlace(line, chordIndex)
        it.copy(selectedChord = chord.takeIf { _ -> it.content.cursorAt(chord) != null })
    }

    override fun deselectChord() = editorState.update { it.copy(selectedChord = null) }

    /** [ChordPlace] of chord [chordIndex] of [line] if it's the selected one, otherwise null */
    private fun selected(line: Int, chordIndex: Int) = editorState.value.selectedChord?.takeIf { it == ChordPlace(line, chordIndex) }

    override fun renameChord(line: Int, chordIndex: Int, name: String) = editEditor(selected(line, chordIndex)) { it.renameChord(line, chordIndex, name) }

    override fun moveChord(line: Int, chordIndex: Int, delta: Int) = editEditor(selected(line, chordIndex)) { it.moveChord(line, chordIndex, delta) }

    override fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition) = editEditor { it.moveChordTo(line, chordIndex, to) }

    override fun removeChord(line: Int, chordIndex: Int) = editEditor { it.removeChord(line, chordIndex) }

    override fun insertSectionHeader(name: String) {
        if (form.value.tabLoad != TabLoad.Done) return
        val before = editorSnapshot()
        val (newContent, cursor) = editor.insertSectionHeader(cursorOrEnd().line, name)
        updateEditor { it.withCursorMovedTo(cursor, newContent) }
        onEdited(before)
    }

    override fun insertTablature() {
        if (form.value.tabLoad != TabLoad.Done) return
        // the staff's strings are named after the tuning, so choose that first; drums have none, so their lines are the kit's
        val lines = if (form.value.fields.tunings.isEmpty()) {
            TabStaff.DRUM_LINES
        } else {
            (form.value.fields.tuning ?: return form.update { it.copy(tuningRequest = TuningRequest.InsertTablature) }).strings
        }
        val staff = TabStaff.emptyStaff(TabStaff.stringNames(lines))
        val before = editorSnapshot()
        val (newContent, cursor) = editor.insertStaff(cursorOrEnd().line, staff)
        val firstCell = cursor.copy(column = TabStaff.firstColumn(staff.first()))
        updateEditor { it.withCursorMovedTo(firstCell, newContent).copy(staffAsText = false, fretPadOpen = true) }
        onEdited(before)
        lastDigit = null
    }

    /** The editor showing [newContent] with the cursor moved to [cursor], which takes the focus */
    private fun DocumentEditorState.withCursorMovedTo(cursor: DocPosition, newContent: EditorContent) =
        copy(content = newContent, selection = DocSelection(cursor), composition = null, focusRequest = focusRequest + 1, cursorFromHistory = false)

    /** The cursor in the editor, or the end of the content if it hasn't been placed */
    private fun cursorOrEnd(): DocPosition = editorSelection?.start ?: editor.lines.lastIndex.coerceAtLeast(0).let { line ->
        DocPosition(line, editor.lines.getOrNull(line)?.line?.text?.length ?: 0)
    }

    /** Applies [edit] to the editor's content, and writes it to the markup. The cursor goes with [selectedChord], which stays selected. */
    private fun editEditor(selectedChord: ChordPlace? = null, edit: (EditorContent) -> EditorContent) {
        val before = editorSnapshot()
        updateEditor(selectedChord) {
            val content = edit(it.content)
            it.copy(content = content, selection = selectedChord?.let(content::cursorAt)?.let { cursor -> DocSelection(cursor) } ?: it.selection)
        }
        onEdited(before)
    }

    /** Writes the editor's content to the markup, and [record]s how to undo it, unless it's still as it was [before] */
    private fun onEdited(before: EditorSnapshot, record: EditorHistory.() -> EditorHistory = { edited(before) }) {
        if (editor == before.content) return
        writeEditorContent()
        forgetImport()
        setHistory(history.record())
    }

    /** Whether the last step of the history is an import, which its message's Undo takes back */
    private var lastEditIsImport = false

    /** Takes the import's message away, as its Undo would take back another edit */
    private fun forgetImport() {
        lastEditIsImport = false
        userMessage.update { message -> message?.takeUnless { it.message == Message.TabImported } }
    }

    override fun undo() = goTo(history.undo(fullSnapshot()))

    override fun redo() = goTo(history.redo(fullSnapshot()))

    /** The editor as it is now, with what else a step of the history can change */
    private fun fullSnapshot() = editorSnapshot().copy(instrument = form.value.fields.instrument, capo = form.value.fields.capo)

    /** Shows the editor as it was at a [step] of the history, if there is one */
    private fun goTo(step: Pair<EditorSnapshot, EditorHistory>?) {
        val (snapshot, historyThen) = step ?: return
        val sectionBefore = editorSelection?.start?.let(editor::sectionIndexOf)
        val section = snapshot.selection?.start?.let(snapshot.content::sectionIndexOf)
        val isInStaff = section != null && snapshot.content.sections[section].kind == EditorSection.Kind.Staff
        lastDigit = null
        forgetImport()
        // the message's button would put the staff back a second time
        deletedStaff = null
        userMessage.update { message -> message?.takeUnless { it.action == UserMessage.Action.UndoDelete } }
        updateEditor {
            it.copy(
                content = snapshot.content,
                selection = snapshot.selection,
                composition = null,
                fretPadOpen = it.fretPadOpen && isInStaff,
                staffAsText = snapshot.staffAsText && isInStaff && !it.fretPadOpen,
                // closing the fret pad leaves the keyboard closed, which would open under a finger still tapping Undo
                focusRequest = if (section != sectionBefore && !it.fretPadOpen) it.focusRequest + 1 else it.focusRequest,
                cursorFromHistory = true,
            )
        }
        snapshot.instrument?.let { instrument ->
            form.update { if (it.keepsWhatWasSent && it.fields.kind != instrument.kind) it else it.copy(fields = it.fields.writtenFor(instrument)) }
        }
        snapshot.capo?.let { capo -> updateFields { it.copy(capo = capo) } }
        markup.value = snapshot.markup
        setHistory(historyThen)
    }

    /** Replaces the content with [text], and shows it in the editor, with nothing to undo */
    private fun startEditing(text: String) {
        markup.value = text
        setHistory(EditorHistory())
        updateEditor { it.copy(content = EditorContent.fromMarkup(text), selection = null, composition = null, fretPadOpen = false) }
    }

    /** Replaces the markup with the editor's content */
    private fun writeEditorContent() {
        markup.value = TabMarkup.serialize(editor.toDocument())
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
            keepUnansweredTabInSavedDraft()
            // the rules refuse the combined names ("Bass Tabs") on new tabs: Tabs + bass instead
            val newTab = TabRequestType(
                id = unanswered.id,
                song_id = songId,
                type = current.fields.type.form,
                instrument = current.fields.instrumentId.takeUnless { it == GUITAR }.orEmpty(),
                content = content,
                version_description = versionDescription,
                difficulty = current.fields.difficulty.name,
                tuning = tuningToSend(current),
                capo = current.fields.capo,
            )
            val sent = sentNow(current.copy(songId = songId, newSongGenre = null))
            try {
                val completedTab = tabs.createTab(newTab, isPrivate = current.keepPrivate, publish = account.isAdmin.value) { created ->
                    val published = created.status == Tab.STATUS_APPROVED
                    // search shows neither private nor pending tabs, so Favorites is where the user finds it again
                    if (!published) playlists.edit { addToFavorites(created.tabId, 0) }
                    onArrived(sent, published, created.tabId)
                }
                showArrived(sent, completedTab.status == Tab.STATUS_APPROVED, completedTab.tabId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: WriteQueuedException) {
                AppLog.i(TAG, "The server hasn't answered yet about a new tab", ex)
                showQueued(sent)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Error submitting tab (private ${current.keepPrivate})", ex, if (current.keepPrivate) "tab.save_private" else "create_tab.submit")
                // only a tab that wasn't answered may have arrived, unless an earlier version of it did
                if (ex !is TabsBackend.NoInternetException && !form.value.partlySent) unansweredTab = null
                form.update { it.copy(submissionStatus = submissionError(ex, Message.TabCreationFailed)) }
            }
        }
    }

    /** What was submitted, to tell once it has arrived, maybe much later, whether the user has written more since */
    private class Sent(
        /** The fields as sent */
        val snapshot: Snapshot,
        /** [Form.keepPrivate] as sent */
        val keepPrivate: Boolean,
        /** The saved draft it was written in, as stored when it was sent; null if there was none */
        val draft: String?,
    ) {
        /** Set on the main thread once the server has it, so a timeout just before doesn't show it as waiting */
        var arrived = false
    }

    /** What was submitted last, which [Form.submissionStatus] is about; null until something is */
    private var lastSent: Sent? = null

    /** What's being submitted now, with the fields in [current] */
    private suspend fun sentNow(current: Form): Sent = Sent(
        snapshot = snapshotOf(current, markup.value, details.value),
        keepPrivate = current.keepPrivate,
        draft = storedDraft(),
    ).also { lastSent = it }

    /** The server has what was [sent], maybe after the screen closed: deletes its draft, and shows that it arrived */
    private suspend fun onArrived(sent: Sent, published: Boolean, createdTabId: String? = null) {
        deleteSentDraft(sent)
        // on the main thread, which the saved state needs; does nothing once the screen has closed
        viewModelScope.launch { showArrived(sent, published, createdTabId) }
    }

    /**
     * Shows it's done if nothing changed since it was [sent]. Otherwise the user is told to submit again, which changes
     * what arrived rather than adding another tab. Only the first call for [sent] does anything.
     */
    private fun showArrived(sent: Sent, published: Boolean, createdTabId: String? = null) {
        if (sent.arrived) return
        sent.arrived = true
        val now = form.value
        val written = snapshotOf(now, markup.value, details.value)
        if (now.keepPrivate == sent.keepPrivate && written == sent.snapshot) {
            unansweredTab = null
            savedState.remove<String>(SAVED_DRAFT_KEY)
            form.update { it.copy(createdTabId = createdTabId, wasPublished = published, submissionStatus = LoadingState.Success) }
            return
        }
        // a later submission says how it went itself
        if (sent !== lastSent) return
        val sameTab = now.keepPrivate == sent.keepPrivate && written.songId == sent.snapshot.songId && written.fields.kind == sent.snapshot.fields.kind
        form.update {
            it.copy(
                // a message that it's still on its way stays until it's dismissed
                submissionStatus = if (it.submissionStatus is LoadingState.Loading) LoadingState.NotStarted else it.submissionStatus,
                partlySent = !changesExistingTab && sameTab,
                original = if (mode == CreateTabMode.EditOwn) sent.snapshot.toOriginal() else it.original,
                hasPendingFix = it.hasPendingFix || mode == CreateTabMode.SuggestFix,
                replacesEarlierFix = false,
                declinedReason = null,
                // a draft saved since has the later changes too
                saved = it.saved?.takeIf { saved -> saved == written } ?: sent.snapshot,
            )
        }
        userMessage.value = UserMessage(Message.TabSentWithoutChanges, long = true)
    }

    /** Shows that what was [sent] goes to the server once the device is back online, unless it just arrived */
    private fun showQueued(sent: Sent) {
        if (!sent.arrived) form.update { it.copy(submissionStatus = LoadingState.Error(Message.SharingQueued)) }
    }

    /** Deletes the draft saved for this if what was [sent] has all of it: one saved since then may have more */
    private suspend fun deleteSentDraft(sent: Sent) {
        val stored = storedDraft() ?: return
        try {
            if (stored == sent.draft || decodeDraft(stored).editing == sent.snapshot) form.value.savedDraftEditor?.let { tabs.deleteDraft(it) }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't delete the draft of a tab", ex, "create_tab.delete_draft")
        }
    }

    /** The draft the user saved of this as it's stored, or null if there's none or it couldn't be read */
    private suspend fun storedDraft(): String? = try {
        form.value.savedDraftEditor?.let { tabs.draft(it) }?.draft
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        ErrorReports.unexpected(TAG, "Couldn't read the saved draft of a tab", ex, "create_tab.read_draft")
        null
    }

    /** The server may still get it, so submitting again sends it with the same ID rather than adding another. */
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

    /** Adds [unansweredTab] to the draft the user saved, if any: leaving without changes doesn't save it again */
    private suspend fun keepUnansweredTabInSavedDraft() {
        val editor = form.value.savedDraftEditor ?: return
        try {
            val saved = tabs.draft(editor)?.let { decodeDraft(it.draft) } ?: return
            tabs.updateDraft(editor, draftJson.encodeToString(Draft.serializer(), saved.copy(unansweredTab = unansweredTab)))
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't update the saved draft of a tab", ex, "create_tab.save_draft")
        }
    }

    /** An ID for a new tab, like the ones the server makes up (20 letters and digits) */
    private fun newTabId(): String = (1..20).map { ID_CHARACTERS[Random.nextInt(ID_CHARACTERS.length)] }.joinToString("")

    /** What to show when submitting failed with [ex]: that there's no internet connection, or else [message] */
    private fun submissionError(ex: Exception, message: Message) =
        if (ex is TabsBackend.NoInternetException) LoadingState.Error(Message.SharingNoInternet)
        else LoadingState.Error(message = message, errorDetails = ex.message ?: "")

    /** What's added is remembered, so trying again after the tab fails doesn't add them twice. */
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

    /** Sends the changes to tab [tabId]: saved in place if it's the user's own tab, and otherwise suggested as a fix */
    private fun submitChanges(tabId: String, current: Form) {
        val editOwn = mode == CreateTabMode.EditOwn
        val uid = account.signedInUid.value
        if (uid == null) {
            form.update { it.copy(submissionStatus = LoadingState.Error(message = if (editOwn) Message.TabSaveFailed else Message.FixFailed, errorDetails = "Not signed in")) }
            return
        }
        val changes = TabEditRequestType(
            tab_id = tabId,
            content = content,
            version_description = versionDescription,
            difficulty = current.fields.difficulty.name,
            tuning = tuningToSend(current),
            capo = current.fields.capo,
            // only a suggested fix has a summary, which is for the admin
            summary = if (editOwn) "" else summary,
        )

        form.update { it.copy(submissionStatus = LoadingState.Loading) }
        viewModelScope.launch {
            if (!editOwn && earlierFixCheckedFor != uid) {
                withTimeoutOrNull(EARLIER_FIX_TIMEOUT) { checkEarlierFix(tabId, uid) }
                // submitted right after signing in, before the user could see that this replaces a fix of theirs: they submit again if it should
                if (form.value.replacesEarlierFix) {
                    form.update { it.copy(submissionStatus = LoadingState.NotStarted) }
                    return@launch
                }
            }
            val sent = sentNow(current)
            try {
                val publish = account.isAdmin.value
                val published = if (editOwn) tabs.updateOwnTab(changes, publish) { onArrived(sent, it) } else tabs.submitEdit(changes, uid, publish) { onArrived(sent, it) }
                showArrived(sent, published)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: WriteQueuedException) {
                AppLog.i(TAG, "The server hasn't answered yet about changes to tab $tabId", ex)
                showQueued(sent)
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

    override fun retrySongDetails() {
        if (!form.value.songLoadFailed) return
        form.update { it.copy(songLoadFailed = false) }
        loadSongDetails()
    }

    /** Except in the fields the user already changed while it loaded */
    private fun fillIn(filled: Snapshot) {
        val before = baseline.value
        val wasAsSaved = snapshotOf(form.value, markup.value, details.value) == form.value.saved
        if (content == before.content) {
            startEditing(filled.content)
        }
        details.update {
            Details(
                versionDescription = if (it.versionDescription == before.versionDescription) filled.versionDescription else it.versionDescription,
                summary = if (it.summary == before.summary) filled.summary else it.summary,
                revision = it.revision + 1,
            )
        }
        updateFields { it.filledIn(before.fields, filled.fields) }
        // filling in a saved draft isn't a change the user would lose
        if (wasAsSaved) form.update { it.copy(saved = snapshotOf(it, markup.value, details.value)) }
        baseline.value = filled
    }

    /** The fields as [tab] has them */
    private fun snapshotOf(tab: Tab): Snapshot = baseline.value.copy(
        content = tab.content,
        versionDescription = tab.versionDescription,
        summary = "",
        fields = TabFields(
            type = tab.tabType ?: TabType.Chords,
            kind = NewTabKind.of(tab.tabType, tab.instrumentId),
            instrumentId = tab.instrumentId,
            difficulty = difficultyOf(tab.difficulty),
            tuning = tuningOf(tab.instrumentId, tab.tuning),
            capo = tab.capo,
        ),
    )

    /** The fix the user already suggested to [tab] if it's still waiting for review or was declined, or otherwise the tab itself */
    private suspend fun prefillFix(tab: Tab) {
        val uid = account.signedInUid.value
        val pendingFix = if (mode == CreateTabMode.EditOwn) null else try {
            tabs.fetchMyEdit(tab.tabId).also { earlierFixCheckedFor = uid }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't check for an earlier fix to tab ${tab.tabId}", ex)
            null
        }
        val declined = reviews.find(tab.tabId)?.takeUnless { it.isApproved }
        val declinedFix = declined?.takeIf { mode == CreateTabMode.SuggestFix && it.isFix && pendingFix == null }
        val declinedReason = if (mode == CreateTabMode.EditOwn && tab.status == Tab.STATUS_REJECTED) declined?.takeUnless { it.isFix }?.reason.orEmpty() else declinedFix?.reason
        val asTheTabIs = snapshotOf(tab)
        val asTheFixIs = (pendingFix ?: declinedFix?.fix)?.let {
            asTheTabIs.copy(
                content = it.content,
                versionDescription = it.version_description,
                summary = it.summary,
                fields = asTheTabIs.fields.copy(
                    difficulty = difficultyOf(it.difficulty),
                    tuning = tuningOf(asTheTabIs.fields.instrumentId, it.tuning),
                    capo = it.capo,
                ),
            )
        }
        form.update { it.copy(original = asTheTabIs.toOriginal(), hasPendingFix = pendingFix != null, declinedReason = declinedReason, isOwnTabPrivate = tab.isPrivate, baseTab = tab) }
        fillIn(asTheFixIs ?: asTheTabIs)
    }

    /** The account whose earlier fix to the tab is known to be filled in, shown to be replaced, or not to exist; null until one is */
    private var earlierFixCheckedFor: String? = null

    /** Finds out whether submitting would replace a fix the account [uid] suggested to the tab before, which isn't what's filled in here */
    private suspend fun checkEarlierFix(tabId: String, uid: String) {
        val exists = try {
            tabs.fetchMyEdit(tabId) != null || reviews.find(tabId)?.fix != null
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // checked again when the user submits
            AppLog.w(TAG, "Couldn't check for an earlier fix to tab $tabId", ex)
            return
        }
        if (account.signedInUid.value != uid) return
        earlierFixCheckedFor = uid
        form.update {
            val isFilledIn = it.hasPendingFix || it.declinedReason != null
            it.copy(hasPendingFix = it.hasPendingFix && exists, replacesEarlierFix = exists && !isFilledIn)
        }
    }

    /**
     * The tuning stored as [notes] on a tab for [instrumentId], kept if it doesn't fit so the review flags it; null for
     * drums, which have none (stored tabs say `E A D G B E` when the server gave none)
     */
    private fun tuningOf(instrumentId: String, notes: String): TabTuning? =
        if (TabTuning.forInstrument(instrumentId).isEmpty()) null else TabTuning.fromStringOrNull(notes)

    /** The tuning sent for [current]: [TabTuning.NO_TUNING] for drums */
    private fun tuningToSend(current: Form): String =
        if (current.fields.tunings.isEmpty()) TabTuning.NO_TUNING else requireNotNull(current.fields.tuning).notes

    /** The difficulty named [name], or [TabDifficulty.NotSet] if none is */
    private fun difficultyOf(name: String) = TabDifficulty.entries.firstOrNull { it != TabDifficulty.NotSet && it.name == name } ?: TabDifficulty.NotSet

    /** Over whatever was filled in from the tab, but not over what the user already changed */
    private suspend fun prefillImport(readFile: suspend () -> String) {
        try {
            val text = readFile()
            if (form.value.songId == null) TabFile.songOf(text)?.let(::prefillSongPicker)
            val imported = TabFile.read(text)
            val before = baseline.value
            if (content == before.content) {
                startEditing(imported.content)
            }
            updateFields { current ->
                if (current.capo != before.fields.capo) current else current.copy(capo = imported.capo?.takeIf { it in CAPO_RANGE } ?: current.capo)
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't import a tab file", ex)
            form.update { it.copy(submissionStatus = LoadingState.Error(message = Message.ImportFailed, errorDetails = ex.message ?: "Unknown error")) }
        }
    }

    /**
     * Replaces the content with the tab file [readFile] reads, and the capo if the file names one, as one step to undo. Says
     * so, or why it couldn't; ignored while the tab loads or is sent.
     */
    fun importFile(readFile: suspend () -> String) {
        if (!canImport()) return
        viewModelScope.launch {
            try {
                val text = readFile()
                val imported = TabFile.read(text)
                if (!canImport()) return@launch
                if (form.value.songId == null && form.value.newSongGenre == null) TabFile.songOf(text)?.let(::prefillSongPicker)
                val before = editorSnapshot().copy(capo = form.value.fields.capo)
                markup.value = imported.content
                updateEditor {
                    it.copy(content = EditorContent.fromMarkup(imported.content), selection = null, composition = null, fretPadOpen = false, staffAsText = false)
                }
                updateFields { it.copy(capo = imported.capo?.takeIf { capo -> capo in CAPO_RANGE } ?: it.capo) }
                lastDigit = null
                deletedStaff = null
                setHistory(history.edited(before))
                lastEditIsImport = true
                userMessage.value = UserMessage(Message.TabImported, action = UserMessage.Action.UndoDelete)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't import a tab file into the editor", ex)
                userMessage.value = UserMessage(Message.ImportFailed, formatArgs = listOf(ex.message ?: "Unknown error"), isError = true)
            }
        }
    }

    /** Whether the content can be replaced: the tab is filled in, and isn't being sent or sent already */
    private fun canImport(): Boolean = form.value.let {
        it.tabLoad == TabLoad.Done && it.submissionStatus !is LoadingState.Loading && it.submissionStatus !is LoadingState.Success
    }

    /** Fills in the tab being changed or started from, and then the imported file */
    private suspend fun prefill(importFile: (suspend () -> String)?) {
        try {
            if (editTabId != null) {
                prefillFix(tabs.loadLatest(editTabId, viewerUid = account.signedInUid.value))
            } else if (startingContentTabId != null) {
                val startingTab = tabs.load(startingContentTabId)
                val kind = NewTabKind.of(startingTab.tabType, startingTab.instrumentId)
                fillIn(
                    baseline.value.copy(
                        content = startingTab.content,
                        // the user says what makes theirs different instead
                        versionDescription = "",
                        fields = baseline.value.fields.copy(
                            capo = startingTab.capo,
                            tuning = TabTuning.fromStringOrNull(startingTab.tuning)?.takeIf { it in kind.tunings },
                            kind = kind,
                            type = kind.type,
                            instrumentId = kind.instrumentId,
                        ),
                    )
                )
            }
            form.update { it.copy(tabLoad = TabLoad.Done) }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            if (editTabId != null) {
                ErrorReports.unexpected(TAG, "Error loading tab $editTabId to fix", ex, "create_tab.load_fix", ErrorReports.tags("tab_id" to editTabId))
            } else {
                ErrorReports.unexpected(TAG, "Error prefilling tab content", ex, "create_tab.prefill")
            }
            prefillFailed = true
            // a new version can be written without the tab it was to start from
            form.update { it.copy(tabLoad = if (changesExistingTab) TabLoad.Failed else TabLoad.Done, submissionStatus = LoadingState.Error(message = Message.PrefillingTabFailed, errorDetails = ex.message ?: "Unknown error")) }
        }

        // after the tab, so the file's content replaces the tab's
        if (importFile != null) prefillImport(importFile)
    }

    override fun retryTabLoad() {
        if (form.value.tabLoad != TabLoad.Failed) return
        form.update { it.copy(tabLoad = TabLoad.Loading, submissionStatus = LoadingState.NotStarted) }
        viewModelScope.launch { prefill(importFile = null) }
    }

    /** Compares the tab a restored draft changes with how it was then, or fills it in if it hadn't loaded yet */
    private suspend fun checkTabOfDraft() {
        if (editTabId == null || form.value.submissionStatus is LoadingState.Success) return
        val original = form.value.original ?: return prefill(importFile = null)
        val tab = try {
            // not loadLatest, whose stored copy can be older than the draft's
            tabs.load(editTabId, forceDownload = true)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't check whether tab $editTabId changed since its draft", ex)
            return
        }
        // it may have been made private or submitted since
        form.update { it.copy(isOwnTabPrivate = tab.isPrivate, baseTab = tab) }
        if (snapshotOf(tab).toOriginal() != original) form.update { it.copy(changedTab = tab) }
    }

    override fun loadLatestVersion() {
        val tab = form.value.changedTab ?: return
        if (form.value.submissionStatus is LoadingState.Loading || form.value.submissionStatus is LoadingState.Success) return
        viewModelScope.launch {
            deleteSavedDraft()
            deletedStaff = null
            val latest = snapshotOf(tab)
            form.update {
                it.copy(
                    fields = latest.fields,
                    submissionStatus = LoadingState.NotStarted,
                    original = latest.toOriginal(),
                    hasPendingFix = false,
                    replacesEarlierFix = it.replacesEarlierFix || (mode == CreateTabMode.SuggestFix && (it.hasPendingFix || it.declinedReason != null)),
                    // the user's own tab is still declined, but their declined fix was just replaced by the tab
                    declinedReason = it.declinedReason.takeIf { mode == CreateTabMode.EditOwn },
                    savedDraftEditor = null,
                    saved = null,
                    changedTab = null,
                )
            }
            details.update { Details(latest.versionDescription, latest.summary, it.revision + 1) }
            startEditing(latest.content)
            baseline.value = latest
        }
    }

    /** Fetches the name and artist of song [selectedSongId] to show */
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

    /** The draft stored as [encoded]; throws an exception if it can't be read */
    private fun decodeDraft(encoded: String): Draft = draftJson.decodeFromString(Draft.serializer(), encoded).let {
        it.copy(
            editing = it.editing.copy(fields = it.editing.fields.withInstrument()),
            baseline = it.baseline.copy(fields = it.baseline.fields.withInstrument()),
        )
    }

    /** The draft to keep for these fields */
    private fun draftOf(form: Form, markup: String, details: Details, baseline: Snapshot): Draft {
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
            keepPrivate = form.keepPrivate,
            hasPendingFix = form.hasPendingFix,
            replacesEarlierFix = form.replacesEarlierFix,
            declinedReason = form.declinedReason,
            isOwnTabPrivate = form.isOwnTabPrivate,
            wasPublished = form.wasPublished,
            submitted = form.submissionStatus is LoadingState.Success,
            createdTabId = form.createdTabId,
            isSavedDraft = form.isSavedDraft,
            unansweredTab = unansweredTab,
            savedDraftEditor = form.savedDraftEditor,
            partlySent = form.partlySent,
            asSaved = editing == form.saved,
        )
    }

    /** What the screen is open for, which its saved drafts are kept for */
    private val draftEditor: String = when (mode) {
        CreateTabMode.NewTab -> TabDraft.forNewTab(selectedSongId)
        CreateTabMode.NewVersion -> TabDraft.forNewVersion(startingContentTabId)
        CreateTabMode.SuggestFix -> TabDraft.forFix(editTabId)
        CreateTabMode.EditOwn -> TabDraft.forOwnTab(editTabId)
    }

    /** This draft to save under [editor], with what lists of drafts show about it */
    private fun Draft.storedUnder(editor: String) = TabDraft(
        editor = editor,
        draft = draftJson.encodeToString(Draft.serializer(), this),
        songId = editing.songId,
        songName = songName,
        artistName = artistName,
        firstLine = TabDraft.firstLineOf(editing.content),
    )

    /** So saving twice in a row doesn't save two drafts */
    private val draftLock = Mutex()

    override fun saveDraft() = saveDraft(closes = true)

    override fun saveDraftInPlace() {
        val submission = form.value.submissionStatus
        if (submission is LoadingState.Loading || submission is LoadingState.Success) return
        if (isWritten) saveDraft(closes = false, saysSo = true)
    }

    override fun keepDraftForSignIn() {
        if (isWritten) saveDraft(closes = false)
    }

    /** Whether anything differs from what the screen opened with */
    private val isWritten: Boolean get() = snapshotOf(form.value, markup.value, details.value) != baseline.value

    /** Saves what's written as a draft, and then closes the screen if it [closes], or shows that it's saved if it [saysSo] */
    private fun saveDraft(closes: Boolean, saysSo: Boolean = false) {
        val draft = draftOf(form.value, markup.value, details.value, baseline.value).copy(isSavedDraft = true)
        viewModelScope.launch {
            try {
                draftLock.withLock {
                    // a draft this didn't open with is another tab's (an imported file opens without a fix's draft), so both are kept
                    val editor = form.value.savedDraftEditor?.also { tabs.saveDraft(draft.storedUnder(it)) } ?: tabs.saveAnotherDraft(draft.storedUnder(draftEditor))
                    savedState[SAVED_DRAFT_KEY] = editor
                    form.update { it.copy(savedDraftEditor = editor, draftSaved = closes, saved = draft.editing) }
                    if (saysSo) userMessage.value = UserMessage(Message.TabDraftSaved)
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't save the draft of a tab", ex, "create_tab.save_draft")
                userMessage.value = UserMessage(Message.TabSaveFailed, listOf(""), isError = true)
            }
        }
    }

    override fun makeNewVersion(openReview: Boolean) {
        val current = form.value
        val original = current.original
        val songId = current.songId
        if (mode != CreateTabMode.SuggestFix || editTabId == null || original == null || songId == null) return
        // sent already, or being sent, as a fix
        if (current.submissionStatus is LoadingState.Loading || current.submissionStatus is LoadingState.Success) return
        if (!openReview && snapshotOf(current, markup.value, details.value).toOriginal() == original) {
            // a draft of an unchanged tab would open as if the user had written something
            form.update { it.copy(newVersionOf = NewVersionOf(songId, editTabId, openReview = false)) }
            return
        }

        val kind = NewTabKind.of(current.fields.type, current.fields.instrumentId)
        // the tab's own description doesn't say what makes the version different
        val description = versionDescription.takeUnless { it == original.versionDescription }.orEmpty()
        fun Snapshot.asVersion() = copy(
            summary = "",
            fields = fields.copy(type = kind.type, kind = kind, instrumentId = kind.instrumentId, tuning = fields.tuning?.takeIf { it in kind.tunings }),
        )
        val editing = snapshotOf(current, markup.value, details.value).copy(versionDescription = description).asVersion()
        val draft = Draft(
            editing = editing,
            baseline = editing.copy(
                content = "",
                versionDescription = "",
                fields = editing.fields.copy(difficulty = original.difficulty, tuning = original.tuning, capo = original.capo),
            ).asVersion(),
            baselineContent = original.content,
            original = null,
            originalContent = null,
            songName = current.songName,
            artistName = current.artistName,
            newSongArtistId = null,
            // a fix is for everyone, so the version is too
            keepPrivate = false,
            hasPendingFix = false,
            submitted = false,
            createdTabId = null,
            isSavedDraft = true,
        )
        viewModelScope.launch {
            try {
                draftLock.withLock {
                    if (form.value.newVersionOf != null) return@launch
                    // beside any draft of a version the user saved before
                    val editor = tabs.saveAnotherDraft(draft.storedUnder(TabDraft.forNewVersion(editTabId)))
                    deleteSavedDraft()
                    // the version takes the declined fix's place, which would otherwise stay on the tab to send again
                    if (form.value.declinedReason != null) reviews.discardFix(editTabId)
                    form.update { it.copy(newVersionOf = NewVersionOf(songId, editTabId, openReview, draft = editor)) }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't turn a fix into a new version", ex, "create_tab.make_new_version")
                userMessage.value = UserMessage(Message.TabSaveFailed, listOf(""), isError = true)
            }
        }
    }

    override fun discardDraft() {
        // the screen is closing, which would cancel it
        viewModelScope.launch { withContext(NonCancellable) { deleteSavedDraft() } }
    }

    /** Deletes the draft the user saved for this, if this screen opened with it or saved it */
    private suspend fun deleteSavedDraft() {
        val editor = form.value.savedDraftEditor ?: return
        savedState.remove<String>(SAVED_DRAFT_KEY)
        try {
            tabs.deleteDraft(editor)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't delete the draft of a tab", ex, "create_tab.delete_draft")
        }
    }

    /**
     * Carries on from the draft this screen saved before the app's process was stopped, or else [draftToOpen], or else a
     * tab's own draft, which only a fix or a change to the user's own tab has. Returns whether there was one.
     */
    private suspend fun restoreSavedDraft(importing: Boolean): Boolean {
        var editor: String? = savedState.get<String>(SAVED_DRAFT_KEY) ?: draftToOpen
        val draft = try {
            // a file picked to import is what the user wants now, rather than what they saved earlier
            if (editor == null && changesExistingTab && !importing) editor = tabs.latestDraftEditor(draftEditor)
            editor?.let { tabs.draft(it) }?.let { decodeDraft(it.draft) }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't read the saved draft of a tab", ex, "create_tab.read_draft")
            null
        } ?: return false
        restore(draft)
        form.update { it.copy(saved = draft.editing, savedDraftEditor = editor) }
        unansweredTab = draft.unansweredTab
        return true
    }

    /** Carries on from [draft], which an earlier ViewModel for this screen saved */
    private fun restore(draft: Draft) {
        val editing = draft.editing
        val baselineContent = draft.baselineContent ?: editing.content
        // versions up to 5.0.7 let a new song be picked without a genre, which can't be submitted: it has to be picked again
        val songLacksGenre = editing.songId == null && editing.newSongGenre == SongGenre.Other
        if (songLacksGenre) {
            picker.update { it.copy(newSongName = draft.songName, newSongArtist = draft.artistName, revision = it.revision + 1) }
            lookUpArtist(draft.artistName, wait = false)
        }
        baseline.value = draft.baseline.copy(content = baselineContent)
        form.value = Form(
            songId = editing.songId,
            songName = if (songLacksGenre) "" else draft.songName,
            artistName = if (songLacksGenre) "" else draft.artistName,
            newSongGenre = editing.newSongGenre.takeUnless { songLacksGenre },
            newSongArtistId = draft.newSongArtistId,
            fields = editing.fields,
            submissionStatus = if (draft.submitted) LoadingState.Success else LoadingState.NotStarted,
            createdTabId = draft.createdTabId,
            original = draft.original?.copy(content = draft.originalContent ?: baselineContent),
            hasPendingFix = draft.hasPendingFix,
            replacesEarlierFix = draft.replacesEarlierFix,
            declinedReason = draft.declinedReason,
            isOwnTabPrivate = draft.isOwnTabPrivate,
            wasPublished = draft.wasPublished,
            keepPrivate = draft.keepPrivate,
            savedDraftEditor = draft.savedDraftEditor ?: draftEditor.takeIf { draft.isSavedDraft },
            partlySent = draft.partlySent,
            saved = editing.takeIf { draft.asSaved },
            tabLoad = if (changesExistingTab && draft.original == null) TabLoad.Loading else TabLoad.Done,
        )
        details.value = Details(editing.versionDescription, editing.summary, revision = 1)
        startEditing(editing.content)
    }

    /**
     * When the tab a new version starts from couldn't be loaded, no draft is kept, so a ViewModel built again
     * after the process was stopped tries loading it again ([checkTabOfDraft] does that for a tab being changed).
     */
    private var prefillFailed = false

    /** Only while it has something to keep (changes the user made, or a submitted tab) */
    private suspend fun saveDraftAsItChanges() {
        combine(form, markup, details, baseline) { form, markup, details, baseline ->
            val worthKeeping = form.submissionStatus is LoadingState.Success || snapshotOf(form, markup, details) != baseline
            if ((prefillFailed && !changesExistingTab) || !worthKeeping) null else draftOf(form, markup, details, baseline)
        }.distinctUntilChanged().collect { draft ->
            val encoded = draft?.let { draftJson.encodeToString(Draft.serializer(), it) }
            // a draft too big for the saved state would crash the app as it's saved: leave it out instead
            if (encoded != null && encoded.length <= MAX_DRAFT_LENGTH) savedState[DRAFT_KEY] = encoded else savedState.remove<String>(DRAFT_KEY)
        }
    }

    init {
        val draft = savedState.get<String>(DRAFT_KEY)?.let { saved ->
            try {
                decodeDraft(saved)
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't read the saved draft of a tab", ex)
                null
            }
        }
        if (draft != null) restore(draft)

        viewModelScope.launch {
            // the draft already has the tab and the file, and maybe changes to them
            val restored = draft != null || restoreSavedDraft(importing = importFile != null)
            if (restored) {
                // separately, so what's typed meanwhile is still kept
                launch { checkTabOfDraft() }
            } else {
                initialSongQuery?.takeIf { selectedSongId == null && it.isNotBlank() }?.let { query ->
                    picker.update { it.copy(query = query, newSongName = query, revision = it.revision + 1) }
                    searchSongs(query, wait = false)
                }
                prefill(importFile)
            }
            if (editTabId != null && mode == CreateTabMode.SuggestFix) launch {
                account.signedInUid.collect { uid -> if (uid != null && uid != earlierFixCheckedFor) checkEarlierFix(editTabId, uid) }
            }
            saveDraftAsItChanges()
        }

        if (selectedSongId != null && (form.value.songName.isEmpty() || form.value.artistName.isEmpty())) loadSongDetails()
    }

    companion object {
        // The server rejects anything over these limits, and the website has the same ones: they're also in
        // the backend's firestore.rules and in web/src/model/newTab.ts, so change all three together.
        /** The longest version description that can be submitted, in characters */
        private const val MAX_DESCRIPTION_LENGTH = 10000
        /** The longest fix summary that can be submitted, in characters */
        private const val MAX_SUMMARY_LENGTH = 500
        /** The capo frets a tab can be submitted with */
        val CAPO_RANGE = 0..30

        /** Where the draft is kept in the saved state */
        private const val DRAFT_KEY = "create_tab_draft"

        /** Where the editor of the draft the user saved here is kept in the saved state, for one too long to be under [DRAFT_KEY] */
        private const val SAVED_DRAFT_KEY = "create_tab_saved_draft"

        /** Where [unansweredTab] is kept in the saved state */
        private const val UNANSWERED_TAB_KEY = "create_tab_unanswered"

        /** The characters [newTabId] picks from */
        private const val ID_CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

        /** Android keeps the saved state in a buffer of 1 MB shared by the whole app, two bytes a character. */
        private const val MAX_DRAFT_LENGTH = 100_000

        /** Reads and writes the drafts and [UnansweredTab], ignoring fields it doesn't know */
        private val draftJson = Json { ignoreUnknownKeys = true }

        /** How soon, in milliseconds, a second digit has to follow the first to make a two-digit fret */
        private const val TWO_DIGIT_WINDOW_MS = 1000L

        /** Song queries shorter than this, once trimmed, aren't searched for */
        private const val MIN_SONG_QUERY_LENGTH = 2

        /** How long submitting waits to find out whether it replaces an earlier fix; offline, the fix is sent without knowing */
        private val EARLIER_FIX_TIMEOUT = 5.seconds

        /** How long typing pauses before the song picker searches */
        private val SONG_SEARCH_DELAY = 400.milliseconds
        /** How long a song search can take before it shows [Message.SearchTimeout] */
        private val SONG_SEARCH_TIMEOUT = 15.seconds

        /** How long typing pauses before the new song's artist is looked up */
        private val ARTIST_LOOKUP_DELAY = 600.milliseconds
    }
}
