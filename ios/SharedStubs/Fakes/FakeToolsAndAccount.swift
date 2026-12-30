import Foundation
import Observation

/// The tuner, hearing a guitar's A string a little flat. While listening it drifts the reading towards in tune.
@Observable
public final class FakeTunerViewModel: TunerViewModeling {
    private let store: FakeStore
    private var reading: TunerReading?
    private var trail: [Double?]
    private var selectedString = 1
    private var tunedStrings: Set<Int> = [0]
    private var microphoneError = false
    private var timer: Timer?
    private var tick = 0

    public init(store: FakeStore = .shared) {
        self.store = store
        let cents = -12.0
        reading = TunerReading(hz: Note.frequency(midi: 45) * pow(2, cents / 1200), targetMidi: 45, cents: cents, stringIndex: 1, inTune: false)
        trail = (0..<40).map { i -> Double? in i < 6 ? nil : -30 + Double(i) * 0.45 + sin(Double(i) / 2) * 2 }
    }

    public var state: TunerUiState {
        var state = TunerUiState()
        state.reading = reading
        state.trail = trail
        state.tuning = store.selectedTuning
        state.mode = store.settings.tunerMode
        state.selectedString = min(selectedString, store.selectedTuning.strings.count - 1)
        state.tunedStrings = tunedStrings
        state.a4Hz = a4Hz
        state.hapticsEnabled = store.settings.tunerHaptics
        state.useFlats = store.settings.useFlats
        state.notation = store.settings.chordNotation
        state.isPlus = store.hasPro
        state.proAvailable = store.proAvailable
        state.microphoneError = microphoneError
        state.fillDerivedValues()
        return state
    }

    public func startListening() {
        guard timer == nil else { return }
        timer = Timer.scheduledTimer(withTimeInterval: 0.1, repeats: true) { [weak self] _ in self?.step() }
    }

    public func stopListening() {
        timer?.invalidate()
        timer = nil
    }

    /// Whether it's listening, for tests
    public var isListening: Bool { timer != nil }

    private func step() {
        tick += 1
        let tuning = store.selectedTuning
        let index = min(selectedString, tuning.strings.count - 1)
        let midi = tuning.strings[index]
        let cents = max(-40, -14 + Double(tick % 60) * 0.3) + sin(Double(tick) / 3) * 1.5
        let inTune = abs(cents) < 3
        reading = TunerReading(hz: Note.frequency(midi: midi, a4Hz: a4Hz) * pow(2, cents / 1200), targetMidi: midi, cents: cents, stringIndex: index, inTune: inTune)
        trail = Array((trail + [cents]).suffix(40))
        if inTune { tunedStrings.insert(index) }
    }

    public func setMode(newMode: TunerMode) { store.settings.tunerMode = newMode }
    public func selectString(index: Int) { selectedString = index }
    public func playReferenceTone(stringIndex: Int?) {}
    /// The reference pitch, a Pro setting: 440 Hz without Pro
    private var a4Hz: Double { store.hasPro ? store.settings.tunerA4Hz : Note.defaultA4Hz }
    public func setA4(hz: Double) {
        guard store.hasPro else { return }
        store.settings.tunerA4Hz = min(max(hz, 430), 450)
    }
    public func setHapticsEnabled(enabled: Bool) { store.settings.tunerHaptics = enabled }
    /// Only records the result, as `TunerViewModel.onPermissionResult` does: the screen starts listening itself
    public func onPermissionResult(granted: Bool) {}
}

@Observable
public final class FakeTuningPickerViewModel: TuningPickerViewModeling {
    private let store: FakeStore
    private var instrument: TunerInstrument?
    private var userMessage: UserMessage?
    /// The custom tuning deleted last, where it was in the list, and whether it was the tuner's
    private var deleted: (tuning: Tuning, index: Int, wasSelected: Bool)?

    public init(store: FakeStore = .shared, instrument: TunerInstrument? = nil) {
        self.store = store
        self.instrument = instrument
    }

    public var state: TuningPickerUiState {
        var state = TuningPickerUiState()
        state.selected = store.selectedTuning
        state.customTunings = store.customTunings
        state.instrument = instrument
        state.userMessage = userMessage
        state.useFlats = store.settings.useFlats
        state.notation = store.settings.chordNotation
        state.isPlus = store.hasPro
        state.proAvailable = store.proAvailable
        state.fillDerivedValues()
        return state
    }

