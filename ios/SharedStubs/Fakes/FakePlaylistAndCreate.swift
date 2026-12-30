import Foundation
import Observation

@Observable
public final class FakePlaylistViewModel: PlaylistViewModeling {
    private let store: FakeStore
    private let playlistId: Int
    private var isUpdatingShare = false
    private var shareError: MessageKey?
    private var selectedEntryIds: Set<Int> = []
    /// The order the songs are shown in
    private var sortBy = SortBy.playlistOrder
    /// What the songs are filtered by, or nil while the filter is closed
    private var filter: (text: String, picked: Set<FilterValue>)?
    private var userMessage: UserMessage?
    private var inviteLink: String?
    private var peopleLoaded = false
    private var removingUid: String?
    private var loaded: Bool
    private var exported = PlaylistExportState()

    /// - Parameter loadDelay: how long the state stays empty before the playlist arrives, as the real ViewModel's
    ///   does: its state starts as an empty `PlaylistUiState` and the playlist comes from the database a moment
    ///   later. nil (for unit tests) has the playlist from the start.
    public init(store: FakeStore = .shared, playlistId: Int, loadDelay: Duration? = nil) {
        self.store = store
        self.playlistId = playlistId
        loaded = loadDelay == nil
        if let loadDelay {
            Task { @MainActor [weak self] in
                try? await Task.sleep(for: loadDelay)
                self?.loaded = true
            }
        }
    }

    public var state: PlaylistUiState {
        var state = PlaylistUiState()
        // the edition is known before the playlist arrives
        state.canShare = store.proAvailable
        guard loaded else { return state }
        let playlist = store.playlist(playlistId)
        state.title = playlist?.title ?? ""
        state.description = playlist?.description ?? ""
        let songs = store.playlistTabs(playlistId)
        state.list = SongListUiState(
            songs: FakeStore.sortSongs(songs, by: sortBy), sortBy: sortBy,
            sortOptions: [.playlistOrder] + SortBy.forFavorites(keepsPlayHistory: false)
        )
        if let filter { state.list = store.filtered(state.list, of: playlistId, by: filter) }
        state.canExport = !songs.isEmpty
        state.isPlus = store.hasPro
        if let syncId = playlist?.syncId, store.sharedSyncIds.contains(syncId) {
            state.shareLink = SharedPlaylist.link(shareId: syncId)
        }
        state.isUpdatingShare = isUpdatingShare
        state.shareError = shareError
        let members = playlist.flatMap { store.playlistMembers[$0.syncId] } ?? []
        state.memberCount = members.count
        state.inviteLink = inviteLink
        state.people = peopleLoaded ? members : nil
        state.confirmingRemoval = RemovePersonUiState.asking(about: removingUid, among: state.people, inviteLink: inviteLink, isPro: store.hasPro)
        let picked = songs.filter { selectedEntryIds.contains($0.entry.entryId) }
        state.selection = SongSelectionUiState(
            selectedEntryIds: selectedEntryIds,
            checklist: store.checklist(store.playlists.filter { $0.playlistId != playlistId }, tabIds: Set(picked.map(\.tab.tabId))),
            tagChecklist: store.tagChecklist(tabIds: Set(picked.map(\.tab.tabId)))
        )
        state.tagsOfTabs = store.tagsOfTabs
        state.selection.canAddToFavorites = songs.contains { selectedEntryIds.contains($0.entry.entryId) && !store.isFavorite($0.tab.tabId) }
        state.selection.canRemove = !selectedEntryIds.isEmpty && selectedEntryIds.isSubset(of: songs.map(\.entry.entryId))
        state.userMessage = userMessage
        state.songExport = exported
        return state
    }

    public func sort(sortBy: SortBy) { self.sortBy = sortBy }
    public func onShown() {}
    public func openFilter() { if filter == nil { filter = ("", []) } }
    public func closeFilter() { filter = nil }
    public func setFilterText(text: String) { filter?.text = text }
    public func toggleFilter(value: FilterValue) { filter?.picked.formSymmetricDifference([value]) }
    public func clearFilter() { if filter != nil { filter = ("", []) } }
    public func onFilterTextButtonUsed(button: SearchTextButton) {}

