import Foundation

/// `data.filter.FilterGroup`: what songs can be filtered by
public enum FilterGroup: CaseIterable, Hashable, Sendable {
    case tags, playlists, kind, difficulty, capo, tuning
}

/// `data.filter.FilterValue`: one value of a `FilterGroup` that songs can be filtered by
public enum FilterValue: Hashable, Sendable {
    case withTag(Int)
    case inPlaylist(Int)
    case ofKind(TabType)
    case ofDifficulty(TabDifficulty)
    /// 0 is without a capo
    case withCapo(Int)
    /// The notes, lowest string first
    case inTuning(String)
}

/// `data.filter.FilterOption`: a value to pick, and how many songs would be left with it
public struct FilterOption: Hashable, Sendable {
    public var value: FilterValue
    public var count: Int
    public var picked: Bool
    public init(value: FilterValue, count: Int, picked: Bool) {
        self.value = value
        self.count = count
        self.picked = picked
    }
}

/// `ui.common.SongFilterUiState`: what a list that's being filtered shows about its filter
public struct SongFilterUiState: Hashable, Sendable {
    /// A playlist with songs that aren't in the filtered list
    public struct MoreInPlaylist: Hashable, Sendable {
        public var playlistId: Int
        public var title: String
        public var count: Int
        public init(playlistId: Int, title: String, count: Int) {
            self.playlistId = playlistId
            self.title = title
            self.count = count
        }
    }

    public var text = ""
    /// What there is to pick in each group, picked values included; groups with nothing to choose are left out
    public var options: [FilterGroup: [FilterOption]] = [:]
    /// The titles of the user's playlists, by ID
    public var playlistTitles: [Int: String] = [:]
    /// The names of the user's tags, by ID
    public var tagNames: [Int: String] = [:]
    /// How many songs match, and how many there are without the filter
    public var shownCount = 0
    public var totalCount = 0
    /// The playlist the list is filtered by, if that's the whole filter and it has more songs than the list
    public var moreInPlaylist: MoreInPlaylist?
    public init() {}

    /// The groups that have something to choose, in order
    public var groups: [FilterGroup] { FilterGroup.allCases.filter { options[$0] != nil } }
    /// The picked values, in the order of their groups
    public var picked: [FilterValue] { groups.flatMap { options[$0] ?? [] }.filter(\.picked).map(\.value) }
    /// Whether the filter leaves anything out, or could
    public var isFiltering: Bool { !text.trimmingCharacters(in: .whitespaces).isEmpty || !picked.isEmpty }
}

/// `data.filter.SearchTextButton`: a button that types a part of the search syntax for the user
public enum SearchTextButton: CaseIterable, Hashable, Sendable {
    case song, artist, lyrics
    /// Quotes, which the cursor goes between
    case phrase
    case leaveOut

    /// What a tap leaves of `text`, with `selection` (in UTF-16 units; empty for a cursor) selected, and where the cursor goes
    public func type(in text: String, selection: Range<Int>) -> (text: String, cursor: Int) {
        let whole = text as NSString
        let end = min(max(selection.upperBound, 0), whole.length)
        var start = min(max(selection.lowerBound, 0), end)
        let selected = whole.substring(with: NSRange(location: start, length: end - start))
            .trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "\"", with: "")
        if selected.isEmpty { start = end }
        var before = whole.substring(to: start)
        if let last = before.last, !last.isWhitespace, last != ":", last != "-" { before += " " }
        let after = String(whole.substring(from: end).drop(while: \.isWhitespace))
        let prefix = switch self {
        case .song: "song:"
        case .artist: "artist:"
        case .lyrics: "lyrics:"
        case .leaveOut: "-"
        case .phrase: ""
        }
        let quoted = self == .phrase || selected.contains(where: \.isWhitespace)
        let typed = prefix + (quoted ? "\"\(selected)\"" : selected)
        let cursor = (before + typed).utf16.count - (quoted && selected.isEmpty ? 1 : 0)
        return (before + typed + (after.isEmpty ? "" : " " + after), cursor)
    }
}
