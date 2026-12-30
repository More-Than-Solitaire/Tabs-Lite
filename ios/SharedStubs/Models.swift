// Swift mirrors of the Kotlin data types the screens use. Field names are the Kotlin names; the types
// are the Swift types the Kotlin ones export as (Int for Kotlin Int, Int64 for Long, Double for Float and
// Double). Enum cases are lowerCamelCase, as SKIE exports Kotlin enum entries. See INTEGRATION.md.
import Foundation

// MARK: - Tabs

/// `com.gbros.tabslite.data.tab.Tab`
public struct Tab: Identifiable, Hashable, Sendable {
    public var tabId: String
    public var songId: String = ""
    public var songName: String = ""
    public var songGenre: String = ""
    public var artistName: String = ""
    public var artistId: String = ""
    /// "Chords" or "Tabs" (older tabs may have a combined name like "Ukulele Chords")
    public var type: String = ""
    /// The instrument it's written for (`Tab.instrumentId`), empty for guitar
    public var instrument: String = ""
    public var part: String = ""
    public var version: Int = 0
    public var votes: Int = 0
    public var rating: Double = 0
    public var date: Int64 = 0
    public var status: String = ""
    public var tabAccessType: String = "public"
    public var tonalityName: String = ""
    public var versionDescription: String = ""
    public var isVerified: Bool = false
    public var isTabMl: Bool = false
    public var versionsCount: Int = 1
    public var recommended: [String] = []
    public var difficulty: String = "novice"
    public var tuning: String = "E A D G B E"
    public var capo: Int = 0
    public var contributorUserId: String = "0"
    public var contributorUserName: String = "Unregistered"
    public var content: String = ""
    /// The uids of the people who can see a private tab, its author included
    public var readers: [String] = []

    public var id: String { tabId }

    /// `Tab.tabType`: the kind of this tab, or nil if the app can't show it
    public var tabType: TabType? { TabType.of(type, instrument: instrument) }

    /// `Tab.chordsInstrument`: the instrument a chord sheet is for, if that isn't guitar; nil for tablature
    public var chordsInstrument: Instrument? {
        switch tabType {
        case .ukulele: .ukulele
        case .chords:
            switch instrument.trimmingCharacters(in: .whitespaces).lowercased() {
            case "7-string guitar": .sevenStringGuitar
            case "bass": .bass
            case "banjo": .banjo
            case "tenor banjo": .tenorBanjo
            case "piano": .piano
            default: nil
            }
        default: nil
        }
    }

    /// `Tab.isPrivate`: only its `readers` can see it
    public var isPrivate: Bool { status == Tab.statusPrivate }
    /// `Tab.isSharedWithOthers`: someone besides its author can see it
    public var isSharedWithOthers: Bool { readers.count > 1 }
    /// `Tab.isWrittenBy`
    public func isWrittenBy(_ uid: String?) -> Bool { uid != nil && contributorUserId == uid }
    /// `Tab.STATUS_PRIVATE`
    public static let statusPrivate = "private"
    /// `Tab.STATUS_PENDING`
    public static let statusPending = "pending"
    /// `Tab.STATUS_REJECTED`
    public static let statusRejected = "rejected"
    /// `status` of a tab that was taken down, which only admins see
    public static let statusTakedown = "takedown"
    /// `Tab.STATUS_GONE`: the user's own tab, which isn't on the server any more
    public static let statusGone = "gone"

    public init(tabId: String, songId: String = "", songName: String = "", artistName: String = "", artistId: String = "", type: String = "Chords", instrument: String = "", version: Int = 1, votes: Int = 0, rating: Double = 0, date: Int64 = 0, status: String = "approved", tonalityName: String = "", versionDescription: String = "", versionsCount: Int = 1, difficulty: String = "novice", tuning: String = "E A D G B E", capo: Int = 0, contributorUserId: String = "0", contributorUserName: String = "Unregistered", content: String = "", readers: [String] = []) {
        self.tabId = tabId
        self.songId = songId
        self.songName = songName
        self.artistName = artistName
        self.artistId = artistId
        self.type = type
        self.instrument = instrument
        self.version = version
        self.votes = votes
        self.rating = rating
        self.date = date
        self.status = status
        self.tonalityName = tonalityName
        self.versionDescription = versionDescription
        self.versionsCount = versionsCount
        self.difficulty = difficulty
        self.tuning = tuning
        self.capo = capo
        self.contributorUserId = contributorUserId
        self.contributorUserName = contributorUserName
        self.content = content
        self.readers = readers
    }
}

