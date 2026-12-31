import Foundation
import Observation

public final class FakeTabPdfRenderer: TabPdfRenderer {
    public init() {}
    public func pdf(title: String, artist: String, content: [TabContentBlock], notation: ChordNotation) -> Data { Data() }
}

// MARK: - Factory

/// Builds fake ViewModels over one `FakeStore`. `SampleViewModelFactory` overrides those that aren't faked in Swift.
open class FakeViewModelFactory: ViewModelFactory {
    public let store: FakeStore
    /// Makes the PDFs tabs are exported as
    private let pdf: TabPdfRenderer

    public init(store: FakeStore = .shared, pdf: TabPdfRenderer = FakeTabPdfRenderer()) {
        self.store = store
        self.pdf = pdf
    }

    open func home() -> any HomeViewModeling { preconditionFailure("The home screen isn't faked in Swift") }
    open func search(definition: SearchDefinition) -> any SearchViewModeling { preconditionFailure("Search isn't faked in Swift") }
    open func savedSearch(id: Int) -> any SearchViewModeling { preconditionFailure("Search isn't faked in Swift") }
    open func artistSongs(artistId: String, artistName: String) -> any SearchViewModeling { preconditionFailure("Search isn't faked in Swift") }

    open func songVersions(songId: String, type: TabType?) -> any SongVersionViewModeling { preconditionFailure("The song's versions aren't faked in Swift") }
    public func tab(tabId: String, openedWithInvite: Bool, openedFromLink: Bool) -> any TabViewModeling { FakeTabViewModel(store: store, tabId: tabId, openedWithInvite: openedWithInvite, pdf: pdf) }
    public func playlistEntry(entryId: Int) -> any TabViewModeling { FakeTabViewModel(store: store, entryId: entryId, pdf: pdf) }
    open func playlist(playlistId: Int) -> any PlaylistViewModeling { preconditionFailure("Playlists aren't faked in Swift") }
    open func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling { preconditionFailure("Shared playlists aren't faked in Swift") }
    open func createTab(songId: String?, tabId: String?, editTabId: String?, editOwn: Bool, importFile: URL?, songQuery: String?, draft: String?) -> any CreateTabViewModeling {
        preconditionFailure("The tab editor isn't faked in Swift")
    }
    open func tuner() -> any TunerViewModeling { preconditionFailure("The tuner isn't faked in Swift") }
    open func tuningPicker(instrument: TunerInstrument?) -> any TuningPickerViewModeling { preconditionFailure("The tuning picker isn't faked in Swift") }
    open func advancedSettings() -> any AdvancedSettingsViewModeling { preconditionFailure("The advanced settings aren't faked in Swift") }
    open func reviewResponses() -> any ReviewResponsesViewModeling { preconditionFailure("The moderators' answers aren't faked in Swift") }
    open func drafts() -> any DraftsViewModeling { preconditionFailure("The drafts aren't faked in Swift") }
    open func manageTags() -> any ManageTagsViewModeling { preconditionFailure("The list of tags isn't faked in Swift") }
    open func signInPrompt() -> any SignInPromptViewModeling { preconditionFailure("Signing in isn't faked in Swift") }
    open func account() -> any AccountViewModeling { preconditionFailure("The account isn't faked in Swift") }
    open func join(target: SharingRules.Target, id: String, secret: String) -> any JoinViewModeling { preconditionFailure("Joining isn't faked in Swift") }
    open func tabSharing(tabId: String) -> any TabSharingViewModeling { preconditionFailure("Sharing a tab isn't faked in Swift") }
    open func sponsorNotice() -> any SponsorNoticeViewModeling { preconditionFailure("The sponsors' notice isn't faked in Swift") }
    public func castBar() -> any CastBarViewModeling { FakeCastBarViewModel(store: store) }
    public func castPicker() -> any CastPickerViewModeling { FakeCastPickerViewModel(store: store) }
}

/// The casting bar, while the fakes pretend to be connected to a TV (`-casting`, with `-tvTab` for what it shows)
@Observable
public final class FakeCastBarViewModel: CastBarViewModeling {
    private let store: FakeStore

    public init(store: FakeStore) { self.store = store }

    public var state: CastBarUiState {
        var state = CastBarUiState()
        guard let tvName = store.castingTo, store.tabScreens.isEmpty else { return state }
        state.isVisible = true
        state.tvName = tvName
        state.tabId = store.tvTabId
        state.title = store.tvTabId.flatMap { store.tabs[$0]?.songName }
        return state
    }
}

/// The cast picker with two TVs, which connect at once, and a TV browser showing the code ABC234
@Observable
public final class FakeCastPickerViewModel: CastPickerViewModeling {
    private let store: FakeStore
    private var code = ""
    private var codeRevision = 0
    private var codeError: CastCodeError?

    public init(store: FakeStore) { self.store = store }

    public var state: CastPickerUiState {
        var state = CastPickerUiState()
        state.devices = [.init(id: "1", name: "Living Room TV"), .init(id: "2", name: "Bedroom")]
        state.session = store.castingTo.map { .connected(tvName: $0) } ?? (codeError == nil ? .idle : .failed)
        state.connectsWithCode = true
        state.code = code
        state.codeRevision = codeRevision
        state.codeComplete = code.count == 6
        state.codeError = codeError
        return state
    }

    public func opened() {
        code = ""
        codeError = nil
        codeRevision += 1
    }
    public func closed() {}
    public func onCodeChanged(code: String) {
        self.code = code
        codeError = nil
    }
    public func connectWithCode() {
        if code.uppercased() == "ABC234" { store.castingTo = "TV" } else { codeError = .notFound }
    }
    public func connect(deviceId: String) { store.castingTo = state.devices.first { $0.id == deviceId }?.name }
    public func stop() { store.castingTo = nil }
}
