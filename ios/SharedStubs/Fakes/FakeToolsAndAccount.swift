import Foundation
import Observation

@Observable
public final class FakeSignInPromptViewModel: SignInPromptViewModeling {
    private let store: FakeStore
    private var emailLinkSentTo: String?

    public init(store: FakeStore = .shared) { self.store = store }

    public var state: SignInPromptUiState {
        var state = SignInPromptUiState()
        state.isSignedIn = store.isSignedIn
        state.arePasskeysAvailable = true
        state.emailLinkSentTo = emailLinkSentTo
        return state
    }

    public func signInWithApple(idToken: String, rawNonce: String) { signIn() }
    public func signInWithGoogle() { signIn() }
    public func signInWithPasskey() { signIn() }
    public func sendEmailLink(email: String) { emailLinkSentTo = email }
    public func onDismiss() { if emailLinkSentTo == nil { store.onSignedIn = nil } }

    private func signIn() {
        store.signedInEmail = "you@example.com"
        store.onSignedIn?()
        store.onSignedIn = nil
    }
}

@Observable
public final class FakeAccountViewModel: AccountViewModeling {
    private let store: FakeStore
    private let billing: StoreBilling
    private let googleSignIn: GoogleSignInProvider
    private var isBusy = false
    private var errorMessage: String?
    private var emailLinkSentTo: String?
    private var userMessage: UserMessage?
    private var purchaseFailed = false
    private var nothingToRestore = false
    private var passkeys = [PasskeyItem(id: "1", name: "Chrome on Windows", createdAt: Date(timeIntervalSince1970: Double(SampleData.now) / 1000), lastUsedAt: nil)]

    public init(store: FakeStore = .shared, billing: StoreBilling = FakeStoreBilling(), googleSignIn: GoogleSignInProvider = FakeGoogleSignIn()) {
        self.store = store
        self.billing = billing
        self.googleSignIn = googleSignIn
    }

    public var state: AccountUiState {
        var state = AccountUiState()
        state.signedInEmail = store.signedInEmail
        state.isSignedIn = store.isSignedIn
        state.isPlus = store.hasPro
        state.proAvailable = store.proAvailable
        state.hasUnavailablePro = store.isPlus && !store.proAvailable
        state.plusExpiresAt = store.hasPro ? Date(timeIntervalSince1970: Double(SampleData.now) / 1000 + 30 * 86_400) : nil
        state.hasStoreSubscription = store.hasPro
        state.plusPrice = billing.plusPrice
        state.plusMonthlyPrice = billing.plusMonthlyPrice
        state.purchaseFailed = purchaseFailed
        state.nothingToRestore = nothingToRestore
        state.linkState = store.hasPro ? .linked : .idle
        state.emailLinkSentTo = emailLinkSentTo
        state.arePasskeysAvailable = true
        state.passkeys = store.isSignedIn ? passkeys : nil
        state.isBusy = isBusy
        state.errorMessage = errorMessage
        state.userMessage = userMessage
        return state
    }

    public func subscribe(monthly: Bool) {
        isBusy = true
        Task { @MainActor in
            let bought = (try? await billing.purchase(appAccountToken: UUID(), monthly: monthly)) ?? false
            if bought { store.isPlus = true } else { purchaseFailed = true }
            isBusy = false
        }
    }

    public func restorePurchases() { nothingToRestore = !store.hasPro }

    public func signInWithApple(idToken: String, rawNonce: String) { store.signedInEmail = "you@privaterelay.appleid.com" }

    public func signInWithGoogle() {
        isBusy = true
        Task { @MainActor in
            do {
                _ = try await googleSignIn.signIn()
                store.signedInEmail = "you@example.com"
            } catch {
                errorMessage = error.localizedDescription
            }
            isBusy = false
        }
    }

    public func signInWithPasskey() { store.signedInEmail = "you@example.com" }
    public func addPasskey() {
        passkeys.append(PasskeyItem(id: UUID().uuidString, name: "iPhone", createdAt: Date(timeIntervalSince1970: Double(SampleData.now) / 1000), lastUsedAt: nil))
    }
    public func removePasskey(id: String) { passkeys.removeAll { $0.id == id } }
    public func sendEmailLink(email: String) { emailLinkSentTo = email }
    public func finishEmailSignIn(email: String) { store.signedInEmail = email; emailLinkSentTo = nil }
    public func retryLink() {}
    public func signOut() { store.signedInEmail = nil; store.isPlus = false }
    public func deleteAccount() { signOut() }
    public func sendFeedback(message: String, email: String?) { userMessage = UserMessage(.messageFeedbackSent) }
    public func onUserMessageShown() { userMessage = nil }
    public func dismissError() { errorMessage = nil; purchaseFailed = false; nothingToRestore = false }
}

// MARK: - Fake platform services

public final class FakeStorageStatus: StorageStatus {
    public let startedFull: Bool
    public init(startedFull: Bool = false) { self.startedFull = startedFull }
    public func isFull() -> Bool { startedFull }
    public func restartApp() {}
}

public final class FakeFeedbackSender: FeedbackSender {
    public init() {}
    public func send(message: String, email: String?, tags: [String: String]) async {}
}

public final class FakeGoogleSignIn: GoogleSignInProvider {
    public init() {}
    @MainActor public func signIn() async throws -> SignInCredential { SignInCredential(provider: .google, idToken: "fake-google-token") }
}