    public func showInstrument(instrument: TunerInstrument) { self.instrument = instrument }
    public func showInstrumentList() { instrument = nil }
    public func selectTuning(tuning: Tuning) {
        guard tuning.isAvailable(isPlus: store.hasPro) else { return }
        store.settings.tuningId = tuning.id
    }
    public func saveCustomTuning(tuning: Tuning) {
        guard store.hasPro else { return }
        if let index = store.customTunings.firstIndex(where: { $0.id == tuning.id }) {
            store.customTunings[index] = tuning
        } else {
            store.customTunings.append(tuning)
        }
        store.settings.tuningId = tuning.id
    }
    public func deleteCustomTuning(tuning: Tuning) {
        guard let index = store.customTunings.firstIndex(where: { $0.id == tuning.id }) else { return }
        deleted = (tuning, index, store.settings.tuningId == tuning.id)
        store.customTunings.remove(at: index)
        if store.settings.tuningId == tuning.id { store.settings.tuningId = TuningPresets.guitarStandard.id }
        userMessage = UserMessage(.messageTuningDeleted, action: .undoDelete)
    }
    public func onUserMessageShown() { userMessage = nil }
    public func onUserMessageAction(action: UserMessage.Action) {
        guard action == .undoDelete, let deleted else { return }
        self.deleted = nil
        store.customTunings.insert(deleted.tuning, at: min(deleted.index, store.customTunings.count))
        if deleted.wasSelected { store.settings.tuningId = deleted.tuning.id }
    }
}

/// `ui.review.ReviewResponsesViewModel` on the fake store
@Observable
public final class FakeReviewResponsesViewModel: ReviewResponsesViewModeling {
    private let store: FakeStore
    public init(store: FakeStore = .shared) { self.store = store }

    public var state: ReviewResponsesUiState { ReviewResponsesUiState(responses: store.reviewResponses) }
}

/// `ui.drafts.DraftsViewModel` on the fake store
@Observable
public final class FakeDraftsViewModel: DraftsViewModeling {
    private let store: FakeStore
    private var userMessage: UserMessage?
    private var deleted: (index: Int, draft: DraftSummary)?
    public init(store: FakeStore = .shared) { self.store = store }

    public var state: DraftsUiState { DraftsUiState(drafts: store.drafts, userMessage: userMessage) }
    public func delete(editor: String) {
        guard let index = store.drafts.firstIndex(where: { $0.editor == editor }) else { return }
        deleted = (index, store.drafts.remove(at: index))
        userMessage = UserMessage(.messageDraftDeleted, action: .undoDelete)
    }
    public func onUserMessageShown() { userMessage = nil }
    public func onUserMessageAction(action: UserMessage.Action) {
        guard action == .undoDelete, let deleted else { return }
        store.drafts.insert(deleted.draft, at: min(deleted.index, store.drafts.count))
        self.deleted = nil
    }
}

/// `ui.settings.AdvancedSettingsViewModel` on the fake store
@Observable
public final class FakeAdvancedSettingsViewModel: AdvancedSettingsViewModeling {
    private let store: FakeStore
    private var asksToSignIn = false
    public init(store: FakeStore = .shared) { self.store = store }

    public var state: AdvancedSettingsUiState {
        var state = AdvancedSettingsUiState()
        state.appTheme = store.settings.appTheme
        state.autoscrollMode = store.settings.autoscrollMode
        state.autoscrollButtonOpacity = store.settings.autoscrollButtonOpacity
        state.immersiveMode = store.settings.immersiveMode(isPlus: store.hasPro)
        state.pageTurnerMode = store.settings.pageTurnerMode
        state.isPlus = store.hasPro
        state.signedIn = store.isSignedIn
        state.proAvailable = store.proAvailable
        state.chordNotation = store.settings.chordNotation
        state.showAdminMode = store.hasAdminRole
        state.adminMode = store.hasAdminRole && store.settings.adminMode
        state.keepPlayHistory = store.settings.keepPlayHistory
        state.hasPlayHistory = !store.visits.isEmpty
        state.asksToSignIn = asksToSignIn
        state.fillDerivedValues()
        return state
    }

