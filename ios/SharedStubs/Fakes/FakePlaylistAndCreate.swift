import Foundation
import Observation

@Observable
public final class FakePlaylistViewModel: PlaylistViewModeling {
    private let store: FakeStore
    private let playlistId: Int
    private var isUpdatingShare = false
    private var shareError: String?
    private var selectedEntryIds: Set<Int> = []
    private var targetPlaylistId: Int?
    private var userMessage: UserMessage?

    public init(store: FakeStore = .shared, playlistId: Int) {
        self.store = store
        self.playlistId = playlistId
    }

    public var state: PlaylistUiState {
        var state = PlaylistUiState()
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
        let targets = store.playlists.filter { $0.playlistId != playlistId }
        state.selection = SongSelectionUiState(selectedEntryIds: selectedEntryIds, playlists: targets, targetPlaylist: targets.first { $0.playlistId == targetPlaylistId } ?? targets.first)
        state.userMessage = userMessage
        return state
    }

    public func share(onShared: @escaping (_ link: String) -> Void) {
        // sharing needs Pro (`PlaylistSharing.share` refuses without it); the screen opens the Pro screen instead
        guard store.isPlus else { return }
        guard let syncId = store.playlist(playlistId)?.syncId else { return }
        store.sharedSyncIds.insert(syncId)
        onShared(SharedPlaylist.link(shareId: syncId))
    }
    public func stopSharing() {
        guard let syncId = store.playlist(playlistId)?.syncId else { return }
        store.sharedSyncIds.remove(syncId)
    }
    public func dismissShareError() { shareError = nil }
    public func reorderPlaylistEntry(fromIndex: Int, toIndex: Int) { store.move(playlistId: playlistId, fromIndex: fromIndex, toIndex: toIndex) }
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
        state = SharedPlaylistUiState(status: shareId == "missing" ? .notFound : .loaded(playlist: SampleData.sharedPlaylist))
    }

    public func retry() {
        state.status = shareId == "missing" ? .notFound : .loaded(playlist: SampleData.sharedPlaylist)
    }

    public func saveCopy(onSaved: @escaping (_ playlistId: Int) -> Void) {
        guard case .loaded(let snapshot) = state.status else { return }
        state.isSaving = true
        let playlist = store.createPlaylist(title: snapshot.title, description: snapshot.description)
        for entry in snapshot.entries where store.tabs[entry.tabId] != nil {
            store.addEntry(playlistId: playlist.playlistId, tabId: entry.tabId, transpose: entry.transpose)
        }
        state.isSaving = false
        onSaved(playlist.playlistId)
    }
}

@Observable
public final class FakeCreateTabStartViewModel: CreateTabStartViewModeling {
    private let store: FakeStore
    public let tabSearchBarViewModel: any TabSearchBarViewModeling
    public init(store: FakeStore = .shared, initialQuery: String = "") {
        self.store = store
        self.tabSearchBarViewModel = FakeTabSearchBarViewModel(store: store, initialQuery: initialQuery)
    }
    public var isSignedIn: Bool { store.isSignedIn }
}

@Observable
public final class FakeCreateSongViewModel: CreateSongViewModeling {
    private let store: FakeStore
    public private(set) var songName: String
    private var form = CreateSongUiState()

    public init(store: FakeStore = .shared, songName: String) {
        self.store = store
        self.songName = songName
    }

    public var state: CreateSongUiState {
        var state = form
        state.isSignedIn = store.isSignedIn
        state.canCreate = state.isSignedIn && !songName.trimmingCharacters(in: .whitespaces).isEmpty && state.artistFetchState == .success
        return state
    }

    public func songNameUpdated(name: String) { songName = name }
    public func songGenreUpdated(genre: SongGenre) { form.songGenre = genre }
    public func artistNameUpdated(name: String) {
        form.artistName = name
        let known = store.tabs.values.contains { $0.artistName.caseInsensitiveCompare(name.trimmingCharacters(in: .whitespaces)) == .orderedSame }
        form.artistFetchState = name.isEmpty ? .notStarted : known ? .success : .error(message: .messageArtistNameNotFound)
    }
    public func createNewArtist() { form.artistFetchState = .success }
    public func createSong() {
        guard state.canCreate else { return }
        form.songCreationState = .loading
        let songId = "song-" + UUID().uuidString.prefix(8).lowercased()
        store.newSongs[songId] = (songName, form.artistName)
        form.newSongId = songId
        form.songCreationState = .success
    }
}

