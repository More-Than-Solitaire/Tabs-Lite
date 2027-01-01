// Swift mirrors of each Kotlin `XxxUiState`, field by field, with the Kotlin defaults. What Kotlin works out
// from the other fields (`showAccount`, `tuningOptions`, `delayMs`, ...) is a stored field here too, marked
// "Kotlin's": the adapters copy it from the Kotlin state, so each rule is written once, in Kotlin.
import Foundation

// MARK: - Common

/// `ui.common.PlaylistChecklistUiState`: the user's playlists with which of them have a song, or several picked together
public struct PlaylistChecklistUiState: Hashable, Sendable {
    public var playlists: [Playlist] = []
    /// The IDs of the playlists that have every one of the songs
    public var withAll: Set<Int> = []
    /// The IDs of the playlists that have some of the songs, but not all
    public var withSome: Set<Int> = []
    public init(playlists: [Playlist] = [], withAll: Set<Int> = [], withSome: Set<Int> = []) {
        self.playlists = playlists
        self.withAll = withAll
        self.withSome = withSome
    }
}

/// `ui.common.SongSelectionUiState`: songs picked from a list to add somewhere or remove together
public struct SongSelectionUiState: Hashable, Sendable {
    public var selectedEntryIds: Set<Int> = []
    /// The playlists the songs can go in, with which have them
    public var checklist = PlaylistChecklistUiState()
    /// The user's tags, with which of them the songs have
    public var tagChecklist = TagChecklistUiState()
    /// Whether any picked song isn't in Favorites yet (Kotlin's)
    public var canAddToFavorites = false
    /// Whether every picked song can be removed from its list, which Popular's can't (Kotlin's)
    public var canRemove = false
    public var isSelecting: Bool { !selectedEntryIds.isEmpty }
    public init(selectedEntryIds: Set<Int> = [], checklist: PlaylistChecklistUiState = PlaylistChecklistUiState(), tagChecklist: TagChecklistUiState = TagChecklistUiState(), canAddToFavorites: Bool = false, canRemove: Bool = false) {
        self.selectedEntryIds = selectedEntryIds
        self.checklist = checklist
        self.tagChecklist = tagChecklist
        self.canAddToFavorites = canAddToFavorites
        self.canRemove = canRemove
    }
}

// MARK: - Home

/// `ui.home.MoreSongsUiState`: the songs that can still be fetched for the end of a list
public struct MoreSongsUiState: Hashable, Sendable {
    /// `.notStarted` until they're being fetched, or that failed
    public var loadingState: LoadingState = .notStarted
    /// Whether to fetch them at the end of the list, rather than with a button there
    public var loadsAtEnd = true
    public init(loadingState: LoadingState = .notStarted, loadsAtEnd: Bool = true) {
        self.loadingState = loadingState
        self.loadsAtEnd = loadsAtEnd
    }
}

/// `ui.home.SongListUiState`: Favorites or Popular
public struct SongListUiState: Hashable, Sendable {
    public var songs: [PlaylistTab] = []
    public var sortBy: SortBy = .dateAdded
    /// The orders the user can pick
    public var sortOptions: [SortBy] = SortBy.forPopular
    /// When each song was last played, by its tab's ID, without the songs there's no record of; nil unless they're sorted by it
    public var lastPlayed: [String: Date]?
    /// How many times each song was played, by its tab's ID; nil unless they're sorted by it
    public var timesPlayed: [String: Int]?
    /// What the songs are filtered by, or nil while the filter is closed
    public var filter: SongFilterUiState?
    /// What can still be fetched, which only Popular has, or nil if that's nothing
    public var more: MoreSongsUiState?
    /// The list hasn't been read yet, so the screen shows nothing rather than an empty list
    public var isLoading = false
    public init(
        songs: [PlaylistTab] = [], sortBy: SortBy = .dateAdded, sortOptions: [SortBy] = SortBy.forPopular, lastPlayed: [String: Date]? = nil,
        timesPlayed: [String: Int]? = nil, filter: SongFilterUiState? = nil, more: MoreSongsUiState? = nil, isLoading: Bool = false
    ) {
        self.songs = songs
        self.sortBy = sortBy
        self.sortOptions = sortOptions
        self.lastPlayed = lastPlayed
        self.timesPlayed = timesPlayed
        self.filter = filter
        self.more = more
        self.isLoading = isLoading
    }
}

