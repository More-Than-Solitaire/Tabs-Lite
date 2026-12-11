// Swift mirrors of each Kotlin `XxxUiState`, field by field, with the Kotlin defaults. Computed Kotlin
// properties (`isSelecting`, `delayMs`, ...) are computed here too.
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
    public var autoscrollMode: AutoscrollMode = .timed
    public var isPlus = false
    public var importProgress: Double = 0
    public var userMessage: UserMessage? = nil
    public var selection = SongSelectionUiState()
    public var storageFull = false
    public init() {}
}

// MARK: - Search

/// `ui.search.SearchSuggestionsUiState`. The Now Playing fields are left out: iOS can't see what other apps play.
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
    public init(query: String = "", results: [SongSearchResult] = [], selectedTypes: Set<TabType>? = nil, loadingState: LoadingState = .loading, allResultsLoaded: Bool = false) {
        self.query = query
        self.results = results
        self.selectedTypes = selectedTypes
        self.loadingState = loadingState
        self.allResultsLoaded = allResultsLoaded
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
    public init() {}

    public var systemBarsHidden: Bool { hideSystemBars && !paused }
    /// The delay between 1px autoscrolls (`autoscrollDelayMs(sliderPosition)`), or nil at the bottom of the slider, which stops scrolling
    public var delayMs: Double? { Autoscroll.delayMs(sliderPosition: sliderPosition) }
}

/// `autoscrollDelayMs()`: the autoscroll speed curve, a power curve from 74 just above 0, through (0.5, 15), to (1, 1); nil (stopped) at 0
public enum Autoscroll {
    public static let minDelayMs = 1.0
    public static let middleDelayMs = 15.0
    public static let maxDelayMs = 74.0
    static let curveExponent = log2((maxDelayMs - minDelayMs) / (middleDelayMs - minDelayMs))

    public static func delayMs(sliderPosition: Double) -> Double? {
        if sliderPosition <= 0 { return nil }
        let distanceFromFastest = 1 - min(sliderPosition, 1)
        return minDelayMs + (maxDelayMs - minDelayMs) * pow(distanceFromFastest, curveExponent)
    }

    /// How fast to scroll in points per second. The Android curve is in pixels; a typical Android phone has
    /// about 2.75 pixels per dp, so one Android pixel is roughly 0.36 iOS points.
    public static func pointsPerSecond(sliderPosition: Double) -> Double {
        guard let delay = delayMs(sliderPosition: sliderPosition) else { return 0 }
        return 1000 / delay / 2.75
    }
}

/// `ui.tab.UseFlatsToggleLocation`
public enum UseFlatsToggleLocation: Hashable, Sendable { case chordSheet, menu }

/// `ui.tab.SimplifyChordsUiState`
public struct SimplifyChordsUiState: Hashable, Sendable {
    /// 0 (beginner) to 4 (every chord as written)
    public var level = 4
    public var customize = false
    public var customization = ChordCustomization()
    public var isPlus = false
    public var notation: ChordNotation = .english
    public init() {}
    public static let originalLevel = 4
    /// Whether the chords shown are simplified at all
    public var active: Bool { level < Self.originalLevel || (customize && isPlus && !customization.removed.isEmpty) }
}

/// `ui.tab.TabChordsUiState`
public struct TabChordsUiState: Hashable, Sendable {
    public var instrument: Instrument = .guitar
    public var tuning: ChordTuning? = ChordTuning.standard(.guitar)
    public var useFlats = false
    public var chordNotation: ChordNotation = .english
    public var isPlus = false
    public var pinned = false
    public var pinnedVariations: [ChordVariation] = []
    public var pinnedPianoChords: [PianoChordVoicing] = []
    public var simplify = SimplifyChordsUiState()
    public init() {}
}

/// `ui.tab.ChordDetailsUiState`: the chord sheet
public struct ChordDetailsUiState: Hashable, Sendable {
    public var chord: String
    public var variations: [ChordVariation] = []
    public var pianoVoicings: [PianoChordVoicing] = []
    public var loadingState: LoadingState = .loading
    public init(chord: String, variations: [ChordVariation] = [], pianoVoicings: [PianoChordVoicing] = [], loadingState: LoadingState = .loading) {
        self.chord = chord
        self.variations = variations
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
    public var myNote: String? = nil
    public var canEditNote = false
    public var fontSizeSp: Double = 14
    public var fontStyle: FontStyle = .modern
    public var pageTurnerMode: PageTurnerMode = .off
    public var autoscroll = AutoscrollUiState()
    public var chords = TabChordsUiState()
    public var chordDetails: ChordDetailsUiState? = nil
    public var addToPlaylist = AddToPlaylistUiState()
    public var chordSequence: ChordSequence = .empty
    public var currentChord: ChordEvent? = nil
    public var userMessage: UserMessage? = nil
    public init() {}

    /// Whether the microphone is needed now (`TabUiState.wantsMicrophone`)
    public var wantsMicrophone: Bool { autoscroll.mode == .followChords && !autoscroll.paused }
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
    public var shareError: String? = nil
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
    public init(status: Status = .loading, isSaving: Bool = false) {
        self.status = status
        self.isSaving = isSaving
    }
}

// MARK: - Creating songs and tabs

/// `ui.create.CreateSongUiState`
public struct CreateSongUiState: Hashable, Sendable {
    public var artistName = ""
    public var artistFetchState: LoadingState = .notStarted
    public var songGenre: SongGenre = .other
    public var songCreationState: LoadingState = .notStarted
    public var newSongId: String? = nil
    public var canCreate = false
    public var isSignedIn = false
    public init() {}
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
    public var songName = ""
    public var artistName = ""
    public var difficulty: TabDifficulty = .notSet
    public var tuning: TabTuning? = nil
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
    public var microphoneError = false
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
    public init() {}
}

// MARK: - Settings and account

/// `ui.settings.AdvancedSettingsUiState`. Now Playing fields are left out (Android only).
public struct AdvancedSettingsUiState: Hashable, Sendable {
    public var autoscrollButtonOpacity: Double = 1
    public var autoscrollHideSystemBars = false
    public var pageTurnerMode: PageTurnerMode = .autoscroll
    public var isPlus = false
    public var chordNotation: ChordNotation = .english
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