@Observable
public final class FakeCreateTabViewModel: CreateTabViewModeling {
    private let store: FakeStore
    private let songId: String
    private var form = CreateTabUiState()
    private var original: String = ""

    public init(store: FakeStore = .shared, songId: String, tabId: String? = nil, editTabId: String? = nil) {
        self.store = store
        self.songId = songId
        let song = store.tabs.values.first { $0.songId == songId }
        form.mode = editTabId != nil ? .suggestFix : tabId != nil ? .newVersion : .newTab
        let created = store.newSongs[songId]
        form.songName = song?.songName ?? created?.name ?? ""
        form.artistName = song?.artistName ?? created?.artist ?? ""
        if let prefill = (editTabId ?? tabId).flatMap({ store.tabs[$0] }) {
            form.content = prefill.content
            form.capo = prefill.capo
            form.difficulty = TabDifficulty(rawValue: prefill.difficulty) ?? .notSet
            form.tuning = TabTuning.allCases.first { $0.notes == prefill.tuning }
            if editTabId != nil { form.versionDescription = prefill.versionDescription }
        }
        original = form.content
        form.selectionStart = (form.content as NSString).length
        form.selectionEnd = form.selectionStart
    }

    public var state: CreateTabUiState {
        var state = form
        state.isSignedIn = store.isSignedIn
        state.fontStyle = store.settings.fontStyle
        state.preview = TabContentParser.parse(form.content)
        var problems: [SubmitProblem] = []
        if form.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { problems.append(.noContent) }
        if form.difficulty == .notSet { problems.append(.noDifficulty) }
        if form.tuning == nil { problems.append(.noTuning) }
        if !(0...24).contains(form.capo) { problems.append(.capoOutOfRange) }
        if form.versionDescription.count > 5000 { problems.append(.descriptionTooLong) }
        if form.mode == .suggestFix && form.content == original { problems.append(.nothingChanged) }
        state.problems = problems
        return state
    }

    public func difficultyUpdated(difficulty: TabDifficulty) { form.difficulty = difficulty }
    public func capoUpdated(capo: Int) { form.capo = capo }
    public func contentUpdated(content: String, selectionStart: Int, selectionEnd: Int) {
        form.content = content
        form.selectionStart = selectionStart
        form.selectionEnd = selectionEnd
    }
    public func versionDescriptionUpdated(versionDescription: String) { form.versionDescription = versionDescription }
    public func summaryUpdated(summary: String) { form.summary = summary }
    public func tuningUpdated(tuning: TabTuning) { form.tuning = tuning; form.askForTuning = false }
    public func tuningSheetClosed() { form.askForTuning = false }

    public func insertChord(chord: String) { insert("{ch:\(chord)}") }
    public func insertSectionHeader(name: String) { insert("\n[\(name)]\n") }
    public func insertTablature() {
        guard form.tuning != nil else { form.askForTuning = true; return }
        let strings = (form.tuning ?? .standard).notes.split(separator: " ").reversed()
        insert("\n[tab]" + strings.map { $0.padding(toLength: 2, withPad: " ", startingAt: 0) + "|----------------|" }.joined(separator: "\n") + "[/tab]\n")
    }
    public func editorModeUpdated(mode: EditorMode) { form.editorMode = mode }

    public func submitTab() {
        guard state.canSubmit else { return }
        form.submissionStatus = .loading
        let id = "user-" + UUID().uuidString.prefix(8).lowercased()
        store.tabs[id] = Tab(tabId: id, songId: songId, songName: form.songName, artistName: form.artistName, type: "Chords", status: "pending", versionDescription: form.versionDescription, difficulty: form.difficulty.rawValue, tuning: form.tuning?.notes ?? "E A D G B E", capo: form.capo, contributorUserName: "you", content: form.content)
        form.createdTabId = form.mode == .suggestFix ? nil : id
        form.hasPendingFix = form.mode == .suggestFix
        form.submissionStatus = .success
    }

    private func insert(_ text: String) {
        let ns = form.content as NSString
        let start = min(max(form.selectionStart, 0), ns.length)
        let end = min(max(form.selectionEnd, start), ns.length)
        form.content = ns.replacingCharacters(in: NSRange(location: start, length: end - start), with: text)
        form.selectionStart = start + (text as NSString).length
        form.selectionEnd = form.selectionStart
    }
}
