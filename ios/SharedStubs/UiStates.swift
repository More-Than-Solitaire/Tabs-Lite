// Swift mirrors of each Kotlin `XxxUiState`, field by field, with the Kotlin defaults. What Kotlin works out
// from the other fields (`showAccount`, `tuningOptions`, `delayMs`, ...) is a stored field here too, marked
// "Kotlin's": the adapters copy it from the Kotlin state, so each rule is written once, in Kotlin. The fakes set
// those fields with their own copy of the rules (`Fakes/FakeDerivedState.swift`).
import Foundation

// MARK: - Common

/// `ui.common.SongSelectionUiState`: songs picked from a list to add to a playlist together
public struct SongSelectionUiState: Hashable, Sendable {
    public var selectedEntryIds: Set<Int> = []
    public var playlists: [Playlist] = []
    public var targetPlaylist: Playlist? = nil
    public var isSelecting: Bool { !selectedEntryIds.isEmpty }
    public init(selectedEntryIds: Set<Int> = [], playlists: [Playlist] = [], targetPlaylist: Playlist? = nil) {
        self.selectedEntryIds = selectedEntryIds
        self.playlists = playlists
        self.targetPlaylist = targetPlaylist
    }
}

// MARK: - Home

/// `ui.home.SongListUiState`: Favorites or Popular
public struct SongListUiState: Hashable, Sendable {
    public var songs: [PlaylistTab] = []
    public var sortBy: SortBy = .dateAdded
    public init(songs: [PlaylistTab] = [], sortBy: SortBy = .dateAdded) {
        self.songs = songs
        self.sortBy = sortBy
    }
}

/// `ui.home.HomeUiState`
public struct HomeUiState: Hashable, Sendable {
    public var favorites = SongListUiState()
    public var popular = SongListUiState(sortBy: .popularity)
    public var playlists: [Playlist] = []
    public var playlistsSortBy: PlaylistsSortBy = .dateModified
    public var sharedPlaylistSyncIds: Set<String> = []
    /// The sync IDs of the playlists the account shares with people
    public var playlistsSharedWithPeople: Set<String> = []
    public var appTheme: ThemeSelection = .system
    public var fontStyle: FontStyle = .modern
    public var isPlus = false
    public var importProgress: Double = 0
    public var userMessage: UserMessage? = nil
    public var selection = SongSelectionUiState()
    public var storageFull = false
    /// Whether this edition has accounts (false in the `TabsLiteFoss` target)
    public var accountsAvailable = true
    /// Kotlin's: whether the menu has the account entry (Tabs Lite Pro)
    public var showAccount = true
    /// Kotlin's: whether the menu offers importing a tab file, which needs sign-in to submit
    public var showImportTab = true
    /// Kotlin's: where Create tab goes without accounts (the website), or nil for the app's own create screen
    public var createTabOnWebUrl: String? = nil
    /// Kotlin's: whether Send feedback is an email to support (without accounts) rather than the feedback form
    public var sendsFeedbackByEmail = false
    public init() {}
}

// MARK: - Search

/// `ui.search.SearchSuggestionsUiState`.
public struct SearchSuggestionsUiState: Hashable, Sendable {
    public var tabs: [TabSuggestion] = []
    public var searches: [String] = []
    public init(tabs: [TabSuggestion] = [], searches: [String] = []) {
        self.tabs = tabs
        self.searches = searches
    }
}

/// `ui.search.SearchUiState`
public struct SearchUiState: Hashable, Sendable {
    public var query = ""
    public var results: [SongSearchResult] = []
    public var selectedTypes: Set<TabType>? = nil
    public var loadingState: LoadingState = .loading
    public var allResultsLoaded = false
    /// Whether this edition has accounts. Without them tabs are written on tabslite.com.
    public var accountsAvailable = true
    /// Kotlin's: where "Write a tab" goes without accounts (the website), or nil for the app's own create screen
    public var createTabOnWebUrl: String? = nil
    public init(query: String = "", results: [SongSearchResult] = [], selectedTypes: Set<TabType>? = nil, loadingState: LoadingState = .loading, allResultsLoaded: Bool = false, accountsAvailable: Bool = true, createTabOnWebUrl: String? = nil) {
        self.query = query
        self.results = results
        self.selectedTypes = selectedTypes
        self.loadingState = loadingState
        self.allResultsLoaded = allResultsLoaded
        self.accountsAvailable = accountsAvailable
        self.createTabOnWebUrl = createTabOnWebUrl
    }
}

