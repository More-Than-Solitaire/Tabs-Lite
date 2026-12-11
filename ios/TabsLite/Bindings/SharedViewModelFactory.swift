// The app on the shared Kotlin code: the `AppContainer` with the iOS platform services, and the factory that
// wraps its ViewModels in adapters.
import Foundation
import Shared
import SharedStubs

/// The shared Kotlin `AppContainer` for this process, made at launch with the iOS implementations of the
/// platform interfaces (`createIosAppContainer`, or `createIosFossAppContainer` in the `TabsLiteFoss` target,
/// which has no Firebase, Google sign-in, Sentry or StoreKit). INTEGRATION.md, section 4, says how each is
/// implemented.
final class SharedApp {
    static let shared = SharedApp()

    let container: Shared.AppContainer
    let viewModels: Shared.IosViewModels

    private init() {
        #if FOSS
        // no accounts: tabs, chord shapes and linked playlists come from the tabslite.com API, and nothing
        // is sent to Sentry
        container = IosAppContainerKt.createIosFossAppContainer(
            documents: PickedDocumentFiles(),
            tabPdfWriter: IosTabPdfWriter(),
            feedback: EmailFeedbackSender(),
            newAudioInput: { BridgedAudioInput(bridge: MicrophoneService()) },
            newAudioOutput: { SpeakerOutput() }
        )
        #else
        _ = FirebaseSetup.isConfigured
        let sentry = SentrySetup.isEnabled
        let firestore = FirebaseFirestoreBridge()
        let functions = FirebaseFunctionsBridge()
        let auth = BridgedAccountAuth(bridge: FirebaseAuthBridge())
        let backend = BridgedTabsBackend(firestore: firestore, functions: functions, signedInUid: { auth.currentUser.value?.uid })
        container = IosAppContainerKt.createIosAppContainer(
            backend: backend,
            auth: auth,
            googleSignIn: BridgedGoogleSignIn(bridge: GoogleSignInService.shared),
            entitlements: BridgedEntitlementSource(firestore: firestore),
            accountFunctions: BridgedAccountFunctions(functions: functions),
            purchases: { _ in BridgedProPurchases(bridge: StoreKitService()) },
            remotePlaylists: BridgedRemotePlaylistStore(firestore: firestore),
            documents: PickedDocumentFiles(),
            tabPdfWriter: IosTabPdfWriter(),
            feedback: SentryFeedbackSender(),
            newAudioInput: { BridgedAudioInput(bridge: MicrophoneService()) },
            newAudioOutput: { SpeakerOutput() },
            errorReporter: sentry ? SentryErrorReporter() : nil,
            metrics: sentry ? SentryMetricsSink() : nil
        )
        #endif
        viewModels = IosViewModels(app: container)
        // the account, playlists, default rows and Popular tabs (HomeActivity does this once storage is free)
        container.startBackgroundWork()
    }

    /// The app came to the foreground: retry downloads that failed in the background
    func onForeground() { container.onAppForeground() }
}

/// Which ViewModels the app uses: the shared Kotlin ones, or the fakes over sample data (`SharedStubs`) for
/// SwiftUI previews, UI tests (`-fakes`) and unit tests
enum ViewModelSource {
    /// `-fakes` on the command line, or running unit tests (whose host app shouldn't touch the network)
    static var useFakes: Bool {
        ProcessInfo.processInfo.arguments.contains("-fakes") || ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil
    }

    static func makeFactory() -> any ViewModelFactory {
        useFakes
            ? FakeViewModelFactory(services: FakeViewModelFactory.fakeServices(pdf: UIKitTabPdfRenderer()), smallestScreenWidth: { DeviceScreen.smallestWidth })
            : SharedViewModelFactory(app: .shared)
    }
}

/// Builds each screen's ViewModel from the shared Kotlin code (`IosViewModels`), wrapped in its adapter, as each
/// Android destination does with `viewModel { XxxViewModel(...) }`
final class SharedViewModelFactory: ViewModelFactory {
    private let app: SharedApp

    init(app: SharedApp) {
        self.app = app
    }

    private var kotlin: Shared.IosViewModels { app.viewModels }

    func home() -> any HomeViewModeling { HomeAdapter(kotlin.home()) }
    func search(query: String) -> any SearchViewModeling { SearchAdapter(kotlin.search(query: query)) }
    func artistSongs(artistId: String) -> any SearchViewModeling { SearchAdapter(kotlin.artistSongs(artistId: artistId)) }
    func songSelection(query: String) -> any SearchViewModeling { SearchAdapter(kotlin.songSelection(query: query)) }
    func songVersions(songId: String, type: SharedStubs.TabType?) -> any SongVersionViewModeling {
        SongVersionAdapter(kotlin.songVersions(songId: songId, type: type?.sameCase(in: Shared.TabType.self)))
    }
    func tab(tabId: String, openedWithInvite: Bool) -> any TabViewModeling {
        TabAdapter(kotlin.tab(tabId: tabId, openedWithInvite: openedWithInvite, smallestScreenWidth: Float(DeviceScreen.smallestWidth)))
    }
    func playlistEntry(entryId: Int) -> any TabViewModeling {
        TabAdapter(kotlin.playlistEntry(entryId: Int32(entryId), smallestScreenWidth: Float(DeviceScreen.smallestWidth)))
    }
    func playlist(playlistId: Int) -> any PlaylistViewModeling { PlaylistAdapter(kotlin.playlist(playlistId: Int32(playlistId))) }
    func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling { SharedPlaylistAdapter(kotlin.sharedPlaylist(shareId: shareId)) }
    func createTabStart() -> any CreateTabStartViewModeling { CreateTabStartAdapter(kotlin.createTabStart()) }
    func createSong(songName: String) -> any CreateSongViewModeling { CreateSongAdapter(kotlin.createSong(songName: songName)) }
    func createTab(songId: String, tabId: String?, editTabId: String?, importFile: URL?) -> any CreateTabViewModeling {
        CreateTabAdapter(kotlin.createTab(songId: songId, tabId: tabId, editTabId: editTabId, importFile: importFile?.absoluteString, editOwn: false))
    }
    func tuner() -> any TunerViewModeling { TunerAdapter(kotlin.tuner()) }
    func tuningPicker(instrument: SharedStubs.TunerInstrument?) -> any TuningPickerViewModeling {
        TuningPickerAdapter(kotlin.tuningPicker(instrument: instrument?.sameCase(in: Shared.TunerInstrument.self)))
    }
    func advancedSettings() -> any AdvancedSettingsViewModeling { AdvancedSettingsAdapter(kotlin.advancedSettings()) }
    func account() -> any AccountViewModeling { AccountAdapter(kotlin.account()) }
    func join(target: SharedStubs.SharingRules.Target, id: String, secret: String) -> any JoinViewModeling {
        switch target {
        case .tab: JoinAdapter(kotlin.joinTab(id: id, secret: secret), target: target)
        case .playlist: JoinAdapter(kotlin.joinPlaylist(id: id, secret: secret), target: target)
        }
    }
    func tabSharing(tabId: String) -> any TabSharingViewModeling { TabSharingAdapter(kotlin.tabSharing(tabId: tabId)) }
}