/// `com.gbros.tabslite.data.tab.TabType`
public enum TabType: String, CaseIterable, Hashable, Sendable {
    case chords, tabs, ukulele, bass, drums

    /// `TabType.serverName`
    public var serverName: String {
        switch self {
        case .chords: "Chords"
        case .tabs: "Tabs"
        case .ukulele: "Ukulele Chords"
        case .bass: "Bass Tabs"
        case .drums: "Drum Tabs"
        }
    }

    /// `TabType.form`: the `type` it's stored with alongside `instrument`
    public var form: String {
        switch self {
        case .chords, .ukulele: "Chords"
        case .tabs, .bass, .drums: "Tabs"
        }
    }

    /// `TabType.instrument`: nil for guitar
    public var instrument: String? {
        switch self {
        case .chords, .tabs: nil
        case .ukulele: "ukulele"
        case .bass: "bass"
        case .drums: "drums"
        }
    }

    public static let defaultSearchTypes: Set<TabType> = [.chords]

    /// `TabType.of`: the kind of a tab stored as a type (or an old combined name) and an instrument (empty for guitar)
    public static func of(_ type: String, instrument: String? = nil) -> TabType? {
        let trimmed = type.trimmingCharacters(in: .whitespaces)
        guard let byName = allCases.first(where: { $0.serverName.caseInsensitiveCompare(trimmed) == .orderedSame }) else { return nil }
        let id = (instrument ?? "").trimmingCharacters(in: .whitespaces).lowercased()
        if id.isEmpty || id == "guitar" || byName.instrument != nil { return byName }
        return allCases.first { $0.form == byName.form && $0.instrument == id } ?? byName
    }
}

/// `com.gbros.tabslite.data.tab.SongSearchResult`
public struct SongSearchResult: Identifiable, Hashable, Sendable {
    public var song: Tab
    /// How many versions of each type, in `TabType` order
    public var typeCounts: [TabType: Int]
    public var id: String { song.songId }
    public var firstType: TabType? { orderedTypeCounts.first?.0 }
    public var orderedTypeCounts: [(TabType, Int)] {
        TabType.allCases.compactMap { type in typeCounts[type].map { (type, $0) } }
    }
    public init(song: Tab, typeCounts: [TabType: Int]) {
        self.song = song
        self.typeCounts = typeCounts
    }

    /// `SongSearchResult.groupBySong`
    public static func groupBySong(_ tabs: [Tab]) -> [SongSearchResult] {
        var order: [String] = []
        var bySong: [String: [Tab]] = [:]
        var seen = Set<String>()
        for tab in tabs where tab.tabType != nil && !seen.contains(tab.tabId) {
            seen.insert(tab.tabId)
            if bySong[tab.songId] == nil { order.append(tab.songId) }
            bySong[tab.songId, default: []].append(tab)
        }
        return order.map { songId in
            let versions = bySong[songId]!
            var counts: [TabType: Int] = [:]
            for v in versions { counts[v.tabType!, default: 0] += 1 }
            return SongSearchResult(song: versions[0], typeCounts: counts)
        }
    }
}

/// `com.gbros.tabslite.data.tab.TabDifficulty`
public enum TabDifficulty: String, CaseIterable, Hashable, Sendable {
    case notSet, novice, intermediate, advanced
}

/// `com.gbros.tabslite.data.tab.TabTuning`
public enum TabTuning: String, CaseIterable, Hashable, Sendable {
    case standard, dropD, celtic, openG, openD, halfStepDown, doubleDropD, openC
    case openE, dropC, cSharpStandard, cStandard, bStandard, dropB, dropBFlat
    case bassStandard, bassDropD, bassHalfStepDown, bassDropC
    case ukuleleStandard, ukuleleBaritone
    case sevenStringStandard, sevenStringDropA, sevenStringFullStepDown, sevenStringLowC, sevenStringRussianOpenG
    case banjoOpenG, banjoDoubleC, banjoDropC, banjoSawmill, banjoOpenD, banjoDoubleD
    case tenorBanjoStandard, tenorBanjoIrish