/// `ui.search.SongVersionUiState`
public struct SongVersionUiState: Hashable, Sendable {
    public var songName = ""
    /// In `TabType` order
    public var typeCounts: [TabType: Int] = [:]
    public var selectedType: TabType? = nil
    public var versions: [Tab] = []
    public init(songName: String = "", typeCounts: [TabType: Int] = [:], selectedType: TabType? = nil, versions: [Tab] = []) {
        self.songName = songName
        self.typeCounts = typeCounts
        self.selectedType = selectedType
        self.versions = versions
    }
}

// MARK: - Tab

/// `ui.tab.TabPlaylistUiState`
public struct TabPlaylistUiState: Hashable, Sendable {
    public var title = ""
    public var nextEntryId: Int? = nil
    public var previousEntryId: Int? = nil
    public init(title: String = "", nextEntryId: Int? = nil, previousEntryId: Int? = nil) {
        self.title = title
        self.nextEntryId = nextEntryId
        self.previousEntryId = previousEntryId
    }
}

/// `ui.tab.AutoscrollUiState`
public struct AutoscrollUiState: Hashable, Sendable {
    public var paused = true
    /// 0 to 1, where 1 is fastest
    public var sliderPosition: Double = 0.5
    public var mode: AutoscrollMode = .timed
    public var canFollowChords = false
    public var followStatus: ChordFollowStatus? = nil
    public var buttonOpacity: Double = 1
    public var hideSystemBars = false
    /// Kotlin's: whether the navigation, tab and status bars are hidden now
    public var systemBarsHidden = false
    /// Kotlin's: the delay in milliseconds between 1px autoscrolls for `sliderPosition` (the speed curve,
    /// `autoscrollDelayMs`), or nil at the bottom of the slider, which stops scrolling
    public var delayMs: Double? = 15
    public init() {}
}

public enum Autoscroll {
    /// How fast to scroll in points per second for an `AutoscrollUiState.delayMs`, which is per reference pixel:
    /// 1/2.75 dp (`AUTOSCROLL_REFERENCE_PX_PER_DP`), so 1/2.75 of a point, as fast as on Android.
    public static func pointsPerSecond(delayMs: Double?) -> Double {
        guard let delayMs, delayMs > 0 else { return 0 }
        return 1000 / delayMs / 2.75
    }
}

/// `ui.tab.UseFlatsToggleLocation`
public enum UseFlatsToggleLocation: Hashable, Sendable { case chordSheet, menu, remote }

/// `ui.tab.SimplifyChordsUiState`
public struct SimplifyChordsUiState: Hashable, Sendable {
    /// 0 (beginner) to 4 (every chord as written)
    public var level = 4
    public var customize = false
    public var customization = ChordCustomization()
    public var isPlus = false
    /// Whether Pro features are shown at all; without Pro in this edition, customizing is hidden
    public var proAvailable = true
    public var notation: ChordNotation = .english
    /// Kotlin's: whether the user's changes apply and change what the level keeps, so the level is shown as custom
    public var isCustom = false
    /// Kotlin's: whether the chords shown are simplified at all
    public var active = false
    /// Kotlin's: whether customizing the level's chords (a Pro feature) is shown, locked or not
    public var showCustomize = true
    public init() {}
    /// `ChordProfile.ORIGINAL_LEVEL`: the top of the simplify slider, every chord as written (a test checks the
    /// two are the same)
    public static let originalLevel = 4
}

/// `ui.tab.ChordCalibrationUiState`: calibrating chord following, by playing and tapping Next chord at each change
public struct ChordCalibrationUiState: Hashable, Sendable {
    /// The index in `TabUiState.chordSequence` of the chord the player says they're on
    public var eventIndex = 0
    /// The name of that chord, as the tab shows it
    public var chord = ""
    /// The name of the next different chord, which Next chord moves to, or nil on the last one
    public var nextChord: String? = nil
    /// How many times they moved to the next chord
    public var chordChanges = 0
    /// How many moves to the next chord a calibration needs (`ChordCalibrationRecording.MIN_CHORD_CHANGES`)
    public var minChordChanges = 6
    /// Whether there's enough to work out a calibration from
    public var canFinish = false
    /// Whether the calibration is being worked out, after the player said they're done
    public var fitting = false
    public init(eventIndex: Int = 0, chord: String = "", nextChord: String? = nil, chordChanges: Int = 0, minChordChanges: Int = 6, canFinish: Bool = false, fitting: Bool = false) {
        self.eventIndex = eventIndex
        self.chord = chord
        self.nextChord = nextChord
        self.chordChanges = chordChanges
        self.minChordChanges = minChordChanges
        self.canFinish = canFinish
        self.fitting = fitting
    }
}