/// `ui.home.HomeUiState`
public struct HomeUiState: Hashable, Sendable {
    public var favorites = SongListUiState()
    public var popular = SongListUiState(sortBy: .popularity)
    /// Only the ones that match `playlistQuery`
    public var playlists: [Playlist] = []
    /// What the playlists and saved searches are filtered by; empty shows them all
    public var playlistQuery = ""
    /// `playlists` and the saved searches together, in the order they're listed; only the ones that match `playlistQuery`
    public var playlistItems: [PlaylistsItem] = []
    /// How many playlists there are, whatever `playlistQuery` is
    public var playlistCount = 0
    /// How many saved searches there are, whatever `playlistQuery` is
    public var savedSearchCount = 0
    public var playlistsSortBy: PlaylistsSortBy = .dateModified
    public var sharedPlaylistSyncIds: Set<String> = []
    /// The sync IDs of the playlists the account shares with people
    public var playlistsSharedWithPeople: Set<String> = []
    public var appTheme: ThemeSelection = .system
    public var fontStyle: FontStyle = .modern
    /// The signed in account's email address, which the feedback form starts with, or nil if signed out
    public var accountEmail: String? = nil
    public var isPlus = false
    public var importProgress: Double = 0
    /// Whether to ask if the settings in the backup just picked should be restored too (`confirmImport`)
    public var askToRestoreSettings = false
    public var userMessage: UserMessage? = nil
    public var selection = SongSelectionUiState()
    /// The IDs of the tabs in Favorites
    public var favoriteTabIds: Set<String> = []
    public var storageFull = false
    /// Whether this edition has Pro (false in the `TabsLiteFree` target), which the account entry is then named after
    public var proAvailable = true
    /// What moderators answered about the user's tabs and fixes that the user hasn't seen, latest first
    public var newResponses: [ReviewResponse] = []
    /// The tabs `newResponses` is about, which the lists mark
    public var newResponseTabIds: Set<String> { Set(newResponses.map(\.tabId)) }
    /// The names of each tagged song's tags, by tab ID
    public var tagsOfTabs: [String: [SongTag]] = [:]
    /// How many drafts there are, which the settings link to unless it's 0
    public var draftCount = 0
    /// Whether someone is signed in, which importing a folder needs
    public var isSignedIn = false
    /// Where importing a folder of tab files stands
    public var folderImport = FolderImportState()
    public init() {}
}

/// `data.FolderImportState`: where importing a folder of tab files stands
public struct FolderImportState: Hashable, Sendable {
    /// Kotlin's: the steps of an import
    public enum Stage: CaseIterable, Hashable, Sendable {
        case idle, scanning, ready, unreadable, running, finished
    }
    public var stage = Stage.idle
    /// The folder's name, or once there's a playlist, the playlist's title
    public var name = ""
    /// How many tab files the folder has
    public var fileCount = 0
    /// How many of the folder's files aren't tabs
    public var skippedCount = 0
    /// How many of `fileCount` have been read, whether or not they could be imported
    public var doneCount = 0
    /// How many tabs were added to the playlist
    public var importedCount = 0
    /// The names of the tab files that couldn't be imported
    public var failedFiles: [String] = []
    /// The user stopped the import, which ends after the file it's on
    public var isCancelled = false
    /// The import ended early because the server couldn't be reached
    public var isOffline = false
    /// The new playlist, or nil while no tab has been added
    public var playlistId: Int? = nil
    /// How many tab files weren't read because the import ended early
    public var notReadCount: Int { fileCount - doneCount }
    public init() {}
}

// MARK: - Drafts

/// `ui.drafts.DraftsUiState`
public struct DraftsUiState: Hashable, Sendable {
    /// Last edited first
    public var drafts: [DraftSummary] = []
    /// `drafts` hasn't been read yet, so the screen shows nothing rather than an empty list
    public var isLoading = false
    /// That a draft was deleted, which can be undone
    public var userMessage: UserMessage? = nil
    public init(drafts: [DraftSummary] = [], isLoading: Bool = false, userMessage: UserMessage? = nil) {
        self.drafts = drafts
        self.isLoading = isLoading
        self.userMessage = userMessage
    }
}

// MARK: - Moderators' answers

/// `ui.review.ReviewResponsesUiState`
public struct ReviewResponsesUiState: Hashable, Sendable {
    /// Latest first, including the seen ones the user can still act on
    public var responses: [ReviewResponse] = []
    /// `responses` hasn't been read yet, so the screen shows nothing rather than an empty list
    public var isLoading = false
    public init(responses: [ReviewResponse] = [], isLoading: Bool = false) {
        self.responses = responses
        self.isLoading = isLoading
    }
}

/// `ui.tab.ReviewCardUiState`: what moderators answered about the tab shown
public struct ReviewCardUiState: Hashable, Sendable {
    public var outcome: ReviewOutcome
    /// Why they declined it; empty for an approval, or if they gave no reason
    public var reason: String
    public init(outcome: ReviewOutcome, reason: String = "") {
        self.outcome = outcome
        self.reason = reason
    }
}

// MARK: - Search

/// `ui.search.SearchSuggestionsUiState`.
public struct SearchSuggestionsUiState: Hashable, Sendable {
    public var tabs: [TabSuggestion] = []
    public var searches: [SuggestedSearch] = []
    public init(tabs: [TabSuggestion] = [], searches: [SuggestedSearch] = []) {
        self.tabs = tabs
        self.searches = searches
    }
}

/// `ui.search.SuggestedSearch`: a search the search field suggests
public struct SuggestedSearch: Hashable, Sendable {
    /// The text to search for
    public var query: String
    /// What the list shows: the query, or only the name that would finish what's typed, after an ellipsis
    public var label: String
    public init(query: String, label: String? = nil) {
        self.query = query
        self.label = label ?? query
    }
}