    public func setAppTheme(theme: ThemeSelection) { store.settings.appTheme = theme }
    public func setAutoscrollMode(mode: AutoscrollMode) {
        if store.isSignedIn {
            store.settings.autoscrollMode = mode
        } else if mode == .followChords {
            store.onSignedIn = { [store] in store.settings.autoscrollMode = mode }
            asksToSignIn = true
        }
    }
    public func onSignInPromptClosed() { asksToSignIn = false }
    public func setAutoscrollButtonOpacity(opacity: Double) { store.settings.autoscrollButtonOpacity = min(max(opacity, 0), 1) }
    public func setImmersiveMode(mode: ImmersiveMode) { if store.hasPro || !mode.needsPro { store.settings.immersiveMode = mode } }
    public func setPageTurnerMode(mode: PageTurnerMode) { if store.hasPro || !mode.needsPro { store.settings.pageTurnerMode = mode } }
    public func setChordNotation(notation: ChordNotation) { store.settings.chordNotation = notation }
    public func setAdminMode(on: Bool) { if store.hasAdminRole { store.settings.adminMode = on } }
    public func setKeepPlayHistory(on: Bool) { store.settings.keepPlayHistory = on }
    public func clearPlayHistory() { store.visits = [] }
}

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

/// Builds fake ViewModels over one `FakeStore`
public final class FakeViewModelFactory: ViewModelFactory {
    public let store: FakeStore
    public let services: PlatformServices
    /// Opens the tab editor, which isn't faked in Swift; nil where there's none
    private let makeEditor: MakeEditor?

    /// Makes the tab editor's ViewModel, as `createTab` does without a file to import
    public typealias MakeEditor = (_ songId: String?, _ tabId: String?, _ editTabId: String?, _ editOwn: Bool, _ songQuery: String?, _ draft: String?) -> any CreateTabViewModeling

    public init(store: FakeStore = .shared, services: PlatformServices = FakeViewModelFactory.fakeServices(), makeEditor: MakeEditor? = nil) {
        self.store = store
        self.services = services
        self.makeEditor = makeEditor
    }

    public static func fakeServices(pdf: TabPdfRenderer = FakeTabPdfRenderer()) -> PlatformServices {
        PlatformServices(feedback: FakeFeedbackSender(), storage: FakeStorageStatus(), googleSignIn: FakeGoogleSignIn(), billing: FakeStoreBilling(), pdf: pdf)
    }

    public func home() -> any HomeViewModeling { FakeHomeViewModel(store: store, storage: services.storage, feedback: services.feedback) }
    public func search(definition: SearchDefinition) -> any SearchViewModeling { FakeSearchViewModel(store: store, definition: definition) }
    public func savedSearch(id: Int) -> any SearchViewModeling { FakeSearchViewModel(store: store, savedSearchId: id) }
    public func artistSongs(artistId: String) -> any SearchViewModeling { FakeSearchViewModel(store: store, artistId: artistId) }

    public func songVersions(songId: String, type: TabType?) -> any SongVersionViewModeling { FakeSongVersionViewModel(store: store, songId: songId, initialType: type) }
    public func tab(tabId: String, openedWithInvite: Bool) -> any TabViewModeling { FakeTabViewModel(store: store, tabId: tabId, openedWithInvite: openedWithInvite, pdf: services.pdf) }
    public func playlistEntry(entryId: Int) -> any TabViewModeling { FakeTabViewModel(store: store, entryId: entryId, pdf: services.pdf) }
    public func playlist(playlistId: Int) -> any PlaylistViewModeling { FakePlaylistViewModel(store: store, playlistId: playlistId, loadDelay: .milliseconds(300)) }
    public func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling { FakeSharedPlaylistViewModel(store: store, shareId: shareId) }
    public func createTab(songId: String?, tabId: String?, editTabId: String?, editOwn: Bool, importFile: URL?, songQuery: String?, draft: String?) -> any CreateTabViewModeling {
        guard let makeEditor else { preconditionFailure("The Apple TV app, which has no tab editor, is the only one that makes these without one") }
        return makeEditor(songId, tabId, editTabId, editOwn, songQuery, draft)
    }
    public func tuner() -> any TunerViewModeling { FakeTunerViewModel(store: store) }
    public func tuningPicker(instrument: TunerInstrument?) -> any TuningPickerViewModeling { FakeTuningPickerViewModel(store: store, instrument: instrument) }
    public func advancedSettings() -> any AdvancedSettingsViewModeling { FakeAdvancedSettingsViewModel(store: store) }
    public func reviewResponses() -> any ReviewResponsesViewModeling { FakeReviewResponsesViewModel(store: store) }
    public func drafts() -> any DraftsViewModeling { FakeDraftsViewModel(store: store) }
    public func manageTags() -> any ManageTagsViewModeling { FakeManageTagsViewModel(store: store) }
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
