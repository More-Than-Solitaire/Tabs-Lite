import Foundation
import Observation

@Observable
public final class FakePlaylistViewModel: PlaylistViewModeling {
    private let store: FakeStore
    private let playlistId: Int
    private var isUpdatingShare = false
    private var shareError: MessageKey?
    private var selectedEntryIds: Set<Int> = []
    private var targetPlaylistId: Int?
    private var userMessage: UserMessage?
    private var inviteLink: String?
    private var peopleLoaded = false
    private var loaded: Bool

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
        state.accountsAvailable = store.accountsAvailable
        state.fillDerivedValues()
        guard loaded else { return state }
        let playlist = store.playlist(playlistId)
        state.title = playlist?.title ?? ""
        state.description = playlist?.description ?? ""
        state.songs = store.playlistTabs(playlistId)
        state.isPlus = store.isPlus
        if let syncId = playlist?.syncId, store.sharedSyncIds.contains(syncId) {
            state.shareLink = SharedPlaylist.link(shareId: syncId)
        }
        state.isUpdatingShare = isUpdatingShare
        state.shareError = shareError
        let members = playlist.flatMap { store.playlistMembers[$0.syncId] } ?? []
        state.memberCount = members.count
        state.inviteLink = inviteLink
        state.people = peopleLoaded ? members : nil
        let targets = store.playlists.filter { $0.playlistId != playlistId }
        state.selection = SongSelectionUiState(selectedEntryIds: selectedEntryIds, playlists: targets, targetPlaylist: targets.first { $0.playlistId == targetPlaylistId } ?? targets.first)
        state.userMessage = userMessage
        return state
    }

    public func share(onShared: @escaping (_ link: String) -> Void) {
        // sharing needs Pro (`PlaylistSharing.share` refuses without it); the screen opens the Pro screen instead
        guard store.isPlus else { return }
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
        if !store.isPlus {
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
    public func removeMember(uid: String) {
        guard let syncId = store.playlist(playlistId)?.syncId else { return }
        store.playlistMembers[syncId]?.removeAll { $0.uid == uid }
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
    public func chooseSelectionTargetPlaylist(playlist: Playlist) { targetPlaylistId = playlist.playlistId }
    public func createSelectionTargetPlaylist(title: String, description: String) {
        targetPlaylistId = store.createPlaylist(title: title, description: description).playlistId
    }
    public func addSelectedSongsToPlaylist() {
        guard let target = state.selection.targetPlaylist else { return }
        for song in state.songs where selectedEntryIds.contains(song.entry.entryId) {
            store.addEntry(playlistId: target.playlistId, tabId: song.tab.tabId, transpose: song.entry.transpose)
        }
        selectedEntryIds = []
        userMessage = UserMessage(.messageSongsAddedToPlaylist, formatArgs: [target.title])
    }
    public func onUserMessageShown() { userMessage = nil }
}

@Observable
public final class FakeSharedPlaylistViewModel: SharedPlaylistViewModeling {
    private let store: FakeStore
    private let shareId: String
    public private(set) var state: SharedPlaylistUiState

    public init(store: FakeStore = .shared, shareId: String) {
        self.store = store
        self.shareId = shareId
        state = SharedPlaylistUiState(accountsAvailable: store.accountsAvailable)
        state.fillDerivedValues()
        retry()
    }

    /// `missing` isn't shared; `SampleData.memberPlaylists` are shared with people, and open once joined; any
    /// other ID is shared with a link
    public func retry() {
        if let snapshot = SampleData.memberPlaylists[shareId] {
            state.status = store.joinedPlaylists.contains(shareId)
                ? .loaded(playlist: snapshot, lockedTabIds: store.lockedTabIds(snapshot))
                : .notFound
        } else {
            state.status = shareId == "missing" ? .notFound : .loaded(playlist: SampleData.sharedPlaylist)
        }
    }

    public func saveCopy(onSaved: @escaping (_ playlistId: Int) -> Void) {
        guard case .loaded(let snapshot, _, _) = state.status else { return }
        state.isSaving = true
        let playlist = store.createPlaylist(title: snapshot.title, description: snapshot.description)
        for entry in snapshot.entries where store.tabs[entry.tabId] != nil {
            store.addEntry(playlistId: playlist.playlistId, tabId: entry.tabId, transpose: entry.transpose)
        }
        state.isSaving = false
        onSaved(playlist.playlistId)
    }
}