/// `ui.tab.TabChordsUiState`
public struct TabChordsUiState: Hashable, Sendable {
    public var instrument: Instrument = .guitar
    public var tuning: ChordTuning? = ChordTuning.standard(.guitar)
    public var useFlats = false
    public var chordNotation: ChordNotation = .english
    public var isPlus = false
    /// Whether Pro features are shown at all; without Pro in this edition, Pro instruments and tunings are hidden
    public var proAvailable = true
    /// Whether the user wants the chords pinned in portrait, and in landscape, which each remember their own choice
    public var pinnedInPortrait = false
    public var pinnedInLandscape = true
    /// How many chords wide the user made the pinned chords in landscape, or nil until they choose
    public var pinnedColumns: Int?
    public var pinnedVariations: [ChordVariation] = []
    public var pinnedPianoChords: [PianoChordVoicing] = []
    public var simplify = SimplifyChordsUiState()
    /// Kotlin's: the instruments the chord settings offer. Pro ones are marked (and locked without Pro), or left
    /// out without Pro in this edition.
    public var instrumentOptions: [Instrument] = Instrument.allCases
    /// Kotlin's: the tunings offered for `instrument`, with Pro ones left out as for `instrumentOptions`
    public var tuningOptions: [ChordTuning] = []
    public init() {}

    /// Whether the user wants the chords pinned in a `landscape` space (`TabPageLayout.isLandscape`) or a portrait one
    public func isPinned(landscape: Bool) -> Bool { landscape ? pinnedInLandscape : pinnedInPortrait }
}

/// `ui.tab.ChordDetailsUiState`: the chord sheet
public struct ChordDetailsUiState: Hashable, Sendable {
    public var chord: String
    public var variations: [ChordVariation] = []
    /// The simpler chord `variations` are shapes of, because there are none for `chord`
    public var simplerChord: String? = nil
    /// Whether the developer was told there are no shapes for `chord`
    public var missingReported: Bool = false
    public var pianoVoicings: [PianoChordVoicing] = []
    public var loadingState: LoadingState = .loading
    public init(chord: String, variations: [ChordVariation] = [], simplerChord: String? = nil, missingReported: Bool = false, pianoVoicings: [PianoChordVoicing] = [], loadingState: LoadingState = .loading) {
        self.chord = chord
        self.variations = variations
        self.simplerChord = simplerChord
        self.missingReported = missingReported
        self.pianoVoicings = pianoVoicings
        self.loadingState = loadingState
    }
}

/// `ui.tab.AddToPlaylistUiState`
public struct AddToPlaylistUiState: Hashable, Sendable {
    public var playlists: [Playlist] = []
    public var selected: Playlist? = nil
    public init(playlists: [Playlist] = [], selected: Playlist? = nil) {
        self.playlists = playlists
        self.selected = selected
    }
}

/// `ui.tab.TabRemoteUiState`, with what the TV shows (`CastTvMessage.State`) flattened into it
public struct TabRemoteUiState: Hashable, Sendable {
    public var tvName: String
    /// The tab the TV shows, or nil until it has said anything
    public var shownTabId: String? = nil
    /// The title of the tab the TV shows, which may not be this one if somebody picked another there
    public var title: String? = nil
    public var transpose = 0
    public var isSimplified = false
    public var isAutoscrolling = false
    /// The speed slider, 0...1; nil from a TV app that doesn't say
    public var autoscrollSpeed: Double? = nil
    /// How far through the tab the TV is scrolled, 0...1
    public var progress: Double = 0
    /// Where the top of the TV's view is in the tab's content: the block's index plus how far through it (-1...0 in
    /// the header); nil from a TV app that doesn't say
    public var position: Double? = nil
    /// Whether the TV writes chords with flats; nil from a TV app that doesn't say
    public var useFlats: Bool? = nil
    /// Whether the tab the TV shows has chords; nil until it has loaded
    public var hasChords: Bool? = nil
    /// Whether the session is still starting, while the TV app opens
    public var isConnecting = false
    public var isReconnecting = false
    /// Why the TV doesn't show the tab, once waiting for it has been given up
    public var problem: MessageKey? = nil
    /// Whether asking the TV again may help; not when it doesn't have the app
    public var canRetry = false
    /// Whether the TV shows a tab and can be told what to do with it
    public var isReady: Bool { shownTabId != nil && !isReconnecting }
    /// Whether the TV shows `tabId`, this screen's, and can be told what to do: the two then scroll together
    public func scrollsWith(tabId: String?) -> Bool { isReady && tabId != nil && shownTabId == tabId }
    public init(tvName: String) { self.tvName = tvName }
}