/// `ui.search.SearchUiState`
public struct SearchUiState: Hashable, Sendable {
    public var query = ""
    public var results: [SongSearchResult] = []
    /// The tags the results have; with any, the results are `localResults` instead of `results`
    public var tags: [SongTag] = []
    /// Whether the results are tabs that were opened or played on this device, or nil for any tab
    public var recent: Recent? = nil
    /// The tabs on this device that have all of `tags`, are `recent` and match `query`, as many as were scrolled to
    public var localResults: [FoundTab] = []
    /// Whether only this device's songs were searched, by the user's tags or play history
    public var isLocal = false
    public var selectedTypes: Set<TabType>? = nil
    public var loadingState: LoadingState = .loading
    public var allResultsLoaded = false
    /// The saved search this is, or nil if it isn't saved
    public var saved: SavedSearchUiState? = nil
    /// Whether it can be saved; not an artist's songs, or a saved search that hasn't changed
    public var canSave = false
    /// Whether to say what saved searches are, before the first one that's opened
    public var explainSavedSearches = false
    /// Whether the saved search is gone, so there's nothing to show
    public var isDeleted = false
    /// Whether the app remembers which tabs are opened and played
    public var keepPlayHistory = true
    public var userMessage: UserMessage? = nil
    public init(query: String = "", results: [SongSearchResult] = [], selectedTypes: Set<TabType>? = nil, loadingState: LoadingState = .loading, allResultsLoaded: Bool = false) {
        self.query = query
        self.results = results
        self.selectedTypes = selectedTypes
        self.loadingState = loadingState
        self.allResultsLoaded = allResultsLoaded
    }

    /// Whether every result has shown but some kinds of tab were left out, so searching all of them may find more
    public var canSearchAllTypes: Bool {
        guard allResultsLoaded, loadingState == .success, let selectedTypes else { return false }
        return selectedTypes.count < TabType.allCases.count
    }

    /// Whether there's nothing left to look for, as the only tags of the saved search were deleted
    public var hasNothingToFind: Bool {
        saved?.hasMissingTag == true && query.trimmingCharacters(in: .whitespaces).isEmpty && tags.isEmpty && recent == nil
    }
}

