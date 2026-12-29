package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.common.PlaylistChecklistUiState
import com.gbros.tabslite.ui.common.playlistsChangedMessage
import com.gbros.tabslite.ui.common.TagChecklistUiState
import com.gbros.tabslite.ui.common.changeTagsAndSay
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.ui.common.CreateOnWeb
import com.gbros.tabslite.ui.common.createUserPlaylist
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.ChordCalibrationRecording
import com.gbros.tabslite.audio.ChordFollowCalibration
import com.gbros.tabslite.audio.ChordFollowCalibrationResult
import com.gbros.tabslite.audio.ChordFollowCalibrator
import com.gbros.tabslite.audio.ChordFollowFrameRecorder
import com.gbros.tabslite.audio.ChordFollowListener
import com.gbros.tabslite.audio.ChordFollowRecording
import com.gbros.tabslite.audio.ChordFollowSessionRecorder
import com.gbros.tabslite.audio.ChordFollowState
import com.gbros.tabslite.audio.ChordFollowStatus
import com.gbros.tabslite.audio.ChordFollowTab
import com.gbros.tabslite.audio.SeekPrecision
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastDeviceKind
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.cast.CastUiState
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.ImmersiveMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.ReviewResponseRepository
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.chord.Chord
import com.gbros.tabslite.data.chord.ChordCustomization
import com.gbros.tabslite.data.chord.ChordEvent
import com.gbros.tabslite.data.chord.ChordLookup
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.chord.ChordSimplifier
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.SavedTab
import com.gbros.tabslite.data.playlist.lastChangedFirst
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.ReviewOutcome
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.SuggestedFix
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.tab.editor.FixLimit
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.KeyCalculator
import com.gbros.tabslite.data.tab.KeyChoice
import com.gbros.tabslite.data.tab.KeyChoices
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.data.tab.TabFile
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.UserFeedback
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.data.sync.WriteQueuedException
import com.gbros.tabslite.utilities.OwnTabStatus
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.launchFeedback
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.time.DurationUnit
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** The autoscroll speed reloading a tab goes back to: the slider's position (0 to 1) before any speed is saved */
private val DEFAULT_AUTOSCROLL_SLIDER_POSITION = Settings().autoscrollSpeed

/** How long to wait before each new try to load the user's note or rating while the server can't be reached, about a minute in all */
private val OWN_VALUE_RETRY_DELAYS_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L)
/** How many of those tries are made before saying it couldn't be loaded, as it often loads a moment after the app opens */
private const val QUIET_RETRIES = 2

/** Tabs with fewer chords than this aren't worth following along with */
private const val MIN_CHORDS_TO_FOLLOW = 4

/** Putting the position right in the first ms of following isn't a correction: the screen sets it as following starts */
private const val CORRECTIONS_IGNORED_MS = 5_000L
/** Corrections are counted over this many ms */
private const val CORRECTIONS_WINDOW_MS = 60_000L
/** This many corrections in [CORRECTIONS_WINDOW_MS] mean following isn't working well */
private const val CORRECTIONS_TO_OFFER_CALIBRATION = 3

/** The level a TV simplifies chords to when it's turned on from a phone that shows every chord as written: majors and minors */
private const val SIMPLIFY_START_LEVEL = 1

/** The saved state key the ID of a playlist entry's tab is kept under */
private const val SHOWN_TAB_ID_KEY = "shownTabId"

/** The transposition shown: what the user set on this screen ([local]), or else the one saved for the tab */
private fun shownTranspose(local: Int?, saved: Int?): Int = local ?: saved ?: 0

/** Whether the tab is one people rate: not one only its author, or the people it's shared with, can read */
private val Tab?.isRated: Boolean get() = this?.status !in listOf(Tab.STATUS_PRIVATE, Tab.STATUS_REJECTED, Tab.STATUS_GONE)

/** Calibrating chord following: the player plays the tab and says each time they move to the next chord */
data class ChordCalibrationUiState(
    /** The index in [TabUiState.chordSequence] of the chord the player says they're on */
    val eventIndex: Int = 0,
    /** The name of that chord, as the tab shows it */
    val chord: String = "",
    /** The name of the next different chord, which Next chord moves to, or null on the last one */
    val nextChord: String? = null,
    /** How many times they moved to the next chord */
    val chordChanges: Int = 0,
    /** How many moves to the next chord a calibration needs */
    val minChordChanges: Int = ChordCalibrationRecording.MIN_CHORD_CHANGES,
    /** Whether there's enough to work out a calibration from */
    val canFinish: Boolean = false,
    /** Whether the calibration is being worked out, after the player said they're done */
    val fitting: Boolean = false,
)

/** The user playlist a tab was opened from (not Favorites or Popular) */
data class TabPlaylistUiState(
    /** The playlist's title, or empty if it isn't stored */
    val title: String = "",
    /** The next entry in the playlist, or null if this is the last */
    val nextEntryId: Int? = null,
    /** The previous entry in the playlist, or null if this is the first */
    val previousEntryId: Int? = null,
)

/** Autoscroll on the tab screen: whether it runs, how fast, and how */
data class AutoscrollUiState(
    /** Whether autoscroll is paused; it starts paused */
    val paused: Boolean = true,

    /** From 0 (slowest) to 1 (fastest) */
    val sliderPosition: Float = 0.5f,

    /** Always [AutoscrollMode.Timed] when [canFollowChords] is false or the microphone isn't available */
    val mode: AutoscrollMode = AutoscrollMode.Timed,
    /** Whether chord following (a beta for signed-in users) can be picked: signed in, the screen can listen and the tab has enough chords */
    val canFollowChords: Boolean = false,

    /** Null when not following */
    val followStatus: ChordFollowStatus? = null,

    /** From 0 to 1. A Tabs Lite Pro setting, so the default without Pro. */
    val buttonOpacity: Float = Settings().autoscrollButtonOpacity,

    /** Whether the user has the volume keys change the speed; [TabUiState.volumeKeysActive] says whether they do now */
    val volumeKeysSetSpeed: Boolean = Settings().volumeKeysSetSpeed,

    /** [TabViewMode.heightRatio] of the tab as shown */
    val heightRatio: Float = 1f,
) {
    /** The delay between scrolls of 1 reference pixel ([AUTOSCROLL_REFERENCE_PX_PER_DP] per dp) for [sliderPosition], in ms, or null at the bottom of the slider, which stops scrolling without pausing */
    val delayMs: Float? get() = autoscrollDelayMs(sliderPosition)
    /** [delayMs] for the tab as shown: longer the shorter that is, so the song takes about as long in every view mode and spacing */
    val shownDelayMs: Float? get() = delayMs?.let { it / heightRatio }
}

/** Where on the tab screen the user switched between sharps and flats */
enum class UseFlatsToggleLocation(
    /** Saved queries use it, so it doesn't follow the constant's name. */
    val metricName: String,
) {
    ChordSheet("ChordSheet"),
    Menu("Menu"),
    Remote("Remote"),
}

/** How chords are shown, and the pinned chord diagrams */
data class TabChordsUiState(
    /** The instrument chords are shown for */
    val instrument: Instrument = Settings().instrument,

    /** Null for an instrument without strings (piano) */
    val tuning: ChordTuning? = ChordTuning.standard(Settings().instrument),
    /** Whether chord names are written with flats rather than sharps */
    val useFlats: Boolean = Settings().useFlats,

    /** Chord names in the state are always English; this only changes how they're drawn. */
    val chordNotation: ChordNotation = Settings().chordNotation,
    /** Whether the user has Tabs Lite Pro, which the Pro instruments and tunings need */
    val isPlus: Boolean = false,

    /** Without Pro in this edition, the Pro instruments and tunings are hidden rather than locked. */
    val proAvailable: Boolean = true,
    /** Whether the user wants chord diagrams pinned in portrait */
    val pinnedInPortrait: Boolean = Settings().pinChords,
    /** Whether the user wants chord diagrams pinned in landscape */
    val pinnedInLandscape: Boolean = Settings().pinChordsInLandscape,

    /** Null for as many as it takes to fit them ([TabPageLayout.chordRailColumns]) */
    val pinnedColumns: Int? = Settings().pinnedChordColumns,
    /** How many rows the pinned chords take in portrait; null for one */
    val pinnedRows: Int? = Settings().pinnedChordRows,
    /** For a stringed instrument, one stored shape of each chord shown that has one */
    val pinnedVariations: List<ChordVariation> = emptyList(),
    /** For piano, the first voicing of each chord shown that has one */
    val pinnedPianoChords: List<PianoChordVoicing> = emptyList(),
    /** How far chords are simplified */
    val simplify: SimplifyChordsUiState = SimplifyChordsUiState(),
) {
    /** The instruments offered: Pro ones are left out without Pro in this edition */
    val instrumentOptions: List<Instrument> get() = Instrument.entries.filter { proAvailable || !it.isPlus }
    /** The tunings offered for [instrument], with Pro ones left out as for [instrumentOptions] */
    val tuningOptions: List<ChordTuning> get() = ChordTuning.forInstrument(instrument).filter { proAvailable || !it.isPlus }
    /** Whether the user wants the chords pinned in a [landscape] window ([TabPageLayout.isLandscape]) or a portrait one */
    fun isPinned(landscape: Boolean): Boolean = if (landscape) pinnedInLandscape else pinnedInPortrait
}

/** How far chords are simplified */
data class SimplifyChordsUiState(
    /** From 0 (majors only) to [ChordProfile.ORIGINAL_LEVEL] (every chord as written) */
    val level: Int = Settings().chordSimplifyLevel,

    /** Anyone can turn it on, but the user's changes only apply with Tabs Lite Pro. */
    val customize: Boolean = Settings().chordSimplifyCustom,
    /** The user's changes to the chords [level] keeps */
    val customization: ChordCustomization = Settings().chordCustomization,
    /** Whether the user has Tabs Lite Pro */
    val isPlus: Boolean = false,

    /** Without Pro in this edition, customizing the level's chords is hidden rather than locked. */
    val proAvailable: Boolean = true,
    /** How chord names are written */
    val notation: ChordNotation = Settings().chordNotation,

    /** A phone chose how far to simplify, on a TV it casts to; its changes apply whether or not the TV has Pro. */
    val fromPhone: Boolean = false,
) {
    /** Whether [customization] applies: it's turned on, with Pro or from a phone */
    private val customizationApplies: Boolean get() = customize && (isPlus || fromPhone)
    /** The level's chords with the user's changes on top, whether or not they apply */
    val customProfile: ChordProfile get() = customization.applyTo(ChordProfile.forLevel(level))
    /** Whether the user's changes apply and change what the slider's level keeps, so the level is shown as custom */
    val isCustom: Boolean get() = customizationApplies && customization.changes(level)
    /** Whether chords are shown other than as written */
    val active: Boolean get() = ChordProfile.effective(level, customization.takeIf { customizationApplies }) != null
    /** Whether customizing the level's chords (a Pro feature) is shown, locked or not */
    val showCustomize: Boolean get() = proAvailable
}

/** The chord sheet for a chord the user tapped */
data class ChordDetailsUiState(
    /** The chord the user tapped, or the one the tab has there if they switched to it ([simplified]) */
    val chord: String,

    /** Or [simplerChord]'s if it has none; empty once loaded if there are no shapes for either */
    val variations: List<ChordVariation> = emptyList(),
    /** The simpler chord whose shapes are shown because there are none for [chord], or null */
    val simplerChord: String? = null,
    /** Whether there being no shapes for [chord] was reported, which only happens with error reports on */
    val missingReported: Boolean = false,
    /** The chord's piano voicings, when the instrument is piano */
    val pianoVoicings: List<PianoChordVoicing> = emptyList(),
    /** Whether the shapes have loaded, or why they didn't */
    val loadingState: LoadingState = LoadingState.Loading,
    /** The two chords the sheet switches between if the one tapped is simplified, otherwise null */
    val simplified: SimplifiedChordUiState? = null,
)

/** A chord shown simplified in the tab: the [simpler] one, the [original] the tab has, and which of them the chord sheet shows */
data class SimplifiedChordUiState(val simpler: String, val original: String, val showsOriginal: Boolean)

/** Where the user's own fix to the tab is, while the tab is shown with it */
enum class OwnFixStatus {
    /** It's waiting for review */
    Pending,

    /** Moderators declined it, as [TabUiState.reviewCard] says */
    Declined,
}

/** What moderators answered about the tab shown */
data class ReviewCardUiState(
    /** What they decided */
    val outcome: ReviewOutcome,
    /** Why they declined it, in their words; empty for an approval, or if they gave no reason */
    val reason: String = "",
)

/** What the user has to do with a version of a song */
data class VersionMarks(
    /** The user wrote it */
    val isOwn: Boolean = false,
    /** It's in Favorites */
    val isFavorite: Boolean = false,
    /** It's in at least one of the user's playlists */
    val inPlaylist: Boolean = false,
    /** Moderators answered about it, and the user hasn't seen that yet */
    val hasNewResponse: Boolean = false,
)

/** Casting the tab to a TV */
data class TabCastUiState(
    /** Whether to offer casting: casting is available and the user has Tabs Lite Pro */
    val available: Boolean = false,
    /** Set while connected to a TV: the tab screen then is a remote for it */
    val remote: TabRemoteUiState? = null,
)

/** The TV this phone controls, and what it shows */
data class TabRemoteUiState(
    /** The TV's name */
    val tvName: String,
    /** Null until the TV has said anything */
    val tv: CastTvMessage.State? = null,
    /** The session is still starting, while the TV app opens, so nothing can be sent yet */
    val connecting: Boolean = false,
    /** While [connecting]: the user has to open the app on the TV, as it can't be opened from here */
    val waitingForApp: Boolean = false,
    /** The link to the TV dropped and may come back by itself */
    val reconnecting: Boolean = false,
    /** Set once waiting for the TV to show the tab has been given up */
    val problem: Message? = null,
) {
    /** Whether the TV shows a tab and can be told what to do with it */
    val ready: Boolean get() = tv?.tabId != null && !reconnecting

    /** Without the app it takes a new session, after installing it. */
    val canRetry: Boolean get() = problem != null && problem != Message.CastAppMissing && !reconnecting
    /** Whether the TV shows another tab than [tabId], this screen's */
    fun showsAnotherTab(tabId: String?): Boolean = tv?.tabId != null && tv.tabId != tabId

    /** Whether the TV shows [tabId], this screen's, and can be told what to do: the two then scroll together */
    fun scrollsWith(tabId: String?): Boolean = ready && tabId != null && tv?.tabId == tabId
}

/** Whether the signed-in user's note on the tab has loaded */
enum class NoteState {
    Loading,

    /** Or nothing to load (nobody signed in) */
    Loaded,
    Failed,
}

