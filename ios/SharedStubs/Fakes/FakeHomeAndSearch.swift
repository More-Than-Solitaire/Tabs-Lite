import Foundation
import Observation

@Observable
public final class FakeTabSearchBarViewModel: TabSearchBarViewModeling {
    private let store: FakeStore
    public private(set) var query: String
    private var pickedTags: Set<Int>
    public init(store: FakeStore = .shared, initialQuery: String = "", tagIds: Set<Int> = []) {
        self.store = store
        self.query = initialQuery
        self.pickedTags = tagIds
    }
    public var suggestions: SearchSuggestionsUiState {
        if pickedTags.isEmpty { return store.suggestions(query: query) }
        return SearchSuggestionsUiState(tabs: store.tagged(pickedTags, query: query).map { TabSuggestion(tab: $0, entryId: nil, playlistId: nil) }, searches: [])
    }
    public var tags: SearchTagsUiState {
        SearchTagsUiState(tags: store.tags.map { tag in
            .init(tag: tag, songCount: store.tagged(pickedTags.union([tag.tagId]), query: "").count, picked: pickedTags.contains(tag.tagId))
        }.filter { $0.picked || $0.songCount > 0 })
    }
    public func onTagToggled(tagId: Int) { pickedTags.formSymmetricDifference([tagId]) }
    public func onQueryChange(newQuery: String) { query = newQuery }
    public func onOpened() {}
    public var kinds: Set<TabType> { store.settings.searchTabTypes }
    public func onKindToggled(kind: TabType) {
        let kinds = store.settings.searchTabTypes.symmetricDifference([kind])
        if !kinds.isEmpty { store.settings.searchTabTypes = kinds }
    }
    public func onTextButtonUsed(button: SearchTextButton) {}
}

@Observable
public final class FakeHomeViewModel: HomeViewModeling {
    private let store: FakeStore
    private let storage: StorageStatus
    private let feedback: FeedbackSender
    public let tabSearchBarViewModel: any TabSearchBarViewModeling
    private var userMessage: UserMessage?
    private var importProgress: Double = 0
    private var folderImport = FolderImportState()
    private var selectedEntryIds: Set<Int> = []
    /// What Favorites is filtered by, or nil while the filter is closed
    private var favoritesFilter: (text: String, picked: Set<FilterValue>)?

    public init(store: FakeStore = .shared, storage: StorageStatus = FakeStorageStatus(), feedback: FeedbackSender = FakeFeedbackSender()) {
        self.store = store
        self.storage = storage
        self.feedback = feedback
        self.tabSearchBarViewModel = FakeTabSearchBarViewModel(store: store)
    }

    public var state: HomeUiState {
        var state = HomeUiState()
        let settings = store.settings
        state.favorites = SongListUiState(songs: FakeStore.sortSongs(store.playlistTabs(Playlist.favoritesPlaylistId), by: settings.favoritesSort), sortBy: settings.favoritesSort)
        if let favoritesFilter { state.favorites = filtered(state.favorites, by: favoritesFilter) }
        state.popular = SongListUiState(songs: FakeStore.sortSongs(store.playlistTabs(Playlist.topTabsPlaylistId), by: settings.popularSort), sortBy: settings.popularSort)
        state.playlists = FakeStore.sortPlaylists(store.playlists, by: settings.playlistSort)
        state.playlistsSortBy = settings.playlistSort
        state.sharedPlaylistSyncIds = store.sharedSyncIds
        state.playlistsSharedWithPeople = Set(store.playlistMembers.filter { !$0.value.isEmpty }.keys)
        state.appTheme = settings.appTheme
        state.fontStyle = settings.fontStyle
        state.isPlus = store.hasPro
        state.importProgress = importProgress
        state.userMessage = userMessage
        let pickedTabs = Set(pickedSongs(state).map(\.tab.tabId))
        state.selection = SongSelectionUiState(
            selectedEntryIds: selectedEntryIds,
            checklist: store.checklist(store.playlists, tabIds: pickedTabs),
            tagChecklist: store.tagChecklist(tabIds: pickedTabs)
        )
        state.tagNames = store.tagNames
        state.selection.canAddToFavorites = state.popular.songs.contains { selectedEntryIds.contains($0.entry.entryId) && !store.isFavorite($0.tab.tabId) }
        state.selection.canRemove = !selectedEntryIds.isEmpty && selectedEntryIds.isSubset(of: state.favorites.songs.map(\.entry.entryId))
        state.storageFull = storage.startedFull
        state.proAvailable = store.proAvailable
        state.newResponses = store.newResponses
        state.isSignedIn = store.isSignedIn
        state.folderImport = folderImport
        state.draftCount = store.drafts.count
        return state
    }

