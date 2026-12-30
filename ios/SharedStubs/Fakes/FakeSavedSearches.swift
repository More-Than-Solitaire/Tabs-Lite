import Foundation

/// When a tab was last opened, and played if it was
public struct FakeVisit: Hashable {
    public var tabId: String
    public var openedAt: Date
    public var playedAt: Date?
}

extension FakeStore {
    /// Songs opened and played over the last days
    static func sampleVisits() -> [FakeVisit] {
        let now = Date()
        return [
            FakeVisit(tabId: "sample-amazing-grace", openedAt: now.addingTimeInterval(-2 * 3600), playedAt: now.addingTimeInterval(-2 * 3600)),
            FakeVisit(tabId: "sample-shenandoah", openedAt: now.addingTimeInterval(-5 * 3600)),
            FakeVisit(tabId: "sample-greensleeves", openedAt: now.addingTimeInterval(-26 * 3600), playedAt: now.addingTimeInterval(-26 * 3600)),
        ]
    }

    /// Favorites in the order the settings say, or by date added if that needs a play history and none is kept
    func favorites() -> SongListUiState {
        let songs = playlistTabs(Playlist.favoritesPlaylistId)
        let options = settings.keepPlayHistory ? SortBy.allCases.filter { $0 != .playlistOrder } : SortBy.forPopular
        let sortBy = options.contains(settings.favoritesSort) ? settings.favoritesSort : .dateAdded
        guard sortBy == .notPlayedRecently || sortBy == .mostPlayed else {
            return SongListUiState(songs: Self.sortSongs(songs, by: sortBy), sortBy: sortBy, sortOptions: options)
        }
        var played: [String: Date] = [:]
        var times: [String: Int] = [:]
        for visit in visits {
            guard let at = visit.playedAt else { continue }
            played[visit.tabId] = max(at, played[visit.tabId] ?? .distantPast)
            times[visit.tabId, default: 0] += 1
        }
        func since(_ song: PlaylistTab) -> Double {
            played[song.tab.tabId].map { $0.timeIntervalSince1970 * 1000 } ?? Double(song.entry.dateAdded)
        }
        if sortBy == .mostPlayed {
            let sorted = songs.sorted { (times[$0.tab.tabId] ?? 0, since($0)) > (times[$1.tab.tabId] ?? 0, since($1)) }
            return SongListUiState(songs: sorted, sortBy: sortBy, sortOptions: options, timesPlayed: times)
        }
        let sorted = songs.sorted { (since($0), $0.entry.dateAdded) < (since($1), $1.entry.dateAdded) }
        return SongListUiState(songs: sorted, sortBy: sortBy, sortOptions: options, lastPlayed: played)
    }

    /// This device's tabs that match `definition`, as `LocalSearch.search` finds them
    func find(_ definition: SearchDefinition) -> [FoundTab] {
        let kinds = definition.kinds ?? Set(TabType.allCases)
        let matching = tagged(definition.tagIds, query: definition.query).filter { $0.tabType.map(kinds.contains) ?? true }
        guard let recent = definition.recent else { return matching.map { FoundTab(tab: $0) } }
        let found: [FoundTab] = visits.compactMap { visit in
            guard let tab = matching.first(where: { $0.tabId == visit.tabId }),
                  let at = recent == .played ? visit.playedAt : visit.openedAt else { return nil }
            return FoundTab(tab: tab, at: at)
        }
        return found.sorted { ($0.at ?? .distantPast) > ($1.at ?? .distantPast) }
    }

    /// The saved searches with the names of their tags
    var savedSearchDetails: [SavedSearchDetails] {
        savedSearches.map { search in
            var details = search
            details.tagNames = tags.filter { search.definition.tagIds.contains($0.tagId) }.map(\.name)
            return details
        }
    }

    /// Saves `definition` as `name`, and returns its ID
    func saveSearch(name: String, definition: SearchDefinition) -> Int {
        let id = (savedSearches.map(\.id).max() ?? 0) + 1
        savedSearches.insert(SavedSearchDetails(id: id, name: name, definition: definition), at: 0)
        return id
    }

    /// Deletes a saved search, which `restoreDeletedSearch` can bring back
    func deleteSearch(id: Int) {
        deletedSearch = savedSearches.first { $0.id == id }
        savedSearches.removeAll { $0.id == id }
    }

    /// Brings back the saved search deleted last
    func restoreDeletedSearch() {
        if let deleted = deletedSearch { savedSearches.append(deleted) }
        deletedSearch = nil
    }
}