/// `ui.cast.CastBarUiState`: what the TV shows, on every screen but the remote while casting
public struct CastBarUiState: Hashable, Sendable {
    public var isVisible = false
    public var tvName = ""
    /// The song on the TV, or nil while it has none yet or the link is down
    public var title: String? = nil
    /// Whether the session is still starting, while the TV app opens
    public var isConnecting = false
    public var isReconnecting = false
    /// The tab a tap opens the remote of, from the playlist entry `entryId` if there's one
    public var tabId: String? = nil
    public var entryId: Int? = nil
    public init() {}
}

/// `ui.tab.TabUiState`
public struct TabUiState: Hashable, Sendable {
    public var loadingState: LoadingState = .loading
    public var tab: Tab? = nil
    public var content: [TabContentBlock] = []
    public var hasChords = true
    public var transpose = 0
    public var isFavorite = false
    public var songVersions: [Tab] = []
    public var playlist: TabPlaylistUiState? = nil
    public var myRating: Int? = nil
    public var canRate = false
    /// Only known once `noteState` is `.loaded`: until then nil doesn't mean there's no note
    public var myNote: String? = nil
    public var noteState: NoteState = .loaded
    public var canEditNote = false
    /// The signed-in user wrote this private or pending tab, so can change it in place rather than suggest a fix
    public var canEditOwn = false
    public var fontSizeSp: Double = 14
    public var fontStyle: FontStyle = .modern
    public var pageTurnerMode: PageTurnerMode = .off
    public var autoscroll = AutoscrollUiState()
    public var chords = TabChordsUiState()
    public var chordDetails: ChordDetailsUiState? = nil
    public var addToPlaylist = AddToPlaylistUiState()
    public var chordSequence: ChordSequence = .empty
    public var currentChord: ChordEvent? = nil
    /// Calibrating chord following, which shows its panel in place of the autoscroll button; nil when not
    public var calibration: ChordCalibrationUiState? = nil
    public var userMessage: UserMessage? = nil
    /// Whether this edition has accounts. Without them there's no rating row or notes, Edit tab opens the
    /// website, and problems are reported by email.
    public var accountsAvailable = true
    /// Kotlin's: whether the microphone is needed now (following chords and playing, or calibrating)
    public var wantsMicrophone = false
    /// Kotlin's: whether the "your rating" row is shown under the tab: not for private tabs, and not without
    /// accounts, where nothing is rated
    public var showRating = true
    /// Kotlin's: whether a note (or signing in to write one) is offered; there are none without accounts
    public var showNote = true
    /// Kotlin's: Share opens a private tab's share sheet (inviting people) rather than sharing its link;
    /// there's no inviting without accounts
    public var sharesPrivateTab = false
    /// Kotlin's: where Edit tab's "Add a new version" goes without accounts (the website), or nil for the
    /// create screen
    public var newVersionOnWebUrl: String? = nil
    /// Kotlin's: where Edit tab's "Suggest a fix" goes without accounts (the website), or nil for the create
    /// screen
    public var suggestFixOnWebUrl: String? = nil
    /// Kotlin's: whether Report a problem is an email to support (without accounts) rather than the feedback form
    public var reportsProblemsByEmail = false
    /// Whether to offer the Cast button (`TabUiState.cast.available`)
    public var castAvailable = false
    /// Set while connected to a TV: the screen then is a remote for it (`TabUiState.cast.remote`)
    public var castRemote: TabRemoteUiState? = nil
    public init() {}
}

