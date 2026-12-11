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
        state.isPlus = store.isPlus
        state.proAvailable = store.accountsAvailable
        state.microphoneError = microphoneError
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
    private var a4Hz: Double { store.isPlus ? store.settings.tunerA4Hz : Note.defaultA4Hz }
    public func setA4(hz: Double) {
        guard store.isPlus else { return }
        store.settings.tunerA4Hz = min(max(hz, 430), 450)
    }
    public func setHapticsEnabled(enabled: Bool) { store.settings.tunerHaptics = enabled }
    public func onPermissionResult(granted: Bool) {
        microphoneError = !granted
        if granted { startListening() }
    }
}

@Observable
public final class FakeTuningPickerViewModel: TuningPickerViewModeling {
    private let store: FakeStore
    private var instrument: TunerInstrument?

    public init(store: FakeStore = .shared, instrument: TunerInstrument? = nil) {
        self.store = store
        self.instrument = instrument
    }

    public var state: TuningPickerUiState {
        var state = TuningPickerUiState()
        state.selected = store.selectedTuning
        state.customTunings = store.customTunings
        state.instrument = instrument
        state.useFlats = store.settings.useFlats
        state.notation = store.settings.chordNotation
        state.isPlus = store.isPlus
        state.proAvailable = store.accountsAvailable
        return state
    }

    public func showInstrument(instrument: TunerInstrument) { self.instrument = instrument }
    public func showInstrumentList() { instrument = nil }
    public func selectTuning(tuning: Tuning) {
        guard tuning.isAvailable(isPlus: store.isPlus) else { return }
        store.settings.tuningId = tuning.id
    }
    public func saveCustomTuning(tuning: Tuning) {
        guard store.isPlus else { return }
        if let index = store.customTunings.firstIndex(where: { $0.id == tuning.id }) {
            store.customTunings[index] = tuning
        } else {
            store.customTunings.append(tuning)
        }
        store.settings.tuningId = tuning.id
    }
    public func deleteCustomTuning(tuning: Tuning) {
        store.customTunings.removeAll { $0.id == tuning.id }
        if store.settings.tuningId == tuning.id { store.settings.tuningId = TuningPresets.guitarStandard.id }
    }
}

@Observable
public final class FakeAdvancedSettingsViewModel: AdvancedSettingsViewModeling {
    private let store: FakeStore
    public init(store: FakeStore = .shared) { self.store = store }

    public var state: AdvancedSettingsUiState {
        var state = AdvancedSettingsUiState()
        state.autoscrollButtonOpacity = store.settings.autoscrollButtonOpacity
        state.autoscrollHideSystemBars = store.settings.autoscrollHideSystemBars
        state.pageTurnerMode = store.isPlus ? store.settings.pageTurnerMode : .off
        state.isPlus = store.isPlus
        state.proAvailable = store.accountsAvailable
        state.chordNotation = store.settings.chordNotation
        state.tabColumns = store.settings.tabColumns
        return state
    }

    public func setAutoscrollButtonOpacity(opacity: Double) { store.settings.autoscrollButtonOpacity = min(max(opacity, 0), 1) }
    public func setAutoscrollHideSystemBars(hide: Bool) { store.settings.autoscrollHideSystemBars = hide }
    public func setPageTurnerMode(mode: PageTurnerMode) { if store.isPlus { store.settings.pageTurnerMode = mode } }
    public func setChordNotation(notation: ChordNotation) { store.settings.chordNotation = notation }
    public func setTabColumns(columns: TabColumns) { store.settings.tabColumns = columns }
}

@Observable
public final class FakeAccountViewModel: AccountViewModeling {
    private let store: FakeStore
    private let billing: StoreBilling
    private let googleSignIn: GoogleSignInProvider
    private var isBusy = false
    private var errorMessage: String?
    private var emailLinkSentTo: String?
    private var purchaseFailed = false

    public init(store: FakeStore = .shared, billing: StoreBilling = FakeStoreBilling(), googleSignIn: GoogleSignInProvider = FakeGoogleSignIn()) {
        self.store = store
        self.billing = billing
        self.googleSignIn = googleSignIn
    }

    public var state: AccountUiState {
        var state = AccountUiState()
        state.signedInEmail = store.signedInEmail
        state.isSignedIn = store.isSignedIn
        state.isPlus = store.isPlus
        state.plusExpiresAt = store.isPlus ? Date(timeIntervalSince1970: Double(SampleData.now) / 1000 + 30 * 86_400) : nil
        state.hasStoreSubscription = store.isPlus
        state.plusPrice = billing.plusPrice
        state.purchaseFailed = purchaseFailed
        state.linkState = store.isPlus ? .linked : .idle
        state.emailLinkSentTo = emailLinkSentTo
        state.isBusy = isBusy
        state.errorMessage = errorMessage
        return state
    }

    public func subscribe() {
        isBusy = true
        Task { @MainActor in
            let bought = (try? await billing.purchase(appAccountToken: UUID())) ?? false
            if bought { store.isPlus = true } else { purchaseFailed = true }
            isBusy = false
        }
    }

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