/** What the tab screen shows */
data class TabUiState(
    /** Whether the tab has loaded, or why it didn't; Success whenever there's content to show */
    val loadingState: LoadingState = LoadingState.Loading,
    /** Whether the tab shown is being downloaded again because the user asked */
    val isReloading: Boolean = false,

    /** Once it's stored (its content may still be downloading) */
    val tab: Tab? = null,
    /** The tab's content, transposed, split into blocks to show, as [viewMode] shows it (a block with nothing to show in it is empty) */
    val content: List<TabContentBlock> = emptyList(),
    /** How much of the tab is shown: [TabViewMode.Default] if the one the user chose has nothing of this tab to show */
    val viewMode: TabViewMode = TabViewMode.Default,
    /** The view modes with something of this tab to show */
    val availableViewModes: Set<TabViewMode> = setOf(TabViewMode.Default),
    /** Whether the tab has chords to transpose or pin; true until its content is known */
    val hasChords: Boolean = true,

    /** Each once, in the order the song plays them */
    val chordNames: List<String> = emptyList(),
    /** Half steps the tab is transposed by */
    val transpose: Int = 0,
    /** The key the tab is shown in and the keys it's easier in, or null until its content is known or if it has no chords */
    val keys: KeyChoices? = null,
    /** Works out the key with any capo, or null until the tab's content is known or if it has neither a key nor chords */
    val keyCalculator: KeyCalculator? = null,
    /** Whether the tab is in Favorites, as the user last set it */
    val isFavorite: Boolean = false,
    /** The song's versions, in the version menu's sections: this tab's kind first */
    val versionGroups: List<VersionGroup> = emptyList(),
    /** What the user has to do with each version in [versionGroups], by tab ID; one they have nothing to do with isn't in it */
    val versionMarks: Map<String, VersionMarks> = emptyMap(),
    /** The user's unfinished tabs for this song, which the version menu lists too: last edited first; none without accounts */
    val drafts: List<DraftSummary> = emptyList(),
    /** The user playlist this tab was opened from, or null if it wasn't opened from one */
    val playlist: TabPlaylistUiState? = null,
    /** How many stars the signed-in user rated this tab with, if they have */
    val myRating: Int? = null,
    /** Whether the user can rate this tab: signed in, and it isn't private */
    val canRate: Boolean = false,

    /** Only known once [noteState] is [NoteState.Loaded]: until then null doesn't mean there's no note. */
    val myNote: String? = null,

    /** The editor is only offered once the note has loaded, so a note that didn't load isn't replaced by a new one. */
    val noteState: NoteState = NoteState.Loaded,
    /** Whether someone is signed in, which notes need */
    val canEditNote: Boolean = false,
    /** Whether the signed-in user wrote this tab */
    val isOwnTab: Boolean = false,
    /** Whether [tab] is shown with the fix the signed-in user suggested, which only they see, or null if it's as everyone sees it */
    val ownFix: OwnFixStatus? = null,
    /** Whether the review of the signed-in user's own tab, or of the fix [tab] is shown with, is taking longer than normal */
    val isReviewSlow: Boolean = false,

    /** Their own private, pending or declined tab, which they change in place rather than suggesting a fix */
    val canEditOwn: Boolean = false,
    /** Whether what the signed-in user submits is published without review, as an admin's */
    val isAdmin: Boolean = false,
    /** Whether the user can open this private tab only as an admin, so can't share or leave it */
    val isSeenAsAdmin: Boolean = false,
    /** What a fix the user suggests to [tab] may change, or null until it has loaded */
    val fixLimit: FixLimit? = null,
    /** Whether this edition has accounts; the getters below say what to show without them */
    val accountsAvailable: Boolean = true,
    /** Whether the user's own tab is being submitted for review, taken back to private or deleted */
    val isChangingStatus: Boolean = false,
    /** Whether the user deleted this (their own private) tab, so the screen closes */
    val isTabDeleted: Boolean = false,
    /** What moderators answered about this tab or the user's fix to it, or null; call [TabViewModel.onReviewCardShown] once it's on the screen */
    val reviewCard: ReviewCardUiState? = null,

    /** The tab's text size, in sp */
    val fontSizeSp: Float = 14f,
    /** Whether songs are sized to fit on the page; the screen then works out the size for [TabViewModel.onFitTextSize] */
    val fitSongOnPage: Boolean = Settings().fitSongOnPage,
    /** Whether songs are to fit on the page but this one doesn't at any size, so it has the size saved for it */
    val songTooLongToFit: Boolean = false,
    /** The font the tab is shown in */
    val fontStyle: FontStyle = Settings().fontStyle,
    /** How many columns the tab is shown in, where there's room for more than one */
    val songColumns: SongColumns = Settings().songColumns,
    /** Whether the tab has less space between its lines and sections */
    val compactSpacing: Boolean = Settings().compactSpacing,

    /** When the phone's status and navigation bars are hidden on the tab; [ImmersiveMode.Always] needs Pro, without which it's the default */
    val immersiveMode: ImmersiveMode = Settings().immersiveMode,

    /** Page turner support is a Tabs Lite Pro feature, so this is [PageTurnerMode.Off] without Pro. */
    val pageTurnerMode: PageTurnerMode = PageTurnerMode.Off,

    /** Whether page turner presses would do something if the user had Pro; tell [TabViewModel.onPageTurnerNeedsPro] of them */
    val pageTurnerNeedsPro: Boolean = false,

    /** Autoscroll's state */
    val autoscroll: AutoscrollUiState = AutoscrollUiState(),
    /** How chords are shown, and the pinned chord diagrams */
    val chords: TabChordsUiState = TabChordsUiState(),
    /** The chord sheet, or null if it isn't open */
    val chordDetails: ChordDetailsUiState? = null,
    /** The user's playlists, with which of them have the tab */
    val playlistChecklist: PlaylistChecklistUiState = PlaylistChecklistUiState(),
    /** The user's tags, with which of them the tab has */
    val tagChecklist: TagChecklistUiState = TagChecklistUiState(),
    /** The chords in this tab in playing order, for following along */
    val chordSequence: ChordSequence = ChordSequence.EMPTY,
    /** The chord being played while following chords or calibrating, or null */
    val currentChord: ChordEvent? = null,
    /** Calibrating chord following, or null when not */
    val calibration: ChordCalibrationUiState? = null,
    /** A message to show the user once (e.g. the result of a PDF export), cleared once shown */
    val userMessage: UserMessage? = null,
    /** Whether to show the store's review sheet, after the account's first 5-star rating; cleared with [TabViewModel.onReviewAsked] */
    val askForReview: Boolean = false,
    /** The playlist entry to show this tab as, once it was added to a playlist; cleared with [TabViewModel.onPlaylistEntryOpened] */
    val openPlaylistEntry: Int? = null,

    /**
     * This TV shows a copy of the tab that the phone sent, because it can't load the tab itself. It
     * isn't stored, so it can't go in Favorites.
     */
    val isCopyFromPhone: Boolean = false,
    /** Casting to a TV */
    val cast: TabCastUiState = TabCastUiState(),
    /** The signed-in account's email address, which the feedback form starts with, or null */
    val accountEmail: String? = null,
) {
    /** Whether the phone's status and navigation bars are hidden now */
    val hidesSystemBars: Boolean get() = immersiveMode.hidesBars(autoscrolling = !autoscroll.paused)
    /** Whether the screen should be listening to the microphone: chord following is on and playing, or calibrating */
    val wantsMicrophone: Boolean get() =
        calibration != null || (autoscroll.mode == AutoscrollMode.FollowChords && !autoscroll.paused)
    /** Whether the volume keys change the autoscroll speed now: timed autoscroll runs, here or on a TV that shows this tab and says its speed */
    val volumeKeysActive: Boolean get() {
        if (!autoscroll.volumeKeysSetSpeed) return false
        val tv = cast.remote?.takeIf { it.scrollsWith(tab?.tabId) }?.tv
        return if (tv != null) tv.autoscroll && tv.autoscrollSpeed != null else !autoscroll.paused && autoscroll.mode == AutoscrollMode.Timed
    }
    /** While casting, whether autoscroll is Smart Scroll on this phone, which the TV follows, rather than the TV's own timed autoscroll */
    val castFollowsChords: Boolean get() = autoscroll.mode == AutoscrollMode.FollowChords && cast.remote?.scrollsWith(tab?.tabId) == true
    /** Whether the remote shows autoscroll as running: the TV's, or with [castFollowsChords] Smart Scroll on this phone too */
    val castAutoscrollRunning: Boolean get() = cast.remote?.tv?.autoscroll == true || (castFollowsChords && !autoscroll.paused)
    /** Half steps the remote shows the tab transposed by: the TV's, which some TVs say as 11 for 1 down, or this phone's before it says */
    val castTranspose: Int get() = cast.remote?.tv?.takeIf { it.tabId != null }
        ?.let { tv -> tvTranspose(tv.transpose, here = transpose.takeIf { tv.tabId == tab?.tabId }) } ?: transpose
    /** Whether the tab has content to export yet */
    val canExport: Boolean get() = tab != null && content.isNotEmpty()
    /** Whether the rating row is shown: not for private tabs, and not without accounts */
    val showRating: Boolean get() = accountsAvailable && tab.isRated
    /** Whether chords are on the screen, to transpose, simplify and pin: the tab has some and [viewMode] shows them */
    val showsChords: Boolean get() = hasChords && viewMode != TabViewMode.LyricsOnly

    /** The keys to choose from if some are easier; empty if none are, or for another instrument or tuning, whose easy shapes aren't known */
    val keyChoices: List<KeyChoice> get() {
        val keys = keys?.takeIf { showsChords && it.easier.isNotEmpty() } ?: return emptyList()
        return if (chords.tuning == ChordTuning.standard(Instrument.Guitar)) keys.all else emptyList()
    }
    /** Whether the keys were rated and none is easier than as written, which the key's menu then says */
    val hasNoEasierKey: Boolean get() =
        showsChords && keys?.easier?.isEmpty() == true && chords.tuning == ChordTuning.standard(Instrument.Guitar)
    /** Whether the menu offers a note; there are none without accounts */
    val showNote: Boolean get() = accountsAvailable
    /** Whether the share button opens the private tab's share dialog rather than sharing its link, as for an admin it isn't shared with */
    val sharesPrivateTab: Boolean get() = accountsAvailable && tab?.isPrivate == true && !isSeenAsAdmin

    /** Null for the app's own create screen */
    val newVersionOnWebUrl: String? get() = tab?.takeIf { !accountsAvailable }?.let { CreateOnWeb.newVersion(it.songId, it.tabId) }

    /** Null for the app's own create screen */
    val suggestFixOnWebUrl: String? get() = tab?.takeIf { !accountsAvailable }?.let { CreateOnWeb.suggestFix(it.songId, it.tabId) }
    /** Whether reporting a problem is an email (without accounts) rather than the feedback form */
    val reportsProblemsByEmail: Boolean get() = !accountsAvailable
}

