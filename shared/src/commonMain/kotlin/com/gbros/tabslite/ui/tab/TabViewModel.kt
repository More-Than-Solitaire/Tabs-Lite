package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.common.CreateOnWeb
import com.gbros.tabslite.ui.common.createUserPlaylist
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.ChordFollowListener
import com.gbros.tabslite.audio.ChordFollowState
import com.gbros.tabslite.audio.ChordFollowStatus
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.cast.CastUiState
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.Settings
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
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabFile
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.UserFeedback
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.OwnTabStatus
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.ui.common.UserMessage
import kotlin.concurrent.Volatile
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

// font size constraints, measured in sp
private const val MIN_FONT_SIZE_SP = 6f
private const val MAX_FONT_SIZE_SP = 42f

/**
 * Tabs with fewer chords than this aren't worth following along with
 */
private const val MIN_CHORDS_TO_FOLLOW = 4

/**
 * The simplify level chords start at when the user first opens Simplify: majors and minors
 */
private const val SIMPLIFY_START_LEVEL = 1

/**
 * The start of the ID of every tab that came from ultimate-guitar.com
 */
private const val UG_TAB_ID_PREFIX = "7567-"

/**
 * The key [TabViewModel] keeps the ID of a playlist entry's tab under in its saved state
 */
private const val SHOWN_TAB_ID_KEY = "shownTabId"

/**
 * The transposition shown: what the user set on this screen ([local]), or else the one saved for
 * the tab
 */
private fun shownTranspose(local: Int?, saved: Int?): Int = local ?: saved ?: 0

/**
 * Whether the tab is one people rate: private tabs aren't
 */
private val Tab?.isRated: Boolean get() = this?.isPrivate != true

/**
 * The user playlist a tab was opened from
 */
data class TabPlaylistUiState(
    val title: String = "",
    val nextEntryId: Int? = null,
    val previousEntryId: Int? = null,
)

data class AutoscrollUiState(
    val paused: Boolean = true,

    /**
     * The speed slider, from 0 (slowest) to 1 (fastest)
     */
    val sliderPosition: Float = 0.5f,

    /**
     * How autoscroll moves: at a set speed, or following the chords being played. Always
     * [AutoscrollMode.Timed] when [canFollowChords] is false or the microphone isn't available.
     */
    val mode: AutoscrollMode = AutoscrollMode.Timed,

    /**
     * Whether this tab has enough chords to follow along with
     */
    val canFollowChords: Boolean = false,

    /**
     * How sure chord following is of the position, or null when not following
     */
    val followStatus: ChordFollowStatus? = null,

    /**
     * How opaque the autoscroll button is while autoscroll runs, from 0 (hidden, and taps pass
     * through it) to 1. A Tabs Lite Pro setting, so the default without Pro.
     */
    val buttonOpacity: Float = Settings().autoscrollButtonOpacity,

    /**
     * Whether the user wants the status and navigation bars hidden while autoscroll runs. A Tabs
     * Lite Pro setting, so always false without Pro.
     */
    val hideSystemBars: Boolean = Settings().autoscrollHideSystemBars,
) {
    /**
     * Whether the status and navigation bars should be hidden now
     */
    val systemBarsHidden: Boolean get() = hideSystemBars && !paused

    /**
     * The delay between 1px scrolls for [sliderPosition], or null with the slider at the bottom,
     * which stops scrolling without pausing autoscroll
     */
    val delayMs: Float? get() = autoscrollDelayMs(sliderPosition)
}

/**
 * Where on the tab screen the user switched between sharps and flats
 */
enum class UseFlatsToggleLocation(
    /** What usage metrics call this place. Saved queries use it, so it doesn't follow the constant's name. */
    val metricName: String,
) {
    /** The chord sheet shown when a chord is tapped */
    ChordSheet("ChordSheet"),

    /** The tab's three-dot menu */
    Menu("Menu"),

    /** The phone's remote, while it controls a TV */
    Remote("Remote"),
}

/**
 * How chords are shown, and the chord diagrams pinned to the top of the tab
 */
data class TabChordsUiState(
    val instrument: Instrument = Settings().instrument,

    /**
     * The tuning chords are shown in, or null for an instrument without strings (piano)
     */
    val tuning: ChordTuning? = ChordTuning.standard(Settings().instrument),
    val useFlats: Boolean = Settings().useFlats,

    /**
     * How chord and note names are shown. Chord names in the state are always English; this only
     * changes how they're drawn.
     */
    val chordNotation: ChordNotation = Settings().chordNotation,

    /**
     * Whether the user has Tabs Lite Pro, which the Pro instruments and tunings need
     */
    val isPlus: Boolean = false,

    /**
     * Whether Pro features are shown at all. Without Pro in this edition, the Pro instruments and
     * tunings are hidden rather than locked.
     */
    val proAvailable: Boolean = true,

    /**
     * Whether the user wants chord diagrams pinned to the top in portrait (tabs without chords show
     * none anyway)
     */
    val pinnedInPortrait: Boolean = Settings().pinChords,

    /**
     * Whether the user wants chord diagrams pinned down the side in landscape
     */
    val pinnedInLandscape: Boolean = Settings().pinChordsInLandscape,

    /**
     * How many chords wide the user made the pinned chords in landscape, or null for as many as it
     * takes to fit them ([TabPageLayout.chordRailColumns])
     */
    val pinnedColumns: Int? = Settings().pinnedChordColumns,

    /**
     * One shape for each chord in the tab, for a stringed instrument
     */
    val pinnedVariations: List<ChordVariation> = emptyList(),

    /**
     * One voicing for each chord in the tab, for piano
     */
    val pinnedPianoChords: List<PianoChordVoicing> = emptyList(),
    val simplify: SimplifyChordsUiState = SimplifyChordsUiState(),
) {
    /**
     * The instruments the chord sheet offers: Pro ones are marked (and locked without Pro), or left
     * out without Pro in this edition
     */
    val instrumentOptions: List<Instrument> get() = Instrument.entries.filter { proAvailable || !it.isPlus }

    /**
     * The tunings the chord sheet offers for [instrument], with Pro ones left out as for [instrumentOptions]
     */
    val tuningOptions: List<ChordTuning> get() = ChordTuning.forInstrument(instrument).filter { proAvailable || !it.isPlus }

    /**
     * Whether the user wants the chords pinned in a [landscape] window ([TabPageLayout.isLandscape])
     * or a portrait one
     */
    fun isPinned(landscape: Boolean): Boolean = if (landscape) pinnedInLandscape else pinnedInPortrait
}

/**
 * How far chords are simplified
 */
data class SimplifyChordsUiState(
    /**
     * The simplify slider, from 0 (majors only) to [ChordProfile.ORIGINAL_LEVEL] (every chord as written)
     */
    val level: Int = Settings().chordSimplifyLevel,

    /**
     * Whether the user's changes to the level's chords are shown. Anyone can turn them on, but
     * they only apply with Tabs Lite Pro.
     */
    val customize: Boolean = Settings().chordSimplifyCustom,
    val customization: ChordCustomization = Settings().chordCustomization,
    val isPlus: Boolean = false,

    /**
     * Whether Pro features are shown at all. Without Pro in this edition, customizing the level's
     * chords is hidden rather than locked.
     */
    val proAvailable: Boolean = true,

    /**
     * How the example chord names are written
     */
    val notation: ChordNotation = Settings().chordNotation,

    /**
     * Whether a phone chose how far to simplify, on a TV it casts to. Its changes to the level apply
     * whether or not the TV has Tabs Lite Pro.
     */
    val fromPhone: Boolean = false,
) {
    private val customizationApplies: Boolean get() = customize && (isPlus || fromPhone)

    /**
     * The chords the checkboxes show: the level's chords with the user's changes on top
     */
    val customProfile: ChordProfile get() = customization.applyTo(ChordProfile.forLevel(level))

    /**
     * Whether the user's changes apply and change what the slider's level keeps, so the level is
     * shown as custom
     */
    val isCustom: Boolean get() = customizationApplies && customization.changes(level)

    /**
     * Whether chords are shown other than as written
     */
    val active: Boolean get() = ChordProfile.effective(level, customization.takeIf { customizationApplies }) != null

    /**
     * Whether customizing the level's chords (a Pro feature) is shown, locked or not
     */
    val showCustomize: Boolean get() = proAvailable
}

/**
 * The sheet showing every shape of a chord the user tapped
 */
data class ChordDetailsUiState(
    val chord: String,

    /**
     * The chord's shapes, or [simplerChord]'s if it has none. Empty once loaded if there are no
     * shapes for either.
     */
    val variations: List<ChordVariation> = emptyList(),

    /**
     * The simpler chord whose shapes are shown because there are none for [chord], or null
     */
    val simplerChord: String? = null,

    /**
     * Whether the developer was told there are no shapes for [chord]
     */
    val missingReported: Boolean = false,
    val pianoVoicings: List<PianoChordVoicing> = emptyList(),
    val loadingState: LoadingState = LoadingState.Loading,
)