    /// `TabTuning.NO_TUNING`: what's sent as the tuning of a drum tab
    public static let noTuning = ""

    /// `TabTuning.toString()`
    public var notes: String {
        switch self {
        case .standard: "E A D G B E"
        case .dropD: "D A D G B E"
        case .celtic: "D A D G A D"
        case .openG: "D G D G B D"
        case .openD: "D A D F# A D"
        case .halfStepDown: "Eb Ab Db Gb Bb Eb"
        case .doubleDropD: "D A D G B D"
        case .openC: "C G C G C E"
        case .openE: "E B E G# B E"
        case .dropC: "C G C F A D"
        case .cSharpStandard: "C# F# B E G# C#"
        case .cStandard: "C F Bb Eb G C"
        case .bStandard: "B E A D F# B"
        case .dropB: "B F# B E G# C#"
        case .dropBFlat: "Bb F Bb Eb G C"
        case .bassStandard: "E A D G"
        case .bassDropD: "D A D G"
        case .bassHalfStepDown: "Eb Ab Db Gb"
        case .bassDropC: "C G C F"
        case .ukuleleStandard: "G C E A"
        case .ukuleleBaritone: "D G B E"
        case .sevenStringStandard: "B E A D G B E"
        case .sevenStringDropA: "A E A D G B E"
        case .sevenStringFullStepDown: "A D G C F A D"
        case .sevenStringLowC: "C E A D G B E"
        case .sevenStringRussianOpenG: "D G B D G B D"
        case .banjoOpenG: "G D G B D"
        case .banjoDoubleC: "G C G C D"
        case .banjoDropC: "G C G B D"
        case .banjoSawmill: "G D G C D"
        case .banjoOpenD: "F# D F# A D"
        case .banjoDoubleD: "A D A D E"
        case .tenorBanjoStandard: "C G D A"
        case .tenorBanjoIrish: "G D A E"
        }
    }

    /// `TabTuning.forType`: the tunings a tab of `type` can have, the standard one first; none for drums
    public static func forType(_ type: TabType) -> [TabTuning] {
        switch type {
        case .chords, .tabs: [.standard, .dropD, .celtic, .openG, .openD, .halfStepDown, .doubleDropD, .openC, .openE, .dropC, .cSharpStandard, .cStandard, .bStandard, .dropB, .dropBFlat]
        case .bass: [.bassStandard, .bassDropD, .bassHalfStepDown, .bassDropC]
        case .ukulele: [.ukuleleStandard, .ukuleleBaritone]
        case .drums: []
        }
    }

    /// `TabTuning.forInstrument`: the tunings of the instrument with this ID, the standard one first; none for drums
    public static func forInstrument(_ instrumentId: String) -> [TabTuning] {
        switch instrumentId {
        case "guitar": forType(.tabs)
        case "bass": forType(.bass)
        case "ukulele": forType(.ukulele)
        case "7-string guitar": [.sevenStringStandard, .sevenStringDropA, .sevenStringFullStepDown, .sevenStringLowC, .sevenStringRussianOpenG]
        case "banjo": [.banjoOpenG, .banjoDoubleC, .banjoDropC, .banjoSawmill, .banjoOpenD, .banjoDoubleD]
        case "tenor banjo": [.tenorBanjoStandard, .tenorBanjoIrish]
        default: []
        }
    }

    /// `TabTuning.strings`: the string names, lowest first; a 5-string banjo's short string, the first, is in lower case
    public var strings: [String] {
        let names = notes.split(separator: " ").map(String.init)
        return Self.forInstrument("banjo").contains(self) ? [names[0].lowercased()] + names.dropFirst() : names
    }
}

/// `com.gbros.tabslite.data.tab.SongGenre`
public enum SongGenre: String, CaseIterable, Hashable, Sendable {
    case other, blues, classical, comedy, country, darkwave, disco, electronic, experimental, folk, hipHop, jazz, metal, newAge, pop, rAndBFunkAndSoul, reggaeAndSka, religiousMusic, rock, soundtrack, worldMusic
}