/** The tab screen's ViewModel, for a tab opened by its ID ([tabId]) or from a playlist entry ([entryId]) */
@OptIn(ExperimentalCoroutinesApi::class)
class TabViewModel(
    /** The tab's ID, or null when it's opened from a playlist entry */
    private val tabId: String?,
    /** The playlist entry the tab was opened from, or null */
    private val entryId: Int?,
    /** Unless a zoom level is saved for the tab */
    private val defaultFontSize: Float,
    /** Loads and stores tabs, chord shapes, ratings and notes */
    private val tabs: TabRepository,
    /** Favorites and the user's playlists */
    private val playlists: PlaylistRepository,
    /** The user's tags for songs */
    private val songTags: TagRepository,
    /** The signed-in user and their Pro status */
    private val account: AccountRepository,
    /** The user's settings */
    private val settings: SettingsRepository,
    /** What moderators answered about the user's tabs and fixes */
    private val reviews: ReviewResponseRepository,
    /** Remembers that the tab was opened and played */
    playHistory: PlayHistoryRepository,
    /** Null if the screen can't listen */
    private val audioInput: AudioInput? = null,
    /** Where downloads, parsing, PDF writing and listening run */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Sends the problems the user reports */
    private val feedback: FeedbackSender,
    /** The files the user picks to export the tab to */
    private val documents: DocumentFiles,
    /** Writes the tab as a PDF for export */
    private val pdfWriter: TabPdfWriter,
    /** The user can't read a private tab opened from an invite link until they join it. */
    private val openedWithInvite: Boolean = false,
    /**
     * Where the tab was opened from, for usage metrics. Null for a playlist entry means the playlist
     * it's in; otherwise null means a link.
     */
    private val openedFrom: UsageMetrics.TabSource? = null,
    /** The link to a TV, if this build can cast */
    private val cast: CastRepository? = null,
    /**
     * Keeps the tab a playlist entry resolved to, since the entry can be gone when the screen comes back
     * after the app's process was stopped (Popular replaces its entries at every launch)
     */
    private val savedState: SavedStateHandle = SavedStateHandle(),
    /** Whether the screen can show the store's review sheet ([TabUiState.askForReview]) */
    private val canAskForReview: Boolean = false,
) : ViewModel() {

    /** This screen's own state, kept here rather than stored */
    private data class ScreenState(
        /** How the last load went, or Loading while one runs */
        val loadingState: LoadingState = LoadingState.Loading,

        /**
         * Shown instead of the saved transposition, which is written asynchronously (so quick taps
         * would build on a stale value)
         */
        val localTranspose: Int? = null,

        /** Set when the user toggles it until the stored value catches up, so the button responds at once */
        val localFavorite: Boolean? = null,
        /** Whether adding the tab to Favorites or removing it is being saved; taps meanwhile are ignored */
        val favoriteWriteInFlight: Boolean = false,
        /** The text size saved for the tab or its default, in sp; see [shownFontSizeSp] */
        val fontSizeSp: Float,
        /** The text size that fits the song on the page, in sp, or null while songs aren't fitted or if there's none. Never saved. */
        val fittedFontSizeSp: Float? = null,
        /** Whether the screen found no text size that fits the song on the page */
        val tooLongToFit: Boolean = false,
        /** Autoscroll's state, before [baseState] adds what comes from the settings and the tab */
        val autoscroll: AutoscrollUiState = AutoscrollUiState(),
        /** The chord the chord sheet is open for, or null if it's closed */
        val tappedChord: TappedChord? = null,
        /** The instrument the user picked while viewing this tab, if they did */
        val instrumentChosenHere: Instrument? = null,
        /** How many stars the signed-in user rated this tab with, if they have */
        val myRating: Int? = null,
        /** The signed-in user's note on this tab, or null; only known once [noteState] is Loaded */
        val myNote: String? = null,
        /** Whether [myNote] has loaded: unknown until the note's loader starts, which says Loaded if there's nobody to load it for */
        val noteState: NoteState = NoteState.Loading,
        /** A message to show the user once, cleared once shown */
        val userMessage: UserMessage? = null,
        /** Whether to show the store's review sheet, until the screen has */
        val askForReview: Boolean = false,
        /** The playlist entry to show this tab as, until the screen has */
        val openPlaylistEntry: Int? = null,

        /** Falls back to timed autoscroll until the user picks chord following again */
        val microphoneUnavailable: Boolean = false,

        /**
         * Positions posted by a listener that has just been stopped can arrive late, so they're only
         * shown while this is true.
         */
        val listening: Boolean = false,
        /** Where chord following is in the tab, or null */
        val followState: ChordFollowState? = null,
        /** Calibrating chord following, or null when not */
        val calibration: ChordCalibrationUiState? = null,
        /** Whether calibrating was offered on this screen, which it is only once */
        val calibrationOffered: Boolean = false,
        /** Whether the user's own tab is being submitted for review, taken back to private or deleted */
        val changingStatus: Boolean = false,
        /** Whether the shown tab is being downloaded again because the user asked */
        val reloading: Boolean = false,
        /** What the last reload reset, which the reload's message can undo; null if it reset nothing */
        val reloadReset: ReloadReset? = null,
        /** Whether the user deleted this (their own private) tab */
        val deleted: Boolean = false,
        /** An approval the user has seen, which is no longer stored but shows until they dismiss it or leave */
        val seenApproval: ReviewResponse? = null,

        /** On a TV, shown instead of the TV's own setting, which stays as it is, until it's changed on the TV */
        val phoneSimplify: PhoneSimplify? = null,
    ) {
        /** The text size the tab is shown at, in sp */
        val shownFontSizeSp: Float get() = fittedFontSizeSp ?: fontSizeSp
    }

    /** The values a reload reset, as they were before; null for each one it didn't change */
    private data class ReloadReset(
        /** The text size, in sp */
        val fontSizeSp: Float?,
        /** The autoscroll speed slider's position, from 0 to 1 */
        val sliderPosition: Float?,
        /** Half steps the tab was transposed by */
        val transpose: Int?,
    ) {
        /** The message saying the tab reloaded and which of these it reset */
        val message: Message get() = when {
            fontSizeSp != null && sliderPosition != null && transpose != null -> Message.TabReloadedResetAll
            fontSizeSp != null && sliderPosition != null -> Message.TabReloadedResetZoomSpeed
            fontSizeSp != null && transpose != null -> Message.TabReloadedResetZoomTranspose
            sliderPosition != null && transpose != null -> Message.TabReloadedResetSpeedTranspose
            fontSizeSp != null -> Message.TabReloadedResetZoom
            sliderPosition != null -> Message.TabReloadedResetSpeed
            else -> Message.TabReloadedResetTranspose
        }
    }

    /** A chord the user tapped */
    private data class TappedChord(
        /** As it was shown */
        val chord: String,
        /** The chord the tab has there if a simpler one was shown, otherwise null */
        val original: String?,
        /** Whether the chord sheet was switched to [original] */
        val showOriginal: Boolean = false,
    ) {
        /** The same chord written with flats or sharps */
        fun respelled(useFlats: Boolean): TappedChord =
            copy(chord = Chord.transposeChord(chord, 0, useFlats), original = original?.let { Chord.transposeChord(it, 0, useFlats) })
    }

    /** How a phone simplifies chords, on a TV it casts to */
    private data class PhoneSimplify(val level: Int, val customization: ChordCustomization) {
        /** The chords [level] keeps with [customization], or null for every chord as written */
        val profile: ChordProfile? get() = ChordProfile.effective(level, customization)
    }

    /** This screen's own state */
    private val screen = MutableStateFlow(ScreenState(fontSizeSp = defaultFontSize))

    /** Whether the user is looking at this screen, rather than at another one on top of it or another app */
    private val screenShown = MutableStateFlow(false)

    /** A tab to show, with the transposition saved for it and the playlist entry it was opened from, if any */
    private data class Source(
        /** The tab, or null while it isn't stored; with [ownFix], not as it's stored, so it mustn't be saved */
        val tab: Tab?,
        /** Half steps saved for it, or null */
        val savedTranspose: Int?,
        /** The playlist entry, or null */
        val entry: PlaylistEntry?,
        /** As [TabUiState.ownFix] */
        val ownFix: OwnFixStatus? = null,
    )

    /** On a TV, the tab as the phone sent it when the TV can't load it; only kept here, never stored */
    private val copyFromPhone = MutableStateFlow<Tab?>(null)

    /**
     * Once resolved it stays, so the tab is still shown when its entry goes, and it's kept in
     * [savedState] for when the screen comes back after the app's process was stopped.
     */
    private val shownTabId = MutableStateFlow(tabId ?: entryId?.let { savedState.get<String>(SHOWN_TAB_ID_KEY) })

    /** The stored tab with [tabId], with the transposition saved for it in Favorites */
    private fun tabWithFavoriteTranspose(tabId: String?): Flow<Source> = if (tabId == null) {
        flowOf(Source(null, null, null))
    } else {
        playlists.observeTabWithFavoriteTranspose(tabId).map { ft -> Source(ft?.tab, ft?.transpose, null) }
    }

    /** The stored tab: by [tabId], or the playlist entry's, then that tab by ID once the entry is gone */
    private val storedSource: Flow<Source> = when (entryId) {
        null -> tabWithFavoriteTranspose(tabId)
        else -> flow {
            var entryTranspose: Int? = null
            emitAll(
                playlists.observeEntry(entryId).transformLatest { pt ->
                    if (pt != null) {
                        shownTabId.value = pt.tab.tabId
                        entryTranspose = pt.entry.transpose
                        emit(Source(pt.tab, pt.entry.transpose, pt.entry))
                    } else {
                        // The entry is gone (or its tab isn't stored yet): show its tab by ID, without
                        // playlist navigation, in the key it's shown in rather than its key in Favorites
                        entryTranspose?.let { saved -> screen.update { it.copy(localTranspose = it.localTranspose ?: saved) } }
                        emitAll(shownTabId.flatMapLatest(::tabWithFavoriteTranspose))
                    }
                },
            )
        }
    }

    /** The moderators' stored answer about the tab, or null */
    private val storedResponse: StateFlow<ReviewResponse?> = shownTabId
        .flatMapLatest { id -> if (id == null) flowOf(null) else reviews.observe(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What's stored about the tab, or the user's fix to it, while a person still has to decide, or null */
    private val escalated: Flow<ReviewResponse?> = shownTabId.flatMapLatest { id -> if (id == null) flowOf(null) else reviews.observeEscalated(id) }

    /** A fix to show the tab with */
    private data class OwnFix(val fix: SuggestedFix, val status: OwnFixStatus)

    /** The signed-in user's fix to the tab that's waiting for review, or else the one that was declined, or null */
    private val ownFix: Flow<OwnFix?> = combine(
        combine(shownTabId, account.signedInUid, ::Pair).flatMapLatest { (id, uid) ->
            if (id == null || uid == null) flowOf(null) else tabs.observeSuggestedFix(id, uid)
        },
        storedResponse,
    ) { pending, response ->
        val declined = response?.takeUnless { it.isApproved }?.fix
        when {
            pending != null -> OwnFix(pending, OwnFixStatus.Pending)
            declined != null -> OwnFix(SuggestedFix(declined.copy(tab_id = response.tabId), response.accountUid), OwnFixStatus.Declined)
            else -> null
        }
    }

    /** The tab shown: the stored one, with the user's own fix to it if there is one, or the phone's copy while the stored one has no content */
    private val source: StateFlow<Source?> = combine(storedSource, copyFromPhone, ownFix) { stored, copy, own ->
        val tab = stored.tab
        when {
            copy != null && tab?.content.isNullOrEmpty() -> Source(copy, null, null)
            // a playlist entry's tab can change just before the fix does
            tab != null && tab.content.isNotEmpty() && own?.fix?.tabId == tab.tabId -> stored.copy(tab = own.fix.applyTo(tab), ownFix = own.status)
            else -> stored
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Null once the entry is gone, or if it wasn't opened from one; before anything is shown, the one
     * it was opened with
     */
    private fun currentEntryId(): Int? {
        val shown = source.value
        return if (shown?.tab == null) entryId else shown.entry?.entryId
    }

    /** Whether the shown tab is in Favorites: the tab's, rather than its entry's, so the heart still works once the entry is gone */
    private val isFavorite: StateFlow<Boolean> = shownTabId
        .flatMapLatest { id -> if (id == null) flowOf(false) else playlists.observeIsFavorite(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The transposition shown now, in half steps */
    private fun currentTranspose(): Int = shownTranspose(screen.value.localTranspose, source.value?.savedTranspose)

    /** Makes the transposition writes run one at a time, so the last one saves the latest value */
    private val transposeWrites = Mutex()

    /** The tab's content as shown (transposed, chords simplified) */
    private data class TransposedContent(
        /** As text */
        val text: String,
        /** Parsed */
        val content: TabContent,
        /** How its chord names are written */
        val notation: ChordNotation,
        /** Half steps it's transposed by */
        val transpose: Int,
        /** Whether its chords were simplified */
        val simplified: Boolean,
        /** [TabUiState.keys] */
        val keys: KeyChoices?,
        /** [TabUiState.keyCalculator] */
        val keyCalculator: KeyCalculator?,
    )

    /** What the content shown is worked out from */
    private data class ContentOptions(
        /** The tab's content as stored */
        val content: String,
        /** The key the tab says it's in, or blank */
        val key: String,
        /** The tab's capo fret */
        val capo: Int,
        /** Half steps to transpose by */
        val transpose: Int,
        /** Whether chords are written with flats rather than sharps */
        val useFlats: Boolean,
        /** How far chords are simplified, or null for every chord as written */
        val simplify: ChordProfile?,
        /** How chord names are written */
        val notation: ChordNotation,
    )

    /** How a phone simplifies chords on this TV, or null */
    private val phoneSimplify: Flow<PhoneSimplify?> = screen.map { it.phoneSimplify }.distinctUntilChanged()

    /** How far chords are simplified, or null for every chord as written */
    private val simplifyProfile: Flow<ChordProfile?> = combine(settings.settings, account.isPlus, phoneSimplify) { settings, isPlus, phone ->
        if (phone != null) phone.profile else settings.chordProfile(isPlus)
    }.distinctUntilChanged()

    /** The tab's content as shown, or null until it's worked out */
    private val transposed: StateFlow<TransposedContent?> = combine(
        source,
        screen.map { it.localTranspose }.distinctUntilChanged(),
        settings.observe { it.useFlats },
        simplifyProfile,
        settings.observe { it.chordNotation },
    ) { source, localTranspose, useFlats, simplify, notation ->
        ContentOptions(
            source?.tab?.content.orEmpty(), source?.tab?.tonalityName.orEmpty(), source?.tab?.capo ?: 0,
            shownTranspose(localTranspose, source?.savedTranspose), useFlats, simplify, notation,
        )
    }.distinctUntilChanged().mapLatest { (content, key, capo, transpose, useFlats, simplify, notation) ->
        // mapLatest, so quick taps on transpose drop the work for values they've already passed
        // transposing first, so a simplified chord is spelled like the transposed one
        val transposedText = TabContent.transpose(content, transpose, useFlats)
        val simplified = simplify?.let { TabContent.simplify(transposedText, it) }
        val text = simplified?.text ?: transposedText
        val keys = KeyChoices.of(content, key, capo, transpose, useFlats, simplify)
        // the chords as written, since simplified ones say less about the key
        val keyCalculator = KeyCalculator.of(content, key, capo, transpose, useFlats)
        TransposedContent(text, TabContent(text, notation, simplified?.originals.orEmpty()), notation, transpose, simplify != null, keys, keyCalculator)
    }.flowOn(ioDispatcher).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The tab's content as the user's view mode shows it */
    private data class ShownContent(
        /** The whole content */
        val whole: TransposedContent,
        /** [TabUiState.viewMode] */
        val viewMode: TabViewMode,
        /** [TabUiState.availableViewModes] */
        val availableViewModes: Set<TabViewMode>,
        /** The content's blocks in [viewMode] */
        val blocks: List<TabContentBlock>,
        /** [TabViewMode.heightRatio] of [blocks] */
        val heightRatio: Float,
    )

    /** The tab's content in the user's view mode, or null until it's worked out */
    private val shownContent: StateFlow<ShownContent?> = combine(transposed, settings.observe { it.tabViewMode }, settings.observe { it.compactSpacing }) { whole, chosen, compactSpacing ->
        if (whole == null) return@combine null
        val blocks = whole.content.contentBlocks
        val available = TabViewMode.availableFor(blocks)
        val viewMode = chosen.takeIf { it in available } ?: TabViewMode.Default
        val shown = viewMode.blocks(blocks, whole.notation)
        ShownContent(whole, viewMode, available, shown, TabViewMode.heightRatio(shown, blocks, compactSpacing))
    }.flowOn(ioDispatcher).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The instrument chords are shown for, with the tuning chosen for it (null for piano) */
    private data class InstrumentChoice(val instrument: Instrument, val tuning: ChordTuning?)

    /** The user's instrument, never the tab's: a tab's instrument only labels it */
    private val instrument: Flow<InstrumentChoice> = combine(
        settings.settings,
        account.isPlus,
        screen.map { it.instrumentChosenHere }.distinctUntilChanged(),
    ) { settings, isPlus, chosenHere ->
        val preferred = chosenHere ?: settings.instrument
        val instrument = if (preferred.isPlus && !isPlus) Instrument.Guitar else preferred
        InstrumentChoice(instrument, settings.chordTuning(instrument, isPlus))
    }.distinctUntilChanged()

    /** The tuning chords are shown in, or null for piano */
    private val tuning: Flow<ChordTuning?> = instrument.map { it.tuning }.distinctUntilChanged()

    /** The pinned chord diagrams: shapes for a stringed instrument, voicings for piano */
    private data class PinnedChords(val variations: List<ChordVariation> = emptyList(), val pianoVoicings: List<PianoChordVoicing> = emptyList())

    /**
     * The chords the pinned diagrams are for: while the phone controls a TV, the ones the TV shows, which may be
     * in another key, or simplified or spelled differently, or be another tab's
     */
    private val shownChords: Flow<List<String>> = combine(
        transposed.map { it?.content?.chords?.toList().orEmpty() },
        cast?.tvState ?: flowOf(null),
    ) { own, tv -> tv?.chords ?: own }.distinctUntilChanged()

    /** The pinned chord diagrams for the chords shown, downloading shapes that aren't stored */
    private val pinnedChords: Flow<PinnedChords> = combine(
        shownChords,
        tuning,
    ) { chords, tuning -> chords to tuning }.flatMapLatest { (chords, tuning) ->
        if (tuning == null) {
            flowOf(PinnedChords(pianoVoicings = chords.mapNotNull { PianoChord.voicings(it)?.firstOrNull() }))
        } else {
            downloadChords(chords, tuning)
            tabs.observeFirstChordVariations(chords, tuning).map { PinnedChords(variations = it) }
        }
    }.flowOn(ioDispatcher) // working out every chord's piano voicing is too slow for the main thread

    /** The chord sheet, or null if it's closed */
    private val chordDetails: Flow<ChordDetailsUiState?> = combine(
        screen.map { it.tappedChord }.distinctUntilChanged(),
        simplifyProfile,
        tuning,
    ) { tapped, simplify, tuning -> tapped?.shown(simplify) to tuning }.distinctUntilChanged().flatMapLatest { (shown, tuning) ->
        val chord = shown?.chord
        when {
            chord == null -> flowOf(null)
            tuning == null -> flowOf(ChordDetailsUiState(chord, pianoVoicings = PianoChord.voicings(chord).orEmpty(), loadingState = LoadingState.Success))
            else -> fretted(chord, tuning)
        }.map { it?.copy(simplified = shown?.simplified) }
    }.flowOn(ioDispatcher)

    /** The chord the chord sheet shows, and what it can switch between if the tab has another one there */
    private data class ShownChord(val chord: String, val simplified: SimplifiedChordUiState?)

    /** What the chord sheet shows for this chord with chords simplified to [profile], which can change while it's open */
    private fun TappedChord.shown(profile: ChordProfile?): ShownChord {
        if (original == null) return ShownChord(chord, null)
        val simpler = if (profile == null) original else ChordSimplifier.simplify(original, profile)
        if (simpler == original) return ShownChord(original, null)
        return ShownChord(if (showOriginal) original else simpler, SimplifiedChordUiState(simpler, original, showOriginal))
    }

    /** The chord sheet for [chord] in [tuning]: loading, then its shapes, or a simpler chord's if there are none for it */
    private fun fretted(chord: String, tuning: ChordTuning): Flow<ChordDetailsUiState> = flow {
        val loading = ChordDetailsUiState(chord)
        emit(loading)
        val loaded = loading.copy(loadingState = LoadingState.Success)
        when (val shapes = fetchChords(listOf(chord), tuning)[chord]) {
            is TabRepository.ChordShapes.Found ->
                emitAll(tabs.observeChordVariations(shapes.name, tuning).map { loaded.copy(variations = it) })
            is TabRepository.ChordShapes.Missing -> {
                val missing = loaded.copy(simplerChord = shapes.simplerName, missingReported = ErrorReports.isReporting)
                if (shapes.simplerName == null) emit(missing)
                else emitAll(tabs.observeChordVariations(shapes.simplerName, tuning).map { missing.copy(variations = it) })
            }
            TabRepository.ChordShapes.Failed, null -> {
                // the tab's other chord lookups may still get them, e.g. once it's online again
                val failed = loading.copy(loadingState = LoadingState.Error(Message.ChordLoadFailed, chord))
                emitAll(tabs.observeChordVariations(ChordLookup.lookupName(chord), tuning).map { if (it.isEmpty()) failed else loaded.copy(variations = it) })
            }
        }
    }

    /** How chords are shown: everything about them but the chords themselves */
    private val chordSettings: Flow<TabChordsUiState> = combine(
        settings.settings,
        instrument,
        account.isPlus,
        phoneSimplify,
    ) { settings, choice, isPlus, phoneSimplify ->
        TabChordsUiState(
            instrument = choice.instrument,
            tuning = choice.tuning,
            isPlus = isPlus,
            proAvailable = account.proAvailable,
            useFlats = settings.useFlats,
            chordNotation = settings.chordNotation,
            pinnedInPortrait = settings.pinChords,
            pinnedInLandscape = settings.pinChordsInLandscape,
            pinnedColumns = settings.pinnedChordColumns,
            pinnedRows = settings.pinnedChordRows,
            simplify = simplifyUiState(settings, isPlus, phoneSimplify),
        )
    }

    /** What the screen shows about chords, with the chord sheet if it's open */
    private data class ChordsPart(val chords: TabChordsUiState, val details: ChordDetailsUiState?)

    /** How chords are shown with the pinned diagrams, and the chord sheet */
    private val chordsPart: Flow<ChordsPart> = combine(chordSettings, pinnedChords, chordDetails) { chords, pinned, details ->
        ChordsPart(chords.copy(pinnedVariations = pinned.variations, pinnedPianoChords = pinned.pianoVoicings), details)
    }

    /**
     * Custom changes saved before the slider followed them (or by an older version) are shown at the
     * level they amount to.
     */
    private fun simplifyUiState(settings: Settings, isPlus: Boolean, phone: PhoneSimplify?): SimplifyChordsUiState {
        val (level, customization) = if (phone != null) {
            phone.level to phone.customization
        } else if (settings.chordSimplifyCustom && isPlus) {
            settings.chordCustomization.normalize(settings.chordSimplifyLevel)
        } else {
            settings.chordSimplifyLevel to settings.chordCustomization
        }
        return SimplifyChordsUiState(
            level = level,
            customize = if (phone != null) phone.customization != ChordCustomization() else settings.chordSimplifyCustom,
            customization = customization,
            isPlus = isPlus,
            proAvailable = account.proAvailable,
            notation = settings.chordNotation,
            fromPhone = phone != null,
        )
    }

    /** The playlist an entry is in, and its neighbours there */
    private data class PlaylistLinks(val playlistId: Int, val nextEntryId: Int?, val previousEntryId: Int?)

    /** The user playlist the tab was opened from, or null */
    private val playlist: Flow<TabPlaylistUiState?> = source
        .map { it?.entry?.let { entry -> PlaylistLinks(entry.playlistId, entry.nextEntryId, entry.prevEntryId) } }
        .distinctUntilChanged()
        .flatMapLatest { links ->
            // Favorites and Popular aren't user playlists, so their entries have no playlist navigation
            if (links == null || !Playlist.isUserPlaylist(links.playlistId)) {
                flowOf(null)
            } else {
                playlists.observePlaylist(links.playlistId).map { p -> TabPlaylistUiState(p?.title.orEmpty(), links.nextEntryId, links.previousEntryId) }
            }
        }

    /** What decides which versions the version picker lists for a tab */
    private data class VersionsKey(val songId: String, val kind: NewTabKind, val tabId: String)

    /** What the version picker lists, with [TabUiState.versionMarks] */
    private data class Versions(val groups: List<VersionGroup> = emptyList(), val marks: Map<String, VersionMarks> = emptyMap())

    /** The user's drafts for the song, as [TabUiState.drafts] */
    private val songDrafts: Flow<List<DraftSummary>> = source.map { it?.tab?.songId }.distinctUntilChanged().flatMapLatest { songId ->
        if (songId.isNullOrBlank() || !account.accountsAvailable) flowOf(emptyList()) else tabs.observeDraftsOfSong(songId)
    }

    /** Everyone's private and taken-down versions of the song while admin mode is on, so turning it on adds them to an open tab's picker */
    private val hiddenVersions: Flow<List<Tab>> = combine(source.map { it?.tab?.songId }, account.isAdmin, ::Pair)
        .distinctUntilChanged()
        .flatMapLatest { (songId, isAdmin) ->
            if (!isAdmin || songId.isNullOrBlank()) flowOf(emptyList()) else flow { emit(fetchHiddenVersions(songId)) }.onStart { emit(emptyList()) }
        }
        .flowOn(ioDispatcher)
        // kept while the screen is hidden, since every fetch is billed reads
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** None if it failed: the version picker just lists fewer versions */
    private suspend fun fetchHiddenVersions(songId: String): List<Tab> = try {
        tabs.hiddenVersions(songId)
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't fetch the private and taken-down versions of song $songId", ex)
        emptyList()
    }

    /**
     * The song's versions, with only the pending, private and taken-down tabs that are this one, the user's own, saved in a
     * playlist or [hiddenVersions]
     */
    private val songVersions: Flow<Versions> = combine(
        source.map { it?.tab?.let { tab -> VersionsKey(tab.songId, tab.versionKind, tab.tabId) } }.distinctUntilChanged(),
        account.signedInUid,
    ) { key, uid -> key to uid }
        .flatMapLatest { (key, uid) ->
            if (key == null) {
                flowOf(Versions())
            } else {
                tabs.observeVersions(key.songId, includeTabId = key.tabId, viewerUid = uid)
                    .combine(playlists.observeSavedTabsOfSong(key.songId), ::Pair)
                    .combine(hiddenVersions) { (versions, saved), hidden -> (versions + hidden).distinctBy { it.tabId } to saved }
                    .combine(reviews.unreadTabIds) { (versions, saved), unread ->
                        val groups = versionGroups(versions, currentId = key.tabId, currentKind = key.kind)
                        Versions(groups, versionMarks(groups.flatMap { it.versions }, saved, uid, unread))
                    }
            }
        }

    /** The marks of those of [versions] that the user with [uid] wrote, has [saved] or has an [unread] answer about */
    private fun versionMarks(versions: List<Tab>, saved: List<SavedTab>, uid: String?, unread: Set<String>): Map<String, VersionMarks> {
        val playlistsByTab = saved.groupBy({ it.tabId }, { it.playlistId })
        return versions.associate { version ->
            val savedIn = playlistsByTab[version.tabId].orEmpty()
            version.tabId to VersionMarks(
                isOwn = version.isWrittenBy(uid),
                isFavorite = Playlist.FAVORITES_PLAYLIST_ID in savedIn,
                inPlaylist = savedIn.any { Playlist.isUserPlaylist(it) },
                hasNewResponse = version.tabId in unread,
            )
        }.filterValues { it != VersionMarks() }
    }

    /** What the screen shows about the tab shown, with the transposition saved for it */
    private data class TabPart(val state: TabUiState, val savedTranspose: Int?)

    /** What the screen shows about the tab shown */
    private val tabPart: Flow<TabPart> = combine(source, shownContent, isFavorite, combine(songVersions, songDrafts, ::Pair), playlist) { source, shown, isFavorite, (versions, drafts), playlist ->
        val content = shown?.whole?.content
        TabPart(
            TabUiState(
                tab = source?.tab,
                content = shown?.blocks.orEmpty(),
                viewMode = shown?.viewMode ?: TabViewMode.Default,
                availableViewModes = shown?.availableViewModes ?: setOf(TabViewMode.Default),
                autoscroll = AutoscrollUiState(heightRatio = shown?.heightRatio ?: 1f),
                // until the content is stored, assume there are chords so the transpose controls don't flicker
                hasChords = content == null || content.contentBlocks.isEmpty() || content.chords.isNotEmpty(),
                chordNames = content?.chords?.toList().orEmpty(),
                keys = shown?.whole?.keys,
                keyCalculator = shown?.whole?.keyCalculator,
                isFavorite = isFavorite,
                versionGroups = versions.groups,
                versionMarks = versions.marks,
                drafts = drafts,
                playlist = playlist,
                ownFix = source?.ownFix,
            ),
            source?.savedTranspose,
        )
    }

    /** What the screen shows that isn't about this tab: the user's settings, account and playlists */
    private data class UserPart(
        /** The font tabs are shown in */
        val fontStyle: FontStyle,
        /** [TabUiState.songColumns] */
        val songColumns: SongColumns,
        /** [TabUiState.compactSpacing] */
        val compactSpacing: Boolean,
        /** [TabUiState.fitSongOnPage] */
        val fitSongOnPage: Boolean,
        /** The autoscroll button's opacity, from 0 to 1 (the default without Pro) */
        val autoscrollButtonOpacity: Float,
        /** [TabUiState.immersiveMode] */
        val immersiveMode: ImmersiveMode,
        /** Whether the volume keys change the autoscroll speed while it runs */
        val volumeKeysSetSpeed: Boolean,
        /** What a page turner press does ([PageTurnerMode.Off] without Pro) */
        val pageTurnerMode: PageTurnerMode,
        /** Whether only the lack of Pro keeps a page turner press from doing anything */
        val pageTurnerNeedsPro: Boolean,
        /** The signed-in user's ID, or null */
        val signedInUid: String?,
        /** The signed-in account's email address, or null */
        val email: String?,
        /** Whether the signed-in account is an admin with admin mode on */
        val isAdmin: Boolean,
        /** Whether the signed-in account is an admin, with admin mode on or off */
        val hasAdminRole: Boolean,
        /** The user's own playlists, with which of them have the tab */
        val playlistChecklist: PlaylistChecklistUiState,
        /** The user's tags, with which of them the tab has */
        val tagChecklist: TagChecklistUiState,
    )

    /** What the screen shows that isn't about this tab */
    private val userPart: Flow<UserPart> = combine(
        settings.settings,
        account.isPlus,
        combine(account.signedInUid, account.isAdmin, account.hasAdminRole, ::Triple),
        combine(
            playlists.observePlaylists(),
            shownTabId.flatMapLatest { id -> if (id == null) flowOf(emptySet()) else playlists.observeUserPlaylistIdsOfTab(id) },
            songTags.tags,
            shownTabId.flatMapLatest { id -> if (id == null) flowOf(emptySet()) else songTags.observeTagIdsOfTab(id) },
        ) { all, withTab, tags, tagIds -> PlaylistChecklistUiState(all.lastChangedFirst(), withAll = withTab) to TagChecklistUiState(tags, withAll = tagIds) },
        account.currentUser,
    ) { settings, isPlus, (uid, isAdmin, hasAdminRole), (checklist, tagChecklist), user ->
        UserPart(
            fontStyle = settings.fontStyle,
            songColumns = settings.songColumns,
            compactSpacing = settings.compactSpacing,
            fitSongOnPage = settings.fitSongOnPage,
            autoscrollButtonOpacity = settings.autoscrollButtonOpacity(isPlus),
            immersiveMode = settings.immersiveMode(isPlus),
            volumeKeysSetSpeed = settings.volumeKeysSetSpeed,
            pageTurnerMode = if (isPlus) settings.pageTurnerMode else PageTurnerMode.Off,
            pageTurnerNeedsPro = !isPlus && account.proAvailable && settings.pageTurnerMode != PageTurnerMode.Off,
            signedInUid = uid,
            email = user?.email,
            isAdmin = isAdmin,
            hasAdminRole = hasAdminRole,
            playlistChecklist = checklist,
            tagChecklist = tagChecklist,
        )
    }.distinctUntilChanged()

    /** The chords in this tab, as transposed, in playing order */
    private val chordSequence: StateFlow<ChordSequence> = transposed
        .map { it?.content?.contentBlocks.orEmpty() }
        .distinctUntilChanged()
        .mapLatest { ChordSequence.from(it) }
        .flowOn(ioDispatcher) // parses every chord in the tab
        .stateIn(viewModelScope, SharingStarted.Eagerly, ChordSequence.EMPTY)

    /** Whether chord following can be offered: signed in, the screen can listen, the tab has [MIN_CHORDS_TO_FOLLOW] chords or more and isn't shown as a chord map, which shows repeated chords once */
    // a beta for signed-in users, since only they can send the session reports (chordFollowSessions) it's being improved from
    private val canFollowChords: Flow<Boolean> = combine(
        chordSequence,
        account.signedInUid,
        shownContent.map { it?.viewMode == TabViewMode.ChordMap }.distinctUntilChanged(),
    ) { sequence, uid, isChordMap ->
        !isChordMap && audioInput != null && uid != null && sequence.events.size >= MIN_CHORDS_TO_FOLLOW
    }.distinctUntilChanged()

    /** The autoscroll mode in effect: chord following only when it's chosen, possible and the microphone hasn't failed */
    private val autoscrollMode: StateFlow<AutoscrollMode> = combine(
        settings.observe { it.autoscrollMode },
        canFollowChords,
        screen.map { it.microphoneUnavailable }.distinctUntilChanged(),
    ) { mode, canFollow, unavailable ->
        if (mode == AutoscrollMode.FollowChords && canFollow && !unavailable) AutoscrollMode.FollowChords else AutoscrollMode.Timed
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AutoscrollMode.Timed)

    /** The chords to follow, whether there are enough of them to, and the autoscroll mode in effect */
    private data class FollowPart(val sequence: ChordSequence, val canFollow: Boolean, val mode: AutoscrollMode)

    /** The chords to follow, whether they can be, and the autoscroll mode in effect */
    private val followPart: Flow<FollowPart> = combine(chordSequence, canFollowChords, autoscrollMode, ::FollowPart)

    /** Follows the chords while listening, or null */
    @Volatile private var listener: ChordFollowListener? = null

    /** The last chord on the screen while following, from [onFollowVisibleRangeChanged], or null if unknown */
    private var lastVisibleFollowIndex: Int? = null
    /** Listening to the microphone, or null when not listening */
    private var listenJob: Job? = null
    /** Summarizes how following goes while listening, for a session report, or null when not following */
    @Volatile private var sessionRecorder: ChordFollowSessionRecorder? = null

    /** Records the frames heard while following, for a [com.gbros.tabslite.audio.ChordFollowRecording]; null if this session isn't recorded */
    @Volatile private var frameRecorder: ChordFollowFrameRecorder? = null
    /** The index in the chord sequence of the chord the player was last at */
    @Volatile private var followIndex = 0
    /** When listening started, for usage metrics, or null when not listening */
    private var followStarted: TimeMark? = null
    /** How many times the followed chord changed while listening, for usage metrics */
    @Volatile private var chordsFollowed = 0
    /** Whether chord following found a key offset while listening, for usage metrics */
    @Volatile private var keyOffsetFound = false
    /** When listening, the times (since [followStarted]) the user put the position right by hand, for offering to calibrate */
    private val corrections = ArrayDeque<Long>()

    /** What's heard while calibrating, or null when not calibrating */
    private var calibrationRecording: ChordCalibrationRecording? = null
    /** The key offset the last calibration on this screen found, and the chords it was found for (it's only right for those) */
    private var calibratedKey: Pair<ChordSequence, Int>? = null

    /** What the screen shows, but for casting */
    private val baseState: StateFlow<TabUiState> = combine(tabPart, chordsPart, userPart, followPart, screen) { tabPart, chordsPart, user, follow, screen ->
        val followState = screen.followState.takeIf { screen.listening }
        val signedIn = user.signedInUid != null
        val tab = tabPart.state.tab
        tabPart.state.copy(
            // content means the tab loaded, even if a reload is in progress or failed
            loadingState = when {
                tabPart.state.content.isNotEmpty() -> LoadingState.Success
                // leaving it reached the server late, with nothing else to say why its content went
                screen.loadingState == LoadingState.Success && tab?.isPrivate == true && tab.content.isBlank() && user.signedInUid !in tab.readers ->
                    LoadingState.Error(Message.TabAccessLost)
                else -> screen.loadingState
            },
            isReloading = screen.reloading,
            transpose = shownTranspose(screen.localTranspose, tabPart.savedTranspose),
            isFavorite = screen.localFavorite ?: tabPart.state.isFavorite,
            myRating = screen.myRating,
            canRate = signedIn && tab.isRated,
            myNote = screen.myNote,
            noteState = screen.noteState,
            canEditNote = signedIn,
            accountEmail = user.email,
            accountsAvailable = account.accountsAvailable,
            isOwnTab = tab?.isWrittenBy(user.signedInUid) == true,
            canEditOwn = tab?.isEditableBy(user.signedInUid) == true,
            isAdmin = user.isAdmin,
            isSeenAsAdmin = user.hasAdminRole && tab?.isPrivate == true && user.signedInUid !in tab.readers,
            fixLimit = tab?.let { FixLimit.of(it, user.signedInUid, user.isAdmin) },
            isChangingStatus = screen.changingStatus,
            isTabDeleted = screen.deleted,
            fontSizeSp = screen.shownFontSizeSp,
            fitSongOnPage = user.fitSongOnPage,
            songTooLongToFit = user.fitSongOnPage && screen.tooLongToFit,
            fontStyle = user.fontStyle,
            songColumns = user.songColumns,
            compactSpacing = user.compactSpacing,
            immersiveMode = user.immersiveMode,
            pageTurnerMode = user.pageTurnerMode,
            pageTurnerNeedsPro = user.pageTurnerNeedsPro,
            autoscroll = screen.autoscroll.copy(
                heightRatio = tabPart.state.autoscroll.heightRatio,
                mode = follow.mode,
                canFollowChords = follow.canFollow,
                followStatus = followState?.status,
                buttonOpacity = user.autoscrollButtonOpacity,
                volumeKeysSetSpeed = user.volumeKeysSetSpeed,
            ),
            chords = chordsPart.chords,
            chordDetails = chordsPart.details,
            playlistChecklist = user.playlistChecklist,
            tagChecklist = user.tagChecklist,
            chordSequence = follow.sequence,
            currentChord = (screen.calibration?.eventIndex ?: followState?.eventIndex)?.let { follow.sequence.events.getOrNull(it) },
            calibration = screen.calibration,
            userMessage = screen.userMessage,
            askForReview = screen.askForReview,
            openPlaylistEntry = screen.openPlaylistEntry,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TabUiState(fontSizeSp = defaultFontSize, accountsAvailable = account.accountsAvailable))

    /** Why the TV doesn't show this tab, once waiting for it has been given up */
    private val castProblem = MutableStateFlow<Message?>(null)

    /** The TV this phone controls while connecting or connected, or null */
    private val castPart: Flow<TabRemoteUiState?> = if (cast == null) {
        flowOf(null)
    } else {
        combine(cast.uiState, cast.tvState, castProblem) { ui, tv, problem ->
            when (ui) {
                // the remote opens at once, rather than after the seconds the TV app takes to open
                is CastUiState.Connecting -> TabRemoteUiState(ui.tvName, connecting = true, waitingForApp = ui.waitingForApp)
                is CastUiState.Connected -> TabRemoteUiState(ui.tvName, tv, problem = problem)
                is CastUiState.Reconnecting -> TabRemoteUiState(ui.tvName, tv, reconnecting = true)
                else -> null
            }
        }
    }

    /** The moderators' answer to show: the stored one, or the approval just seen */
    private val shownResponse: Flow<ReviewResponse?> =
        combine(storedResponse, screen.map { it.seenApproval }.distinctUntilChanged()) { stored, seen -> stored ?: seen }

    /** The card for [response] on [base]'s tab. A declined tab has one even without an answer, and not once it's submitted again. */
    private fun reviewCard(base: TabUiState, response: ReviewResponse?): ReviewCardUiState? {
        val tab = base.tab ?: return null
        return when {
            base.isOwnTab && tab.status == Tab.STATUS_REJECTED ->
                ReviewCardUiState(ReviewOutcome.TabDeclined, response?.takeUnless { it.isFix || it.isApproved }?.reason.orEmpty())
            response == null -> null
            response.outcome == ReviewOutcome.TabDeclined -> null
            else -> ReviewCardUiState(response.outcome, response.reason)
        }
    }

    /** Whether the submission [escalated] is about still waits for review on [base]'s tab, rather than decided or taken back since */
    private fun isReviewSlow(base: TabUiState, escalated: ReviewResponse?): Boolean = when {
        escalated == null -> false
        escalated.isFix -> base.ownFix == OwnFixStatus.Pending
        else -> base.isOwnTab && base.tab?.status == Tab.STATUS_PENDING
    }

    /** The user can see [TabUiState.reviewCard], so it's no longer a new answer */
    fun onReviewCardShown() {
        val response = storedResponse.value ?: return
        if (response.isApproved) screen.update { it.copy(seenApproval = response) }
        reviews.onSeen(response)
    }

    /** Closes the card about an approval */
    fun onDismissReviewCard() {
        screen.update { it.copy(seenApproval = null) }
    }

    /** Throws away the user's declined fix to this tab */
    fun onDiscardDeclinedFix() {
        storedResponse.value?.takeIf { it.isFix && !it.isApproved }?.let { reviews.discardFix(it.tabId) }
    }

    /** What the tab screen shows */
    val state: StateFlow<TabUiState> = combine(baseState, castPart, copyFromPhone, shownResponse, escalated) { base, remote, copy, response, escalated ->
        base.copy(
            reviewCard = reviewCard(base, response),
            isReviewSlow = isReviewSlow(base, escalated),
            isCopyFromPhone = copy != null && base.tab == copy,
            cast = TabCastUiState(available = cast?.available == true && base.chords.isPlus, remote = remote),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TabUiState(fontSizeSp = defaultFontSize, accountsAvailable = account.accountsAvailable))

    /** Null on a TV for a tab a phone opened, which is in the phone's history */
    private val playRecorder = if (openedFrom == UsageMetrics.TabSource.REMOTE) null else playHistory.newRecorder(viewModelScope)

    /** The tab's ID, or null until it's resolved from the playlist entry */
    private val resolvedTabId: String? get() = shownTabId.value

    /** The tab's ID, resolved from the playlist entry if it was opened from one; null if it can't be */
    private suspend fun resolveTabId(): String? {
        shownTabId.value?.let { return it }
        return entryId?.let { playlists.entryTabId(it) }?.also { id -> shownTabId.compareAndSet(null, id) }
    }

    /** How a load ended: what the screen shows, and what usage metrics record */
    private data class LoadResult(val loadingState: LoadingState, val outcome: UsageMetrics.Outcome)

    /** [showResult]: show that the tab is loading over its content, and how it went */
    private fun load(forceReload: Boolean = false, showResult: Boolean = false) {
        screen.update { it.copy(loadingState = LoadingState.Loading, reloading = showResult) }
        viewModelScope.launch(ioDispatcher) {
            val started = TimeSource.Monotonic.markNow()
            val result = try {
                fetch(forceReload)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                loadFailure(ex)
            }
            if (result.outcome == UsageMetrics.Outcome.SUCCESS) resolvedTabId?.let { playRecorder?.onLoaded(it) }
            val opened = openContext
            UsageMetrics.tabLoaded(result.outcome, started.elapsedNow().toDouble(DurationUnit.MILLISECONDS), opened)
            // the screen that added it to a playlist already counted this open, and its view
            if (opened != null && !openReported && opened.source != UsageMetrics.TabSource.ADDED_TO_PLAYLIST) {
                openReported = true
                UsageMetrics.tabOpened(opened, result.outcome, openedTabType)
                if (result.outcome == UsageMetrics.Outcome.SUCCESS) openedSongId?.let { tabs.recordView(it) }
            }
            // a reload that failed changes nothing, so it doesn't reset the user's view either
            val reset = if (showResult && result.loadingState == LoadingState.Success) resetView() else null
            val message = if (showResult) reloadMessage(result.loadingState, reset) else null
            screen.update { it.copy(loadingState = result.loadingState, reloading = false, userMessage = message ?: it.userMessage, reloadReset = reset) }
        }
    }

    /** The message saying how a reload the user asked for went, and what it [reset] (offering to undo it) */
    private fun reloadMessage(result: LoadingState, reset: ReloadReset?): UserMessage = when {
        result is LoadingState.Error -> UserMessage(result.message, listOf(result.errorDetails), isError = true)
        reset != null -> UserMessage(reset.message, action = UserMessage.Action.UndoReloadReset)
        else -> UserMessage(Message.TabReloaded)
    }

    /** Puts the zoom, autoscroll speed and transposition back to their defaults, and returns what they were; null if all were already */
    private fun resetView(): ReloadReset? {
        val shown = screen.value
        val transpose = currentTranspose()
        val reset = ReloadReset(
            fontSizeSp = shown.fontSizeSp.takeIf { it != defaultFontSize },
            sliderPosition = shown.autoscroll.sliderPosition.takeIf { it != DEFAULT_AUTOSCROLL_SLIDER_POSITION },
            transpose = transpose.takeIf { it != 0 },
        )
        if (reset.fontSizeSp == null && reset.sliderPosition == null && reset.transpose == null) return null
        setView(
            fontSizeSp = reset.fontSizeSp?.let { defaultFontSize },
            sliderPosition = reset.sliderPosition?.let { DEFAULT_AUTOSCROLL_SLIDER_POSITION },
            transpose = reset.transpose?.let { 0 },
        )
        return reset
    }

    /** Shows and saves for the tab whichever of these aren't null */
    private fun setView(fontSizeSp: Float?, sliderPosition: Float?, transpose: Int?) {
        // so the values saved for the tab, which may still be loading, aren't restored over these
        if (fontSizeSp != null) userAdjustedZoom = true
        if (sliderPosition != null) userAdjustedAutoscroll = true
        screen.update {
            it.copy(
                fontSizeSp = fontSizeSp ?: it.fontSizeSp,
                autoscroll = sliderPosition?.let { position -> it.autoscroll.copy(sliderPosition = position) } ?: it.autoscroll,
            )
        }
        if (transpose != null) transposeTo(transpose)
        if (fontSizeSp == null && sliderPosition == null) return
        viewModelScope.launch(ioDispatcher) {
            val id = resolveTabId() ?: return@launch
            fontSizeSp?.let { tabs.saveFontSize(id, it) }
            sliderPosition?.let { tabs.saveAutoscrollPosition(id, it) }
        }
    }

    /** Puts back what the last reload changed */
    private fun undoReloadReset() {
        val reset = screen.value.reloadReset ?: return
        screen.update { it.copy(reloadReset = null) }
        setView(reset.fontSizeSp, reset.sliderPosition, reset.transpose)
    }

    /** Makes sure the tab is stored with its content, downloading it if it's missing or if [forceReload] */
    private suspend fun fetch(forceReload: Boolean): LoadResult {
        val id = resolveTabId()
        if (id == null) {
            ErrorReports.problem(TAG, "Couldn't get the tab for $logName", "tab.load.no_id")
            val error = if (entryId != null) LoadingState.Error(Message.TabLoadFromPlaylistUnexpectedError) else LoadingState.Error(Message.TabLoadUnexpectedError, "tabId and entryId both null")
            return LoadResult(error, UsageMetrics.Outcome.ERROR)
        }
        if (openContext == null) openContext = loadOpenContext(id)
        val tab = tabs.load(id, forceDownload = forceReload, viewerUid = account.signedInUid.value)
        openedTabType = tab.tabType?.serverName ?: tab.type
        openedSongId = tab.songId
        refreshVersions(tab, force = forceReload)
        return LoadResult(LoadingState.Success, UsageMetrics.Outcome.SUCCESS)
    }

    /** What to show and record when loading the tab failed with [ex], reporting it if it's unexpected */
    private fun loadFailure(ex: Exception): LoadResult = when (ex) {
        is TabRepository.AccessLostException -> {
            AppLog.i(TAG, "Private $logName isn't shared with the user any more")
            LoadResult(LoadingState.Error(Message.TabAccessLost), UsageMetrics.Outcome.UNAVAILABLE)
        }
        is TabsBackend.NoInternetException -> {
            AppLog.i(TAG, "No internet while fetching $logName", ex)
            LoadResult(LoadingState.Error(Message.TabLoadNoInternet), UsageMetrics.Outcome.OFFLINE)
        }
        is TabsBackend.UnavailableForLegalReasonsException -> {
            AppLog.i(TAG, "$logName is unavailable for legal reasons")
            LoadResult(LoadingState.Error(Message.TabUnavailableForLegalReasons), UsageMetrics.Outcome.UNAVAILABLE)
        }
        is NotFoundException -> notFound(ex)
        else -> {
            ErrorReports.unexpected(TAG, "Unexpected error loading $logName: ${ex.message}", ex, "tab.load", ErrorReports.tags("tab_id" to resolvedTabId))
            LoadResult(LoadingState.Error(Message.TabLoadUnexpectedError, ex.message.toString()), UsageMetrics.Outcome.ERROR)
        }
    }

    /** What to show and record when the tab wasn't found, depending on where it came from */
    private fun notFound(ex: NotFoundException): LoadResult = when {
        resolvedTabId?.startsWith(Tab.UG_ID_PREFIX) == true -> {
            // Ultimate Guitar search still lists tabs that were taken down (usually at the copyright
            // holder's request), but their content was never stored in Firestore, so this is expected
            AppLog.i(TAG, "$logName not found; probably taken down")
            LoadResult(LoadingState.Error(Message.TabUnavailableForLegalReasons), UsageMetrics.Outcome.UNAVAILABLE)
        }
        openedFrom == UsageMetrics.TabSource.REMOTE -> {
            // a private tab this TV isn't signed in to read; the phone that opened it sends it
            AppLog.i(TAG, "$logName, opened by a phone, isn't readable on this TV")
            LoadResult(LoadingState.Error(Message.TabNotOnTv), UsageMetrics.Outcome.UNAVAILABLE)
        }
        openedWithInvite -> {
            // a private tab the user hasn't joined yet
            AppLog.i(TAG, "$logName, opened from an invite, isn't readable yet")
            LoadResult(LoadingState.Error(Message.TabJoinToOpen), UsageMetrics.Outcome.UNAVAILABLE)
        }
        else -> {
            ErrorReports.unexpected(TAG, "$logName not found", ex, "tab.load.not_found", ErrorReports.tags("tab_id" to resolvedTabId))
            val error = if (entryId != null) LoadingState.Error(Message.TabPlaylistEntryNotFound) else LoadingState.Error(Message.TabNotFound)
            LoadResult(error, UsageMetrics.Outcome.ERROR)
        }
    }

    /** What the logs call this tab */
    private val logName: String get() = "tab $resolvedTabId / playlist entry $entryId"

    /** If this fails the version picker just lists fewer versions, so it doesn't affect the tab's loading state. */
    private fun refreshVersions(tab: Tab, force: Boolean) {
        viewModelScope.launch(ioDispatcher) {
            try {
                tabs.refreshVersionsIfMissing(tab, force)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.i(TAG, "Couldn't fetch the versions of song ${tab.songId} for tab ${tab.tabId}", ex)
            }
        }
    }

    /** Fetches the song's versions of other kinds when the version menu opens, as opening a tab only makes sure of its own kind */
    fun onVersionsOpened() {
        val songId = source.value?.tab?.songId ?: return
        viewModelScope.launch(ioDispatcher) {
            try {
                tabs.refreshVersionsOnce(songId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.i(TAG, "Couldn't fetch the versions of song $songId for its version menu", ex)
            }
        }
    }

    /** Makes sure the shapes of [chords] in [tuning] are stored, in the background */
    private fun downloadChords(chords: List<String>, tuning: ChordTuning) {
        if (chords.isEmpty()) return
        viewModelScope.launch(ioDispatcher) { fetchChords(chords, tuning) }
    }

    /** Nothing in the result if it failed */
    private suspend fun fetchChords(chords: List<String>, tuning: ChordTuning): Map<String, TabRepository.ChordShapes> = try {
        tabs.downloadChords(chords, tuning, source.value?.tab?.tabId ?: resolvedTabId)
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't download chords $chords for ${tuning.instrument} in ${tuning.notes}", ex)
        emptyMap()
    }

    /** Whether the user zoomed on this screen, so the size saved for the tab isn't restored over it */
    @Volatile private var userAdjustedZoom = false
    /** Whether songs are fitted on the page, false from the moment the user zooms rather than once that's saved */
    @Volatile private var fitsSongs = false
    /** Whether the user moved the speed slider on this screen, so the speed saved for the tab isn't restored over it */
    @Volatile private var userAdjustedAutoscroll = false
    /** Whether the text size saved for the tab was restored, for usage metrics */
    @Volatile private var zoomRestored = false
    /** Whether the autoscroll speed saved for the tab was restored, for usage metrics */
    @Volatile private var autoscrollRestored = false
    /** Whether autoscroll was started on this screen, for usage metrics */
    @Volatile private var autoscrollUsed = false
    /** Whether the user rated the tab on this screen, for usage metrics */
    @Volatile private var rated = false
    /** Whether the tab was transposed on this screen, for usage metrics */
    @Volatile private var userTransposed = false

    /** Where the tab was opened from and what was known about it then, once the first load has started */
    @Volatile private var openContext: UsageMetrics.TabOpenContext? = null
    /** Whether the tab's opening has been recorded in the usage metrics */
    @Volatile private var openReported = false
    /** The loaded tab's type, for usage metrics */
    @Volatile private var openedTabType: String? = null

    /** The song of the tab once it's loaded, for its view count; null until then */
    @Volatile private var openedSongId: String? = null

    /** When this screen opened, for how long the tab was viewed */
    private val screenOpened = TimeSource.Monotonic.markNow()

    /** How long this screen has been open, in seconds */
    private fun secondsOpen(): Double = screenOpened.elapsedNow().toDouble(DurationUnit.SECONDS)

    /** Where the tab was opened from, whether it was downloaded already and which of the user's lists it's in; null if that failed */
    private suspend fun loadOpenContext(tabId: String): UsageMetrics.TabOpenContext? = try {
        val source = openedFrom ?: entryId?.let { id ->
            when (playlists.entryPlaylistId(id)) {
                Playlist.FAVORITES_PLAYLIST_ID -> UsageMetrics.TabSource.FAVORITES
                Playlist.TOP_TABS_PLAYLIST_ID -> UsageMetrics.TabSource.POPULAR
                else -> UsageMetrics.TabSource.PLAYLIST
            }
        } ?: UsageMetrics.TabSource.LINK
        val membership = playlists.membership(tabId)
        UsageMetrics.TabOpenContext(
            source = source,
            cached = tabs.isDownloaded(tabId),
            inFavorites = membership.inFavorites,
            inPlaylist = membership.inPlaylist,
        )
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't work out where tab $tabId was opened from", ex)
        null
    }

    /** The text size and autoscroll speed now, for usage metrics */
    private fun currentDisplayState(): UsageMetrics.TabDisplayState {
        val screen = screen.value
        return UsageMetrics.TabDisplayState(
            fontSizeSp = screen.shownFontSizeSp,
            defaultFontSizeSp = defaultFontSize,
            autoscrollSliderPosition = screen.autoscroll.sliderPosition,
            autoscrollDelayMs = screen.autoscroll.delayMs,
        )
    }

    /** Writes the tab as it's shown (transposed, chords simplified) to [exportFile] in [format], and says how it went */
    fun onExport(format: TabFileFormat, exportFile: String) {
        val tab = source.value?.tab
        val songName = tab?.songName.orEmpty()
        val artistName = tab?.artistName.orEmpty()
        val capo = tab?.capo ?: 0
        val content = transposed.value?.text.orEmpty()
        val notation = transposed.value?.notation ?: ChordNotation.English
        val isPdf = format == TabFileFormat.Pdf
        viewModelScope.launch(ioDispatcher) {
            val message = if (content.isBlank()) {
                AppLog.w(TAG, "Nothing to export: the tab has no content yet")
                deleteExport(exportFile)
                exportFailed(isPdf)
            } else try {
                val bytes = if (isPdf) {
                    pdfWriter.write("$songName - $artistName", content, notation)
                } else {
                    TabFile.write(format, content, songName, artistName, capo).encodeToByteArray()
                }
                documents.write(exportFile, bytes)
                UsageMetrics.exportFinished("tab", format.name.lowercase(), UsageMetrics.Outcome.SUCCESS)
                val file = UserMessage.SavedFile(exportFile, if (isPdf) format.mimeType else UserMessage.SavedFile.TEXT)
                UserMessage(if (isPdf) Message.PdfExportSuccess else Message.ExportSuccess, file = file)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Unexpected error during $format export", ex, "tab.export", ErrorReports.tags("format" to format))
                UsageMetrics.exportFinished("tab", format.name.lowercase(), UsageMetrics.Outcome.ERROR)
                deleteExport(exportFile)
                exportFailed(isPdf)
            }
            screen.update { it.copy(userMessage = message) }
        }
    }

    /** The message saying the tab wasn't exported */
    private fun exportFailed(isPdf: Boolean) = UserMessage(if (isPdf) Message.PdfExportFailed else Message.ExportFailed, isError = true)

    /** Deletes [exportFile], which the file picker made before anything was written to it, so no empty or partial file is left behind */
    private fun deleteExport(exportFile: String) {
        try {
            documents.delete(exportFile)
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't delete an incomplete export", ex)
        }
    }

    /** Sends the problem the user reported with this tab; while casting, it also says how casting stands */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) =
        viewModelScope.launchFeedback(feedback, account, ioDispatcher, message, email, screenshot, "tab_id" to (source.value?.tab?.tabId ?: tabId), *castFeedbackTags()) { screen.update { state -> state.copy(userMessage = it) } }

    /** What feedback sent from the remote says about casting; nothing while not casting */
    private fun castFeedbackTags(): Array<Pair<String, Any?>> {
        val cast = cast ?: return emptyArray()
        val castState = when (cast.uiState.value) {
            is CastUiState.Connected -> "connected"
            is CastUiState.Reconnecting -> "reconnecting"
            else -> return emptyArray()
        }
        return arrayOf(
            CastRepository.SESSION_TAG to cast.sessionId,
            "cast_state" to castState,
            "cast_tv_tab_id" to cast.tvState.value?.tabId,
            "cast_problem" to castProblem.value?.name,
        )
    }

    /** Called once the UI has shown the user message, so it isn't shown again */
    fun onUserMessageShown() {
        screen.update { it.copy(userMessage = null) }
    }

    /** Called once the UI has asked the store for its review sheet, so it isn't asked again */
    fun onReviewAsked() {
        screen.update { it.copy(askForReview = false) }
    }

    /** The screen now shows the tab as the playlist entry [TabUiState.openPlaylistEntry] */
    fun onPlaylistEntryOpened() {
        screen.update { it.copy(openPlaylistEntry = null) }
    }

    /** The user tapped the button of a message that had [UserMessage.action] */
    fun onUserMessageAction(action: UserMessage.Action) {
        when (action) {
            UserMessage.Action.CalibrateChordFollowing -> startCalibration()
            UserMessage.Action.UndoReloadReset -> undoReloadReset()
            UserMessage.Action.TurnOffVolumeKeys -> viewModelScope.launch { settings.setVolumeKeysSetSpeed(false) }
            UserMessage.Action.TurnOffPageTurner -> viewModelScope.launch { settings.setPageTurnerMode(PageTurnerMode.Off) }
            // the screen opens the account screen itself, and nothing on this screen posts the other
            UserMessage.Action.GetPro, UserMessage.Action.UndoDelete -> Unit
        }
    }

    /**
     * A TV doesn't [save] for a tab a phone opened: it doesn't know the playlist entry, so it would
     * change the tab's key in Favorites instead. The phone saves it.
     */
    private fun transpose(halfSteps: Int, save: Boolean = openedFrom != UsageMetrics.TabSource.REMOTE) {
        val tab = source.value?.tab
        if (tab == null) {
            AppLog.e(TAG, "Transpose button clicked while tab was null.")
            return
        }
        if (halfSteps != 0) userTransposed = true
        screen.update { it.copy(localTranspose = (shownTranspose(it.localTranspose, source.value?.savedTranspose) + halfSteps) % 12) }
        if (!save) return
        val entryId = source.value?.entry?.entryId
        playlists.edit {
            // the latest value, in case another tap came while this one waited
            transposeWrites.withLock { saveTranspose(entryId, tab.tabId, currentTranspose()) }
        }
    }

    /** Transposes the tab to [steps] from how it's written, here and on the TV if that shows it */
    private fun transposeTo(steps: Int) {
        if (castTvShowingThisTab() != null) castTransposeTo(steps) else transpose(steps - currentTranspose())
    }

    /** Transposes the tab to [steps] half steps from how it's written, as a [KeyChoice] says */
    fun onKeyChosen(steps: Int) = transposeTo(steps)

    /** Transposes the tab back to its original key */
    fun onTransposeResetClick() = transposeTo(0)

    /** Transposes the tab up a half step */
    fun onTransposeUpClick() {
        if (castTvShowingThisTab() != null) onCastTranspose(1) else transpose(1)
    }

    /** Transposes the tab down a half step */
    fun onTransposeDownClick() {
        if (castTvShowingThisTab() != null) onCastTranspose(-1) else transpose(-1)
    }

    /** Downloads the tab again; ignored while a reload shown over its content is running */
    fun onReload() {
        if (screen.value.reloading) return
        suggestedFix.retry()
        load(forceReload = true, showResult = state.value.content.isNotEmpty())
    }

    /** Downloads the tab again because the user joined or left it, so it shows what they can read now */
    fun onAccessChanged() = load(forceReload = true)

    /** Shows the shapes of [chord] in the chord sheet, which can switch to [original] if [chord] is simplified ([ChordSpan.original]) */
    fun onChordClick(chord: String, original: String?) {
        screen.update { it.copy(tappedChord = TappedChord(chord, original)) }
    }

    /** Closes the chord sheet */
    fun onChordDetailsDismiss() {
        screen.update { it.copy(tappedChord = null) }
    }

    /** Switches the chord sheet to the chord the tab has ([showOriginal]) or back to the simpler one shown in its place */
    fun onChordDetailsOriginalChange(showOriginal: Boolean) {
        screen.update { it.copy(tappedChord = it.tappedChord?.copy(showOriginal = showOriginal)) }
    }

    /** Sets the autoscroll speed slider to [newValue], from 0 to 1, without saving it yet */
    fun onAutoscrollSliderValueChange(newValue: Float) {
        userAdjustedAutoscroll = true
        screen.update { it.copy(autoscroll = it.autoscroll.copy(sliderPosition = newValue)) }
    }

    /** The position is saved here rather than in [onAutoscrollSliderValueChange] to prevent too many database calls. */
    fun onAutoscrollSliderValueChangeFinished() {
        val sliderPosition = screen.value.autoscroll.sliderPosition
        viewModelScope.launch(ioDispatcher) {
            settings.setAutoscrollSpeed(sliderPosition)
            resolveTabId()?.let { id -> tabs.saveAutoscrollPosition(id, sliderPosition) }
        }
        UsageMetrics.tabAutoscrollSpeedChanged(currentDisplayState())
    }

    /** A volume key changed the speed a step, here or on the TV that shows this tab; [onVolumeKeyReleased] saves it */
    fun onVolumeKeyStep(faster: Boolean) {
        stepAutoscrollSpeed(faster)
        showVolumeKeysTip()
    }

    /** A keyboard shortcut or the TV app's speed buttons changed the speed a step, here or on the TV that shows this tab; it's saved too */
    fun onKeyboardSpeedStep(faster: Boolean) {
        stepAutoscrollSpeed(faster)
        onVolumeKeyReleased()
    }

    /** Changes the autoscroll speed a step, here or on the TV that shows this tab, without saving it here */
    private fun stepAutoscrollSpeed(faster: Boolean) {
        val tv = castTvShowingThisTab()
        if (tv != null) {
            val speed = autoscrollSpeedStep(askedCastSpeed ?: tv.autoscrollSpeed ?: return, faster)
            askedCastSpeed = speed
            onCastAutoscrollSpeed(speed)
        } else {
            onAutoscrollSliderValueChange(autoscrollSpeedStep(screen.value.autoscroll.sliderPosition, faster))
        }
    }

    /** The volume key that changed the speed was let go; the TV saves its own speed */
    fun onVolumeKeyReleased() {
        if (castTvShowingThisTab() == null) onAutoscrollSliderValueChangeFinished()
    }

    /** Whether this screen has checked for the volume keys tip, so quick presses don't show it twice before it's saved as shown */
    private var volumeKeysTipChecked = false

    /** Says, once ever, that the volume keys change the autoscroll speed, with a button to turn that off */
    private fun showVolumeKeysTip() {
        if (volumeKeysTipChecked) return
        volumeKeysTipChecked = true
        viewModelScope.launch {
            if (settings.current().volumeKeysTipShown) return@launch
            settings.setVolumeKeysTipShown(true)
            screen.update { it.copy(userMessage = UserMessage(Message.VolumeKeysTip, action = UserMessage.Action.TurnOffVolumeKeys)) }
        }
    }

    /** A page turner was pressed while [TabUiState.pageTurnerNeedsPro]: says it's a Pro feature, unless a message is already showing */
    fun onPageTurnerNeedsPro() {
        val message = UserMessage(Message.PageTurnerProNeeded, action = UserMessage.Action.GetPro, secondaryAction = UserMessage.Action.TurnOffPageTurner)
        screen.update { if (it.userMessage == null) it.copy(userMessage = message) else it }
    }

    /** Starts or pauses autoscroll; on the TV instead while it shows this tab, which the phone then follows */
    fun onAutoscrollButtonClick() {
        val tv = castTvShowingThisTab()
        if (tv != null) {
            onCastAutoscroll(!castAutoscrollRunning(tv))
            return
        }
        runAutoscrollHere(screen.value.autoscroll.paused)
    }

    /** Starts ([running]) or pauses this screen's own autoscroll, which follows chords in [AutoscrollMode.FollowChords] */
    private fun runAutoscrollHere(running: Boolean) {
        if (running != screen.value.autoscroll.paused) return
        screen.update { it.copy(autoscroll = it.autoscroll.copy(paused = !running)) }
        if (running) {
            playRecorder?.onPlaying()
            autoscrollUsed = true
            UsageMetrics.tabAutoscrollStarted(currentDisplayState(), autoscrollMode.value)
        }
    }

    /** Starts autoscroll where another screen of this tab left off, so it isn't counted as started again */
    fun onContinueAutoscroll() {
        playRecorder?.onPlaying()
        autoscrollUsed = true
        screen.update { it.copy(autoscroll = it.autoscroll.copy(paused = false)) }
    }

    /** Autoscroll pauses so the tab doesn't keep moving out of sight. */
    fun onScreenHidden() {
        screenShown.value = false
        playRecorder?.onShown(false)
        screen.update { it.copy(autoscroll = it.autoscroll.copy(paused = true)) }
    }

    /** Saved for every tab */
    fun onAutoscrollModeChange(mode: AutoscrollMode) {
        if (mode == AutoscrollMode.FollowChords) {
            // picking it again is the way to retry after the microphone was refused
            screen.update { it.copy(microphoneUnavailable = false) }
        }
        viewModelScope.launch { settings.setAutoscrollMode(mode) }
        UsageMetrics.tabAutoscrollModeChanged(mode)
    }

    /** Called with the answer when the microphone permission was asked for to follow chords */
    fun onMicrophonePermissionResult(granted: Boolean) {
        if (!granted) {
            screen.update { it.copy(microphoneUnavailable = true, userMessage = UserMessage(Message.ChordFollowNeedsMicrophone, isError = true)) }
        }
    }

    /** Listens to follow the tab's chords, also as they change (it's transposed, say), until [stopListening] */
    fun startListening() {
        screenListens = true
        // the recording mustn't change while a calibration is worked out from it, which listens again once it's done
        if (screen.value.calibration?.fitting != true) startMicrophone()
    }

    /** Stops listening to the microphone, until the screen calls [startListening] again */
    fun stopListening() {
        screenListens = false
        stopMicrophone()
    }

    /** Whether the screen last asked to listen rather than to stop, which it does as it's paused */
    private var screenListens = false

    /** After calibrating, follows the chords again if the screen still listens and following is on */
    private fun followAgain() {
        // not from [state], which may not have the calibration's end yet
        if (screenListens && autoscrollMode.value == AutoscrollMode.FollowChords && !screen.value.autoscroll.paused) startMicrophone()
    }

    /** Listens to the microphone, to calibrate if that's under way and to follow the chords if not */
    private fun startMicrophone() {
        val input = audioInput ?: return
        val sequence = chordSequence.value
        if (sequence.events.isEmpty()) return
        stopMicrophone()
        calibrationRecording?.let { recording ->
            if (recording.sequence === sequence) return startRecordingCalibration(input, recording)
            // the chords changed (the tab was transposed): what was recorded doesn't match them any more
            cancelCalibration(restartListening = false)
        }

        val capo = source.value?.tab?.capo ?: 0
        // drop the position from the last time it listened: it's where the player was then, and
        // showing it first would scroll the tab there before the new one is known
        screen.update { it.copy(listening = true, followState = null) }
        followStarted = TimeSource.Monotonic.markNow()
        corrections.clear()
        listenJob = viewModelScope.launch(ioDispatcher) {
            try {
                val calibration = settings.current().chordFollowCalibration
                val knownKey = calibratedKey?.takeIf { it.first === sequence }?.second
                val tab = followedTab()
                val recorder = ChordFollowSessionRecorder(sequence, capo, calibration, keyFromCalibration = knownKey != null, tab = tab)
                sessionRecorder = recorder
                // read only now, after waiting for the settings: the screen sets the position as following starts
                val startIndex = followIndex.coerceIn(0, sequence.events.size - 1)
                // signed in only, as the server requires
                val frames = if (tab != null && account.signedInUid.value != null &&
                    sequence.events.size <= ChordFollowRecording.MAX_CHORDS && tabs.shouldRecordChordFollowing()
                ) {
                    ChordFollowFrameRecorder(ChordFollowRecording.FOLLOWING, sequence, capo, calibration, knownKey, startIndex, tab)
                } else {
                    null
                }
                frameRecorder = frames
                val newListener = ChordFollowListener(input, sequence, capo, startIndex, calibration, knownKey, recorder, frames)
                newListener.setLastVisible(lastVisibleFollowIndex)
                listener = newListener
                // a position set just before the listener was there to be told
                val setMeanwhile = followIndex.coerceIn(0, sequence.events.size - 1)
                if (setMeanwhile != startIndex) newListener.seek(setMeanwhile, SeekPrecision.Scrolled)
                newListener.states().collect { followState ->
                    if (followState.eventIndex != followIndex) chordsFollowed++
                    if (followState.keyOffset != null) keyOffsetFound = true
                    followIndex = followState.eventIndex
                    screen.update { it.copy(followState = followState) }
                    if (followState.struggling) offerCalibration()
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't listen to follow chords", ex)
                screen.update { it.copy(microphoneUnavailable = true, userMessage = UserMessage(Message.ChordFollowMicrophoneError, isError = true)) }
            }
        }
    }

    /** The tab whose chords [chordSequence] has, as transposed and simplified, for the reports; null until its content is known */
    private fun followedTab(): ChordFollowTab? {
        val tabId = source.value?.tab?.tabId ?: return null
        val shown = transposed.value ?: return null
        return ChordFollowTab(tabId, shown.transpose, shown.simplified)
    }

    /** Stops listening to the microphone, and reports how following went */
    private fun stopMicrophone() {
        val job = listenJob
        job?.cancel()
        listenJob = null
        listener = null
        sessionRecorder?.let { reportSession(it, frameRecorder, job) }
        sessionRecorder = null
        frameRecorder = null
        screen.update { it.copy(listening = false, followState = null) }
        followStarted?.let { started ->
            UsageMetrics.tabChordFollowEnded(started.elapsedNow().toDouble(DurationUnit.SECONDS), chordsFollowed, keyOffsetFound)
        }
        followStarted = null
        chordsFollowed = 0
        keyOffsetFound = false
    }

    /**
     * Once [job] (the listening) has stopped adding to [recorder], records how following went in the usage metrics and,
     * signed in (which the server requires), uploads the full report. Sessions too short to say anything aren't sent.
     */
    private fun reportSession(recorder: ChordFollowSessionRecorder, frames: ChordFollowFrameRecorder?, job: Job?) {
        val signedIn = account.signedInUid.value != null
        val sampleRate = audioInput?.sampleRate ?: 0
        tabs.reportChordFollowSession {
            job?.join()
            recorder.metrics()?.let(UsageMetrics::tabChordFollowSession)
            val instrument = settings.current().instrument.name
            val report = if (signedIn) recorder.report(sampleRate, instrument) else null
            // only sessions long enough for a report are worth replaying
            if (report != null && frames != null) tabs.queueChordFollowRecording(frames.recording(sampleRate, instrument))
            report
        }
    }

    /** Tells chord following the last chord on screen ([lastVisibleEventIndex], null if unknown), which it won't move past */
    fun onFollowVisibleRangeChanged(lastVisibleEventIndex: Int?) {
        lastVisibleFollowIndex = lastVisibleEventIndex
        listener?.setLastVisible(lastVisibleEventIndex)
    }

    /** Tells chord following the player is at about the chord at [eventIndex] in the sequence, after they scrolled by hand */
    fun onFollowPositionSet(eventIndex: Int) = setFollowPosition(eventIndex, SeekPrecision.Scrolled)

    /**
     * Tells chord following the player is at the chord at [eventIndex], which they tapped ([SeekPrecision.Exact]) or
     * tapped the line near ([SeekPrecision.Near]); the first chord tapped shows that a long press opens its chart.
     */
    fun onFollowPositionTapped(eventIndex: Int, precision: SeekPrecision) {
        setFollowPosition(eventIndex, precision)
        if (precision == SeekPrecision.Exact) showChordFollowTapTip()
    }

    /** Shows, once ever, that a long press opens a chord's chart while following, since a tap now moves the position */
    private fun showChordFollowTapTip() {
        viewModelScope.launch {
            if (settings.current().chordFollowTapTipShown) return@launch
            settings.setChordFollowTapTipShown(true)
            screen.update { it.copy(userMessage = UserMessage(Message.ChordFollowTapTip, long = true)) }
        }
    }

    /** Moves chord following (or the calibration) to the chord at [eventIndex], as sure of it as [precision] */
    private fun setFollowPosition(eventIndex: Int, precision: SeekPrecision) {
        calibrationRecording?.let { recording ->
            recording.setPosition(eventIndex)
            followIndex = recording.eventIndex
            showCalibrationProgress(recording)
            return
        }
        followIndex = eventIndex
        listener?.seek(eventIndex, precision)
        noteCorrection()
        sessionRecorder?.correction(eventIndex, precision)
        // show it at once rather than when the next audio arrives, so the tab doesn't scroll back
        // to the position it had before
        screen.update { s -> s.copy(followState = s.followState?.copy(eventIndex = eventIndex)) }
    }

    /**
     * Counts the user putting the position right by hand while following, offering to calibrate after several in a
     * short time. Not in the first seconds, when the screen sets the position itself as following starts.
     */
    private fun noteCorrection() {
        val sinceStart = followStarted?.elapsedNow()?.inWholeMilliseconds ?: return
        if (sinceStart < CORRECTIONS_IGNORED_MS) return
        corrections.addLast(sinceStart)
        while (sinceStart - corrections.first() > CORRECTIONS_WINDOW_MS) corrections.removeFirst()
        if (corrections.size >= CORRECTIONS_TO_OFFER_CALIBRATION) offerCalibration()
    }

    /** Asks the user, once per screen, whether to calibrate chord following, which isn't working well */
    private fun offerCalibration() {
        var offered = false
        screen.update {
            if (it.calibrationOffered || it.calibration != null) return@update it
            offered = true
            it.copy(
                calibrationOffered = true,
                userMessage = UserMessage(Message.ChordFollowStruggling, action = UserMessage.Action.CalibrateChordFollowing),
            )
        }
        if (offered) {
            sessionRecorder?.calibrationOffered = true
            UsageMetrics.tabChordFollowCalibrationOffered()
        }
    }

    /** Starts calibrating chord following from the chord the player is on */
    fun startCalibration() {
        val sequence = chordSequence.value
        if (audioInput == null || sequence.events.isEmpty() || calibrationRecording != null) return
        sessionRecorder?.calibrationStarted = true
        stopMicrophone()
        val recording = ChordCalibrationRecording(sequence, followIndex.coerceIn(0, sequence.events.size - 1), followedTab())
        calibrationRecording = recording
        screen.update { it.copy(calibration = ChordCalibrationUiState().showing(recording), calibrationOffered = true) }
        // the microphone is already allowed: calibrating is offered while following
        startMicrophone()
    }

    /** The player moved on to the next chord while calibrating */
    fun onCalibrationNext() {
        val recording = calibrationRecording ?: return
        recording.next()
        followIndex = recording.eventIndex
        showCalibrationProgress(recording)
    }

    /** Shows where [recording] is */
    private fun showCalibrationProgress(recording: ChordCalibrationRecording) {
        screen.update { s ->
            s.copy(
                calibration = s.calibration?.showing(recording)
            )
        }
    }

    /** This state with where [recording] is */
    private fun ChordCalibrationUiState.showing(recording: ChordCalibrationRecording): ChordCalibrationUiState {
        val events = recording.sequence.events
        return copy(
            eventIndex = recording.eventIndex,
            chord = events[recording.eventIndex].name,
            nextChord = recording.nextDifferentChord(recording.eventIndex)?.let { events[it].name },
            chordChanges = recording.chordChanges,
            canFinish = recording.canFinish,
        )
    }

    /** Stops calibrating without changing anything, going back to following if it was */
    fun onCalibrationCancel() {
        if (calibrationRecording == null || screen.value.calibration?.fitting == true) return
        UsageMetrics.tabChordFollowCalibrated("cancelled")
        cancelCalibration(restartListening = true)
    }

    /** Forgets the calibration recording; listens to follow the chords again if [restartListening] and following is on */
    private fun cancelCalibration(restartListening: Boolean) {
        stopMicrophone()
        calibrationRecording = null
        screen.update { it.copy(calibration = null) }
        if (restartListening) followAgain()
    }

    /**
     * The player has played enough: works out a calibration from what was heard, uses it if it follows what they
     * played better than the one in use, uploads what it found, and goes back to following.
     */
    fun onCalibrationDone() {
        val recording = calibrationRecording ?: return
        if (!recording.canFinish || screen.value.calibration?.fitting == true) return
        val recordingJob = listenJob
        stopMicrophone()
        screen.update { it.copy(calibration = it.calibration?.copy(fitting = true)) }
        val capo = source.value?.tab?.capo ?: 0
        viewModelScope.launch(ioDispatcher) {
            // the recording mustn't change while it's fitted to
            recordingJob?.join()
            val currentSettings = settings.current()
            val current = currentSettings.chordFollowCalibration
            val result = try {
                ChordFollowCalibrator.fit(recording, capo, current, audioInput?.sampleRate ?: 0, currentSettings.instrument.name)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't calibrate chord following", ex, what = "tab.chord_follow.calibrate")
                null
            }
            val message = when {
                result == null -> Message.ChordFollowCalibrationTooShort
                result.improved -> Message.ChordFollowCalibrated
                else -> Message.ChordFollowCalibrationNotBetter
            }
            if (result != null && result.improved) {
                settings.setChordFollowCalibration(result.calibration)
                calibratedKey = recording.sequence to result.keyOffset
            }
            UsageMetrics.tabChordFollowCalibrated(
                when (message) {
                    Message.ChordFollowCalibrated -> "improved"
                    Message.ChordFollowCalibrationNotBetter -> "not_better"
                    else -> "too_short"
                },
                result,
            )
            calibrationRecording = null
            screen.update { it.copy(calibration = null, userMessage = UserMessage(message)) }
            // on the main thread, where the screen says it's paused
            viewModelScope.launch { followAgain() }
            if (result != null) uploadCalibration(result)
            recordCalibration(recording, capo, current, currentSettings.instrument.name)
        }
    }

    /**
     * Queues what was heard while calibrating with [current] as a recording, if the remote setting's share picks it; only when signed in,
     * which the server requires. Its moves say which chord the player was on, so it's the recordings' best ground truth.
     */
    private suspend fun recordCalibration(recording: ChordCalibrationRecording, capo: Int, current: ChordFollowCalibration, instrument: String) {
        if (account.signedInUid.value == null || recording.sequence.events.size > ChordFollowRecording.MAX_CHORDS) return
        if (!tabs.shouldRecordChordFollowing()) return
        val frames = ChordFollowFrameRecorder.ofCalibration(recording, capo, current, audioInput?.sampleRate ?: 0, instrument) ?: return
        tabs.queueChordFollowRecording(frames)
    }

    /**
     * Uploads what [result] found, as a new report, so the defaults can be improved; only when signed in, which the
     * server requires. A failure only means it's not sent.
     */
    private suspend fun uploadCalibration(result: ChordFollowCalibrationResult) {
        if (account.signedInUid.value == null) return
        try {
            tabs.reportChordFollowCalibration(result.report)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't upload a chord following calibration", ex, what = "tab.chord_follow.calibration_upload")
        }
    }

    /** Records what the microphone hears into [recording], continuing its clock after any earlier recording */
    private fun startRecordingCalibration(input: AudioInput, recording: ChordCalibrationRecording) {
        screen.update { it.copy(listening = true) }
        listenJob = viewModelScope.launch(ioDispatcher) {
            try {
                // listening stops while the screen is away; carry on the clock so the chord changes stay in order
                val startMs = (recording.lastTimeMs ?: 0L) + 1
                ChordFollowListener.chromaFrames(input, ChordFollowCalibrator.QUIETEST_RMS).collect { (frame, timeMs) ->
                    recording.add(frame, startMs + timeMs)
                    if (recording.canFinish != screen.value.calibration?.canFinish) showCalibrationProgress(recording)
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't listen to calibrate chord following", ex)
                calibrationRecording = null
                screen.update {
                    it.copy(
                        calibration = null,
                        microphoneUnavailable = true,
                        userMessage = UserMessage(Message.ChordFollowMicrophoneError, isError = true),
                    )
                }
            }
        }
    }

    /** Adds the tab to Favorites or removes it; ignored while the last change is being saved */
    fun onFavoriteButtonClick() {
        val tab = source.value?.tab ?: return
        val transpose = currentTranspose()
        val before = screen.getAndUpdate {
            if (it.favoriteWriteInFlight) {
                it
            } else {
                // the shown transposition stays when the tab leaves Favorites, which deletes the saved one
                it.copy(localFavorite = !(it.localFavorite ?: isFavorite.value), favoriteWriteInFlight = true, localTranspose = transpose)
            }
        }
        // a tap while the last one is being saved (a double tap) is ignored
        if (before.favoriteWriteInFlight) return
        val add = !(before.localFavorite ?: isFavorite.value)
        playlists.edit {
            try {
                if (add) addToFavorites(tab.tabId, transpose) else removeFromFavorites(tab.tabId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't change whether the tab is in Favorites", ex, what = "tab.favorite")
                screen.update { it.copy(localFavorite = null) }
            } finally {
                screen.update { it.copy(favoriteWriteInFlight = false) }
            }
        }
        UsageMetrics.favoriteToggled(added = add)
    }

    /** Something of the signed-in user's about the tab (their rating or note), kept loaded for the tab and user shown */
    private inner class OwnValue<T>(
        /** What it is, for the logs */
        private val name: String,
        /** Loads it for a tab ID */
        private val fetch: suspend (tabId: String) -> T?,
        /** Shows a value and its loading state */
        private val show: (value: T?, state: NoteState) -> Unit,
    ) {
        /** The load in progress, or null */
        private var load: Job? = null

        /** The tab and user it's loaded for, or null if there's no tab or nobody is signed in */
        private var loadedFor: Pair<String, String>? = null

        /** A load in progress would overwrite what the user just set. */
        fun cancelLoad() {
            load?.cancel()
        }

        /** Loads it, and again whenever the tab or the user changes */
        fun keepLoaded() {
            viewModelScope.launch {
                combine(source.map { it?.tab?.tabId }, account.signedInUid) { id, uid -> id to uid }
                    .distinctUntilChanged()
                    .collect { (id, uid) ->
                        loadedFor = if (id != null && uid != null) id to uid else null
                        start()
                    }
            }
        }

        /** Loads it again after it failed */
        fun retry() = start()

        /** Loads it for [loadedFor], or shows it as loaded with no value if there's nothing to load */
        private fun start() {
            load?.cancel()
            val (id, _) = loadedFor ?: return show(null, NoteState.Loaded)
            show(null, NoteState.Loading)
            load = viewModelScope.launch(ioDispatcher) { fetchAndShow(id) }
        }

        /** Loads it for [tabId] and shows it, or shows that loading failed; while the server can't be reached, tries again by itself */
        private suspend fun fetchAndShow(tabId: String) {
            var attempt = 0
            while (true) {
                try {
                    return show(fetch(tabId), NoteState.Loaded)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    if (attempt == 0) AppLog.w(this@TabViewModel.TAG, "Couldn't load the user's $name for tab $tabId", ex)
                    val retries = ErrorReports.isExpected(ex)
                    if (!retries || attempt >= QUIET_RETRIES) show(null, NoteState.Failed)
                    if (!retries) return
                }
                attempt = if (awaitRetry(attempt)) 0 else attempt + 1
            }
        }

        /**
         * Waits until it's worth trying again after failed try number [attempt] (from 0), and returns whether that's because the
         * connection came back. Firestore fails at once for a while after the app or connection wakes up, so time alone can be enough.
         */
        private suspend fun awaitRetry(attempt: Int): Boolean {
            val delayMs = OWN_VALUE_RETRY_DELAYS_MS.getOrNull(attempt)
            if (delayMs != null) return withTimeoutOrNull(delayMs) { playlists.awaitReconnected() } != null
            playlists.awaitReconnected()
            return true
        }
    }

    /** The user's rating of the tab; one that didn't load shows as none: rating again replaces it, which is what the user meant */
    private val myRating = OwnValue("rating", tabs::myRating) { rating, _ -> screen.update { it.copy(myRating = rating) } }

    /** Rates this tab [stars] (1-5); shows the new rating right away, and puts the old one back if saving it fails */
    fun onRate(stars: Int) {
        val tab = source.value?.tab
        if (tab == null || account.signedInUid.value == null || stars !in 1..5) {
            AppLog.w(TAG, "Rating ignored: tab loaded ${tab != null}, signed in ${account.signedInUid.value != null}, stars $stars")
            return
        }
        // a rating that's still loading would overwrite this one
        myRating.cancelLoad()
        val previous = screen.value.myRating
        screen.update { it.copy(myRating = stars) }
        val secondsViewed = secondsOpen()
        viewModelScope.launch(ioDispatcher) {
            var outcome = UsageMetrics.Outcome.ERROR
            try {
                val result = tabs.rateTab(tab, stars, canAskForReview)
                screen.update { it.copy(myRating = result.stars, askForReview = it.askForReview || result.askForReview) }
                rated = true
                outcome = UsageMetrics.Outcome.SUCCESS
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't rate tab ${tab.tabId}", ex)
                if (ErrorReports.isExpected(ex)) outcome = UsageMetrics.Outcome.OFFLINE
                screen.update { it.copy(myRating = previous, userMessage = UserMessage(Message.RatingFailed, isError = true)) }
            }
            UsageMetrics.tabRated(stars, previous, tab.votes, secondsViewed, openContext?.source, outcome)
        }
    }

    /** Whether the user's suggested fix still waits for review; the tab shows it from the database ([ownFix]), so also when this fails */
    private val suggestedFix = OwnValue("suggested fix", reviews::refreshSuggestedFix) { _, _ -> }

    /** The signed-in user's note on the tab */
    private val myNote = OwnValue("note", tabs::myNote) { note, state -> screen.update { it.copy(myNote = note, noteState = state) } }

    /** Loads the user's note again, after it failed to load */
    fun onRetryNote() {
        if (screen.value.noteState == NoteState.Failed) myNote.retry()
    }

    /**
     * A blank note deletes it. Ignored until the note has loaded, since saving would replace a note
     * the user can't see yet.
     */
    fun onSaveNote(text: String) {
        val tabId = source.value?.tab?.tabId
        val noteState = screen.value.noteState
        if (tabId == null || account.signedInUid.value == null || noteState != NoteState.Loaded) {
            AppLog.w(TAG, "Note ignored: tab loaded ${tabId != null}, signed in ${account.signedInUid.value != null}, note $noteState")
            return
        }
        val previous = screen.value.myNote
        val note = TabRepository.normalizeNote(text)
        if (note == previous) return
        screen.update { it.copy(myNote = note) }
        viewModelScope.launch(ioDispatcher) {
            try {
                tabs.saveNote(tabId, text)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't save the note on tab $tabId", ex)
                screen.update { it.copy(myNote = previous, userMessage = UserMessage(Message.NoteFailed, isError = true)) }
            }
        }
    }

    /** Adds the tab to the playlists [add] it isn't in yet, and removes every copy of it from [remove] */
    fun onPlaylistsChanged(add: List<Playlist>, remove: List<Playlist>) {
        val tab = source.value?.tab ?: return
        if (add.isEmpty() && remove.isEmpty()) return
        val transpose = currentTranspose()
        val openedAsEntry = entryId != null
        playlists.edit {
            var change: PlaylistRepository.PlaylistsChange? = null
            try {
                change = changePlaylists(listOf(tab to transpose), add, remove)
            } finally {
                if (change == null) screen.update { it.copy(userMessage = UserMessage(Message.PlaylistsChangeFailed, isError = true)) }
            }
            if (change == null) return@edit
            if (change.addedCount > 0) UsageMetrics.playlistTabsAdded("tab", change.addedCount)
            // a playlist deleted meanwhile (by sync, say)
            val deleted = add.firstOrNull { it.playlistId !in change.added }
            val onlyAddedTo = add.singleOrNull()?.takeIf { remove.isEmpty() && change.addedCount == 1 }
            // a tab opened from a playlist stays in it, rather than jumping to the other one
            val openEntry = if (onlyAddedTo != null && !openedAsEntry) lastEntryId(onlyAddedTo.playlistId) else null
            screen.update {
                when {
                    change.leftPrivateOut -> it.copy(userMessage = UserMessage(Message.PrivateTabInSharedPlaylist, isError = true))
                    deleted != null -> it.copy(userMessage = UserMessage(Message.AddToPlaylistFailed, listOf(deleted.title), isError = true))
                    openEntry != null -> it.copy(openPlaylistEntry = openEntry)
                    else -> it.copy(userMessage = playlistsChangedMessage(add, remove))
                }
            }
        }
    }

    /** Adds tags to the tab and removes others from it */
    fun onTagsChanged(change: TagRepository.Change) {
        val tabId = resolvedTabId ?: return
        songTags.changeTagsAndSay(setOf(tabId), change, from = "tab") { message -> screen.update { it.copy(userMessage = message) } }
    }

    /** Submits the user's own private or declined tab for review */
    fun onSubmitForReview() = changeOwnTab("set to pending") { tabs.setOwnTabStatus(it, OwnTabStatus.Pending) }

    /** Takes the user's own tab back to private while it's waiting for review, or after it was declined */
    fun onCancelReview() = changeOwnTab("set to private") { tab ->
        // a private tab can't be in a playlist shared with a link, where anyone could see it
        if (playlists.isInLinkSharedPlaylist(tab.tabId)) {
            screen.update { it.copy(userMessage = UserMessage(Message.PrivateTabInSharedPlaylist, isError = true)) }
        } else {
            tabs.setOwnTabStatus(tab, OwnTabStatus.Private)
        }
    }

    /** Publishes the admin's own private or pending tab without review; if that fails, it waits for one */
    fun onPublish() = changeOwnTab("publish") { tab ->
        if (!tabs.publishOwnTab(tab)) screen.update { it.copy(userMessage = UserMessage(Message.TabNotPublished, isError = true)) }
    }

    /** Deletes the user's own private tab; [TabUiState.isTabDeleted] is set once it's gone, so the screen closes */
    fun onDeleteTab() = changeOwnTab("delete", what = "tab.delete", failed = Message.TabDeleteFailed, isAllowed = { it.isPrivate }) { tab ->
        // also when the server only answers later, while the screen is still open
        tabs.deleteOwnTab(tab) { screen.update { it.copy(deleted = true) } }
    }

    /**
     * Runs [change] on the user's own private, pending or declined tab; ignored for tabs that aren't or that [isAllowed] refuses, or while
     * one is running. [change] is named [name] in the log, and if it fails it's reported as [what] and the user sees [failed].
     */
    private fun changeOwnTab(
        name: String,
        what: String = "tab.set_status",
        failed: Message = Message.TabStatusChangeFailed,
        isAllowed: (Tab) -> Boolean = { true },
        change: suspend (Tab) -> Unit,
    ) {
        val tab = source.value?.tab ?: return
        if (!tab.isEditableBy(account.signedInUid.value) || !isAllowed(tab) || screen.value.changingStatus) {
            AppLog.w(TAG, "Change to tab ${tab.tabId} ignored ($name): not the user's own unpublished tab, or already changing")
            return
        }
        screen.update { it.copy(changingStatus = true) }
        viewModelScope.launch(ioDispatcher) {
            try {
                change(tab)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: WriteQueuedException) {
                AppLog.i(TAG, "The server hasn't answered yet about a change to own tab ${tab.tabId} ($name)", ex)
                showQueued()
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't change own tab ${tab.tabId} ($name)", ex, what, ErrorReports.tags("tab_id" to tab.tabId))
                screen.update { it.copy(userMessage = UserMessage(failed, isError = true)) }
            } finally {
                screen.update { it.copy(changingStatus = false) }
            }
        }
    }

    /** Says that the change just made to the user's own tab is sent once the device is back online */
    private fun showQueued() {
        screen.update { it.copy(userMessage = UserMessage(Message.SharingQueued)) }
    }

    /** Creates a playlist from the tab's checklist, which then shows in it */
    fun onCreatePlaylist(title: String, description: String) {
        viewModelScope.launch { playlists.createUserPlaylist(title, description, from = "tab", logTag = TAG) }
    }

    /** The user pinched to zoom by [zoomFactor], from the size the tab is shown at. Songs are no longer fitted on the page, here or in other tabs. */
    fun onZoom(zoomFactor: Float) = zoomTo { shown -> shown * zoomFactor }

    /** Makes the text the size [size] returns for the one shown, both in sp, and stops fitting songs on the page */
    private fun zoomTo(size: (shown: Float) -> Float) {
        userAdjustedZoom = true
        // one update, so the size saved for the tab isn't shown in between
        screen.update { it.copy(fontSizeSp = size(it.shownFontSizeSp).coerceIn(TabSettings.FONT_SIZES_SP), fittedFontSizeSp = null, tooLongToFit = false) }
        if (fitsSongs) onFitSongOnPageChange(false)
    }

    /** The zoom level is saved here rather than in [onZoom] to prevent too many database calls. */
    fun onZoomFinished() {
        val fontSize = screen.value.fontSizeSp
        viewModelScope.launch(ioDispatcher) {
            resolveTabId()?.let { id -> tabs.saveFontSize(id, fontSize) }
        }
        UsageMetrics.tabZoomFinished(currentDisplayState())
    }

    /** Fits this and other songs on the page, or shows each at the text size saved for it */
    fun onFitSongOnPageChange(fit: Boolean) {
        fitsSongs = fit
        if (!fit) stopShowingFitted()
        viewModelScope.launch { settings.setFitSongOnPage(fit) }
    }

    /** Shows the text at the size saved for the tab */
    private fun stopShowingFitted() = screen.update { it.copy(fittedFontSizeSp = null, tooLongToFit = false) }

    /** Shows the text [fontSizeSp] big, at which the whole song fits on the page, or as it was saved if null: it doesn't fit at any size */
    fun onFitTextSize(fontSizeSp: Float?) {
        // the user can zoom while the screen is still working it out
        if (!fitsSongs) return
        screen.update { it.copy(fittedFontSizeSp = fontSizeSp, tooLongToFit = fontSizeSp == null) }
    }

    /** Puts the text back to its default size, and saves that */
    fun onZoomReset() {
        zoomTo { defaultFontSize }
        onZoomFinished()
    }

    /** Shows chords for [instrument], here and (as the new setting) in other tabs */
    fun onInstrumentSelected(instrument: Instrument) {
        screen.update { it.copy(instrumentChosenHere = instrument) }
        viewModelScope.launch { settings.setInstrument(instrument) }
        if (instrument.isPlus) account.onProFeatureUsed()
    }

    /** Shows chords for [tuning]'s instrument in [tuning], here and (as the new setting) in other tabs */
    fun onTuningSelected(tuning: ChordTuning) {
        screen.update { it.copy(instrumentChosenHere = tuning.instrument) }
        if (tuning.isPlus) account.onProFeatureUsed()
        viewModelScope.launch {
            settings.setInstrument(tuning.instrument)
            settings.setChordTuning(tuning)
        }
    }

    /** [from] is recorded to see which place people use */
    fun onUseFlatsToggled(useFlats: Boolean, from: UseFlatsToggleLocation) {
        UsageMetrics.tabUseFlatsToggled(useFlats, from.metricName)
        // transposing by 0 writes the chord with the right accidental
        screen.update { it.copy(tappedChord = it.tappedChord?.respelled(useFlats)) }
        viewModelScope.launch { settings.setUseFlats(useFlats) }
        sendToTv(CastCommand.UseFlats(useFlats))
    }

    /** Shows chord and note names in [notation], in this tab and in other tabs */
    fun onChordNotationChange(notation: ChordNotation) {
        viewModelScope.launch { settings.setChordNotation(notation) }
    }

    /** Shows tabs in [style], in this tab and in other tabs */
    fun onFontStyleChange(style: FontStyle) {
        viewModelScope.launch { settings.setFontStyle(style) }
    }

    /** Shows tabs in [columns], in this tab and in other tabs */
    fun onSongColumnsChange(columns: SongColumns) {
        viewModelScope.launch { settings.setSongColumns(columns) }
    }

    /** Shows this and other tabs with less space between their lines and sections, or with the usual space */
    fun onCompactSpacingChange(compact: Boolean) {
        viewModelScope.launch { settings.setCompactSpacing(compact) }
    }

    /** Shows this and other tabs in [mode] */
    fun onViewModeChange(mode: TabViewMode) {
        viewModelScope.launch { settings.setTabViewMode(mode) }
    }

    /** Pins or unpins the chords in [landscape] or portrait, in this tab and in other tabs */
    fun onChordsPinnedToggled(pinChords: Boolean, landscape: Boolean) {
        viewModelScope.launch {
            if (landscape) settings.setPinChordsInLandscape(pinChords) else settings.setPinChords(pinChords)
        }
    }

    /** Makes the pinned chords [columns] chords wide in landscape, in this tab and in other tabs */
    fun onPinnedChordColumnsChange(columns: Int) {
        viewModelScope.launch { settings.setPinnedChordColumns(columns) }
    }

    /** Makes the pinned chords [rows] rows tall in portrait, in this tab and in other tabs */
    fun onPinnedChordRowsChange(rows: Int) {
        viewModelScope.launch { settings.setPinnedChordRows(rows) }
    }

    /** Any custom changes are cleared, so the Customize section shows the level's chords. */
    fun onSimplifyLevelChange(level: Int) {
        viewModelScope.launch {
            settings.setChordSimplify(level, ChordCustomization())
            screen.update { it.copy(phoneSimplify = null) }
            simplifyOnTv()
        }
    }

    /** Simplifies chords on the TV as the settings just saved here do, if it shows this tab */
    private suspend fun simplifyOnTv() {
        if (castTvShowingThisTab() == null) return
        val simplify = simplifyUiState(settings.current(), account.isPlus.value, phone = null)
        sendToTv(castSimplify(simplify.active, simplify))
    }

    /** On a TV, makes how the phone simplifies chords the TV's own setting, which is about to be changed here */
    private suspend fun takeOverPhoneSimplify() {
        val phone = screen.value.phoneSimplify ?: return
        settings.setChordSimplify(phone.level, phone.customization)
        settings.setChordSimplifyCustom(phone.customization != ChordCustomization())
        screen.update { it.copy(phoneSimplify = null) }
    }

    /**
     * The chords stay as they are until the slider is moved; only a Customize switch whose changes amount to one of
     * the slider's levels is turned off. It doesn't check Pro, which may not have loaded yet, so customized chords are never reset.
     */
    fun onSimplifyOpened() {
        viewModelScope.launch {
            val current = settings.current()
            if (!current.chordSimplifyCustom) return@launch
            val (level, customization) = current.chordCustomization.normalize(current.chordSimplifyLevel)
            if (customization.changes(level)) return@launch
            settings.setChordSimplify(level, ChordCustomization())
            settings.setChordSimplifyCustom(false)
        }
    }

    /** Anyone can open the user's changes to see what they'd do; they only apply with Tabs Lite Pro. */
    fun onSimplifyCustomizeToggled(customize: Boolean) {
        viewModelScope.launch {
            takeOverPhoneSimplify()
            settings.setChordSimplifyCustom(customize)
            simplifyOnTv()
        }
    }

    /** Keeps chords of [quality] or not, on top of what the slider level keeps (Tabs Lite Pro) */
    fun onSimplifyQualityToggled(quality: ChordQuality, keep: Boolean) = customize { it.withQuality(quality, keep) }

    /** Keeps slash chords' bass notes or not, whatever the slider level does (Tabs Lite Pro) */
    fun onSimplifyKeepBassToggled(keep: Boolean) = customize { it.copy(keepBass = keep) }

    /** Keeps a chord that's the same as the one before it, rather than removing it (Tabs Lite Pro) */
    fun onSimplifyKeepRepeatsToggled(keep: Boolean) = customize { it.copy(keepRepeats = keep) }

    /** Changes what the slider's level keeps, moving the slider to the level the changes amount to; Pro only */
    private fun customize(change: (ChordCustomization) -> ChordCustomization) {
        if (!account.isPlus.value) return
        account.onProFeatureUsed()
        viewModelScope.launch {
            takeOverPhoneSimplify()
            val current = settings.current()
            val (level, customization) = change(current.chordCustomization).normalize(current.chordSimplifyLevel)
            settings.setChordSimplify(level, customization)
            simplifyOnTv()
        }
    }

    // Below every property it uses: it starts work that a property initialized after it would reset
    init {
        if (entryId != null) {
            viewModelScope.launch {
                shownTabId.filterNotNull().collect { savedState[SHOWN_TAB_ID_KEY] = it }
            }
        }
        // show the stored value again once it has caught up with the user's last tap
        viewModelScope.launch {
            combine(isFavorite, screen.map { it.localFavorite to it.favoriteWriteInFlight }.distinctUntilChanged()) { stored, local -> stored to local }
                .collect { (stored, local) ->
                    val (localFavorite, inFlight) = local
                    if (localFavorite == stored && !inFlight) {
                        screen.update { if (it.localFavorite == stored && !it.favoriteWriteInFlight) it.copy(localFavorite = null) else it }
                    }
                }
        }
        // it can also be turned off in another tab
        viewModelScope.launch {
            settings.observe { it.fitSongOnPage }.collect { fit ->
                fitsSongs = fit
                if (!fit) stopShowingFitted()
            }
        }
        // keep this tab's content while it's shown, even if it isn't in a playlist and the system
        // runs low on memory
        viewModelScope.launch {
            var held: String? = null
            try {
                source.map { it?.tab?.tabId ?: tabId }.distinctUntilChanged().collect { id ->
                    held?.let(tabs::releaseContent)
                    held = id?.also(tabs::holdContent)
                }
            } finally {
                held?.let(tabs::releaseContent)
            }
        }

        // what's heard is matched to the chords listening started with, so start again with the new ones
        viewModelScope.launch {
            chordSequence.collect {
                if (screenListens) {
                    stopMicrophone()
                    startListening()
                }
            }
        }

        load()

        // don't overwrite anything the user has already adjusted while this was loading
        viewModelScope.launch(ioDispatcher) {
            try {
                val tabSettings = resolveTabId()?.let { id -> tabs.tabSettings(id) }

                val savedFontSize = tabSettings?.fontSizeSp
                if (savedFontSize != null && !userAdjustedZoom) {
                    zoomRestored = true
                    screen.update { it.copy(fontSizeSp = savedFontSize.coerceIn(TabSettings.FONT_SIZES_SP)) }
                }

                val savedSliderPosition = tabSettings?.autoscrollSliderPosition
                val sliderPosition = savedSliderPosition ?: settings.current().autoscrollSpeed
                if (!userAdjustedAutoscroll) {
                    autoscrollRestored = savedSliderPosition != null
                    screen.update { it.copy(autoscroll = it.autoscroll.copy(sliderPosition = sliderPosition)) }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't load saved tab settings: ${ex.message}", ex, "tab.settings")
            }
        }

        myRating.keepLoaded()
        myNote.keepLoaded()
        suggestedFix.keepLoaded()
    }

    /** How many times the user asked to try again to show the tab on the TV */
    private val castRetries = MutableStateFlow(0)

    init {
        if (cast != null) {
            viewModelScope.launch {
                // while connected, show this tab on the TV. Only the screen the user is looking at does:
                // the ones behind it stay open too, and would each ask for their own tab.
                var retriesDone = 0
                val connected = cast.uiState.map { it is CastUiState.Connected }.distinctUntilChanged()
                combine(connected, screenShown, castRetries) { isConnected, isShown, retries -> retries.takeIf { isConnected && isShown } }
                    .collectLatest { retries ->
                        if (retries == null) return@collectLatest
                        val retry = retries > retriesDone
                        retriesDone = retries
                        source.map { it?.tab?.tabId }.filterNotNull().distinctUntilChanged().collectLatest { showOnTv(it, retry) }
                    }
            }
            viewModelScope.launch {
                cast.tvMessages.collect {
                    when (it) {
                        is CastTvMessage.NeedsContent -> sendContentToTv(it.tabId)
                        CastTvMessage.NotInstalled -> castProblem.value = Message.CastAppMissing
                        else -> Unit
                    }
                }
            }
            viewModelScope.launch {
                // the TV autoscrolls, and the phone follows it, so its own autoscroll (or listening for chords) stops
                cast.uiState.map { it is CastUiState.Connecting || it is CastUiState.Connected }.distinctUntilChanged().collect { casting ->
                    if (casting) screen.update { it.copy(autoscroll = it.autoscroll.copy(paused = true)) }
                }
            }
            viewModelScope.launch {
                // Smart Scroll on the phone and the TV's own autoscroll would pull the tab two ways, so the TV's started last wins
                cast.tvState.map { it?.autoscroll == true }.distinctUntilChanged().collect { tvRuns ->
                    if (tvRuns && castTvShowingThisTab() != null) runAutoscrollHere(false)
                }
            }
            viewModelScope.launch { screenShown.collect { cast.tabScreenShown(this@TabViewModel, it) } }
            viewModelScope.launch {
                cast.tvState.collect { tv -> if (tv == null || askedTranspose?.second?.let { sameKey(it, tv.transpose) } == true) askedTranspose = null }
            }
            viewModelScope.launch {
                cast.tvState.collect { tv -> if (tv == null || tv.autoscrollSpeed?.let { said -> askedCastSpeed?.let { abs(it - said) < 0.01f } } == true) askedCastSpeed = null }
            }
            viewModelScope.launch {
                // only a connection that fails now: the last error stays the state until the next try
                cast.uiState.drop(1).collect { ui ->
                    // a code that didn't connect is explained in the picker, where it was typed
                    val shownInPicker = ui is CastUiState.Error && ui.kind == CastDeviceKind.TV_BROWSER
                    if (ui is CastUiState.Error && !shownInPicker && screenShown.value) screen.update { it.copy(userMessage = UserMessage(Message.CastFailed, isError = true)) }
                }
            }
        }
    }

    /** Called when the screen becomes visible, until [onScreenHidden] */
    fun onScreenShown() {
        screenShown.value = true
        playRecorder?.onShown(true)
    }

    /** The user asked to try again to show the tab on the TV */
    fun onCastRetry() = castRetries.update { it + 1 }

    /**
     * Not if the TV shows [tabId] already (this phone reconnected, or the app came back to the front),
     * or, unless [retry], somebody has since picked another tab on the TV.
     */
    private suspend fun showOnTv(tabId: String, retry: Boolean) {
        val cast = cast ?: return
        castProblem.value = null
        val shownOnTv = withTimeoutOrNull(TV_STATE_WAIT_MS) { cast.tvState.filterNotNull().first() }?.tabId
        when {
            shownOnTv == tabId -> cast.follow(tabId, currentEntryId())
            shownOnTv != null && cast.requestedTabId == tabId && !retry -> Unit
            else -> openOnTv(cast, tabId)
        }
    }

    /** Only the tab on screen: the TV can't ask for any other. */
    private suspend fun sendContentToTv(tabId: String) {
        val tab = source.value?.tab?.takeIf { it.tabId == tabId && it.content.isNotEmpty() }
        if (tab == null || !screenShown.value) return
        val sent = cast?.sendContent(
            CastCommand.ContentFallback(
                tabId = tab.tabId,
                markup = tab.content,
                songName = tab.songName,
                artistName = tab.artistName,
                tabType = tab.type,
                tabInstrument = tab.instrument,
                tuning = tab.tuning,
                capo = tab.capo,
            )
        )
        if (sent == false) castProblem.value = Message.CastTabTooLong
    }

    /**
     * The TV app may still be starting (Cast launches it), so the request is repeated until the TV
     * says it shows the tab, or that it can't.
     */
    private suspend fun openOnTv(cast: CastRepository, tabId: String) {
        // not from state, which a screen that has just opened hasn't worked out yet
        val shown = chordSettings.first()
        // what was changed on the remote carries over to the next tab
        val onTv = cast.tvState.value?.takeIf { cast.requestedTabId != null && it.tabId != null }
        val open = CastCommand.OpenTab(
            tabId = tabId,
            transpose = currentTranspose(),
            instrument = shown.instrument.firestoreId,
            tuning = shown.tuning?.notes,
            simplify = onTv?.simplify ?: shown.simplify.active,
            useFlats = onTv?.useFlats ?: shown.useFlats,
            simplifyLevel = castSimplifyLevel(shown.simplify),
            simplifyCustomization = castSimplifyCustomization(shown.simplify),
        )
        repeat(OPEN_ON_TV_ATTEMPTS) {
            if (castProblem.value != null) return@repeat
            cast.open(open, currentEntryId())
            val shownOrProblem = combine(cast.tvState, castProblem) { tv, problem -> tv?.tabId == tabId || problem != null }
            withTimeoutOrNull(OPEN_ON_TV_WAIT_MS) { shownOrProblem.first { it } }
            if (cast.tvState.value?.tabId == tabId) {
                UsageMetrics.castTabOpened(UsageMetrics.Outcome.SUCCESS)
                return
            }
        }
        AppLog.w(TAG, "The TV didn't show tab $tabId")
        val problem = castProblem.updateAndGet { it ?: Message.CastTabNotShown }
        UsageMetrics.castTabOpened(if (problem == Message.CastTabNotShown) UsageMetrics.Outcome.ERROR else UsageMetrics.Outcome.UNAVAILABLE)
    }

    /** How far this phone simplifies chords, or would once it's turned on */
    private fun castSimplifyLevel(simplify: SimplifyChordsUiState): Int = if (simplify.active) simplify.level else SIMPLIFY_START_LEVEL

    /** This phone's changes to that level, as JSON, or null without any that apply */
    private fun castSimplifyCustomization(simplify: SimplifyChordsUiState): String? =
        simplify.takeIf { it.isCustom }?.let { Json.encodeToString(it.customization) }

    /** What the TV says it shows, if it's connected and shows this screen's tab */
    private fun castTvShowingThisTab(): CastTvMessage.State? {
        val cast = cast ?: return null
        if (cast.uiState.value !is CastUiState.Connected) return null
        return cast.tvState.value?.takeIf { it.tabId != null && it.tabId == source.value?.tab?.tabId }
    }

    /** Sends [command] to the TV, if this build can cast */
    private fun sendToTv(command: CastCommand) {
        viewModelScope.launch { cast?.send(command) }
    }

    /** Ends the cast session from the phone */
    fun onCastStop() {
        viewModelScope.launch { cast?.stop() }
    }

    /** Kept until the TV says it has it, so quick taps add up */
    private var askedTranspose: Pair<String?, Int>? = null

    /** The speed the volume keys last asked the TV for, kept until the TV says it has it, so quick presses add up */
    private var askedCastSpeed: Float? = null

    /** If the TV shows this tab, it's transposed and saved here too, as the TV doesn't save it. */
    fun onCastTranspose(halfSteps: Int) {
        val tv = cast?.tvState?.value ?: return
        val here = currentTranspose().takeIf { tv.tabId != null && tv.tabId == source.value?.tab?.tabId }
        val shown = askedTranspose?.takeIf { it.first == tv.tabId }?.second ?: tvTranspose(tv.transpose, here)
        castTransposeTo((shown + halfSteps) % 12)
    }

    /** Transposes the tab on the TV to [steps] from how it's written, and here too if it's this one */
    private fun castTransposeTo(steps: Int) {
        val tv = cast?.tvState?.value ?: return
        askedTranspose = tv.tabId to steps
        if (tv.tabId != null && tv.tabId == source.value?.tab?.tabId) transpose(steps - currentTranspose())
        sendToTv(CastCommand.Transpose(steps))
    }

    /** Turns simplifying chords on the TV on or off, as far as this phone simplifies them */
    fun onCastSimplify(enabled: Boolean) = sendToTv(castSimplify(enabled, state.value.chords.simplify))

    /** The command to simplify chords on the TV as [simplify] says, or not to */
    private fun castSimplify(enabled: Boolean, simplify: SimplifyChordsUiState): CastCommand =
        if (enabled) CastCommand.Simplify(true, castSimplifyLevel(simplify), castSimplifyCustomization(simplify)) else CastCommand.Simplify(false)

    /** Simplifies the TV's chords to [level] as it is, without the phone's changes; [ChordProfile.ORIGINAL_LEVEL] shows them as written */
    fun onCastSimplifyLevel(level: Int) {
        sendToTv(if (level >= ChordProfile.ORIGINAL_LEVEL) CastCommand.Simplify(false) else CastCommand.Simplify(true, level.coerceAtLeast(0)))
    }

    /**
     * Starts or pauses autoscroll on the TV, or with Smart Scroll ([AutoscrollMode.FollowChords]) on this phone, which
     * listens and the TV follows, since a TV has no microphone to listen with
     */
    fun onCastAutoscroll(running: Boolean) {
        if (running) playRecorder?.onPlaying()
        if (autoscrollMode.value != AutoscrollMode.FollowChords || castTvShowingThisTab() == null) {
            sendToTv(CastCommand.Autoscroll(running = running))
            return
        }
        // the TV's own autoscroll would pull it away from the lines the phone follows
        if (cast?.tvState?.value?.autoscroll == true) sendToTv(CastCommand.Autoscroll(running = false))
        runAutoscrollHere(running)
    }

    /** As [TabUiState.castAutoscrollRunning], for [tv] showing this tab */
    private fun castAutoscrollRunning(tv: CastTvMessage.State): Boolean =
        tv.autoscroll || (autoscrollMode.value == AutoscrollMode.FollowChords && !screen.value.autoscroll.paused)

    /** Picks timed autoscroll on the TV or Smart Scroll on this phone from the remote, carrying on in the new one if it was running */
    fun onCastAutoscrollModeChange(mode: AutoscrollMode) {
        val tv = castTvShowingThisTab()
        val wasFollowing = autoscrollMode.value == AutoscrollMode.FollowChords
        val running = tv != null && castAutoscrollRunning(tv)
        onAutoscrollModeChange(mode)
        if (tv == null || !running || (mode == AutoscrollMode.FollowChords) == wasFollowing) return
        if (mode == AutoscrollMode.FollowChords) {
            sendToTv(CastCommand.Autoscroll(running = false))
            runAutoscrollHere(true)
        } else {
            runAutoscrollHere(false)
            sendToTv(CastCommand.Autoscroll(running = true))
        }
    }

    /** [speed] is from 0 (slowest) to 1 (fastest) */
    fun onCastAutoscrollSpeed(speed: Float) = sendToTv(CastCommand.Autoscroll(speed = speed))

    /** Scrolls the tab on the TV a page down, or up */
    fun onCastScrollPage(forward: Boolean) = sendToTv(CastCommand.ScrollBy(pages = if (forward) CAST_PAGE_FRACTION else -CAST_PAGE_FRACTION))

    /**
     * The user scrolled the phone's tab to the content [position] ([contentPosition]), [percent] (0..1) of the way
     * through, so the TV goes there too; sent at most every so often while they scroll
     */
    fun onCastScrolledTo(position: Float, percent: Float) {
        cast?.seekTo(percent, position)
    }

    /** Makes the tab's text on the TV bigger or smaller */
    fun onCastZoom(bigger: Boolean) {
        val current = cast?.tvState?.value?.fontSizeSp?.takeIf { it > 0f } ?: return
        sendToTv(CastCommand.Zoom(current * if (bigger) CAST_ZOOM_STEP else 1 / CAST_ZOOM_STEP))
    }

    /** Shows the tab as the phone asked when it opened it: transposed, simplified, with flats or sharps, for its instrument and tuning */
    fun onRemoteOpen(open: CastCommand.OpenTab) {
        onRemoteCommand(CastCommand.Transpose(open.transpose))
        onRemoteCommand(CastCommand.Simplify(open.simplify, open.simplifyLevel, open.simplifyCustomization))
        open.useFlats?.let { onRemoteCommand(CastCommand.UseFlats(it)) }
        val instrument = Instrument.entries.firstOrNull { it.firestoreId == open.instrument }
        if (instrument != null) {
            val tuning = ChordTuning.forInstrument(instrument).firstOrNull { it.notes == open.tuning }
            if (tuning != null) onTuningSelected(tuning) else onInstrumentSelected(instrument)
        }
    }

    /**
     * Scrolling is left to the screen. Each command says the value to show, not a change to make, so one
     * that arrives twice does no harm.
     */
    fun onRemoteCommand(command: CastCommand) {
        when (command) {
            is CastCommand.Transpose -> if (source.value?.tab != null) transpose(command.steps - currentTranspose(), save = false)
            is CastCommand.Simplify -> {
                val simplify = if (command.enabled) {
                    PhoneSimplify(
                        level = (command.level ?: SIMPLIFY_START_LEVEL).coerceIn(0, ChordProfile.ORIGINAL_LEVEL),
                        customization = Settings.parseChordCustomization(command.customization),
                    )
                } else {
                    PhoneSimplify(ChordProfile.ORIGINAL_LEVEL, ChordCustomization())
                }
                screen.update { it.copy(phoneSimplify = simplify) }
            }
            is CastCommand.UseFlats -> if (command.enabled != state.value.chords.useFlats) onUseFlatsToggled(command.enabled, UseFlatsToggleLocation.Remote)
            is CastCommand.Autoscroll -> {
                command.mode?.let(::onAutoscrollModeChange)
                command.speed?.let {
                    onAutoscrollSliderValueChange(it.coerceIn(0f, 1f))
                    onAutoscrollSliderValueChangeFinished()
                }
                command.running?.let(::runAutoscrollHere)
            }
            is CastCommand.Zoom -> {
                val current = screen.value.shownFontSizeSp
                if (current > 0f) {
                    onZoom(command.fontSizeSp / current)
                    onZoomFinished()
                }
            }
            is CastCommand.ContentFallback -> if (command.tabId == resolvedTabId) {
                copyFromPhone.value = Tab(
                    tabId = command.tabId,
                    songName = command.songName,
                    artistName = command.artistName,
                    type = command.tabType,
                    instrument = command.tabInstrument,
                    tuning = command.tuning ?: TabTuning.Standard.notes,
                    capo = command.capo,
                    content = command.markup,
                )
            }
            is CastCommand.PinChords -> onChordsPinnedToggled(command.chords.isNotEmpty(), landscape = true)  // a TV is landscape
            else -> Unit
        }
    }

    override fun onCleared() {
        stopMicrophone()
        cast?.tabScreenShown(this, false)
        UsageMetrics.tabSessionEnded(
            state = currentDisplayState(),
            flags = UsageMetrics.TabSessionFlags(
                zoomChanged = userAdjustedZoom,
                zoomRestored = zoomRestored,
                autoscrollUsed = autoscrollUsed,
                autoscrollChanged = userAdjustedAutoscroll,
                autoscrollRestored = autoscrollRestored,
            ),
            opened = openContext.takeIf { screen.value.loadingState is LoadingState.Success },
            activity = UsageMetrics.TabActivity(
                canRate = state.value.canRate,
                rated = rated,
                transposed = userTransposed,
            ),
            seconds = secondsOpen(),
        )
    }
}

/** How many times the TV is asked to open a tab while it starts */
private const val OPEN_ON_TV_ATTEMPTS = 10
/** How long to wait after each ask for the TV to show the tab, in milliseconds */
private const val OPEN_ON_TV_WAIT_MS = 3_000L

/** How long a TV that's already running gets to say what it shows before it's asked to open a tab, in milliseconds */
private const val TV_STATE_WAIT_MS = 1_000L

/** How far the remote's page buttons scroll the TV, in screens: half a page, so the next lines are easy to follow */
private const val CAST_PAGE_FRACTION = 0.45f
/** How much bigger or smaller each zoom from the remote makes the TV's text */
private const val CAST_ZOOM_STEP = 1.1f
