import Foundation
import Observation

@Observable
public final class FakeTabSearchBarViewModel: TabSearchBarViewModeling {
    private let store: FakeStore
    public private(set) var query: String
    public init(store: FakeStore = .shared, initialQuery: String = "") {
        self.store = store
        self.query = initialQuery
    }
    public var suggestions: SearchSuggestionsUiState { store.suggestions(query: query) }
    public func onQueryChange(newQuery: String) { query = newQuery }
    public func onOpened() {}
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
    private var targetPlaylistId: Int?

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
        state.selection = SongSelectionUiState(selectedEntryIds: selectedEntryIds, playlists: store.playlists, targetPlaylist: store.playlists.first { $0.playlistId == targetPlaylistId } ?? store.playlists.first)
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
    public func chooseSelectionTargetPlaylist(playlist: Playlist) { targetPlaylistId = playlist.playlistId }
    public func createSelectionTargetPlaylist(title: String, description: String) {
        targetPlaylistId = store.createPlaylist(title: title, description: description).playlistId
    }
    public func addSelectedSongsToPlaylist() {
        guard let target = state.selection.targetPlaylist else { return }
        let songs = (state.favorites.songs + state.popular.songs).filter { selectedEntryIds.contains($0.entry.entryId) }
        for song in songs { store.addEntry(playlistId: target.playlistId, tabId: song.tab.tabId, transpose: song.entry.transpose) }
        selectedEntryIds = []
        userMessage = UserMessage(.messageSongsAddedToPlaylist, formatArgs: [target.title])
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

    public init(store: FakeStore = .shared, query: String, artistId: String? = nil) {
        self.store = store
        self.query = query
        self.artistId = artistId
        self.tabSearchBarViewModel = FakeTabSearchBarViewModel(store: store, initialQuery: query)
        // a stand-in for a failed search, to show the error state
        if query.lowercased() == "offline" { loadingState = .error(message: .messageSearchNoInternet) }
    }

    /// The kinds of tab this search is for
    private var types: Set<TabType> { searchesAllTypes ? Set(TabType.allCases) : store.settings.searchTabTypes }

    public var state: SearchUiState {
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