/// `ui.search.SongVersionUiState`
public struct SongVersionUiState: Hashable, Sendable {
    public var songName = ""
    /// In `TabType` order
    public var typeCounts: [TabType: Int] = [:]
    public var selectedType: TabType? = nil
    public var versions: [Tab] = []
    /// The tabs moderators answered about that the user hasn't seen the answer to, which the list marks
    public var newResponseTabIds: Set<String> = []
    /// After an error, `versions` still has the ones already on the device
    public var loadingState: LoadingState = .loading
    public init(songName: String = "", typeCounts: [TabType: Int] = [:], selectedType: TabType? = nil, versions: [Tab] = [], loadingState: LoadingState = .loading) {
        self.songName = songName
        self.typeCounts = typeCounts
        self.selectedType = selectedType
        self.versions = versions
        self.loadingState = loadingState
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
    /// Whether all that keeps chord following from being picked is being signed out; picking it asks the user to sign in
    public var followChordsNeedsSignIn = false
    /// Whether to show the choice between timed autoscroll and chord following
    public var offersFollowChords: Bool { canFollowChords || followChordsNeedsSignIn }
    public var followStatus: ChordFollowStatus? = nil
    public var buttonOpacity: Double = 1
    /// Kotlin's: the delay in milliseconds between 1px autoscrolls for `sliderPosition` (the speed curve,
    /// `autoscrollDelayMs`), or nil at the bottom of the slider, which stops scrolling
    public var delayMs: Double? = 17.2
    /// Kotlin's: `delayMs` for the tab as it's shown, longer when that's shorter than the whole tab, so it takes as long
    public var shownDelayMs: Double? = 17.2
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
    /// Kotlin's: the kinds of chord the customize options show as kept: the level's, with a Pro user's changes on top
    public var kept = Set(ChordQuality.allCases)
    /// Kotlin's: whether those options show slash chords' bass notes as kept
    public var keepsBass = true
    /// Kotlin's: whether those options show repeated chords as kept
    public var keepsRepeats = true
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
    /// How many rows tall the user made the pinned chords in portrait, or nil until they choose, which is one
    public var pinnedRows: Int?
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
    /// The two chords the sheet switches between if the one tapped is simplified
    public var simplified: SimplifiedChordUiState? = nil
    public init(chord: String, variations: [ChordVariation] = [], simplerChord: String? = nil, missingReported: Bool = false, pianoVoicings: [PianoChordVoicing] = [], loadingState: LoadingState = .loading, simplified: SimplifiedChordUiState? = nil) {
        self.chord = chord
        self.variations = variations
        self.simplerChord = simplerChord
        self.missingReported = missingReported
        self.pianoVoicings = pianoVoicings
        self.loadingState = loadingState
        self.simplified = simplified
    }
}

/// `ui.tab.SimplifiedChordUiState`: a chord shown simplified in the tab, and the one the tab has
public struct SimplifiedChordUiState: Hashable, Sendable {
    public var simpler: String
    public var original: String
    /// Whether the chord sheet shows `original`
    public var showsOriginal: Bool
    public init(simpler: String, original: String, showsOriginal: Bool) {
        self.simpler = simpler
        self.original = original
        self.showsOriginal = showsOriginal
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
    /// How far the TV simplifies chords, from 0; nil from a TV app that doesn't say
    public var simplifyLevel: Int? = nil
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

/// `data.SponsorNotice`: who sponsors the Pro the user has
public struct SponsorNotice: Hashable, Sendable {
    /// The approved names of everyone who sponsors Pro now, or of who sponsors it for this account; at least one
    public var names: [String]
    /// When the last of their sponsorships ends
    public var until: Date
    /// Whether it's sponsored for only this account, rather than for everyone
    public var isForAccount: Bool

    public init(names: [String], until: Date, isForAccount: Bool = false) {
        self.names = names
        self.until = until
        self.isForAccount = isForAccount
    }
}

/// `ui.common.SponsorNoticeUiState`: the dialog that says who sponsors Pro, over any screen
public struct SponsorNoticeUiState: Hashable, Sendable {
    /// Nil while there's nothing to show
    public var notice: SponsorNotice? = nil
    public init() {}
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

/// `ui.cast.CastCodeError`: why the code typed didn't connect
public enum CastCodeError: CaseIterable, Hashable, Sendable {
    /// It isn't a code, or no TV shows it
    case notFound
    /// The TV didn't answer
    case timedOut
    /// Something else went wrong
    case failed
}

/// `ui.cast.CastPickerUiState`: the TVs to cast to, and the code of a TV browser
public struct CastPickerUiState: Hashable, Sendable {
    /// A TV found on the Wi-Fi (`data.cast.CastDevice`)
    public struct Device: Hashable, Sendable, Identifiable {
        public let id: String
        public let name: String
        public init(id: String, name: String) {
            self.id = id
            self.name = name
        }
    }

    /// Whether this phone is casting (`data.cast.CastUiState`)
    public enum Session: Hashable, Sendable {
        case idle
        case connecting(tvName: String)
        case connected(tvName: String)
        case reconnecting(tvName: String)
        case failed
    }

    public var devices: [Device] = []
    public var session: Session = .idle
    /// Whether a TV browser can be connected to with its code
    public var connectsWithCode = false
    /// The code as typed
    public var code = ""
    /// Goes up when the ViewModel changes `code` itself, so the field takes it again
    public var codeRevision = 0
    /// Whether `code` could be a code, so connecting with it can be tried
    public var codeComplete = false
    /// Why the last code didn't connect, or nil
    public var codeError: CastCodeError? = nil
    public init() {}
}

/// `ui.tab.OwnFixStatus`: where the user's own fix to the tab is, while the tab is shown with it
public enum OwnFixStatus: CaseIterable, Hashable, Sendable { case pending, declined }

/// `ui.tab.VersionGroup`: one section of the version menu, where Chords are those for every instrument
public struct VersionGroup: Hashable, Sendable, Identifiable {
    public var kind: NewTabKind
    /// Most voted first; never empty
    public var versions: [Tab]
    public var id: NewTabKind { kind }
    public init(kind: NewTabKind, versions: [Tab]) { self.kind = kind; self.versions = versions }
}

/// `ui.tab.VersionMarks`: what the user has to do with a version of a song
public struct VersionMarks: Hashable, Sendable {
    /// The user wrote it
    public var isOwn: Bool
    /// It's in Favorites
    public var isFavorite: Bool
    /// It's in at least one of the user's playlists
    public var inPlaylist: Bool
    /// Moderators answered about it, and the user hasn't seen that yet
    public var hasNewResponse: Bool
    public init(isOwn: Bool = false, isFavorite: Bool = false, inPlaylist: Bool = false, hasNewResponse: Bool = false) {
        self.isOwn = isOwn
        self.isFavorite = isFavorite
        self.inPlaylist = inPlaylist
        self.hasNewResponse = hasNewResponse
    }
}

/// `ui.tab.TabUiState`
public struct TabUiState: Hashable, Sendable {
    public var loadingState: LoadingState = .loading
    /// Whether to offer the feedback form because the tab's link couldn't be opened
    public var canReportLink = false
    /// The tab is being downloaded again while its content stays on the screen
    public var isReloading = false
    public var tab: Tab? = nil
    /// The tab as `viewMode` shows it; a block with nothing to show in it is empty
    public var content: [TabContentBlock] = []
    /// How much of the tab is shown: what the user chose for every tab, if this one has something to show in it
    public var viewMode = TabViewMode.default
    /// The view modes that have something of this tab to show
    public var availableViewModes: Set<TabViewMode> = [.default]
    public var hasChords = true
    /// Kotlin's: whether chords are on the screen, to transpose, simplify and pin
    public var showsChords = true
    public var transpose = 0
    /// The key the tab is shown in and the easier ones; nil if it has no chords
    public var keys: KeyChoices? = nil
    /// Kotlin's: the keys to choose from; empty if none are easier, or for another instrument or tuning than a standard guitar's
    public var keyChoices: [KeyChoice] = []
    /// Kotlin's: what to choose from when the keys were rated and none is easier than as written; empty otherwise
    public var keysWithNoneEasier: [KeyChoice] = []
    /// Works out the key with any capo; nil until the tab's content is known, or if it has neither a key nor chords
    public var keyCalculator: KeyCalculator? = nil
    public var isFavorite = false
    /// The tab came from the phone casting to this TV and isn't stored, so it can't go in Favorites or a playlist
    public var isCopyFromPhone = false
    /// The song's versions, in the version menu's sections: this tab's kind first
    public var versionGroups: [VersionGroup] = []
    /// What the user has to do with the versions, by tab ID; one they have nothing to do with may be missing
    public var versionMarks: [String: VersionMarks] = [:]
    /// The user's drafts of versions of this song and changes to its tabs, last edited first, for the version menu
    public var drafts: [DraftSummary] = []
    public var playlist: TabPlaylistUiState? = nil
    public var myRating: Int? = nil
    public var canRate = false
    /// What the popup asking to sign in says (the key of a string), or nil while it's closed; `signInFor` in Kotlin
    public var signInPrompt: String? = nil
    /// Only known once `noteState` is `.loaded`: until then nil doesn't mean there's no note
    public var myNote: String? = nil
    public var noteState: NoteState = .loaded
    /// Signed in, the note that's still only on this device, as it couldn't be added to the account's; nil for none
    public var leftoverNote: String? = nil
    /// The signed-in user wrote this private, pending or declined tab, so can change it in place rather than suggest a fix
    public var canEditOwn = false
    /// What a fix the user suggests to the tab may change, or nil until it has loaded
    public var fixLimit: FixLimit? = nil
    /// The user wrote this tab
    public var isOwnTab = false
    /// What the user submits is published without review, as an admin's
    public var isAdmin = false
    /// The user can open this private tab only as an admin, so can't share or leave it
    public var isSeenAsAdmin = false
    /// The user's own tab is being submitted for review, taken back to private or deleted
    public var isChangingStatus = false
    /// The user deleted this (their own private) tab, so the screen closes
    public var isTabDeleted = false
    /// What moderators answered about this tab or the user's fix to it; call `onReviewCardShown` once it's on the screen
    public var reviewCard: ReviewCardUiState? = nil
    /// `tab` is shown with the fix the signed-in user suggested, which only they see; nil if it's as everyone sees it
    public var ownFix: OwnFixStatus? = nil
    /// The review of the user's own tab, or of the fix `tab` is shown with, is taking longer than normal
    public var isReviewSlow = false
    /// When to hide the status bar on the tab; the toolbars are only hidden while it autoscrolls. Never `always` without Pro.
    public var immersiveMode: ImmersiveMode = .whileAutoscrolling
    public var fontSizeSp: Double = 14
    public var fontStyle: FontStyle = .modern
    /// Whether songs are sized to fit on the page; the screen then works out the size for `onFitTextSize`
    public var fitSongOnPage = false
    /// Whether songs are to fit on the page but this one doesn't at any size, so it has the size saved for it
    public var songTooLongToFit = false
    /// How many columns the tab is shown in, where there's room for more than one
    public var songColumns = SongColumns.one
    /// Whether the tab has less space between its lines and sections
    public var compactSpacing = false
    public var pageTurnerMode: PageTurnerMode = .off
    /// Whether page turner presses would do something if the user had Pro
    public var pageTurnerNeedsPro = false
    public var autoscroll = AutoscrollUiState()
    public var chords = TabChordsUiState()
    public var chordDetails: ChordDetailsUiState? = nil
    public var playlistChecklist = PlaylistChecklistUiState()
    /// The user's tags, with which of them the song has
    public var tagChecklist = TagChecklistUiState()
    public var chordSequence: ChordSequence = .empty
    public var currentChord: ChordEvent? = nil
    /// The playlist entry the tab was just added as, which the screen goes on as (`onPlaylistEntryOpened`)
    public var openPlaylistEntry: Int? = nil
    /// Calibrating chord following, which shows its panel in place of the autoscroll button; nil when not
    public var calibration: ChordCalibrationUiState? = nil
    public var userMessage: UserMessage? = nil
    /// Kotlin's: whether the microphone is needed now (following chords and playing, or calibrating)
    public var wantsMicrophone = false
    /// Kotlin's: whether the "your rating" row is shown under the tab: not for private tabs
    public var showRating = true
    /// Kotlin's: Share opens a private tab's share sheet (inviting people) rather than sharing its link
    public var sharesPrivateTab = false
    /// Kotlin's: whether that share sheet has anything in it
    public var offersPrivateSharing = false
    /// Whether to offer the Cast button (`TabUiState.cast.available`)
    public var castAvailable = false
    /// Set while connected to a TV: the screen then is a remote for it (`TabUiState.cast.remote`)
    public var castRemote: TabRemoteUiState? = nil
    /// Kotlin's: the remote shows Smart Scroll as on: this phone follows the chords, and the TV follows the phone
    public var castFollowsChords = false
    /// Kotlin's: the remote shows autoscroll as running, on the TV or as Smart Scroll on this phone
    public var castAutoscrollRunning = false
    public init() {}
}

// MARK: - Playlists

/// `ui.playlist.PlaylistUiState`
public struct PlaylistUiState: Hashable, Sendable {
    public var title = ""
    public var description = ""
    /// The playlist's songs as they're shown: in the playlist's own order until the user sorts or filters them
    public var list = SongListUiState(sortBy: .playlistOrder)
    /// The songs that are shown
    public var songs: [PlaylistTab] { list.songs }
    /// Kotlin's: whether songs can be moved, which only makes sense while all of them are shown in the playlist's own order
    public var canReorder: Bool { list.sortBy == .playlistOrder && list.filter?.isFiltering != true }
    /// The tabs moderators answered about that the user hasn't seen the answer to, which the list marks
    public var newResponseTabIds: Set<String> = []
    /// The names of each tagged song's tags, by tab ID
    public var tagsOfTabs: [String: [SongTag]] = [:]
    /// The IDs of the tabs in Favorites
    public var favoriteTabIds: Set<String> = []
    public var isPlus = false
    /// Whether it's still unknown if the account has Pro, so `isPlus` being false means nothing yet
    public var isCheckingPro = false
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
    /// Why `people` couldn't be loaded, or nil; `loadPeople` tries again
    public var peopleError: MessageKey? = nil
    /// The uids of the people being removed
    public var removingMembers: Set<String> = []
    /// Asking before removing someone, or nil
    public var confirmingRemoval: RemovePersonUiState? = nil
    public var selection = SongSelectionUiState()
    public var userMessage: UserMessage? = nil
    /// Kotlin's: whether the playlist has a Share button; sharing is a Pro feature, so an edition without Pro has none
    public var canShare = true
    /// Where exporting a playlist stands; there's one export at a time, so it may be of another playlist
    public var songExport = PlaylistExportState()
    /// Kotlin's: whether the playlist has songs to export, shown or not
    public var canExport = false
    public init() {}
}

/// `data.PlaylistExportState`: where exporting a playlist's songs stands
public struct PlaylistExportState: Hashable, Sendable {
    /// Kotlin's: the steps of an export
    public enum Stage: CaseIterable, Hashable, Sendable {
        case idle, running, finished
    }
    public var stage = Stage.idle
    public var playlistTitle = ""
    /// How many songs the playlist has
    public var songCount = 0
    /// How many songs were exported, or failed
    public var doneCount = 0
    /// How many songs were exported
    public var exportedCount = 0
    /// The songs that couldn't be exported; one whose name isn't known is an empty text
    public var failedSongs: [String] = []
    /// The user stopped the export, which ends after the song it's on
    public var isCancelled = false
    /// A song couldn't be downloaded because there's no internet connection
    public var isOffline = false
    /// The files couldn't be saved where the user chose
    public var couldNotWrite = false
    public init() {}
}

/// `ui.playlist.SongDetails`: where downloading the tabs of a shared playlist stands, which some sorts and filters need
public enum SongDetails: CaseIterable, Hashable, Sendable {
    /// Nothing the user did needs them yet
    case notDownloaded
    case downloading
    case downloaded
    /// The download failed, for example while offline
    case failed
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
    /// Kotlin's: whether the playlist says a Pro user shared it; an edition without Pro doesn't mention it
    public var showSharedByPro = true
    /// The songs, sorted, and filtered while the filter is open; an entry's ID is its place in the playlist, from 1
    public var list = SongListUiState(sortBy: .playlistOrder)
    /// Whether the songs' tabs are downloaded. Until they are, the filter has no groups that need them.
    public var songDetails = SongDetails.notDownloaded
    /// Kotlin's: whether to offer the filters that need the songs' tabs downloaded
    public var hasMoreFilters: Bool { songDetails != .downloaded }
    /// That a copy couldn't be saved
    public var userMessage: UserMessage?
    public init(
        status: Status = .loading, isSaving: Bool = false, showSharedByPro: Bool = true,
        list: SongListUiState = SongListUiState(sortBy: .playlistOrder), songDetails: SongDetails = .notDownloaded, userMessage: UserMessage? = nil
    ) {
        self.status = status
        self.isSaving = isSaving
        self.showSharedByPro = showSharedByPro
        self.list = list
        self.songDetails = songDetails
        self.userMessage = userMessage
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

/// `ui.create.TabLoad`: whether the tab being changed or started from is filled in yet, before which nothing can be written
public enum TabLoad: String, CaseIterable, Hashable, Sendable {
    /// It's filled in, or there's none to fill in
    case done
    case loading
    /// It couldn't be loaded; `retryTabLoad()` tries again
    case failed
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

    /// Whether the new song has a name, an artist and a genre, so it can be picked
    public var canPickNewSong: Bool {
        !newSongName.trimmingCharacters(in: .whitespaces).isEmpty && !newSongArtist.trimmingCharacters(in: .whitespaces).isEmpty
            && newSongGenre != .other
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
    public var content = EditorContent.empty
    public var selection: DocSelection? = nil
    /// The chord the bar can change, move or delete, as the cursor was put at it; nil while typing. Deleting the letter
    /// under it deletes it too.
    public var selectedChord: ChordPlace? = nil
    public var composition: TextSelection? = nil
    public var focusRequest = 0
    /// Whether undo or redo moved the cursor last, which should only take the focus if the keyboard is open already
    public var cursorFromHistory = false
    public var fretPadOpen = false
    public var staffAsText = false
    public var revision = 0
    /// Whether there's an edit to undo
    public var canUndo = false
    /// Whether there's an undone edit to redo
    public var canRedo = false
    public init() {}
}

/// `data.tab.editor.FixLimit`: what moderators approve in a fix to a tab, less the more people rely on it
public enum FixLimit: CaseIterable, Hashable, Sendable { case anyMistake, textOnly, obviousTypos, detailsOnly, noLimit }

/// `ui.create.NewVersionOf`: where a fix went on as a new version, on its review sheet if `openReview`
public struct NewVersionOf: Hashable, Sendable {
    public let songId: String
    public let tabId: String
    public let openReview: Bool
    /// The editor of the draft it's in, or nil if nothing was changed yet
    public let draft: String?
    public init(songId: String, tabId: String, openReview: Bool = true, draft: String? = nil) {
        self.songId = songId
        self.tabId = tabId
        self.openReview = openReview
        self.draft = draft
    }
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
    /// The ID of the instrument the tab is for
    public var instrumentId = "guitar"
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
    public var preview: [TabContentBlock] = []
    public var fontStyle: FontStyle = .modern
    /// Whether to offer the guide to writing tabs: until its card is closed, and only for a new tab or version
    public var showTabGuideCard = false
    public var submissionStatus: LoadingState = .notStarted
    public var createdTabId: String? = nil
    public var problems: [SubmitProblem] = [.songNotLoaded, .noContent, .noDifficulty, .noTuning]
    public var isSignedIn = false
    public var hasPendingFix = false
    /// Why moderators declined the user's tab or fix being changed here; empty if they gave no reason, nil if it wasn't declined
    public var declinedReason: String? = nil
    /// Submitting replaces an earlier fix of the user's to this tab, which isn't filled in here
    public var replacesEarlierFix = false
    /// What's written is in a saved draft, which the list of drafts opens
    public var isSavedDraft = false
    /// The draft was just saved with `saveDraft`, so the screen closes
    public var draftSaved = false
    /// How many drafts to offer instead of a new tab: 0 once something is written, and for anything but a new tab
    public var draftsToOffer = 0
    /// The tab has changed since the draft was written; `loadLatestVersion` starts again from it as it is now
    public var tabChangedSinceDraft = false
    /// Submitting sends the user's own declined tab for review again, rather than just saving the change
    public var isResubmission: Bool { mode == .editOwn && declinedReason != nil }
    public var hasUnsavedChanges = false
    /// For a new tab or version: keep it to the user (private) rather than submitting it for review. On by default.
    public var keepPrivate = true
    /// Whether `keepPrivate` can be changed: not while the tab is being sent, or once the server has it
    public var canChangePrivacy = true
    /// The tab's markup, which the editor writes back to on every edit
    public var content = ""
    public var versionDescription = ""
    public var summary = ""
    /// Goes up when the ViewModel filled in `versionDescription` or `summary` itself
    public var detailsRevision = 0
    /// What the visual editor shows
    public var editor = DocumentEditorState()
    /// The editor only shows once this is `.done`
    public var tabLoad: TabLoad = .done
    /// The fix changes so much of the tab that moderators may decline it, so the review offers to make it a new version
    public var isBigFix = false
    /// What moderators approve in a fix to this tab, or nil until the tab has loaded, and when this isn't a fix
    public var fixLimit: FixLimit? = nil
    /// What the signed in account submits is published without review, as an admin's
    public var isAdmin = false
    /// The user's own tab being changed is private (or hasn't loaded yet), so saving it publishes nothing
    public var isOwnTabPrivate = false
    /// Once submitted, it's public already, rather than private or waiting for review
    public var wasPublished = false
    /// Submitting publishes this at once, without review
    public var publishes: Bool {
        guard isAdmin else { return false }
        return switch mode {
        case .newTab, .newVersion: !keepPrivate
        case .suggestFix: true
        case .editOwn: !isOwnTabPrivate
        }
    }
    /// The song's name and artist couldn't be loaded; `retrySongDetails` tries again
    public var songLoadFailed = false
    /// Set once `makeNewVersion(openReview:)` has kept the draft: the screen goes on in the new version's editor
    public var newVersionOf: NewVersionOf? = nil
    /// A message to show, such as the Undo for a deleted staff
    public var userMessage: UserMessage? = nil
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
    /// The starred tunings to switch between, of any instrument, without those that need Pro the user doesn't have
    public var favorites: [Tuning] = []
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
    /// The IDs of the starred tunings
    public var favoriteIds: Set<String> = []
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
    /// A message to show, such as the Undo for a deleted tuning
    public var userMessage: UserMessage? = nil
    public init() {}

    /// Whether `instrument` is listed
    public func shows(_ instrument: TunerInstrument) -> Bool { shownInstruments.contains(instrument) }
    /// Whether `tuning` has a star to tap: one that needs Pro the user doesn't have can't be switched to
    public func canFavorite(_ tuning: Tuning) -> Bool { tuning.isAvailable(isPlus: isPlus) }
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
    /// When the status bar is hidden on the tab screen; never `always` without Pro
    public var immersiveMode: ImmersiveMode = .whileAutoscrolling
    public var pageTurnerMode: PageTurnerMode = .autoscroll
    public var isPlus = false
    /// Whether Pro features are shown at all; without Pro in this edition, the Pro settings are hidden
    public var proAvailable = true
    public var chordNotation: ChordNotation = .english
    /// Kotlin's: whether the Pro settings (autoscroll button opacity, hiding the system bars, page turner) are
    /// shown, locked or not
    public var showProSettings = true
    /// Whether the account is an admin; the admin mode switch is hidden from everyone else
    public var showAdminMode = false
    /// Whether an admin's account does what only admins can, rather than working like anyone's
    public var adminMode = false
    /// Whether the tabs opened and played are remembered on this device
    public var keepPlayHistory = true
    /// Whether there is a play history to clear
    public var hasPlayHistory = false
    /// Whether the review emails setting is shown: only signed in
    public var showReviewEmails = false
    /// Whether moderators' answers are emailed; nil while that isn't known, when it can't be changed
    public var reviewEmails: Bool? = nil
    /// Whether the review emails couldn't be changed, which the screen says
    public var reviewEmailsFailed = false
    /// Whether the user, signed out, turned Smart Scroll on, so the screen asks them to sign in
    public var asksToSignIn = false
    public init() {}
}

/// `data.TvApproval`: what came of approving a TV's code
public enum TvApproval: CaseIterable, Hashable, Sendable {
    case approved
    /// No TV is waiting with this code: it's wrong, expired or already used
    case wrongCode
    /// It was approved already; the TV signs in by itself in a few seconds
    case alreadyApproved
    case failed
}

/// `ui.account.TvApprovalUiState`: what the screen that signs a TV in to this account shows
public struct TvApprovalUiState: Hashable, Sendable {
    /// The TV's code in two halves, as the TV shows it (`TvSignIn.formatCode`)
    public var formattedCode = ""
    public var isSignedIn = false
    public var signedInEmail: String? = nil
    /// Whether the code is being approved, when it can't be changed
    public var isBusy = false
    /// What came of it, or nil before that and once the code was changed
    public var result: TvApproval? = nil
    /// Whether the code is complete and someone is signed in to approve it
    public var canApprove = false
    public init() {}
}

/// `ui.account.SignInPromptUiState`
public struct SignInPromptUiState: Hashable, Sendable {
    public var isSignedIn = false
    /// Whether the signed in account has Pro
    public var isPlus = false
    /// Whether it's still unknown if the account that just signed in has Pro
    public var isCheckingPro = false
    /// When the Pro someone sponsors for everyone ends, which signing in is enough to get; nil if nobody does
    public var proSponsoredUntil: Date? = nil
    public var arePasskeysAvailable = false
    /// The address a sign-in link was last emailed to from the popup, or nil
    public var emailLinkSentTo: String? = nil
    public var isBusy = false
    /// Why the last try to sign in failed, or nil
    public var errorMessage: String? = nil
    public init() {}
}

/// `ui.account.AccountUiState`
public struct AccountUiState: Hashable, Sendable {
    public var signedInEmail: String? = nil
    public var isSignedIn = false
    public var isPlus = false
    /// Whether this edition has Pro; without it the screen is only about the account
    public var proAvailable = true
    /// Whether the account has Pro that this edition can't use, which the screen says
    public var hasUnavailablePro = false
    public var plusExpiresAt: Date? = nil
    public var plusHasNoEndDate = false
    /// When sponsored Pro ends, for a user who has it from that or would by signing in; nil for someone with their own, or if nobody sponsors it
    public var proSponsoredUntil: Date? = nil
    /// The names of who sponsors it; may be empty
    public var proSponsors: [String] = []
    /// Whether it's sponsored for only this account, rather than for everyone
    public var isProSponsoredForAccount = false
    /// `hasPlaySubscription` on Android: whether the store (App Store here) has an active subscription
    public var hasStoreSubscription = false
    /// What Pro costs a year, or nil if it can't be bought now
    public var plusPrice: String? = nil
    /// What Pro costs a month, or nil if that can't be bought now
    public var plusMonthlyPrice: String? = nil
    public var purchaseFailed = false
    public var hasUnlinkedPurchase = false
    /// Whether the user asked to restore purchases and the store has none
    public var nothingToRestore = false
    public var linkState: LinkState = .idle
    public var emailLinkSentTo: String? = nil
    public var needsEmailToFinishSignIn = false
    /// Whether passkeys can be used in this build, to sign in or for the account
    public var arePasskeysAvailable = false
    /// The account's passkeys, oldest first, or nil while they aren't loaded
    public var passkeys: [PasskeyItem]? = nil
    /// Whether `passkeys` couldn't be loaded
    public var passkeysFailed = false
    public var isBusy = false
    public var errorMessage: String? = nil
    /// Whether feedback was sent, until `onUserMessageShown`
    public var userMessage: UserMessage? = nil
    public init() {}
}

/// `data.Passkey`: one of the account's passkeys, on this device or another
public struct PasskeyItem: Hashable, Sendable, Identifiable {
    public let id: String
    public let name: String
    public let createdAt: Date
    /// To within a day, or nil if it was never used
    public let lastUsedAt: Date?

    public init(id: String, name: String, createdAt: Date, lastUsedAt: Date?) {
        self.id = id
        self.name = name
        self.createdAt = createdAt
        self.lastUsedAt = lastUsedAt
    }
}