public final class FakeStoreBilling: StoreBilling {
    public init() {}
    /// Tabs Lite Pro is $8.99 a year or $0.99 a month on iOS; StoreKit gives the localized price (`Product.displayPrice`)
    public var plusPrice: String? { "$8.99" }
    public var plusMonthlyPrice: String? { "$0.99" }
    public func purchase(appAccountToken: UUID, monthly: Bool) async throws -> Bool { true }
}

public final class FakeTabPdfRenderer: TabPdfRenderer {
    public init() {}
    public func pdf(title: String, artist: String, content: [TabContentBlock], notation: ChordNotation) -> Data { Data() }
}

// MARK: - Factory

/// Builds fake ViewModels over one `FakeStore`. The iPhone app's `SampleViewModelFactory` overrides those that aren't faked in
/// Swift, whose screens the Apple TV app doesn't have.
open class FakeViewModelFactory: ViewModelFactory {
    public let store: FakeStore
    public let services: PlatformServices

    public init(store: FakeStore = .shared, services: PlatformServices = FakeViewModelFactory.fakeServices()) {
        self.store = store
        self.services = services
    }

    public static func fakeServices(pdf: TabPdfRenderer = FakeTabPdfRenderer()) -> PlatformServices {
        PlatformServices(feedback: FakeFeedbackSender(), storage: FakeStorageStatus(), googleSignIn: FakeGoogleSignIn(), billing: FakeStoreBilling(), pdf: pdf)
    }

    public func home() -> any HomeViewModeling { FakeHomeViewModel(store: store, storage: services.storage, feedback: services.feedback) }
    public func search(definition: SearchDefinition) -> any SearchViewModeling { FakeSearchViewModel(store: store, definition: definition) }
    public func savedSearch(id: Int) -> any SearchViewModeling { FakeSearchViewModel(store: store, savedSearchId: id) }
    public func artistSongs(artistId: String, artistName: String) -> any SearchViewModeling { FakeSearchViewModel(store: store, artistId: artistId, artistName: artistName) }

    public func songVersions(songId: String, type: TabType?) -> any SongVersionViewModeling { FakeSongVersionViewModel(store: store, songId: songId, initialType: type) }
    public func tab(tabId: String, openedWithInvite: Bool, openedFromLink: Bool) -> any TabViewModeling { FakeTabViewModel(store: store, tabId: tabId, openedWithInvite: openedWithInvite, pdf: services.pdf) }
    public func playlistEntry(entryId: Int) -> any TabViewModeling { FakeTabViewModel(store: store, entryId: entryId, pdf: services.pdf) }
    public func playlist(playlistId: Int) -> any PlaylistViewModeling { FakePlaylistViewModel(store: store, playlistId: playlistId, loadDelay: .milliseconds(300)) }
    public func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling { FakeSharedPlaylistViewModel(store: store, shareId: shareId) }
    open func createTab(songId: String?, tabId: String?, editTabId: String?, editOwn: Bool, importFile: URL?, songQuery: String?, draft: String?) -> any CreateTabViewModeling {
        preconditionFailure("The tab editor isn't faked in Swift")
    }
    open func tuner() -> any TunerViewModeling { preconditionFailure("The tuner isn't faked in Swift") }
    open func tuningPicker(instrument: TunerInstrument?) -> any TuningPickerViewModeling { preconditionFailure("The tuning picker isn't faked in Swift") }
    open func advancedSettings() -> any AdvancedSettingsViewModeling { preconditionFailure("The advanced settings aren't faked in Swift") }
    open func reviewResponses() -> any ReviewResponsesViewModeling { preconditionFailure("The moderators' answers aren't faked in Swift") }
    open func drafts() -> any DraftsViewModeling { preconditionFailure("The drafts aren't faked in Swift") }
    open func manageTags() -> any ManageTagsViewModeling { preconditionFailure("The list of tags isn't faked in Swift") }
    public func signInPrompt() -> any SignInPromptViewModeling { FakeSignInPromptViewModel(store: store) }
    public func account() -> any AccountViewModeling { FakeAccountViewModel(store: store, billing: services.billing, googleSignIn: services.googleSignIn) }
    public func join(target: SharingRules.Target, id: String, secret: String) -> any JoinViewModeling { FakeJoinViewModel(store: store, target: target, id: id, secret: secret) }
    public func tabSharing(tabId: String) -> any TabSharingViewModeling { FakeTabSharingViewModel(store: store, tabId: tabId) }
    public func sponsorNotice() -> any SponsorNoticeViewModeling { FakeSponsorNoticeViewModel() }
    public func castBar() -> any CastBarViewModeling { FakeCastBarViewModel(store: store) }
    public func castPicker() -> any CastPickerViewModeling { FakeCastPickerViewModel(store: store) }
}

/// The dialog that says who sponsors Pro, which nobody does in the fakes unless a test gives it a `notice`
@Observable
public final class FakeSponsorNoticeViewModel: SponsorNoticeViewModeling {
    public private(set) var state = SponsorNoticeUiState()
    /// Whether the user has thanked them
    public private(set) var thanked = false

    public init(notice: SponsorNotice? = nil) { state.notice = notice }

    public func onThank() {
        thanked = true
        state.notice = nil
    }

    public func onDismiss() { state.notice = nil }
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