    public func sendEmailLink(email: String) { emailLinkSentTo = email }
    public func finishEmailSignIn(email: String) { store.signedInEmail = email; emailLinkSentTo = nil }
    public func retryLink() {}
    public func signOut() { store.signedInEmail = nil; store.isPlus = false }
    public func deleteAccount() { signOut() }
    public func dismissError() { errorMessage = nil; purchaseFailed = false }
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

/// A 110 Hz tone (the A string) with a little noise
public final class FakeAudioInput: AudioInput {
    public let sampleRate = 44_100
    public init() {}
    public func windows(windowSize: Int, hopSize: Int) -> AsyncThrowingStream<[Float], Error> {
        let rate = Double(sampleRate)
        return AsyncThrowingStream { continuation in
            let task = Task {
                var start = 0
                while !Task.isCancelled {
                    let window = (0..<windowSize).map { i in Float(sin(2 * .pi * 110 * Double(start + i) / rate)) * 0.5 + Float.random(in: -0.01...0.01) }
                    continuation.yield(window)
                    start += hopSize
                    try? await Task.sleep(nanoseconds: UInt64(Double(hopSize) / rate * 1_000_000_000))
                }
                continuation.finish()
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }
    public func requestPermission() async -> Bool { true }
}

public final class FakeGoogleSignIn: GoogleSignInProvider {
    public init() {}
    @MainActor public func signIn() async throws -> SignInCredential { SignInCredential(provider: .google, idToken: "fake-google-token") }
}

public final class FakeAppleSignIn: AppleSignInProvider {
    public init() {}
    public func newNonce() -> (raw: String, hashed: String) { ("fake-nonce", "fake-nonce-sha256") }
}

public final class FakeStoreBilling: StoreBilling {
    public init() {}
    /// Tabs Lite Pro is $8.99 a year on iOS; StoreKit gives the localized price (`Product.displayPrice`)
    public var plusPrice: String? { "$8.99" }
    public var purchaseToken: String? { nil }
    public func purchase(appAccountToken: UUID) async throws -> Bool { true }
    public func refreshPurchases() async {}
    @MainActor public func showManageSubscriptions() async {}
}

public final class FakeTabPdfRenderer: TabPdfRenderer {
    public init() {}
    public func pdf(title: String, artist: String, content: [TabContentBlock]) -> Data { Data() }
}

// MARK: - Factory

/// Builds fake ViewModels over one `FakeStore`
public final class FakeViewModelFactory: ViewModelFactory {
    public let store: FakeStore
    public let services: PlatformServices
    /// The length of the screen's shortest side when a tab opens, for an iPad's bigger text
    private let smallestScreenWidth: () -> Double

    public init(store: FakeStore = .shared, services: PlatformServices = FakeViewModelFactory.fakeServices(), smallestScreenWidth: @escaping () -> Double = { 0 }) {
        self.store = store
        self.services = services
        self.smallestScreenWidth = smallestScreenWidth
    }

    public static func fakeServices(pdf: TabPdfRenderer = FakeTabPdfRenderer()) -> PlatformServices {
        PlatformServices(audioInput: FakeAudioInput(), feedback: FakeFeedbackSender(), storage: FakeStorageStatus(), googleSignIn: FakeGoogleSignIn(), appleSignIn: FakeAppleSignIn(), billing: FakeStoreBilling(), pdf: pdf)
    }

    public func home() -> any HomeViewModeling { FakeHomeViewModel(store: store, storage: services.storage, feedback: services.feedback) }
    public func search(query: String) -> any SearchViewModeling { FakeSearchViewModel(store: store, query: query) }
    public func artistSongs(artistId: String) -> any SearchViewModeling { FakeSearchViewModel(store: store, query: "", artistId: artistId, letUserChooseTypes: false) }
    public func songSelection(query: String) -> any SearchViewModeling { FakeSearchViewModel(store: store, query: query, letUserChooseTypes: false) }
    public func songVersions(songId: String, type: TabType?) -> any SongVersionViewModeling { FakeSongVersionViewModel(store: store, songId: songId, initialType: type) }
    public func tab(tabId: String, openedWithInvite: Bool) -> any TabViewModeling { FakeTabViewModel(store: store, tabId: tabId, openedWithInvite: openedWithInvite, pdf: services.pdf, smallestScreenWidth: smallestScreenWidth()) }
    public func playlistEntry(entryId: Int) -> any TabViewModeling { FakeTabViewModel(store: store, entryId: entryId, pdf: services.pdf, smallestScreenWidth: smallestScreenWidth()) }
    public func playlist(playlistId: Int) -> any PlaylistViewModeling { FakePlaylistViewModel(store: store, playlistId: playlistId) }
    public func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling { FakeSharedPlaylistViewModel(store: store, shareId: shareId) }
    public func createTabStart() -> any CreateTabStartViewModeling { FakeCreateTabStartViewModel(store: store) }
    public func createSong(songName: String) -> any CreateSongViewModeling { FakeCreateSongViewModel(store: store, songName: songName) }
    public func createTab(songId: String, tabId: String?, editTabId: String?, importFile: URL?) -> any CreateTabViewModeling { FakeCreateTabViewModel(store: store, songId: songId, tabId: tabId, editTabId: editTabId) }
    public func tuner() -> any TunerViewModeling { FakeTunerViewModel(store: store) }
    public func tuningPicker(instrument: TunerInstrument?) -> any TuningPickerViewModeling { FakeTuningPickerViewModel(store: store, instrument: instrument) }
    public func advancedSettings() -> any AdvancedSettingsViewModeling { FakeAdvancedSettingsViewModel(store: store) }
    public func account() -> any AccountViewModeling { FakeAccountViewModel(store: store, billing: services.billing, googleSignIn: services.googleSignIn) }
    public func join(target: SharingRules.Target, id: String, secret: String) -> any JoinViewModeling { FakeJoinViewModel(store: store, target: target, id: id, secret: secret) }
    public func tabSharing(tabId: String) -> any TabSharingViewModeling { FakeTabSharingViewModel(store: store, tabId: tabId) }
}
