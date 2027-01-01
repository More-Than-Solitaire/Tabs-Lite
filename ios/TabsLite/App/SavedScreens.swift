import Foundation
import SharedStubs

/// The screens a window has open, as kept on disk so it opens on them again after iOS ended the app
struct SavedScreens: Codable, Equatable {
    var selectedTab: AppTab
    /// The screens over each tab's first one; on a wide window, the last is the tab beside the list
    var paths: [AppTab: [SavedRoute]]
    /// Whether the list beside the selected tab's tab was hidden
    var listHidden: Bool
    /// The screens over the settings, or nil if they're closed
    var settingsPath: [SavedRoute]?

    /// What's kept of `routes`: those before the first that can't be, which the ones after it may depend on
    static func kept(of routes: [Route]) -> [SavedRoute] {
        var kept: [SavedRoute] = []
        for route in routes {
            guard let saved = SavedRoute(route) else { break }
            kept.append(saved)
        }
        return kept
    }

    /// The screens in `data`, or nil if there are none or another version of the app wrote it differently
    static func decode(_ data: Data?) -> SavedScreens? { data.flatMap { try? JSONDecoder().decode(SavedScreens.self, from: $0) } }

    /// What `decode` reads
    var encoded: Data? { try? JSONEncoder().encode(self) }
}

/// A `Route` that can be opened again later. It has its own cases, so that a route is only ever written to disk if it's listed here.
enum SavedRoute: Codable, Equatable {
    case tab(tabId: String)
    case playlistEntry(entryId: Int)
    case playlist(playlistId: Int)
    case sharedPlaylist(shareId: String)
    /// `recentlyPlayed` is true for songs played here, false for songs opened here, and nil for any
    case search(query: String, tagIds: [Int], recentlyPlayed: Bool?)
    case savedSearch(id: Int)
    case artistSongs(artistId: String, artistName: String)
    /// `type` is a `TabType`'s raw value
    case songVersion(songId: String, type: String?)
    case account, advancedSettings, reviewResponses, drafts
    /// `instrument` is a `TunerInstrument`'s raw value
    case tuningPicker(instrument: String?)

    /// nil for a route that isn't opened again: one with an invite's secret or a TV's sign-in code, which mustn't be on disk, signing in, and the tab editor,
    /// whose file or unsaved text would be missing
    init?(_ route: Route) {
        switch route {
        case .tab(let tabId, nil): self = .tab(tabId: tabId)
        case .playlistEntry(let entryId): self = .playlistEntry(entryId: entryId)
        case .playlist(let playlistId): self = .playlist(playlistId: playlistId)
        case .sharedPlaylist(let shareId, nil): self = .sharedPlaylist(shareId: shareId)
        case .search(let query, let tagIds, let recent):
            self = .search(query: query, tagIds: tagIds.sorted(), recentlyPlayed: recent.map { $0 == .played })
        case .savedSearch(let id): self = .savedSearch(id: id)
        case .artistSongs(let artistId, let artistName): self = .artistSongs(artistId: artistId, artistName: artistName)
        case .songVersion(let songId, let type): self = .songVersion(songId: songId, type: type?.rawValue)
        case .account: self = .account
        case .advancedSettings: self = .advancedSettings
        case .reviewResponses: self = .reviewResponses
        case .drafts: self = .drafts
        case .tuningPicker(let instrument): self = .tuningPicker(instrument: instrument?.rawValue)
        // not listed one by one, so a new route with a secret isn't kept unless someone adds it above
        default: return nil
        }
    }

    /// The route to open
    var route: Route {
        switch self {
        case .tab(let tabId): .tab(tabId: tabId)
        case .playlistEntry(let entryId): .playlistEntry(entryId: entryId)
        case .playlist(let playlistId): .playlist(playlistId: playlistId)
        case .sharedPlaylist(let shareId): .sharedPlaylist(shareId: shareId)
        case .search(let query, let tagIds, let recentlyPlayed):
            .search(query: query, tagIds: Set(tagIds), recent: recentlyPlayed.map { $0 ? Recent.played : Recent.opened })
        case .savedSearch(let id): .savedSearch(id: id)
        case .artistSongs(let artistId, let artistName): .artistSongs(artistId: artistId, artistName: artistName)
        case .songVersion(let songId, let type): .songVersion(songId: songId, type: type.flatMap(TabType.init(rawValue:)))
        case .account: .account
        case .advancedSettings: .advancedSettings
        case .reviewResponses: .reviewResponses
        case .drafts: .drafts
        case .tuningPicker(let instrument): .tuningPicker(instrument: instrument.flatMap(TunerInstrument.init(rawValue:)))
        }
    }
}
