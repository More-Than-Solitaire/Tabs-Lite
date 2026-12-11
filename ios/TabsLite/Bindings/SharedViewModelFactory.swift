// The app on the shared Kotlin code: the `AppContainer` with the iOS platform services, and the factory that
// wraps its ViewModels in adapters.
import Foundation
import Shared
import SharedStubs

/// The shared Kotlin `AppContainer` for this process, made at launch with the iOS implementations of the
/// platform interfaces (`createIosAppContainer`). Services the app doesn't implement yet are the stand-ins in
/// `IosStandIns.kt`; INTEGRATION.md ("Status") lists which.
final class SharedApp {
    static let shared = SharedApp()

    let container: Shared.AppContainer
    let viewModels: Shared.IosViewModels

    private init() {
        _ = FirebaseSetup.isConfigured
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
            documents: NoDocumentFiles.shared,
            tabPdfWriter: NoTabPdfWriter.shared,
            feedback: NoFeedback.shared,
            newAudioInput: { NoAudioInput.shared },
            newAudioOutput: { IosStandInsKt.noAudioOutput() },
            errorReporter: nil,
            metrics: nil
        )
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
        let fakes = FakeViewModelFactory(services: FakeViewModelFactory.fakeServices(pdf: UIKitTabPdfRenderer()))
        return useFakes ? fakes : SharedViewModelFactory(app: .shared, fallback: fakes)
    }
}

/// Builds each screen's ViewModel from the shared Kotlin code, wrapped in its adapter. Screens that aren't
/// bound to Kotlin yet get their fake from `fallback` (the `Fake` lines below), so the switch from fake to real
/// is one line per screen.
final class SharedViewModelFactory: ViewModelFactory {
    private let app: SharedApp
    private let fallback: FakeViewModelFactory

    init(app: SharedApp, fallback: FakeViewModelFactory) {
        self.app = app
        self.fallback = fallback
    }

    private var kotlin: Shared.IosViewModels { app.viewModels }

    func home() -> any HomeViewModeling { HomeAdapter(kotlin.home()) }
    func search(query: String) -> any SearchViewModeling { SearchAdapter(kotlin.search(query: query)) }
    func artistSongs(artistId: String) -> any SearchViewModeling { SearchAdapter(kotlin.artistSongs(artistId: artistId)) }
    func songSelection(query: String) -> any SearchViewModeling { SearchAdapter(kotlin.songSelection(query: query)) }
    func songVersions(songId: String, type: SharedStubs.TabType?) -> any SongVersionViewModeling {
        SongVersionAdapter(kotlin.songVersions(songId: songId, type: type?.sameCase(in: Shared.TabType.self)))
    }
    func tab(tabId: String) -> any TabViewModeling { TabAdapter(kotlin.tab(tabId: tabId)) }
    func playlistEntry(entryId: Int) -> any TabViewModeling { TabAdapter(kotlin.playlistEntry(entryId: Int32(entryId))) }
    func playlist(playlistId: Int) -> any PlaylistViewModeling { PlaylistAdapter(kotlin.playlist(playlistId: Int32(playlistId))) }
    func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling { SharedPlaylistAdapter(kotlin.sharedPlaylist(shareId: shareId)) }
    func account() -> any AccountViewModeling { AccountAdapter(kotlin.account()) }

    // Fake until bound (INTEGRATION.md, "Status")
    func createTabStart() -> any CreateTabStartViewModeling { fallback.createTabStart() }
    func createSong(songName: String) -> any CreateSongViewModeling { fallback.createSong(songName: songName) }
    func createTab(songId: String, tabId: String?, editTabId: String?, importFile: URL?) -> any CreateTabViewModeling {
        fallback.createTab(songId: songId, tabId: tabId, editTabId: editTabId, importFile: importFile)
    }
    func tuner() -> any TunerViewModeling { fallback.tuner() }
    func tuningPicker(instrument: SharedStubs.TunerInstrument?) -> any TuningPickerViewModeling { fallback.tuningPicker(instrument: instrument) }
    func advancedSettings() -> any AdvancedSettingsViewModeling { fallback.advancedSettings() }
}