// MARK: - Playlists

/// `ui.playlist.PlaylistUiState`
public struct PlaylistUiState: Hashable, Sendable {
    public var title = ""
    public var description = ""
    public var songs: [PlaylistTab] = []
    public var isPlus = false
    public var shareLink: String? = nil
    public var isUpdatingShare = false
    public var shareError: MessageKey? = nil
    /// How many people the playlist is shared with
    public var memberCount = 0
    /// The invite link made on this screen, once it's made
    public var inviteLink: String? = nil
    public var isCreatingInvite = false
    /// Who the playlist is shared with, with the name each chose; nil until loaded
    public var people: [SharingRules.Access]? = nil
    public var isLoadingPeople = false
    /// The uids of the people being removed
    public var removingMembers: Set<String> = []
    public var selection = SongSelectionUiState()
    public var userMessage: UserMessage? = nil
    /// Whether this edition has accounts. Without them the playlist can't be shared.
    public var accountsAvailable = true
    /// Kotlin's: whether the playlist has a Share button; playlists can't be shared without accounts
    public var canShare = true
    public init() {}
}

/// `ui.playlist.SharedPlaylistUiState`
public struct SharedPlaylistUiState: Hashable, Sendable {
    public enum Status: Hashable, Sendable {
        case loading
        /// The link is wrong, the owner stopped sharing the playlist, or it isn't shared with the user (yet)
        case notFound
        /// The playlist couldn't be loaded, for example while offline
        case error
        /// `lockedTabIds`: the tabs the user can't open (private tabs its owner hasn't shared through it yet),
        /// for a playlist shared with them as a member. `isJoiningTabs`: its owner's private tabs are being joined.
        case loaded(playlist: SharedPlaylist.Snapshot, lockedTabIds: Set<String> = [], isJoiningTabs: Bool = false)
    }
    public var status: Status = .loading
    public var isSaving = false
    /// Whether this edition has accounts. Without them a playlist shared with people (not a link) is `notFound`.
    public var accountsAvailable = true
    /// Kotlin's: whether the playlist says a Pro user shared it; without accounts there's no Pro to mention
    public var showSharedByPro = true
    /// Kotlin's: the not found message says the playlist may be private, which an edition without accounts
    /// can't open
    public var notFoundMayBePrivate = false
    public init(status: Status = .loading, isSaving: Bool = false, accountsAvailable: Bool = true, showSharedByPro: Bool = true, notFoundMayBePrivate: Bool = false) {
        self.status = status
        self.isSaving = isSaving
        self.accountsAvailable = accountsAvailable
        self.showSharedByPro = showSharedByPro
        self.notFoundMayBePrivate = notFoundMayBePrivate
    }
}

// MARK: - Creating songs and tabs

/// `ui.create.SongChoice`: a song a new tab can be written for, as the song picker lists it
public struct SongChoice: Hashable, Sendable, Identifiable {
    public var songId: String
    public var songName: String
    public var artistName: String
    public init(songId: String, songName: String, artistName: String) {
        self.songId = songId
        self.songName = songName
        self.artistName = artistName
    }
    public var id: String { songId }
}

/// `ui.create.ArtistMatch`: what's known about the artist typed for a new song
public enum ArtistMatch: String, CaseIterable, Hashable, Sendable {
    /// Nothing typed yet, or it couldn't be looked up (it's looked up again when the tab is submitted)
    case unknown
    /// Being looked up
    case checking
    /// An artist with exactly this name exists, and the song is added to them
    case existing
    /// No artist has this name yet, so one is added along with the song when the tab is submitted
    case new
}

/// `ui.create.SongPickerState`: what the song picker sheet shows. Nothing is written until the tab is submitted.
public struct SongPickerState: Hashable, Sendable {
    /// What was searched for, as last reported with `songQueryUpdated`; the sheet keeps what its field shows
    /// itself, and takes this again when `revision` goes up
    public var query = ""
    public var results: [SongChoice] = []
    /// `.notStarted` until there's enough to search for
    public var searchState: LoadingState = .notStarted
    public var newSongName = ""
    public var newSongArtist = ""
    public var newSongGenre: SongGenre = .other
    public var artistMatch: ArtistMatch = .unknown
    /// Goes up when the ViewModel filled in `query` or the new song itself, so the sheet's fields show it
    public var revision = 0
    public init() {}