    public func onStorageFullTryAgain() {
        if storage.isFull() { userMessage = UserMessage(.messageStorageStillFull, isError: true) } else { storage.restartApp() }
    }
    public func setTextStyle(style: FontStyle) { store.settings.fontStyle = style }
    public func sortFavorites(sortBy: SortBy) { store.settings.favoritesSort = sortBy }
    public func openFavoritesFilter() { if favoritesFilter == nil { favoritesFilter = ("", []) } }
    public func closeFavoritesFilter() { favoritesFilter = nil }
    public func setFavoritesFilterText(text: String) { favoritesFilter?.text = text }
    public func toggleFavoritesFilter(value: FilterValue) { favoritesFilter?.picked.formSymmetricDifference([value]) }
    public func clearFavoritesFilter() { if favoritesFilter != nil { favoritesFilter = ("", []) } }
    public func onFavoritesTextButtonUsed(button: SearchTextButton) {}

    /// A stand-in for Kotlin's `filterSongs`: finds the words in names and artists, needs every picked value, and only offers
    /// tags, playlists and kinds
    private func filtered(_ list: SongListUiState, by filter: (text: String, picked: Set<FilterValue>)) -> SongListUiState {
        func values(_ song: PlaylistTab) -> Set<FilterValue> {
            var values = Set(store.playlists.filter { playlist in store.playlistTabs(playlist.playlistId).contains { $0.tab.tabId == song.tab.tabId } }
                .map { FilterValue.inPlaylist($0.playlistId) })
            if let type = song.tab.tabType { values.insert(.ofKind(type)) }
            for (tagId, tabIds) in store.taggedTabs where tabIds.contains(song.tab.tabId) { values.insert(.withTag(tagId)) }
            return values
        }
        let words = filter.text.lowercased().split(separator: " ")
        let shown = list.songs.filter { song in
            let names = (song.tab.songName + " " + song.tab.artistName).lowercased()
            return words.allSatisfy { names.contains($0) } && filter.picked.isSubset(of: values(song))
        }
        var state = SongFilterUiState()
        state.text = filter.text
        state.playlistTitles = Dictionary(uniqueKeysWithValues: store.playlists.map { ($0.playlistId, $0.title) })
        state.tagNames = Dictionary(uniqueKeysWithValues: store.tags.map { ($0.tagId, $0.name) })
        state.shownCount = shown.count
        state.totalCount = list.songs.count
        let candidates: [(FilterGroup, [FilterValue])] = [
            (.tags, store.tags.map { .withTag($0.tagId) }), (.playlists, store.playlists.map { .inPlaylist($0.playlistId) }), (.kind, TabType.allCases.map { .ofKind($0) }),
        ]
        for (group, groupValues) in candidates {
            let options = groupValues.map { value in
                FilterOption(value: value, count: shown.filter { values($0).contains(value) }.count, picked: filter.picked.contains(value))
            }.filter { $0.count > 0 || $0.picked }
            if !options.isEmpty { state.options[group] = options }
        }
        if words.isEmpty, filter.picked.count == 1, case .inPlaylist(let playlistId)? = filter.picked.first {
            let more = store.playlistTabs(playlistId).count - shown.count
            if more > 0 { state.moreInPlaylist = .init(playlistId: playlistId, title: state.playlistTitles[playlistId] ?? "", count: more) }
        }
        return SongListUiState(songs: shown, sortBy: list.sortBy, filter: state)
    }
    public func sortPopular(sortBy: SortBy) { store.settings.popularSort = sortBy }
    public func sortPlaylists(sortBy: PlaylistsSortBy) { store.settings.playlistSort = sortBy }
    public func createPlaylist(title: String, description: String) { store.createPlaylist(title: title, description: description) }