data class AddToPlaylistUiState(
    val playlists: List<Playlist> = emptyList(),

    /**
     * The playlist the tab will be added to: the one the user picked, or else the first one
     */
    val selected: Playlist? = null,
)

/**
 * Casting the tab to a TV running Tabs Lite (Google Cast)
 *
 * @param available Whether to offer the Cast button: the full edition on a phone with Google Play
 * services, with Tabs Lite Pro
 * @param remote Set while connected to a TV: the tab screen then is a remote for it
 */
data class TabCastUiState(
    val available: Boolean = false,
    val remote: TabRemoteUiState? = null,
)

/**
 * The TV this phone controls, and what it shows ([tv] is null until it has said anything)
 *
 * @param connecting The session is still starting, while the TV app opens, so nothing can be sent yet
 * @param reconnecting The link to the TV dropped and may come back by itself
 * @param problem Why the TV doesn't show the tab, once waiting for it has been given up
 */
data class TabRemoteUiState(
    val tvName: String,
    val tv: CastTvMessage.State? = null,
    val connecting: Boolean = false,
    val reconnecting: Boolean = false,
    val problem: Message? = null,
) {
    /** Whether the TV shows a tab and can be told what to do with it */
    val ready: Boolean get() = tv?.tabId != null && !reconnecting

    /** Whether asking the TV again may help. Without the app it takes a new session, after installing it. */
    val canRetry: Boolean get() = problem != null && problem != Message.CastAppMissing && !reconnecting

    /** Whether the TV shows another tab than [tabId], this screen's, since somebody picked it there */
    fun showsAnotherTab(tabId: String?): Boolean = tv?.tabId != null && tv.tabId != tabId
}

/**
 * What the tab screen shows
 */
/**
 * Whether something of the signed in user's about a tab (their note) has loaded
 */
enum class NoteState {
    Loading,

    /** Loaded, or nothing to load (nobody signed in) */
    Loaded,

    /** Loading failed; it can be tried again ([TabViewModel.onRetryNote]) */
    Failed,
}

data class TabUiState(
    val loadingState: LoadingState = LoadingState.Loading,

    /**
     * Whether the tab shown is being downloaded again because the user asked
     */
    val isReloading: Boolean = false,

    /**
     * The tab, once it's stored (its content may still be downloading)
     */
    val tab: Tab? = null,

    /**
     * The tab's content, transposed, split into blocks to show
     */
    val content: List<TabContentBlock> = emptyList(),

    /**
     * Whether the tab has chords to transpose or pin (bass and drum tabs usually don't)
     */
    val hasChords: Boolean = true,

    /**
     * The names of the chords in the tab as it's shown, each once, in the order the song plays them
     */
    val chordNames: List<String> = emptyList(),
    val transpose: Int = 0,
    val isFavorite: Boolean = false,

    /**
     * The song's versions of the same type as this tab
     */
    val songVersions: List<Tab> = emptyList(),

    /**
     * The user playlist this tab was opened from, or null if it wasn't opened from one
     */
    val playlist: TabPlaylistUiState? = null,

    /**
     * How many stars the signed in user rated this tab with, if they have
     */
    val myRating: Int? = null,
    val canRate: Boolean = false,

    /**
     * The signed in user's private note on this tab, if they've written one. Only known once
     * [noteState] is [NoteState.Loaded]: until then null doesn't mean there's no note.
     */
    val myNote: String? = null,

    /**
     * Whether the signed in user's note has loaded. The editor is only offered once it has, so a
     * note that didn't load isn't replaced by a new one.
     */
    val noteState: NoteState = NoteState.Loaded,

    /**
     * Whether someone is signed in, which notes need
     */
    val canEditNote: Boolean = false,

    /**
     * Whether the signed-in user wrote this tab
     */
    val isOwnTab: Boolean = false,

    /**
     * Whether the user can change this tab in place (their own private or pending tab), rather than
     * suggesting a fix
     */
    val canEditOwn: Boolean = false,

    /**
     * Whether this edition has accounts. Without them the screen hides the rating row, notes,
     * importing a file, sharing a private tab with people and editing the user's own tab; Edit tab
     * opens the website ([newVersionOnWebUrl], [suggestFixOnWebUrl]) instead of the create screen,
     * and problems are reported by email. The getters below say what to show.
     */
    val accountsAvailable: Boolean = true,

    /**
     * The tab is being submitted for review, or its review cancelled
     */
    val isChangingStatus: Boolean = false,

    /**
     * The user deleted this (their own private) tab, so the screen closes
     */
    val isTabDeleted: Boolean = false,

    val fontSizeSp: Float = 14f,
    val fontStyle: FontStyle = Settings().fontStyle,

    /**
     * What a page turner / foot pedal press does. Page turner support is a Tabs Lite Pro feature,
     * so this is [PageTurnerMode.Off] without Pro.
     */
    val pageTurnerMode: PageTurnerMode = PageTurnerMode.Off,

    val autoscroll: AutoscrollUiState = AutoscrollUiState(),
    val chords: TabChordsUiState = TabChordsUiState(),

    /**
     * The chord sheet, or null if it isn't open
     */
    val chordDetails: ChordDetailsUiState? = null,
    val addToPlaylist: AddToPlaylistUiState = AddToPlaylistUiState(),

    /**
     * The chords in this tab in playing order, for following along
     */
    val chordSequence: ChordSequence = ChordSequence.EMPTY,

    /**
     * The chord being played while following chords, or null when not following
     */
    val currentChord: ChordEvent? = null,

    /**
     * A message to show the user once (e.g. the result of a PDF export), cleared once shown
     */
    val userMessage: UserMessage? = null,

    /**
     * Whether this TV shows a copy of the tab that the phone sent, because it can't load the tab
     * itself. It isn't stored, so it can't go in Favorites.
     */
    val isCopyFromPhone: Boolean = false,

    /** Casting to a TV */
    val cast: TabCastUiState = TabCastUiState(),

    /**
     * The signed in account's email address, which the feedback form starts with, or null
     */
    val accountEmail: String? = null,
) {
    /**
     * Whether the screen should be listening to the microphone: chord following is on and playing
     */
    val wantsMicrophone: Boolean get() = autoscroll.mode == AutoscrollMode.FollowChords && !autoscroll.paused

    /**
     * Whether the "your rating" row is shown under the tab: not for private tabs, and not without
     * accounts, where nothing is rated
     */
    val showRating: Boolean get() = accountsAvailable && tab.isRated

    /**
     * Whether the menu offers a note (or signing in to write one); there are none without accounts
     */
    val showNote: Boolean get() = accountsAvailable

    /**
     * Whether importing a file as a fix or a new version is offered; it needs the create screen,
     * which an edition without accounts doesn't have
     */
    val showImport: Boolean get() = accountsAvailable

    /**
     * Whether the share button opens the private tab's share dialog (inviting people) rather than
     * sharing its link
     */
    val sharesPrivateTab: Boolean get() = accountsAvailable && tab?.isPrivate == true

    /**
     * Where Edit tab's "Add a new version" goes without accounts (the website), or null for the
     * app's own create screen
     */
    val newVersionOnWebUrl: String? get() = tab?.takeIf { !accountsAvailable }?.let { CreateOnWeb.newVersion(it.songId, it.tabId) }

    /**
     * Where Edit tab's "Suggest a fix" goes without accounts (the website), or null for the app's
     * own create screen
     */
    val suggestFixOnWebUrl: String? get() = tab?.takeIf { !accountsAvailable }?.let { CreateOnWeb.suggestFix(it.songId, it.tabId) }

    /**
     * Whether Report a problem is an email to support (without accounts) rather than the feedback form
     */
    val reportsProblemsByEmail: Boolean get() = !accountsAvailable
}