// MARK: - Tab content

/// `data.tab.TabViewMode`: how much of a tab's content is shown
public enum TabViewMode: CaseIterable, Hashable, Sendable {
    /// Everything in the tab
    case `default`
    /// The lyrics and section names, without chords and tablature
    case lyricsOnly
    /// Each section's name and the chords it's played with, without lyrics and tablature
    case chordMap
}

/// One block of tab content, as plain text with typed spans (the Kotlin `TabContentBlock`)
public struct TabContentBlock: Hashable, Sendable {
    public var text: String
    public var spans: [TabSpan]
    /// Whether this block came from a `[tab]` section: its chords sit above the character they're attached to
    public var tab: Bool
    /// Whether the block has several lines that only line up in a monospaced font (tablature, chord charts)
    public var monospace: Bool
    /// Whether there was a blank line before this block
    public var spaceBefore: Bool

    public init(text: String, spans: [TabSpan], tab: Bool, monospace: Bool = false, spaceBefore: Bool = false) {
        self.text = text
        self.spans = spans
        self.tab = tab
        self.monospace = monospace
        self.spaceBefore = spaceBefore
    }
}

/// A range of a `TabContentBlock`'s text with a meaning. `start` and `end` are UTF-16 offsets, as Kotlin
/// string indexes are, with `end` exclusive.
public struct TabSpan: Hashable, Sendable {
    public enum Kind: Hashable, Sendable {
        /// A chord. Inline chords (outside `[tab]` sections) cover the chord name written into the text;
        /// others cover the one character the chord is drawn above. `original` is the chord the tab has here if
        /// `name` is a simpler one shown in its place.
        case chord(name: String, inline: Bool, original: String? = nil)
        /// A link to open with `openURL`
        case link(url: String)

        public var isChord: Bool {
            if case .chord = self { return true }
            return false
        }
    }
    public var start: Int
    public var end: Int
    public var kind: Kind
    public init(start: Int, end: Int, kind: Kind) {
        self.start = start
        self.end = end
        self.kind = kind
    }
}

// MARK: - Playlists

/// `com.gbros.tabslite.data.playlist.Playlist`
public struct Playlist: Identifiable, Hashable, Sendable {
    public var playlistId: Int
    public var userCreated: Bool
    public var title: String
    public var dateCreated: Int64
    public var dateModified: Int64
    public var description: String
    public var syncId: String
    public var id: Int { playlistId }

    public static let favoritesPlaylistId = -1
    public static let topTabsPlaylistId = -2

    public init(playlistId: Int, userCreated: Bool = true, title: String, dateCreated: Int64, dateModified: Int64, description: String, syncId: String = UUID().uuidString) {
        self.playlistId = playlistId
        self.userCreated = userCreated
        self.title = title
        self.dateCreated = dateCreated
        self.dateModified = dateModified
        self.description = description
        self.syncId = syncId
    }
}

/// `com.gbros.tabslite.data.playlist.PlaylistEntry`
public struct PlaylistEntry: Identifiable, Hashable, Sendable {
    public var entryId: Int
    public var playlistId: Int
    public var tabId: String
    public var nextEntryId: Int?
    public var prevEntryId: Int?
    public var dateAdded: Int64
    public var transpose: Int
    public var id: Int { entryId }
    public init(entryId: Int, playlistId: Int, tabId: String, nextEntryId: Int? = nil, prevEntryId: Int? = nil, dateAdded: Int64, transpose: Int = 0) {
        self.entryId = entryId
        self.playlistId = playlistId
        self.tabId = tabId
        self.nextEntryId = nextEntryId
        self.prevEntryId = prevEntryId
        self.dateAdded = dateAdded
        self.transpose = transpose
    }
}

/// `com.gbros.tabslite.data.playlist.PlaylistTab`: a playlist entry with its tab
public struct PlaylistTab: Identifiable, Hashable, Sendable {
    public var tab: Tab
    public var entry: PlaylistEntry
    public var id: Int { entry.entryId }
    public init(tab: Tab, entry: PlaylistEntry) {
        self.tab = tab
        self.entry = entry
    }
}