    public func deletePlaylist(playlistId: Int) { store.deletePlaylist(playlistId) }
    public func removeFavorite(entry: PlaylistEntry) { store.removeEntry(entry.entryId) }
    public func refreshPopular() async {}

    public func toggleSongSelected(entryId: Int) {
        if selectedEntryIds.contains(entryId) { selectedEntryIds.remove(entryId) } else { selectedEntryIds.insert(entryId) }
    }
    public func clearSongSelection() { selectedEntryIds = [] }
    public func createPlaylistForSelectedSongs(title: String, description: String) { store.createPlaylist(title: title, description: description) }
    public func changeSelectedSongsPlaylists(add: [Playlist], remove: [Playlist]) {
        let songs = pickedSongs(state).map { (tabId: $0.tab.tabId, transpose: $0.entry.transpose) }
        userMessage = store.changePlaylists(songs: songs, add: add, remove: remove)
        selectedEntryIds = []
    }
    public func changeSelectedSongsTags(change: TagChange) {
        userMessage = store.changeTags(tabIds: Set(pickedSongs(state).map(\.tab.tabId)), change: change)
        selectedEntryIds = []
    }
    /// The picked songs of Favorites and Popular in `state`
    private func pickedSongs(_ state: HomeUiState) -> [PlaylistTab] {
        (state.favorites.songs + state.popular.songs).filter { selectedEntryIds.contains($0.entry.entryId) }
    }
    public func addSelectedSongsToFavorites() {
        let songs = state.popular.songs.filter { selectedEntryIds.contains($0.entry.entryId) && !store.isFavorite($0.tab.tabId) }
        for song in songs { store.addEntry(playlistId: Playlist.favoritesPlaylistId, tabId: song.tab.tabId, transpose: song.entry.transpose) }
        selectedEntryIds = []
        if !songs.isEmpty { userMessage = UserMessage(.messageSongsAddedToFavorites) }
    }
    public func removeSelectedSongs() {
        for entryId in selectedEntryIds { store.removeEntry(entryId) }
        selectedEntryIds = []
    }

    /// Leaves the settings out: only the real ViewModel writes them
    public func exportPlaylists(destinationFile: URL, includeSettings: Bool) {
        let backup: [[String: Any]] = store.playlists.map { playlist in
            ["title": playlist.title, "description": playlist.description, "entries": store.playlistTabs(playlist.playlistId).map { ["tabId": $0.tab.tabId, "transpose": $0.entry.transpose] }]
        }
        let accessing = destinationFile.startAccessingSecurityScopedResource()
        defer { if accessing { destinationFile.stopAccessingSecurityScopedResource() } }
        do {
            let data = try JSONSerialization.data(withJSONObject: ["playlists": backup], options: [.prettyPrinted])
            try data.write(to: destinationFile)
            userMessage = UserMessage(.messagePlaylistExportSuccess)
        } catch {
            userMessage = UserMessage(.messagePlaylistImportExportUnexpectedError, isError: true)
        }
    }

    public func importPlaylists(sourceFile: URL) {
        let accessing = sourceFile.startAccessingSecurityScopedResource()
        defer { if accessing { sourceFile.stopAccessingSecurityScopedResource() } }
        if (try? Data(contentsOf: sourceFile)) != nil {
            userMessage = UserMessage(.messagePlaylistImportSuccess)
        } else {
            userMessage = UserMessage(.messagePlaylistImportExportUnexpectedError, isError: true)
        }
    }

    /// Finds two tab files in any folder
    public func scanFolder(folder: URL) {
        folderImport = FolderImportState()
        folderImport.stage = .ready
        folderImport.name = folder.lastPathComponent
        folderImport.fileCount = 2
    }

    /// Makes an empty playlist, as if both files had been added to it
    public func importFolder() {
        guard folderImport.stage == .ready, store.isSignedIn else { return }
        folderImport.playlistId = store.createPlaylist(title: folderImport.name, description: "").playlistId
        folderImport.stage = .finished
        folderImport.doneCount = 2
        folderImport.importedCount = 2
    }

    public func cancelFolderImport() {}
    public func onFolderImportClosed() { folderImport = FolderImportState() }

    public func confirmImport(restoreSettings: Bool) {}
    public func cancelImport() {}