    /// Whether the new song has a name and an artist, so it can be picked
    public var canPickNewSong: Bool {
        !newSongName.trimmingCharacters(in: .whitespaces).isEmpty && !newSongArtist.trimmingCharacters(in: .whitespaces).isEmpty
    }
}

/// `ui.create.TextSelection`: a range of characters in a text field (UTF-16), from `start` to `end`; a
/// selection made backwards has `start` after `end`, and an empty one is the cursor
public struct TextSelection: Hashable, Sendable {
    public var start: Int
    public var end: Int
    public init(_ start: Int, _ end: Int? = nil) { self.start = start; self.end = end ?? start }
    public var min: Int { Swift.min(start, end) }
    public var max: Int { Swift.max(start, end) }
}

/// `ui.create.DocumentEditorState`: what the visual editor shows. `focusRequest` goes up whenever the cursor
/// should take the focus. While `fretPadOpen`, the fret pad writes in the staff with the cursor; `staffAsText`
/// shows that staff as text to type in instead. `revision` goes up when the ViewModel changed the content or
/// selection itself, rather than taking in what was typed.
public struct DocumentEditorState: Hashable, Sendable {
    public var content = EditorContent.fromMarkup("")
    public var selection: DocSelection? = nil
    public var composition: TextSelection? = nil
    public var focusRequest = 0
    public var fretPadOpen = false
    public var staffAsText = false
    public var revision = 0
    public init() {}
}

/// `ui.create.CreateTabUiState`
public struct CreateTabUiState: Hashable, Sendable {
    public var mode: CreateTabMode = .newTab
    /// The song the tab is for, or empty while none has been picked (or its details haven't loaded)
    public var songName = ""
    public var artistName = ""
    /// The picked song is new: it's added (with its artist, if that's new too) when the tab is submitted
    public var songIsNew = false
    /// The song can be picked or changed with the song picker: a new tab, rather than a version or a fix
    public var canChangeSong = false
    public var songPicker = SongPickerState()
    /// The type the tab is saved as: `kind`'s for a new tab or version, the tab's own for a fix or a change to it
    public var type: TabType = .chords
    /// What the user picked a new tab or version to be, when `canChangeType`
    public var kind: NewTabKind = .chords
    /// Whether `kind` can be changed: a new tab or version, not a fix or a change to the user's own tab
    public var canChangeType = false
    public var difficulty: TabDifficulty = .notSet
    public var tuning: TabTuning? = nil
    /// The tunings `type` can have; empty for drums, which have no tuning to choose
    public var tunings: [TabTuning] = TabTuning.forType(.chords)
    public var capo = 0
    public var askForTuning = false
    public var editorMode: EditorMode = .visual
    public var preview: [TabContentBlock] = []
    public var fontStyle: FontStyle = .modern
    public var submissionStatus: LoadingState = .notStarted
    public var createdTabId: String? = nil
    public var problems: [SubmitProblem] = [.songNotLoaded, .noContent, .noDifficulty, .noTuning]
    public var isSignedIn = false
    public var hasPendingFix = false
    public var hasUnsavedChanges = false
    /// For a new tab or version: keep it to the user (private) rather than submitting it for review. On by default.
    public var keepPrivate = true
    /// The tab content markup and the selection in it: the source of truth, which the visual editor writes back to
    public var content = ""
    public var selectionStart = 0
    public var selectionEnd = 0
    /// Goes up when the ViewModel changed `content` itself rather than taking in what was typed
    public var contentRevision = 0
    public var versionDescription = ""
    public var summary = ""
    /// Goes up when the ViewModel filled in `versionDescription` or `summary` itself
    public var detailsRevision = 0
    /// What the visual editor shows
    public var editor = DocumentEditorState()
    public init() {}
    public var canSubmit: Bool { problems.isEmpty }

    /// `CreateTabViewModel.CAPO_RANGE`: the capos a tab can have (a test checks the two are the same)
    public static let capoRange = 0...30
}

// MARK: - Tuner

