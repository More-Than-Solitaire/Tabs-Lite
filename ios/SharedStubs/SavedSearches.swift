import Foundation

/// `data.history.Recent`: which tabs of the play history to look for
public enum Recent: CaseIterable, Hashable, Sendable {
    case opened, played
}

/// `data.search.SearchDefinition`: everything a search looks for
public struct SearchDefinition: Hashable, Sendable {
    /// What was typed; may be empty
    public var query: String
    /// The kinds of tab to find, or nil for the usual ones
    public var kinds: Set<TabType>?
    /// The IDs of tags every result must have
    public var tagIds: Set<Int>
    /// Only find tabs that were opened or played on this device
    public var recent: Recent?
    public init(query: String = "", kinds: Set<TabType>? = nil, tagIds: Set<Int> = [], recent: Recent? = nil) {
        self.query = query
        self.kinds = kinds
        self.tagIds = tagIds
        self.recent = recent
    }

    /// Whether only this device's songs are searched, so nothing is sent and it works offline
    public var isLocal: Bool { !tagIds.isEmpty || recent != nil }
    /// Whether there's nothing to look for
    public var isEmpty: Bool { query.trimmingCharacters(in: .whitespaces).isEmpty && !isLocal }
}

/// `data.search.FoundTab`: a tab found on this device
public struct FoundTab: Hashable, Sendable, Identifiable {
    public var tab: Tab
    /// When it was last opened or played, whichever was searched for; nil if neither was
    public var at: Date?
    public var id: String { tab.tabId }
    public init(tab: Tab, at: Date? = nil) {
        self.tab = tab
        self.at = at
    }
}

/// `data.search.SavedSearchDetails`: a search the user saved
public struct SavedSearchDetails: Hashable, Sendable, Identifiable {
    /// The longest name (`SavedSearch.MAX_NAME_LENGTH`)
    public static let maxNameLength = 100

    public var id: Int
    /// Its name, or nil for "Recently played" until it's renamed
    public var name: String?
    public var definition: SearchDefinition
    /// The names of the tags in `definition`
    public var tagNames: [String]
    public init(id: Int, name: String?, definition: SearchDefinition, tagNames: [String] = []) {
        self.id = id
        self.name = name
        self.definition = definition
        self.tagNames = tagNames
    }
}

/// `ui.search.SavedSearchUiState`: the saved search that's open
public struct SavedSearchUiState: Hashable, Sendable {
    public var id: Int
    /// Its name, or nil for "Recently played" until it's renamed
    public var name: String?
    /// Whether the user changed what it looks for since opening it, which can be saved
    public var isChanged: Bool
    /// Whether a tag it looked for was deleted, so it finds songs without it
    public var hasMissingTag: Bool
    public init(id: Int, name: String?, isChanged: Bool = false, hasMissingTag: Bool = false) {
        self.id = id
        self.name = name
        self.isChanged = isChanged
        self.hasMissingTag = hasMissingTag
    }
}

/// `ui.home.PlaylistsItem`: something listed on the Playlists page
public enum PlaylistsItem: Hashable, Sendable, Identifiable {
    case ofPlaylist(Playlist)
    case ofSearch(SavedSearchDetails)

    /// Playlists and searches have IDs of their own, which can be the same
    public var id: String {
        switch self {
        case .ofPlaylist(let playlist): "playlist \(playlist.playlistId)"
        case .ofSearch(let details): "search \(details.id)"
        }
    }
}