/// `com.gbros.tabslite.data.playlist.TabSuggestion`
public struct TabSuggestion: Identifiable, Hashable, Sendable {
    public var tab: Tab
    public var entryId: Int?
    public var playlistId: Int?
    public var id: String { tab.tabId }
    public init(tab: Tab, entryId: Int? = nil, playlistId: Int? = nil) {
        self.tab = tab
        self.entryId = entryId
        self.playlistId = playlistId
    }
}

/// `com.gbros.tabslite.data.sync.SharedPlaylist.Entry` and `.Snapshot`
public enum SharedPlaylist {
    public struct Entry: Hashable, Sendable {
        public var tabId: String
        public var transpose: Int
        public var songName: String
        public var artistName: String
        public init(tabId: String, transpose: Int, songName: String, artistName: String) {
            self.tabId = tabId
            self.transpose = transpose
            self.songName = songName
            self.artistName = artistName
        }
    }
    public struct Snapshot: Hashable, Sendable {
        public var title: String
        public var description: String
        public var entries: [Entry]
        /// Shared with the viewer as one of the people it's shared with (they joined with an invite), rather
        /// than with a link anyone can open. Its owner's private tabs in it are shared with them too.
        public var isMember: Bool
        public init(title: String, description: String, entries: [Entry], isMember: Bool = false) {
            self.title = title
            self.description = description
            self.entries = entries
            self.isMember = isMember
        }
    }

    /// `SharedPlaylist.link`
    public static func link(shareId: String) -> String { "https://tabslite.com/playlist/" + shareId }
}

// MARK: - Settings

/// `com.gbros.tabslite.ui.common.SortBy`
public enum SortBy: String, CaseIterable, Hashable, Sendable {
    case dateAdded, name, artistName, popularity
    /// The songs last played longest ago first, which Popular can't be sorted by
    case notPlayedRecently
    /// The songs played the most times first, which Popular can't be sorted by
    case mostPlayed
    /// The songs last submitted to Tabs Lite first, which only Popular can be sorted by
    case newlyAdded
    /// The order the user put the songs in, which only a playlist's own screen can be sorted by
    case playlistOrder

    /// The ways Popular can be sorted
    public static let forPopular: [SortBy] = [.newlyAdded, .name, .artistName, .popularity]

    /// The ways Favorites can be sorted, with the ones that need a play history only while a play history is kept
    public static func forFavorites(keepsPlayHistory: Bool) -> [SortBy] {
        [.dateAdded, .name, .artistName, .popularity] + (keepsPlayHistory ? [.notPlayedRecently, .mostPlayed] : [])
    }
}

/// `com.gbros.tabslite.ui.common.PlaylistsSortBy`
public enum PlaylistsSortBy: String, CaseIterable, Hashable, Sendable { case name, dateAdded, dateModified }

/// `com.gbros.tabslite.data.ThemeSelection`
public enum ThemeSelection: String, CaseIterable, Hashable, Sendable { case system, forceDark, forceLight }

/// `com.gbros.tabslite.data.FontStyle`
public enum FontStyle: String, CaseIterable, Hashable, Sendable { case mono, modern }

/// `com.gbros.tabslite.data.SongColumns`: how many columns a song is shown in where there's room
public enum SongColumns: CaseIterable, Hashable, Sendable {
    case one, two, three
    /// As many as suit the song
    case auto

    /// The most columns there are with it
    public var most: Int {
        switch self {
        case .one: 1
        case .two: 2
        case .three, .auto: 3
        }
    }
}

/// `com.gbros.tabslite.data.AutoscrollMode`
public enum AutoscrollMode: String, CaseIterable, Hashable, Sendable { case timed, followChords }

/// `com.gbros.tabslite.audio.SeekPrecision`: how the player told chord following where they are: tapped the chord,
/// tapped near it, or scrolled there
public enum SeekPrecision: String, CaseIterable, Hashable, Sendable { case exact, near, scrolled }

/// `com.gbros.tabslite.ui.tab.NoteState`: whether the user's note on a tab has loaded
public enum NoteState: String, CaseIterable, Hashable, Sendable { case loading, loaded, failed }