/**
 * A tab, opened by its ID ([tabId]) or from a playlist entry ([entryId])
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TabViewModel(
    private val tabId: String?,
    private val entryId: Int?,
    /**
     * The font size the tab starts at, unless a zoom level is saved for it
     */
    private val defaultFontSize: Float,
    private val tabs: TabRepository,
    private val playlists: PlaylistRepository,
    private val account: AccountRepository,
    private val settings: SettingsRepository,
    /**
     * The microphone, for following the chords being played; null if the screen can't listen
     */
    private val audioInput: AudioInput? = null,
    /**
     * Where downloads, parsing, PDF writing and listening run
     */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val feedback: FeedbackSender,
    /**
     * The files the user picks to export the tab to
     */
    private val documents: DocumentFiles,
    private val pdfWriter: TabPdfWriter,
    /**
     * Whether the tab was opened from an invite link to a private tab, which the user can't read
     * until they join it
     */
    private val openedWithInvite: Boolean = false,
    /**
     * Where the tab was opened from, for usage metrics. Null for a playlist entry means the playlist
     * it's in; otherwise null means a link.
     */
    private val openedFrom: UsageMetrics.TabSource? = null,
    /** The link to a TV, if this build can cast */
    private val cast: CastRepository? = null,
    /**
     * What the screen keeps when the app's process is stopped: the tab a playlist entry resolved to, since the entry
     * can be gone when the screen comes back (Popular replaces its entries at every launch)
     */
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {

    //#region state

    /**
     * What the user has changed on this screen that isn't stored anywhere
     */
    private data class ScreenState(
        val loadingState: LoadingState = LoadingState.Loading,

        /**
         * The transposition the user set on this screen, or null if they haven't. It's shown
         * instead of the saved one, which is written asynchronously (so quick taps would build on a
         * stale value), can't be saved when the tab is neither in Favorites nor opened from a
         * playlist, and is deleted when the tab leaves Favorites.
         */
        val localTranspose: Int? = null,

        /**
         * Whether the tab is in Favorites, set when the user toggles it until the stored value
         * catches up, so the button responds at once
         */
        val localFavorite: Boolean? = null,

        /**
         * Whether adding the tab to Favorites or removing it is being saved. Taps meanwhile (a
         * double tap) are ignored.
         */
        val favoriteWriteInFlight: Boolean = false,
        val fontSizeSp: Float,
        val autoscroll: AutoscrollUiState = AutoscrollUiState(),

        /**
         * The chord shown in the chord sheet, or null if it's closed
         */
        val chordDetailsChord: String? = null,

        /**
         * The instrument the user picked while viewing this tab, if they did
         */
        val instrumentChosenHere: Instrument? = null,
        val selectedPlaylist: Playlist? = null,
        val myRating: Int? = null,
        val myNote: String? = null,
        // unknown until the note's loader starts, which says Loaded if there's nobody to load it for
        val noteState: NoteState = NoteState.Loading,
        val userMessage: UserMessage? = null,

        /**
         * Whether the microphone was refused or couldn't be opened while this tab was open, which
         * falls back to timed autoscroll until the user picks chord following again
         */
        val microphoneUnavailable: Boolean = false,

        /**
         * Whether a listener is running. Positions posted by a listener that has just been stopped
         * can arrive late, so they're only shown while this is true.
         */
        val listening: Boolean = false,
        val followState: ChordFollowState? = null,
        val changingStatus: Boolean = false,

        /** Whether the shown tab is being downloaded again because the user asked */
        val reloading: Boolean = false,
        val deleted: Boolean = false,

        /**
         * On a TV, how the phone that opened this tab simplifies chords. Shown instead of the TV's own
         * setting, which stays as it is, until it's changed on the TV.
         */
        val phoneSimplify: PhoneSimplify? = null,
    )

    private data class PhoneSimplify(val level: Int, val customization: ChordCustomization) {
        val profile: ChordProfile? get() = ChordProfile.effective(level, customization)
    }

    private val screen = MutableStateFlow(ScreenState(fontSizeSp = defaultFontSize))

    /** Whether the user is looking at this screen, rather than at another one on top of it or another app */
    private val screenShown = MutableStateFlow(false)

    /**
     * The stored tab, with the transposition saved for it and the playlist entry it was opened from
     */
    private data class Source(val tab: Tab?, val savedTranspose: Int?, val entry: PlaylistEntry?)

    /**
     * On a TV, the tab as the phone sent it, when the TV can't load it (a private tab, say). Only
     * kept here, never stored.
     */
    private val copyFromPhone = MutableStateFlow<Tab?>(null)

    /**
     * The ID of the tab shown, once it's known: [tabId], or the tab the playlist entry holds. Once
     * resolved it stays, so the tab is still shown when its entry goes (removed from the playlist, the
     * playlist deleted, or Popular refreshed, which replaces all its entries), and it's kept in
     * [savedState] for when the screen comes back after the app's process was stopped.
     */
    private val shownTabId = MutableStateFlow(tabId ?: entryId?.let { savedState.get<String>(SHOWN_TAB_ID_KEY) })

    private fun tabWithFavoriteTranspose(tabId: String?): Flow<Source> = if (tabId == null) {
        flowOf(Source(null, null, null))
    } else {
        playlists.observeTabWithFavoriteTranspose(tabId).map { ft -> Source(ft?.tab, ft?.transpose, null) }
    }

    private val storedSource: Flow<Source> = when (entryId) {
        null -> tabWithFavoriteTranspose(tabId)
        else -> flow {
            // the transposition saved in the entry, while it was there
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

    private val source: StateFlow<Source?> = combine(storedSource, copyFromPhone) { stored, copy ->
        if (copy != null && stored.tab?.content.isNullOrEmpty()) Source(copy, null, null) else stored
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The playlist entry the shown tab is from: null once the entry is gone, or if it wasn't opened
     * from one. Before anything is shown, the one it was opened with.
     */
    private fun currentEntryId(): Int? {
        val shown = source.value
        return if (shown?.tab == null) entryId else shown.entry?.entryId
    }

    // the shown tab's, rather than its entry's, so the heart still works once the entry is gone
    private val isFavorite: StateFlow<Boolean> = shownTabId
        .flatMapLatest { id -> if (id == null) flowOf(false) else playlists.observeIsFavorite(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private fun currentTranspose(): Int = shownTranspose(screen.value.localTranspose, source.value?.savedTranspose)

    /**
     * Makes the transposition writes run one at a time, so the last one saves the latest value
     */
    private val transposeWrites = Mutex()

    /**
     * The tab's content after transposition (of both tablature fret numbers and chords), useFlats
     * and simplifying chords
     */
    private data class TransposedContent(val text: String, val content: TabContent, val notation: ChordNotation)

    private data class ContentOptions(
        val content: String,
        val transpose: Int,
        val useFlats: Boolean,
        val simplify: ChordProfile?,
        val notation: ChordNotation,
    )

    private val phoneSimplify: Flow<PhoneSimplify?> = screen.map { it.phoneSimplify }.distinctUntilChanged()

    private val transposed: StateFlow<TransposedContent?> = combine(
        source,
        screen.map { it.localTranspose }.distinctUntilChanged(),
        settings.observe { it.useFlats },
        combine(settings.settings, account.isPlus, phoneSimplify) { settings, isPlus, phone ->
            if (phone != null) phone.profile else settings.chordProfile(isPlus)
        }.distinctUntilChanged(),
        settings.observe { it.chordNotation },
    ) { source, localTranspose, useFlats, simplify, notation ->
        ContentOptions(source?.tab?.content.orEmpty(), shownTranspose(localTranspose, source?.savedTranspose), useFlats, simplify, notation)
    }.distinctUntilChanged().mapLatest { (content, transpose, useFlats, simplify, notation) ->
        // mapLatest, so quick taps on transpose drop the work for values they've already passed
        // transposing first, so a simplified chord is spelled like the transposed one
        val transposedText = TabContent.transpose(content, transpose, useFlats)
        val text = if (simplify == null) transposedText else TabContent.simplify(transposedText, simplify)
        TransposedContent(text, TabContent(text, notation), notation)
    }.flowOn(ioDispatcher).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The instrument chords are shown for, with the tuning chosen for it (null for piano)
     */
    private data class InstrumentChoice(val instrument: Instrument, val tuning: ChordTuning?)

    /**
     * The instrument from the settings, except that ukulele chord tabs show ukulele chords to
     * someone who'd otherwise see guitar ones, until they pick an instrument here. Pro instruments
     * and tunings fall back to guitar and the standard tuning without Tabs Lite Pro.
     */
    private val instrument: Flow<InstrumentChoice> = combine(
        settings.settings,
        account.isPlus,
        source.map { it?.tab?.tabType }.distinctUntilChanged(),
        screen.map { it.instrumentChosenHere }.distinctUntilChanged(),
    ) { settings, isPlus, tabType, chosenHere ->
        val preferred = chosenHere
            ?: if (tabType == TabType.Ukulele && settings.instrument == Instrument.Guitar) Instrument.Ukulele else settings.instrument
        val instrument = if (preferred.isPlus && !isPlus) Instrument.Guitar else preferred
        InstrumentChoice(instrument, settings.chordTuning(instrument, isPlus))
    }.distinctUntilChanged()

    private val tuning: Flow<ChordTuning?> = instrument.map { it.tuning }.distinctUntilChanged()

    /**
     * One diagram for each chord in the tab: shapes for a stringed instrument, voicings for piano
     */
    private data class PinnedChords(val variations: List<ChordVariation> = emptyList(), val pianoVoicings: List<PianoChordVoicing> = emptyList())

    // while the phone controls a TV, the chords the TV shows: they may be in another key, or simplified or
    // spelled differently, or be another tab's
    private val shownChords: Flow<List<String>> = combine(
        transposed.map { it?.content?.chords?.toList().orEmpty() },
        cast?.tvState ?: flowOf(null),
    ) { own, tv -> tv?.chords ?: own }.distinctUntilChanged()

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

    private val chordDetails: Flow<ChordDetailsUiState?> = combine(
        screen.map { it.chordDetailsChord }.distinctUntilChanged(),
        tuning,
    ) { chord, tuning -> chord to tuning }.flatMapLatest { (chord, tuning) ->
        when {
            chord == null -> flowOf(null)
            tuning == null -> flowOf(ChordDetailsUiState(chord, pianoVoicings = PianoChord.voicings(chord).orEmpty(), loadingState = LoadingState.Success))
            else -> fretted(chord, tuning)
        }
    }.flowOn(ioDispatcher)

    /**
     * The chord sheet for [chord] in [tuning]: loading, then its shapes, or a simpler chord's if the
     * server has none for it
     */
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

    /**
     * How chords are shown: everything about them but the chords themselves
     */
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
            simplify = simplifyUiState(settings, isPlus, phoneSimplify),
        )
    }

    /**
     * What the screen shows about chords, with the chord sheet if it's open
     */
    private data class ChordsPart(val chords: TabChordsUiState, val details: ChordDetailsUiState?)

    private val chordsPart: Flow<ChordsPart> = combine(chordSettings, pinnedChords, chordDetails) { chords, pinned, details ->
        ChordsPart(chords.copy(pinnedVariations = pinned.variations, pinnedPianoChords = pinned.pianoVoicings), details)
    }

    /**
     * The simplify sheet's state. Custom changes saved before the slider followed them (or by an
     * older version) are shown at the level they amount to.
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

    /**
     * The playlist an entry is in, and its neighbours there
     */
    private data class PlaylistLinks(val playlistId: Int, val nextEntryId: Int?, val previousEntryId: Int?)

    private val playlist: Flow<TabPlaylistUiState?> = source
        .map { it?.entry?.let { entry -> PlaylistLinks(entry.playlistId, entry.nextEntryId, entry.prevEntryId) } }
        .distinctUntilChanged()
        .flatMapLatest { links ->
            // Favorites and Popular aren't user playlists, so their entries have no playlist navigation
            if (links == null || links.playlistId <= 0) {
                flowOf(null)
            } else {
                playlists.observePlaylist(links.playlistId).map { p -> TabPlaylistUiState(p?.title.orEmpty(), links.nextEntryId, links.previousEntryId) }
            }
        }

    /**
     * What decides which versions the version picker lists for a tab
     */
    private data class VersionsKey(val songId: String, val type: String, val tabId: String)

    // only versions of the same type, so a chords tab's version picker doesn't list bass or drum tabs,
    // and only the pending, private and taken-down tabs that are this one, the user's own or saved in a playlist
    private val songVersions: Flow<List<Tab>> = combine(
        source.map { it?.tab?.let { tab -> VersionsKey(tab.songId, tab.type, tab.tabId) } }.distinctUntilChanged(),
        account.signedInUid,
    ) { key, uid -> key to uid }
        .flatMapLatest { (key, uid) ->
            if (key == null) {
                flowOf(emptyList())
            } else {
                tabs.observeVersions(key.songId, includeTabId = key.tabId, viewerUid = uid).map { versions -> versions.filter { it.type == key.type } }
            }
        }

    /**
     * What the screen shows about the stored tab, with the transposition saved for it
     */
    private data class TabPart(val state: TabUiState, val savedTranspose: Int?)

    private val tabPart: Flow<TabPart> = combine(source, transposed, isFavorite, songVersions, playlist) { source, transposed, isFavorite, versions, playlist ->
        val content = transposed?.content
        TabPart(
            TabUiState(
                tab = source?.tab,
                content = content?.contentBlocks.orEmpty(),
                // until the content is stored, assume there are chords so the transpose controls don't flicker
                hasChords = content == null || content.contentBlocks.isEmpty() || content.chords.isNotEmpty(),
                chordNames = content?.chords?.toList().orEmpty(),
                isFavorite = isFavorite,
                songVersions = versions,
                playlist = playlist,
            ),
            source?.savedTranspose,
        )
    }

    /**
     * What the screen shows that isn't about this tab: the user's settings, account and playlists
     */
    private data class UserPart(
        val fontStyle: FontStyle,
        val autoscrollButtonOpacity: Float,
        val autoscrollHideSystemBars: Boolean,
        val pageTurnerMode: PageTurnerMode,
        val signedInUid: String?,
        val email: String?,
        val playlists: List<Playlist>,
    )

    private val userPart: Flow<UserPart> = combine(settings.settings, account.isPlus, account.signedInUid, playlists.observePlaylists(), account.currentUser) { settings, isPlus, uid, allPlaylists, user ->
        UserPart(
            fontStyle = settings.fontStyle,
            // the button opacity, hiding the system bars and the page turner are Tabs Lite Pro settings
            autoscrollButtonOpacity = settings.autoscrollButtonOpacity(isPlus),
            autoscrollHideSystemBars = settings.autoscrollHideSystemBars(isPlus),
            pageTurnerMode = if (isPlus) settings.pageTurnerMode else PageTurnerMode.Off,
            signedInUid = uid,
            email = user?.email,
            playlists = allPlaylists,
        )
    }.distinctUntilChanged()

    //#region chord following

    /**
     * The chords in this tab, as transposed, in playing order
     */
    private val chordSequence: StateFlow<ChordSequence> = transposed
        .map { it?.content?.contentBlocks.orEmpty() }
        .distinctUntilChanged()
        .mapLatest { ChordSequence.from(it) }
        .flowOn(ioDispatcher) // parses every chord in the tab
        .stateIn(viewModelScope, SharingStarted.Eagerly, ChordSequence.EMPTY)

    private val canFollowChords: Flow<Boolean> = chordSequence.map { audioInput != null && it.events.size >= MIN_CHORDS_TO_FOLLOW }.distinctUntilChanged()

    /**
     * The autoscroll mode in effect: chord following only when it's chosen, the tab can be
     * followed and the microphone hasn't been refused
     */
    private val autoscrollMode: StateFlow<AutoscrollMode> = combine(
        settings.observe { it.autoscrollMode },
        canFollowChords,
        screen.map { it.microphoneUnavailable }.distinctUntilChanged(),
    ) { mode, canFollow, unavailable ->
        if (mode == AutoscrollMode.FollowChords && canFollow && !unavailable) AutoscrollMode.FollowChords else AutoscrollMode.Timed
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AutoscrollMode.Timed)

    /**
     * The chords to follow, whether there are enough of them to, and the autoscroll mode in effect
     */
    private data class FollowPart(val sequence: ChordSequence, val canFollow: Boolean, val mode: AutoscrollMode)

    private val followPart: Flow<FollowPart> = combine(chordSequence, canFollowChords, autoscrollMode, ::FollowPart)

    private var listener: ChordFollowListener? = null
    private var listenJob: Job? = null
    @Volatile private var followIndex = 0
    private var followStarted: TimeMark? = null
    @Volatile private var chordsFollowed = 0
    @Volatile private var keyOffsetFound = false

    //#endregion

    private val baseState: StateFlow<TabUiState> = combine(tabPart, chordsPart, userPart, followPart, screen) { tabPart, chordsPart, user, follow, screen ->
        val followState = screen.followState.takeIf { screen.listening }
        val signedIn = user.signedInUid != null
        val tab = tabPart.state.tab
        tabPart.state.copy(
            // content means the tab loaded, even if a reload is in progress or failed
            loadingState = if (tabPart.state.content.isNotEmpty()) LoadingState.Success else screen.loadingState,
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
            isChangingStatus = screen.changingStatus,
            isTabDeleted = screen.deleted,
            fontSizeSp = screen.fontSizeSp,
            fontStyle = user.fontStyle,
            pageTurnerMode = user.pageTurnerMode,
            autoscroll = screen.autoscroll.copy(
                mode = follow.mode,
                canFollowChords = follow.canFollow,
                followStatus = followState?.status,
                buttonOpacity = user.autoscrollButtonOpacity,
                hideSystemBars = user.autoscrollHideSystemBars,
            ),
            chords = chordsPart.chords,
            chordDetails = chordsPart.details,
            addToPlaylist = AddToPlaylistUiState(user.playlists, screen.selectedPlaylist ?: user.playlists.firstOrNull()),
            chordSequence = follow.sequence,
            currentChord = followState?.let { follow.sequence.events.getOrNull(it.eventIndex) },
            userMessage = screen.userMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TabUiState(fontSizeSp = defaultFontSize, accountsAvailable = account.accountsAvailable))

    /** Why the TV doesn't show this tab, once waiting for it has been given up */
    private val castProblem = MutableStateFlow<Message?>(null)

    private val castPart: Flow<TabRemoteUiState?> = if (cast == null) {
        flowOf(null)
    } else {
        combine(cast.uiState, cast.tvState, castProblem) { ui, tv, problem ->
            when (ui) {
                // the remote opens at once, rather than after the seconds the TV app takes to open
                is CastUiState.Connecting -> TabRemoteUiState(ui.tvName, connecting = true)
                is CastUiState.Connected -> TabRemoteUiState(ui.tvName, tv, problem = problem)
                is CastUiState.Reconnecting -> TabRemoteUiState(ui.tvName, tv, reconnecting = true)
                else -> null
            }
        }
    }

    val state: StateFlow<TabUiState> = combine(baseState, castPart, copyFromPhone) { base, remote, copy ->
        base.copy(
            isCopyFromPhone = copy != null && base.tab == copy,
            cast = TabCastUiState(available = cast?.available == true && base.chords.isPlus, remote = remote),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TabUiState(fontSizeSp = defaultFontSize, accountsAvailable = account.accountsAvailable))

    //#endregion

    //#region loading

    /**
     * The tab's ID, resolved from the playlist entry if it was opened from one
     */
    private val resolvedTabId: String? get() = shownTabId.value

    private suspend fun resolveTabId(): String? {
        shownTabId.value?.let { return it }
        return entryId?.let { playlists.entryTabId(it) }?.also { id -> shownTabId.compareAndSet(null, id) }
    }

    /**
     * How a load ended: what the screen shows, and what usage metrics record
     */
    private data class LoadResult(val loadingState: LoadingState, val outcome: UsageMetrics.Outcome)

    /**
     * @param showResult Whether to show that the tab is loading over its content, and how it went
     */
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
            val opened = openContext
            UsageMetrics.tabLoaded(result.outcome, started.elapsedNow().toDouble(DurationUnit.MILLISECONDS), opened)
            if (opened != null && !openReported) {
                openReported = true
                UsageMetrics.tabOpened(opened, result.outcome, openedTabType)
            }
            val message = if (showResult) reloadMessage(result.loadingState) else null
            screen.update { it.copy(loadingState = result.loadingState, reloading = false, userMessage = message ?: it.userMessage) }
        }
    }

    private fun reloadMessage(result: LoadingState): UserMessage = when (result) {
        is LoadingState.Error -> UserMessage(result.message, listOf(result.errorDetails), isError = true)
        else -> UserMessage(Message.TabReloaded)
    }

    /**
     * Make sure the tab is stored with its content, downloading it if it isn't or if [forceReload]
     */
    private suspend fun fetch(forceReload: Boolean): LoadResult {
        val id = resolveTabId()
        if (id == null) {
            ErrorReports.problem(TAG, "Couldn't get the tab for $logName", "tab.load.no_id")
            val error = if (entryId != null) LoadingState.Error(Message.TabLoadFromPlaylistUnexpectedError) else LoadingState.Error(Message.TabLoadUnexpectedError, "tabId and entryId both null")
            return LoadResult(error, UsageMetrics.Outcome.ERROR)
        }
        if (openContext == null) openContext = loadOpenContext(id)
        val tab = tabs.load(id, forceDownload = forceReload, viewerUid = account.signedInUid.value)
        openedTabType = tab.type
        refreshVersions(tab, force = forceReload)
        return LoadResult(LoadingState.Success, UsageMetrics.Outcome.SUCCESS)
    }

    /**
     * What to show and record when loading the tab failed with [ex], reporting it if it's unexpected
     */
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

    private fun notFound(ex: NotFoundException): LoadResult = when {
        resolvedTabId?.startsWith(UG_TAB_ID_PREFIX) == true -> {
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
            // this shouldn't happen. Tabs Lite's own tabs are only ever opened from IDs the app got from Firestore.
            ErrorReports.unexpected(TAG, "$logName not found", ex, "tab.load.not_found", ErrorReports.tags("tab_id" to resolvedTabId))
            val error = if (entryId != null) LoadingState.Error(Message.TabPlaylistEntryNotFound) else LoadingState.Error(Message.TabNotFound)
            LoadResult(error, UsageMetrics.Outcome.ERROR)
        }
    }

    /**
     * What the logs call this tab
     */
    private val logName: String get() = "tab $resolvedTabId / playlist entry $entryId"

    /**
     * Fill the version picker: store the other versions of [tab]'s song if they're missing, or if
     * [force] (the user pulled to refresh). If that fails the picker just lists fewer versions, so
     * it doesn't affect the tab's loading state.
     */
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

    /**
     * Make sure the shapes of [chords] in [tuning] are stored, so the chord diagrams can show them
     */
    private fun downloadChords(chords: List<String>, tuning: ChordTuning) {
        if (chords.isEmpty()) return
        viewModelScope.launch(ioDispatcher) { fetchChords(chords, tuning) }
    }

    /**
     * [TabRepository.downloadChords] for this tab, with nothing in the result if it failed
     */
    private suspend fun fetchChords(chords: List<String>, tuning: ChordTuning): Map<String, TabRepository.ChordShapes> = try {
        tabs.downloadChords(chords, tuning, source.value?.tab?.tabId ?: resolvedTabId)
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't download chords $chords for ${tuning.instrument} in ${tuning.notes}", ex)
        emptyMap()
    }

    //#endregion

    //#region usage metrics

    @Volatile private var userAdjustedZoom = false
    @Volatile private var userAdjustedAutoscroll = false
    @Volatile private var zoomRestored = false
    @Volatile private var autoscrollRestored = false
    @Volatile private var autoscrollUsed = false
    @Volatile private var rated = false
    @Volatile private var userTransposed = false

    /**
     * Where the tab was opened from and what was known about it then, once the first load has started
     */
    @Volatile private var openContext: UsageMetrics.TabOpenContext? = null
    @Volatile private var openReported = false
    @Volatile private var openedTabType: String? = null

    /**
     * When this screen opened, for how long the tab was viewed
     */
    private val screenOpened = TimeSource.Monotonic.markNow()

    private fun secondsOpen(): Double = screenOpened.elapsedNow().toDouble(DurationUnit.SECONDS)

    /**
     * Where the tab with [tabId] was opened from, whether it was saved on the device, and which of
     * the user's lists it's in
     */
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

    private fun currentDisplayState(): UsageMetrics.TabDisplayState {
        val screen = screen.value
        return UsageMetrics.TabDisplayState(
            fontSizeSp = screen.fontSizeSp,
            defaultFontSizeSp = defaultFontSize,
            autoscrollSliderPosition = screen.autoscroll.sliderPosition,
            autoscrollDelayMs = screen.autoscroll.delayMs,
        )
    }

    //#endregion

    //#region event handling

    /**
     * Write the tab to [exportFile] (a document the platform's file picker returned, see
     * [DocumentFiles]) in [format], as it's shown (transposed, with chords simplified)
     */
    fun onExport(format: TabFileFormat, exportFile: String) {
        val tab = source.value?.tab
        val songName = tab?.songName.orEmpty()
        val artistName = tab?.artistName.orEmpty()
        val capo = tab?.capo ?: 0
        val content = transposed.value?.text.orEmpty()
        val notation = transposed.value?.notation ?: ChordNotation.English
        val isPdf = format == TabFileFormat.Pdf
        viewModelScope.launch(ioDispatcher) {
            val message = try {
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
                // don't leave an empty or partial file behind
                try {
                    documents.delete(exportFile)
                } catch (deleteEx: Exception) {
                    AppLog.w(TAG, "Couldn't delete incomplete $format export", deleteEx)
                }
                UserMessage(if (isPdf) Message.PdfExportFailed else Message.ExportFailed, isError = true)
            }
            screen.update { it.copy(userMessage = message) }
        }
    }

    /**
     * Send the problem the user reported with this tab from its menu, with [screenshot] of the tab
     * if they kept it. Sent from the remote while casting, it also says how casting stands and has
     * the cast session's ID, which the TV's error reports are tagged with too
     * ([CastRepository.SESSION_TAG]).
     */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) {
        if (message.isBlank()) return
        val tags = UserFeedback.tags(
            signedIn = account.signedInUid.value != null,
            pro = account.isPlus.value,
            "tab_id" to (source.value?.tab?.tabId ?: tabId),
            *castFeedbackTags(),
        )
        viewModelScope.launch {
            val sent = withContext(ioDispatcher) { feedback.send(UserFeedback(message, email, tags), screenshot) }
            screen.update { it.copy(userMessage = UserMessage(if (sent) Message.FeedbackSent else Message.FeedbackFailed)) }
        }
    }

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

    /**
     * Called once the UI has shown the user message, so it isn't shown again
     */
    fun onUserMessageShown() {
        screen.update { it.copy(userMessage = null) }
    }

    /**
     * Transpose the tab by [halfSteps], saving the new transposition with the playlist entry it was
     * opened from, or with the tab in Favorites
     *
     * @param save Whether to save it. A TV doesn't for a tab a phone opened: it doesn't know the
     * playlist entry, so it would change the tab's key in Favorites instead. The phone saves it.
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

    fun onTransposeResetClick() {
        transpose(-currentTranspose())
    }

    fun onTransposeUpClick() {
        transpose(1)
    }

    fun onTransposeDownClick() {
        transpose(-1)
    }

    /**
     * Re-download the tab (the user tapped Reload in its menu, or after an error). If the tab is
     * already shown, [TabUiState.isReloading] is set meanwhile and a message says how it went;
     * otherwise the loading state shows it. Taps while it's reloading are ignored.
     */
    fun onReload() {
        if (screen.value.reloading) return
        load(forceReload = true, showResult = state.value.content.isNotEmpty())
    }

    /**
     * Re-download the tab because the user joined or left it, so it shows what they can read now
     */
    fun onAccessChanged() = load(forceReload = true)

    /**
     * Show the shapes of [chord] in the chord sheet
     */
    fun onChordClick(chord: String) {
        screen.update { it.copy(chordDetailsChord = chord) }
    }

    fun onChordDetailsDismiss() {
        screen.update { it.copy(chordDetailsChord = null) }
    }

    fun onAutoscrollSliderValueChange(newValue: Float) {
        userAdjustedAutoscroll = true
        screen.update { it.copy(autoscroll = it.autoscroll.copy(sliderPosition = newValue)) }
    }

    /**
     * Called when the user lifts their finger after adjusting the autoscroll speed. The position is
     * saved here rather than in [onAutoscrollSliderValueChange] to prevent too many database calls,
     * for this tab and as the "last used" speed that tabs without their own saved speed start from.
     */
    fun onAutoscrollSliderValueChangeFinished() {
        val sliderPosition = screen.value.autoscroll.sliderPosition
        viewModelScope.launch(ioDispatcher) {
            settings.setAutoscrollSpeed(sliderPosition)
            resolveTabId()?.let { id -> tabs.saveAutoscrollPosition(id, sliderPosition) }
        }
        UsageMetrics.tabAutoscrollSpeedChanged(currentDisplayState())
    }

    /**
     * Start or pause autoscroll
     */
    fun onAutoscrollButtonClick() {
        val starting = screen.value.autoscroll.paused
        screen.update { it.copy(autoscroll = it.autoscroll.copy(paused = !starting)) }
        if (starting) {
            autoscrollUsed = true
            UsageMetrics.tabAutoscrollStarted(currentDisplayState(), autoscrollMode.value)
        }
    }

    /**
     * Called when the screen is no longer visible (the user switched apps, locked the phone or
     * opened another screen). Autoscroll pauses so the tab doesn't keep moving out of sight; the
     * user starts it again with the button when they come back.
     */
    fun onScreenHidden() {
        screenShown.value = false
        screen.update { it.copy(autoscroll = it.autoscroll.copy(paused = true)) }
    }

    /**
     * Switch between timed autoscroll and following the chords. Saved for every tab.
     */
    fun onAutoscrollModeChange(mode: AutoscrollMode) {
        if (mode == AutoscrollMode.FollowChords) {
            // picking it again is the way to retry after the microphone was refused
            screen.update { it.copy(microphoneUnavailable = false) }
        }
        viewModelScope.launch { settings.setAutoscrollMode(mode) }
        UsageMetrics.tabAutoscrollModeChanged(mode)
    }

    /**
     * Called with the answer when the microphone permission was asked for to follow chords
     */
    fun onMicrophonePermissionResult(granted: Boolean) {
        if (!granted) {
            screen.update { it.copy(microphoneUnavailable = true, userMessage = UserMessage(Message.ChordFollowNeedsMicrophone, isError = true)) }
        }
    }

    /**
     * Start following the chords through the microphone, from the last known position, or restart
     * if it's already listening. It follows the chords the tab has now, so the screen calls this
     * again when [TabUiState.chordSequence] changes while listening (the tab was transposed, say).
     */
    fun startListening() {
        val input = audioInput ?: return
        val sequence = chordSequence.value
        if (sequence.events.isEmpty()) return
        stopListening()

        val newListener = ChordFollowListener(input, sequence, source.value?.tab?.capo ?: 0, followIndex.coerceIn(0, sequence.events.size - 1))
        listener = newListener
        // drop the position from the last time it listened: it's where the player was then, and
        // showing it first would scroll the tab there before the new one is known
        screen.update { it.copy(listening = true, followState = null) }
        followStarted = TimeSource.Monotonic.markNow()
        listenJob = viewModelScope.launch(ioDispatcher) {
            try {
                newListener.states().collect { followState ->
                    if (followState.eventIndex != followIndex) chordsFollowed++
                    if (followState.keyOffset != null) keyOffsetFound = true
                    followIndex = followState.eventIndex
                    screen.update { it.copy(followState = followState) }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't listen to follow chords", ex)
                screen.update { it.copy(microphoneUnavailable = true, userMessage = UserMessage(Message.ChordFollowMicrophoneError, isError = true)) }
            }
        }
    }

    /**
     * Stop listening to the microphone
     */
    fun stopListening() {
        listenJob?.cancel()
        listenJob = null
        listener = null
        screen.update { it.copy(listening = false, followState = null) }
        followStarted?.let { started ->
            UsageMetrics.tabChordFollowEnded(started.elapsedNow().toDouble(DurationUnit.SECONDS), chordsFollowed, keyOffsetFound)
        }
        followStarted = null
        chordsFollowed = 0
        keyOffsetFound = false
    }

    /**
     * Tell chord following where the player is, e.g. after they scrolled the tab by hand
     *
     * @param eventIndex The index in the chord sequence of the chord the player is at
     */
    fun onFollowPositionSet(eventIndex: Int) {
        followIndex = eventIndex
        listener?.seek(eventIndex)
        // show it at once rather than when the next audio arrives, so the tab doesn't scroll back
        // to the position it had before
        screen.update { s -> s.copy(followState = s.followState?.copy(eventIndex = eventIndex)) }
    }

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

    /**
     * Something of the signed in user's about this tab (their rating, their note), which [fetch]
     * loads and [show] puts on the screen: nothing while it loads or nobody is signed in, with
     * whether it's loaded
     */
    private inner class OwnValue<T>(
        private val name: String,
        private val fetch: suspend (tabId: String) -> T?,
        private val show: (value: T?, state: NoteState) -> Unit,
    ) {
        private var load: Job? = null

        /** The tab and user it's loaded for */
        private var loadedFor: Pair<String, String>? = null

        /**
         * Stop a load in progress, which would overwrite what the user just set
         */
        fun cancelLoad() {
            load?.cancel()
        }

        /**
         * Load it, and again whenever the tab or the user changes
         */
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

        /**
         * Load it again after it failed
         */
        fun retry() = start()

        private fun start() {
            load?.cancel()
            val (id, _) = loadedFor ?: return show(null, NoteState.Loaded)
            show(null, NoteState.Loading)
            load = viewModelScope.launch(ioDispatcher) { fetchAndShow(id) }
        }

        private suspend fun fetchAndShow(tabId: String) {
            try {
                show(fetch(tabId), NoteState.Loaded)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(this@TabViewModel.TAG, "Couldn't load the user's $name for tab $tabId", ex)
                show(null, NoteState.Failed)
            }
        }
    }

    // a rating that didn't load shows as none: rating again replaces it, which is what the user meant
    private val myRating = OwnValue("rating", tabs::myRating) { rating, _ -> screen.update { it.copy(myRating = rating) } }

    /**
     * Rate this tab [stars] (1-5). Shows the new rating right away, and puts the old one back if
     * saving it fails.
     */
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
                val result = tabs.rateTab(tab, stars)
                screen.update { it.copy(myRating = result.stars) }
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

    private val myNote = OwnValue("note", tabs::myNote) { note, state -> screen.update { it.copy(myNote = note, noteState = state) } }

    /**
     * Load the user's note again, after it failed to load
     */
    fun onRetryNote() {
        if (screen.value.noteState == NoteState.Failed) myNote.retry()
    }

    /**
     * Save [text] as the user's private note on this tab; a blank note deletes it. Shows the new
     * note right away, and puts the old one back if saving it fails. Ignored until the note has
     * loaded, since saving would replace a note the user can't see yet.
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

    fun onAddPlaylistDialogPlaylistSelected(selection: Playlist) {
        screen.update { it.copy(selectedPlaylist = selection) }
    }

    /**
     * Add the tab to the playlist selected in the Add to playlist dialog. The selection is read from
     * [screen] first, which has a playlist the user just made before [state] has caught up.
     */
    fun onAddToPlaylist() {
        val playlist = screen.value.selectedPlaylist ?: state.value.addToPlaylist.selected ?: return
        val tab = source.value?.tab ?: return
        val transpose = currentTranspose()
        viewModelScope.launch(ioDispatcher) {
            val canAdd = try {
                playlists.canAdd(playlist.playlistId, tab)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't check whether tab ${tab.tabId} can go in playlist ${playlist.playlistId}", ex, "playlist.edit")
                return@launch
            }
            if (canAdd) {
                // nothing is added if the playlist was deleted meanwhile (by sync, say)
                playlists.edit {
                    if (addToPlaylist(playlist.playlistId, tab.tabId, transpose)) UsageMetrics.playlistTabsAdded("tab", 1)
                }
            } else {
                screen.update { it.copy(userMessage = UserMessage(Message.PrivateTabInSharedPlaylist, isError = true)) }
            }
        }
    }

    //#region the user's own tab

    /**
     * Submit the user's own private tab for review, so everyone can find it once it's approved
     */
    fun onSubmitForReview() = changeOwnTabStatus(OwnTabStatus.Pending)

    /**
     * Take the user's own tab back to private while it's waiting for review
     */
    fun onCancelReview() = changeOwnTabStatus(OwnTabStatus.Private)

    /**
     * Delete the user's own private tab, here and on the server. [TabUiState.isTabDeleted] is set
     * once it's gone, so the screen closes.
     */
    fun onDeleteTab() {
        val tab = source.value?.tab ?: return
        if (!tab.isPrivate || !tab.isWrittenBy(account.signedInUid.value) || screen.value.changingStatus) {
            AppLog.w(TAG, "Delete of tab ${tab.tabId} ignored: not the user's own private tab, or already changing")
            return
        }
        screen.update { it.copy(changingStatus = true) }
        viewModelScope.launch(ioDispatcher) {
            try {
                tabs.deleteOwnTab(tab)
                screen.update { it.copy(deleted = true) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't delete tab ${tab.tabId}", ex, "tab.delete", ErrorReports.tags("tab_id" to tab.tabId))
                screen.update { it.copy(userMessage = UserMessage(Message.TabDeleteFailed, isError = true)) }
            } finally {
                screen.update { it.copy(changingStatus = false) }
            }
        }
    }

    private fun changeOwnTabStatus(status: OwnTabStatus) {
        val tab = source.value?.tab ?: return
        if (!tab.isEditableBy(account.signedInUid.value) || screen.value.changingStatus) {
            AppLog.w(TAG, "Status change of tab ${tab.tabId} ignored: not the user's own private or pending tab, or already changing")
            return
        }
        screen.update { it.copy(changingStatus = true) }
        viewModelScope.launch(ioDispatcher) {
            try {
                // a private tab can't be in a playlist shared with a link, where anyone could see it
                if (status == OwnTabStatus.Private && playlists.isInLinkSharedPlaylist(tab.tabId)) {
                    screen.update { it.copy(userMessage = UserMessage(Message.PrivateTabInSharedPlaylist, isError = true)) }
                } else {
                    tabs.setOwnTabStatus(tab, status)
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't set tab ${tab.tabId} to ${status.serverName}", ex, "tab.set_status", ErrorReports.tags("tab_id" to tab.tabId))
                screen.update { it.copy(userMessage = UserMessage(Message.TabStatusChangeFailed, isError = true)) }
            } finally {
                screen.update { it.copy(changingStatus = false) }
            }
        }
    }

    //#endregion

    fun onCreatePlaylist(title: String, description: String) {
        viewModelScope.launch {
            val playlist = playlists.createUserPlaylist(title, description, from = "tab", logTag = TAG) ?: return@launch
            screen.update { it.copy(selectedPlaylist = playlist) }
        }
    }

    /**
     * The user pinched to zoom by [zoomFactor]
     */
    fun onZoom(zoomFactor: Float) {
        userAdjustedZoom = true
        screen.update { it.copy(fontSizeSp = (it.fontSizeSp * zoomFactor).coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)) }
    }

    /**
     * Called when the user finishes a pinch-zoom gesture. The zoom level is saved for this tab here
     * rather than in [onZoom] to prevent too many database calls.
     */
    fun onZoomFinished() {
        val fontSize = screen.value.fontSizeSp
        viewModelScope.launch(ioDispatcher) {
            resolveTabId()?.let { id -> tabs.saveFontSize(id, fontSize) }
        }
        UsageMetrics.tabZoomFinished(currentDisplayState())
    }

    /**
     * Show chords for [instrument], here and (as the new setting) in other tabs
     */
    fun onInstrumentSelected(instrument: Instrument) {
        screen.update { it.copy(instrumentChosenHere = instrument) }
        viewModelScope.launch { settings.setInstrument(instrument) }
    }

    /**
     * Show chords for [tuning]'s instrument in [tuning], here and (as the new setting) in other tabs
     */
    fun onTuningSelected(tuning: ChordTuning) {
        screen.update { it.copy(instrumentChosenHere = tuning.instrument) }
        viewModelScope.launch {
            settings.setInstrument(tuning.instrument)
            settings.setChordTuning(tuning)
        }
    }

    /**
     * Write chords with flats if [useFlats], otherwise with sharps, here and on the TV this phone controls
     *
     * @param from Where the user flipped it, recorded to see which place people use
     */
    fun onUseFlatsToggled(useFlats: Boolean, from: UseFlatsToggleLocation) {
        UsageMetrics.tabUseFlatsToggled(useFlats, from.metricName)
        // transposing by 0 writes the chord with the right accidental
        screen.update { it.copy(chordDetailsChord = it.chordDetailsChord?.let { chord -> Chord.transposeChord(chord, 0, useFlats) }) }
        viewModelScope.launch { settings.setUseFlats(useFlats) }
        sendToTv(CastCommand.UseFlats(useFlats))
    }

    /**
     * Show chord and note names in [notation]
     */
    fun onChordNotationChange(notation: ChordNotation) {
        viewModelScope.launch { settings.setChordNotation(notation) }
    }

    /**
     * Show tabs in a monospace font (or the modern font), in this tab and in other tabs
     */
    fun onFontStyleChange(style: FontStyle) {
        viewModelScope.launch { settings.setFontStyle(style) }
    }

    /**
     * Pin or unpin the chords in the orientation the screen is in ([landscape] or portrait), in this
     * tab and in other tabs. Each orientation remembers its own choice.
     */
    fun onChordsPinnedToggled(pinChords: Boolean, landscape: Boolean) {
        viewModelScope.launch {
            if (landscape) settings.setPinChordsInLandscape(pinChords) else settings.setPinChords(pinChords)
        }
    }

    /**
     * Make the pinned chords [columns] chords wide in landscape, in this tab and in other tabs
     */
    fun onPinnedChordColumnsChange(columns: Int) {
        viewModelScope.launch { settings.setPinnedChordColumns(columns) }
    }

    /**
     * Simplify chords to a level of the slider, from 0 (majors only) to
     * [ChordProfile.ORIGINAL_LEVEL] (every chord as written), here and in other tabs. Any custom
     * changes are cleared, so the Customize section shows the level's chords.
     */
    fun onSimplifyLevelChange(level: Int) {
        viewModelScope.launch {
            settings.setChordSimplify(level, ChordCustomization())
            screen.update { it.copy(phoneSimplify = null) }
        }
    }

    /** On a TV, make how the phone simplifies chords the TV's own setting, which is about to be changed here */
    private suspend fun takeOverPhoneSimplify() {
        val phone = screen.value.phoneSimplify ?: return
        settings.setChordSimplify(phone.level, phone.customization)
        settings.setChordSimplifyCustom(phone.customization != ChordCustomization())
        screen.update { it.copy(phoneSimplify = null) }
    }

    /**
     * The simplify chords sheet was opened. Customize is turned off if the user's changes amount to
     * exactly one of the slider's levels, so the sheet opens on that level. If the slider is then at
     * every chord as written, chords are simplified to majors and minors (level 1) straight away, so
     * tapping Simplify simplifies. Otherwise the user's choice stays. (It doesn't check Pro, which
     * may not have loaded yet, so customized chords are never reset.)
     */
    fun onSimplifyOpened() {
        viewModelScope.launch {
            // on a TV, how a phone simplifies chords stays until it's changed here
            if (screen.value.phoneSimplify != null && state.value.chords.simplify.active) return@launch
            takeOverPhoneSimplify()
            val current = settings.current()
            var level = current.chordSimplifyLevel
            if (current.chordSimplifyCustom) {
                val (customLevel, customization) = current.chordCustomization.normalize(level)
                if (customization.changes(customLevel)) return@launch
                level = customLevel
                settings.setChordSimplify(level, ChordCustomization())
                settings.setChordSimplifyCustom(false)
            }
            if (level == ChordProfile.ORIGINAL_LEVEL) settings.setChordSimplifyLevel(SIMPLIFY_START_LEVEL)
        }
    }

    /**
     * Turn the user's changes to the slider level's chords on or off. Anyone can open them to see
     * what they'd do; they only apply with Tabs Lite Pro.
     */
    fun onSimplifyCustomizeToggled(customize: Boolean) {
        viewModelScope.launch {
            takeOverPhoneSimplify()
            settings.setChordSimplifyCustom(customize)
        }
    }

    /**
     * Keep chords of [quality] or not, on top of what the slider level keeps (Tabs Lite Pro)
     */
    fun onSimplifyQualityToggled(quality: ChordQuality, keep: Boolean) = customize { it.withQuality(quality, keep) }

    /**
     * Keep slash chords' bass notes or not, whatever the slider level does (Tabs Lite Pro)
     */
    fun onSimplifyKeepBassToggled(keep: Boolean) = customize { it.copy(keepBass = keep) }

    /**
     * Keep a chord that's the same as the one before it, rather than removing it (Tabs Lite Pro)
     */
    fun onSimplifyKeepRepeatsToggled(keep: Boolean) = customize { it.copy(keepRepeats = keep) }

    /**
     * Changes what the slider's level keeps, moving the slider to the level the changes amount to
     * (see [ChordCustomization.normalize])
     */
    private fun customize(change: (ChordCustomization) -> ChordCustomization) {
        if (!account.isPlus.value) return
        viewModelScope.launch {
            takeOverPhoneSimplify()
            val current = settings.current()
            val (level, customization) = change(current.chordCustomization).normalize(current.chordSimplifyLevel)
            settings.setChordSimplify(level, customization)
        }
    }

    //#endregion

    // Last in the class: it starts work that uses the properties declared above, which a property
    // initialized after it would reset.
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

        // load the tab content from the database (or the internet if no cached database value)
        load()

        // restore this tab's saved zoom level and autoscroll speed. Tabs without a saved zoom level
        // use the default font size; tabs without a saved speed use the last-used global speed.
        // Don't overwrite anything the user has already adjusted while this was loading.
        viewModelScope.launch(ioDispatcher) {
            try {
                val tabSettings = resolveTabId()?.let { id -> tabs.tabSettings(id) }

                val savedFontSize = tabSettings?.fontSizeSp
                if (savedFontSize != null && !userAdjustedZoom) {
                    zoomRestored = true
                    screen.update { it.copy(fontSizeSp = savedFontSize.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)) }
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
    }

    //#region casting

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
                // the remote replaces this tab, so nothing here could stop it scrolling, or listening for chords
                cast.uiState.map { it is CastUiState.Connecting || it is CastUiState.Connected }.distinctUntilChanged().collect { casting ->
                    if (casting) screen.update { it.copy(autoscroll = it.autoscroll.copy(paused = true)) }
                }
            }
            viewModelScope.launch { screenShown.collect { cast.tabScreenShown(this@TabViewModel, it) } }
            viewModelScope.launch {
                cast.tvState.collect { tv -> if (tv == null || tv.transpose == askedTranspose?.second) askedTranspose = null }
            }
            viewModelScope.launch {
                // only a connection that fails now: the last error stays the state until the next try
                cast.uiState.drop(1).collect { ui ->
                    if (ui is CastUiState.Error && screenShown.value) screen.update { it.copy(userMessage = UserMessage(Message.CastFailed, isError = true)) }
                }
            }
        }
    }

    /**
     * Called when the screen becomes visible, until [onScreenHidden]
     */
    fun onScreenShown() {
        screenShown.value = true
    }

    /** The user asked to try again to show the tab on the TV */
    fun onCastRetry() = castRetries.update { it + 1 }

    /**
     * Have the TV show [tabId], unless it does already (this phone reconnected, or the app came back to
     * the front), or, if this isn't a [retry], somebody has since picked another tab on the TV. The TV
     * then keeps its own transposition and settings, and the phone follows them.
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

    /**
     * Send the TV this tab, which it asked for because it can't load it. Only the tab on screen: the
     * TV can't ask for any other.
     */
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
                tuning = tab.tuning,
                capo = tab.capo,
            )
        )
        if (sent == false) castProblem.value = Message.CastTabTooLong
    }

    /**
     * Ask the TV to open [tabId] as shown here. The TV app may still be starting (Cast launches it),
     * so the request is repeated until the TV says it shows the tab, or that it can't.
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

    /** This phone's changes to that level, or null without any that apply */
    private fun castSimplifyCustomization(simplify: SimplifyChordsUiState): String? =
        simplify.takeIf { it.isCustom }?.let { Json.encodeToString(it.customization) }

    private fun sendToTv(command: CastCommand) {
        viewModelScope.launch { cast?.send(command) }
    }

    /** The phone's end of the session: stop showing the tab on the TV, and show it here again */
    fun onCastStop() {
        viewModelScope.launch { cast?.stop() }
    }

    /** The tab on the TV and the key last asked for it, until the TV says it has it, so quick taps add up */
    private var askedTranspose: Pair<String?, Int>? = null

    /**
     * Transpose the tab on the TV by [halfSteps] from what it shows. If that's this tab, it's transposed
     * and saved here too, as the TV doesn't save it.
     */
    fun onCastTranspose(halfSteps: Int) {
        val tv = cast?.tvState?.value ?: return
        val shown = askedTranspose?.takeIf { it.first == tv.tabId }?.second ?: tv.transpose
        val steps = ((shown + halfSteps) % 12 + 12) % 12
        askedTranspose = tv.tabId to steps
        if (tv.tabId != null && tv.tabId == source.value?.tab?.tabId) transpose(steps - currentTranspose())
        sendToTv(CastCommand.Transpose(steps))
    }

    fun onCastSimplify(enabled: Boolean) {
        val simplify = state.value.chords.simplify
        sendToTv(if (enabled) CastCommand.Simplify(true, castSimplifyLevel(simplify), castSimplifyCustomization(simplify)) else CastCommand.Simplify(false))
    }

    fun onCastAutoscroll(running: Boolean) = sendToTv(CastCommand.Autoscroll(running = running))

    /** Set the autoscroll speed on the TV, from 0 (slowest) to 1 (fastest) */
    fun onCastAutoscrollSpeed(speed: Float) = sendToTv(CastCommand.Autoscroll(speed = speed))

    /** Scroll the tab on the TV a page down, or up */
    fun onCastScrollPage(forward: Boolean) = sendToTv(CastCommand.ScrollBy(pages = if (forward) CAST_PAGE_FRACTION else -CAST_PAGE_FRACTION))

    /** Jump to [percent] (0..1) through the tab on the TV; sent at most every so often while dragging */
    fun onCastSeek(percent: Float) {
        cast?.seekTo(percent)
    }

    /** Make the tab's text on the TV bigger or smaller */
    fun onCastZoom(bigger: Boolean) {
        val current = cast?.tvState?.value?.fontSizeSp?.takeIf { it > 0f } ?: return
        sendToTv(CastCommand.Zoom(current * if (bigger) CAST_ZOOM_STEP else 1 / CAST_ZOOM_STEP))
    }

    //#endregion

    /**
     * Show the tab as the phone remote asked when it opened it (see [CastCommand.OpenTab]):
     * transposed, with simplified chords, spelled with flats or sharps, and for the instrument and tuning. The tab itself is
     * loaded by the screen's route.
     */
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
     * Do what the phone remote asked, except scrolling, which the screen does. Each command says
     * the value to show, not a change to make, so one that arrives twice does no harm.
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
                command.running?.let { running -> if (running == state.value.autoscroll.paused) onAutoscrollButtonClick() }
            }
            is CastCommand.Zoom -> {
                val current = screen.value.fontSizeSp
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
        stopListening()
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

/** How often the TV is asked to open a tab, and how long to wait for it to say it did, while it starts */
private const val OPEN_ON_TV_ATTEMPTS = 10
private const val OPEN_ON_TV_WAIT_MS = 3_000L

/** How long a TV that's already running gets to say what it shows, before it's asked to open a tab */
private const val TV_STATE_WAIT_MS = 1_000L

/** How much of the screen the page buttons of the remote scroll, leaving some of the last page in view */
private const val CAST_PAGE_FRACTION = 0.9f
private const val CAST_ZOOM_STEP = 1.1f