    /// Exports nothing, but says it did
    public func export(format: PlaylistExportFormat, destination: URL) {
        let count = store.playlistTabs(playlistId).count
        exported.stage = .finished
        exported.playlistTitle = store.playlist(playlistId)?.title ?? ""
        exported.songCount = count
        exported.doneCount = count
        exported.exportedCount = count
    }
    public func cancelExport() {}
    public func onExportClosed() { exported = PlaylistExportState() }

    public func share(onShared: @escaping (_ link: String) -> Void) {
        // sharing needs Pro (`PlaylistSharing.share` refuses without it); the screen opens the Pro screen instead
        guard store.hasPro else { return }
        guard let syncId = store.playlist(playlistId)?.syncId else { return }
        // a playlist is shared one way at a time
        if !(store.playlistMembers[syncId] ?? []).isEmpty {
            userMessage = UserMessage(.messagePlaylistSharedWithPeople, isError: true)
            return
        }
        store.sharedSyncIds.insert(syncId)
        onShared(SharedPlaylist.link(shareId: syncId))
    }
    public func invite(onInvited: @escaping (_ link: String) -> Void) {
        guard let syncId = store.playlist(playlistId)?.syncId else { return }
        if !store.hasPro {
            userMessage = UserMessage(.messageInviteProNeeded, isError: true)
        } else if store.sharedSyncIds.contains(syncId) {
            userMessage = UserMessage(.messagePlaylistSharedWithLink, isError: true)
        } else {
            let link = SharingRules.inviteLink(target: .playlist, id: syncId, secret: SampleData.inviteSecret)
            inviteLink = link
            onInvited(link)
        }
    }
    public func loadPeople() { peopleLoaded = true }
    public func askToRemoveMember(uid: String) { removingUid = uid }
    public func onRemoveMemberDismissed() { removingUid = nil }
    public func onRemoveMemberConfirmed(links: InviteLinksChoice, onNewLink: @escaping (_ link: String) -> Void) {
        guard let uid = removingUid else { return }
        removingUid = nil
        if let syncId = store.playlist(playlistId)?.syncId { store.playlistMembers[syncId]?.removeAll { $0.uid == uid } }
        if links != .keep { inviteLink = nil }
        if links == .replace { invite(onInvited: onNewLink) }
    }
    public func stopSharing() {
        guard let syncId = store.playlist(playlistId)?.syncId else { return }
        store.sharedSyncIds.remove(syncId)
    }
    public func dismissShareError() { shareError = nil }
    public func moveEntry(entryId: Int, targetEntryId: Int, after: Bool) { store.moveEntry(playlistId: playlistId, entryId: entryId, targetEntryId: targetEntryId, after: after) }
    public func entryRemoved(entry: PlaylistEntry) { store.removeEntry(entry.entryId) }
    public func playlistDeleted() { store.deletePlaylist(playlistId) }
    public func descriptionChanged(newDescription: String) { store.updatePlaylist(playlistId, description: newDescription) }
    public func titleChanged(newTitle: String) {
        guard !newTitle.trimmingCharacters(in: .whitespaces).isEmpty else { return }
        store.updatePlaylist(playlistId, title: newTitle)
    }
    public func toggleSongSelected(entryId: Int) {
        if selectedEntryIds.contains(entryId) { selectedEntryIds.remove(entryId) } else { selectedEntryIds.insert(entryId) }
    }
    public func clearSongSelection() { selectedEntryIds = [] }
    public func createPlaylistForSelectedSongs(title: String, description: String) { store.createPlaylist(title: title, description: description) }
    public func changeSelectedSongsPlaylists(add: [Playlist], remove: [Playlist]) {
        let songs = store.playlistTabs(playlistId).filter { selectedEntryIds.contains($0.entry.entryId) }.map { (tabId: $0.tab.tabId, transpose: $0.entry.transpose) }
        userMessage = store.changePlaylists(songs: songs, add: add, remove: remove)
        selectedEntryIds = []
    }
    public func changeSelectedSongsTags(change: TagChange) {
        let picked = store.playlistTabs(playlistId).filter { selectedEntryIds.contains($0.entry.entryId) }
        userMessage = store.changeTags(tabIds: Set(picked.map(\.tab.tabId)), change: change)
        selectedEntryIds = []
    }
    public func addSelectedSongsToFavorites() {
        let songs = store.playlistTabs(playlistId).filter { selectedEntryIds.contains($0.entry.entryId) && !store.isFavorite($0.tab.tabId) }
        for song in songs { store.addEntry(playlistId: Playlist.favoritesPlaylistId, tabId: song.tab.tabId, transpose: song.entry.transpose) }
        selectedEntryIds = []
        if !songs.isEmpty { userMessage = UserMessage(.messageSongsAddedToFavorites) }
    }
    public func removeSelectedSongs() {
        for entryId in selectedEntryIds { store.removeEntry(entryId) }
        selectedEntryIds = []
    }
    public func onUserMessageShown() { userMessage = nil }
}