/// `com.gbros.tabslite.data.ImmersiveMode`: when the status bar and the toolbars are hidden on the tab screen
public enum ImmersiveMode: String, CaseIterable, Hashable, Sendable {
    case off, whileAutoscrolling, always

    /// Whether choosing it needs Pro, as Kotlin's `needsPro`
    public var needsPro: Bool { self == .always }
}

/// `com.gbros.tabslite.data.PageTurnerMode`
public enum PageTurnerMode: String, CaseIterable, Hashable, Sendable {
    case off, autoscroll, pageDown, lineDown

    /// Whether choosing it needs Pro, as Kotlin's `needsPro`
    public var needsPro: Bool { self == .pageDown || self == .lineDown }
}

/// `com.gbros.tabslite.data.chord.ChordNotation`
public enum ChordNotation: String, CaseIterable, Hashable, Sendable {
    case english, german, solfege

    /// `ChordNotation.display`: a chord's English name (like Bbm7/D, or a note like F#) in this notation, each part of
    /// a slash chord on its own. Anything that isn't a chord, like N.C., is left as it is.
    public func display(_ chord: String) -> String {
        guard self != .english else { return chord }
        return chord.split(separator: "/", omittingEmptySubsequences: false).map { displayPart(String($0)) }.joined(separator: "/")
    }

    private func displayPart(_ part: String) -> String {
        guard let letter = part.first, let natural = Self.naturals[letter] else { return part }
        let second = part.dropFirst().first
        let accidental: Character? = second == "#" || second == "b" ? second : nil
        let rest = String(part.dropFirst(accidental == nil ? 1 : 2))
        switch self {
        case .english:
            return part
        case .german:
            let pitchClass = (natural + (accidental == "#" ? 1 : accidental == "b" ? -1 : 0) + 12) % 12
            if pitchClass == 10 { return "B" + rest } // Bb and A# are both B
            if letter == "B" && accidental == nil { return "H" + rest }
            return part
        case .solfege:
            return Self.solfegeNames[letter]! + (accidental.map { String($0) } ?? "") + rest
        }
    }

    private static let naturals: [Character: Int] = ["C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11]
    private static let solfegeNames: [Character: String] = ["C": "Do", "D": "Re", "E": "Mi", "F": "Fa", "G": "Sol", "A": "La", "B": "Si"]
}

// MARK: - Loading and messages

/// `com.gbros.tabslite.LoadingState`, with the message as a `MessageKey` instead of a string resource ID
public enum LoadingState: Hashable, Sendable {
    case notStarted
    case loading
    case success
    case error(message: MessageKey, errorDetails: String = "")
}

/// `com.gbros.tabslite.ui.common.UserMessage`, with the message as a `MessageKey` instead of a string resource ID
public struct UserMessage: Hashable, Sendable, Identifiable {
    public var message: MessageKey
    public var formatArgs: [String]
    public var isError: Bool
    /// What the message's button does, or nil if it has none
    public var action: Action?
    /// What a second button does, shown before the one for `action`; nil if there's only one
    public var secondaryAction: Action?
    public var id: UUID
    public init(_ message: MessageKey, formatArgs: [String] = [], isError: Bool = false, action: Action? = nil, secondaryAction: Action? = nil, id: UUID = UUID()) {
        self.message = message
        self.formatArgs = formatArgs
        self.isError = isError
        self.action = action
        self.secondaryAction = secondaryAction
        self.id = id
    }

    /// `UserMessage.Action`: a button a message can have; the ViewModel that posted it is told when it's tapped
    public enum Action: CaseIterable, Hashable, Sendable {
        /// Starts calibrating chord following
        case calibrateChordFollowing
        /// Puts back the zoom, autoscroll speed and transposition that reloading the tab reset
        case undoReloadReset
        /// Puts back what was just deleted
        case undoDelete
        /// Gives the volume keys back to the volume; Android only
        case turnOffVolumeKeys
        /// Opens the account screen, to get Pro; the screen does it, not the ViewModel
        case getPro
        /// Has page turner presses do nothing
        case turnOffPageTurner
    }
}