    public func sendFeedback(message: String, email: String?) {
        guard !message.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        Task {
            await feedback.send(message: message, email: email, tags: ["signed_in": store.isSignedIn ? "true" : "false"])
            await MainActor.run { userMessage = UserMessage(.messageFeedbackSent) }
        }
    }

    public func onUserMessageShown() { userMessage = nil }
}

/// Search results, an artist's songs, or picking the song for a new tab
@Observable
public final class FakeSearchViewModel: SearchViewModeling {
    private let store: FakeStore
    private let query: String
    private let artistId: String?
    private var loadingState: LoadingState = .success
    /// Whether this search is for every kind of tab, whatever the saved ones are
    private var searchesAllTypes = false
    public let tabSearchBarViewModel: any TabSearchBarViewModeling

    /// The tags the songs searched have, if any
    private let tagIds: Set<Int>

    public init(store: FakeStore = .shared, query: String, artistId: String? = nil, tagIds: Set<Int> = []) {
        self.tagIds = tagIds
        self.store = store
        self.query = query
        self.artistId = artistId
        self.tabSearchBarViewModel = FakeTabSearchBarViewModel(store: store, initialQuery: query, tagIds: tagIds)
        // a stand-in for a failed search, to show the error state
        if query.lowercased() == "offline" { loadingState = .error(message: .messageSearchNoInternet) }
    }

    /// The kinds of tab this search is for
    private var types: Set<TabType> { searchesAllTypes ? Set(TabType.allCases) : store.settings.searchTabTypes }

    public var state: SearchUiState {
        if !tagIds.isEmpty {
            var state = SearchUiState(query: query, loadingState: .success, allResultsLoaded: true)
            state.tags = store.tags.filter { tagIds.contains($0.tagId) }
            state.taggedTabs = store.tagged(tagIds, query: query)
            state.isTagSearch = true
            return state
        }
        let types = self.types
        let tabs: [Tab]
        if let artistId {
            tabs = store.tabs.values.filter { $0.artistId == artistId && $0.tabType.map(types.contains) == true }.sorted { $0.votes > $1.votes }
        } else if case .error = loadingState {
            tabs = []
        } else {
            tabs = store.search(query: query, types: types)
        }
        return SearchUiState(query: query, results: SongSearchResult.groupBySong(tabs), selectedTypes: types, loadingState: loadingState, allResultsLoaded: true)
    }

    public func onMoreSearchResultsNeeded() {}

    public func onRetry() {
        if case .error = loadingState, query.lowercased() != "offline" { loadingState = .success }
    }

    public func onTypeToggled(type: TabType) {
        var types = self.types
        if types.contains(type) { types.remove(type) } else { types.insert(type) }
        guard !types.isEmpty else { return }
        store.settings.searchTabTypes = types
        searchesAllTypes = false
    }

    public func onSearchAllTypes() { searchesAllTypes = true }
}

@Observable
public final class FakeSongVersionViewModel: SongVersionViewModeling {
    private let store: FakeStore
    private let songId: String
    private var chosenType: TabType?
    public let tabSearchBarViewModel: any TabSearchBarViewModeling

    public init(store: FakeStore = .shared, songId: String, initialType: TabType? = nil) {
        self.store = store
        self.songId = songId
        self.chosenType = initialType
        let name = store.tabs.values.first { $0.songId == songId }?.songName ?? ""
        self.tabSearchBarViewModel = FakeTabSearchBarViewModel(store: store, initialQuery: name)
    }

    /// A stand-in for versions that can't be fetched, to show the error state
    private var isOffline: Bool { songId == "offline" }

    public var state: SongVersionUiState {
        let versions = store.tabs.values.filter { $0.songId == songId && $0.tabType != nil }
        var counts: [TabType: Int] = [:]
        for v in versions { counts[v.tabType!, default: 0] += 1 }
        let selected = chosenType.flatMap { counts[$0] != nil ? $0 : nil } ?? TabType.allCases.first { counts[$0] != nil }
        return SongVersionUiState(
            songName: versions.first?.songName ?? "",
            typeCounts: counts,
            selectedType: selected,
            versions: versions.filter { $0.tabType == selected }.sorted { $0.votes > $1.votes },
            loadingState: isOffline ? .error(message: .messageSearchNoInternet) : .success
        )
    }

    public func onTypeSelected(type: TabType) { chosenType = type }
    public func onRetry() {}
}