@Observable
public final class FakeSharedPlaylistViewModel: SharedPlaylistViewModeling {
    private let store: FakeStore
    private let shareId: String
    /// The state without its songs
    private var loaded: SharedPlaylistUiState
    /// The order the songs are shown in
    private var sortBy = SortBy.playlistOrder
    /// What the songs are filtered by, or nil while the filter is closed
    private var filter: (text: String, picked: Set<FilterValue>)?

    public init(store: FakeStore = .shared, shareId: String) {
        self.store = store
        self.shareId = shareId
        loaded = SharedPlaylistUiState(showSharedByPro: store.proAvailable)
        retry()
    }

    public var state: SharedPlaylistUiState {
        guard case .loaded(let playlist, _, _) = loaded.status else { return loaded }
        var state = loaded
        let songs = playlist.entries.enumerated().map { index, entry in
            var tab = store.tabs[entry.tabId] ?? Tab(tabId: entry.tabId, type: "", difficulty: "", tuning: "")
            tab.songName = entry.songName
            tab.artistName = entry.artistName
            return PlaylistTab(tab: tab, entry: PlaylistEntry(entryId: index + 1, playlistId: .min, tabId: entry.tabId, dateAdded: 0, transpose: entry.transpose))
        }
        state.list = SongListUiState(
            songs: FakeStore.sortSongs(songs, by: sortBy), sortBy: sortBy,
            sortOptions: [.playlistOrder] + SortBy.forFavorites(keepsPlayHistory: false)
        )
        if let filter { state.list = store.filtered(state.list, of: .min, by: filter) }
        if state.hasMoreFilters {
            for group in [FilterGroup.kind, .difficulty, .capo, .tuning] { state.list.filter?.options[group] = nil }
        }
        return state
    }

    public func sort(sortBy: SortBy) {
        self.sortBy = sortBy
        if sortBy == .popularity { downloadDetails() }
    }
    public func onShown() {}
    public func openFilter() { if filter == nil { filter = ("", []) } }
    public func closeFilter() { filter = nil }
    public func setFilterText(text: String) {
        filter?.text = text
        if text.contains("lyrics:") { downloadDetails() }
    }
    public func toggleFilter(value: FilterValue) { filter?.picked.formSymmetricDifference([value]) }
    public func clearFilter() { if filter != nil { filter = ("", []) } }
    public func onFilterTextButtonUsed(button: SearchTextButton) {}
    public func downloadDetails() { loaded.songDetails = .downloaded }

    /// `missing` isn't shared; `SampleData.memberPlaylists` are shared with people, and open once joined; any
    /// other ID is shared with a link
    public func retry() {
        if let snapshot = SampleData.memberPlaylists[shareId] {
            loaded.status = store.joinedPlaylists.contains(shareId)
                ? .loaded(playlist: snapshot, lockedTabIds: store.lockedTabIds(snapshot))
                : .notFound
        } else {
            loaded.status = shareId == "missing" ? .notFound : .loaded(playlist: SampleData.sharedPlaylist)
        }
    }

    public func saveCopy(onSaved: @escaping (_ playlistId: Int) -> Void) {
        guard case .loaded(let snapshot, _, _) = loaded.status else { return }
        loaded.isSaving = true
        let playlist = store.createPlaylist(title: snapshot.title, description: snapshot.description)
        for entry in snapshot.entries where store.tabs[entry.tabId] != nil {
            store.addEntry(playlistId: playlist.playlistId, tabId: entry.tabId, transpose: entry.transpose)
        }
        loaded.isSaving = false
        onSaved(playlist.playlistId)
    }
}