/// `ui.tuner.TunerUiState`
public struct TunerUiState: Hashable, Sendable {
    public var reading: TunerReading? = nil
    /// Recent cents readings, oldest first (nil where nothing was heard)
    public var trail: [Double?] = []
    public var tuning: Tuning = TuningPresets.guitarStandard
    public var mode: TunerMode = .auto
    public var selectedString = 0
    public var tunedStrings: Set<Int> = []
    public var a4Hz: Double = Note.defaultA4Hz
    public var hapticsEnabled = true
    public var useFlats = false
    public var notation: ChordNotation = .english
    public var isPlus = false
    /// Whether Pro features are shown at all; without Pro in this edition, the A4 pitch is hidden
    public var proAvailable = true
    public var microphoneError = false
    /// Kotlin's: whether the tuner settings show the reference pitch (A4, a Pro setting), locked or not
    public var showA4 = true
    public init() {}
}

/// `ui.tuner.TuningPickerUiState`
public struct TuningPickerUiState: Hashable, Sendable {
    public var selected: Tuning = TuningPresets.guitarStandard
    public var customTunings: [Tuning] = []
    /// The instrument whose tunings are listed, or nil for the instrument list
    public var instrument: TunerInstrument? = nil
    public var useFlats = false
    public var notation: ChordNotation = .english
    public var isPlus = false
    /// Whether Pro features are shown at all; without Pro in this edition, Pro instruments, Pro tunings and
    /// custom tunings are hidden rather than locked
    public var proAvailable = true
    /// Kotlin's (`shows(instrument)`): the instruments listed. Pro ones are left out without Pro in this edition.
    public var shownInstruments: Set<TunerInstrument> = Set(TunerInstrument.allCases)
    /// Kotlin's (`presetsFor(instrument)`): the built-in tunings listed for each instrument, its standard
    /// tuning first. Pro ones are left out without Pro in this edition.
    public var presets: [TunerInstrument: [Tuning]] = [:]
    /// Kotlin's (`customTuningsFor(instrument)`): the custom tunings listed for each instrument
    public var listedCustomTunings: [TunerInstrument: [Tuning]] = [:]
    /// Kotlin's: whether custom tunings (a Pro feature) are listed, with the button to create one
    public var showCustomTunings = true
    public init() {}

    /// Whether `instrument` is listed
    public func shows(_ instrument: TunerInstrument) -> Bool { shownInstruments.contains(instrument) }
    /// The built-in tunings listed for `instrument`
    public func presetsFor(_ instrument: TunerInstrument) -> [Tuning] { presets[instrument] ?? [] }
    /// The custom tunings listed for `instrument`
    public func customTuningsFor(_ instrument: TunerInstrument) -> [Tuning] { listedCustomTunings[instrument] ?? [] }
}

// MARK: - Settings and account

/// `ui.settings.AdvancedSettingsUiState`.
public struct AdvancedSettingsUiState: Hashable, Sendable {
    public var appTheme: ThemeSelection = .system
    public var autoscrollMode: AutoscrollMode = .timed
    /// Whether someone is signed in, which Smart Scroll (chord following, a beta) needs
    public var signedIn = false
    public var autoscrollButtonOpacity: Double = 1
    public var autoscrollHideSystemBars = false
    public var pageTurnerMode: PageTurnerMode = .autoscroll
    public var isPlus = false
    /// Whether Pro features are shown at all; without Pro in this edition, the Pro settings are hidden
    public var proAvailable = true
    public var chordNotation: ChordNotation = .english
    /// Kotlin's: whether the Pro settings (autoscroll button opacity, hiding the system bars, page turner) are
    /// shown, locked or not
    public var showProSettings = true
    /// Kotlin's: whether Smart Scroll is shown, locked until sign-in or not; an edition without accounts hides it
    public var showSmartScroll = true
    public init() {}
}

/// `ui.account.AccountUiState`
public struct AccountUiState: Hashable, Sendable {
    public var signedInEmail: String? = nil
    public var isSignedIn = false
    public var isPlus = false
    public var plusExpiresAt: Date? = nil
    public var plusHasNoEndDate = false
    /// `hasPlaySubscription` on Android: whether the store (App Store here) has an active subscription
    public var hasStoreSubscription = false
    public var plusPrice: String? = nil
    public var purchaseFailed = false
    public var hasUnlinkedPurchase = false
    public var linkState: LinkState = .idle
    public var emailLinkSentTo: String? = nil
    public var needsEmailToFinishSignIn = false
    public var isBusy = false
    public var errorMessage: String? = nil
    public init() {}
}
