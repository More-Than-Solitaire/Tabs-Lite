// The Apple TV app: Favorites, playlists, Popular, search and a tab screen for the remote, which a phone can cast to. It runs on the shared
// Kotlin code like the iPhone app (`createTvAppContainer`). See ios/INTEGRATION.md.
import Shared
import SharedStubs
import SwiftUI

@main
struct TabsLiteTVApp: App {
    @Environment(\.scenePhase) private var scenePhase
    @State private var router = TVRouter()

    var body: some Scene {
        WindowGroup {
            TVRootView()
                .environment(router)
                .onAppear { if !TVScreens.useFakes { TVSharedApp.shared.listenForCasts(router) } }
        }
        .onChange(of: scenePhase, initial: true) { _, phase in
            if TVScreens.useFakes { return }
            switch phase {
            case .active: TVSharedApp.shared.onForeground()
            case .background: TVSharedApp.shared.onBackground()
            default: break
            }
        }
    }
}

/// The shared Kotlin `AppContainer` for this process, and the server phones cast to
@MainActor
final class TVSharedApp {
    static let shared = TVSharedApp()

    let server = BonjourLineServer()
    let container: Shared.AppContainer
    let viewModels: Shared.IosViewModels
    /// The TV's end of casting; made at launch, as commands that arrive before it listens are lost
    let receiver: Shared.CastReceiver
    /// Kept, as Kotlin calls it for as long as the app runs
    private var castListener: CastListener?

    /// Text read from a sofa: twice the iPhone app's
    static let defaultFontSize: Float = 32

    private init() {
        _ = FirebaseSetup.isConfigured
        let sentry = SentrySetup.isEnabled
        let firestore = FirebaseFirestoreBridge()
        let functions = FirebaseFunctionsBridge()
        let auth = BridgedAccountAuth(bridge: FirebaseAuthBridge())
        #if FREE
        let edition = Shared.Edition.free
        let purchases: (any Shared.ProPurchases)? = nil
        #else
        let edition = Shared.Edition.full
        let purchases: (any Shared.ProPurchases)? = BridgedProPurchases(bridge: StoreKitService())
        #endif
        container = TvAppContainerKt.createTvAppContainer(
            edition: edition,
            server: server,
            backend: BridgedTabsBackend(firestore: firestore, functions: functions, signedInUid: { auth.currentUser.value?.uid }),
            auth: auth,
            entitlements: BridgedEntitlementSource(firestore: firestore),
            accountFunctions: BridgedAccountFunctions(functions: functions),
            purchases: purchases,
            remotePlaylists: BridgedRemotePlaylistStore(firestore: firestore),
            remoteTags: BridgedRemoteItemStore(firestore: firestore, items: RemoteTags.shared),
            feedback: SentryFeedbackSender(),
            errorReporter: sentry ? SentryErrorReporter() : nil,
            metrics: sentry ? SentryMetricsSink() : nil
        )
        viewModels = IosViewModels(app: container, defaultFontSize: Self.defaultFontSize)
        receiver = container.castReceiver
        // the default rows and the Popular tabs
        container.startBackgroundWork()
    }

    /// Opens the tabs phones ask for with `router`
    func listenForCasts(_ router: TVRouter) {
        guard castListener == nil else { return }
        let listener = CastListener(router: router)
        castListener = listener
        TvTabRemoteKt.listenForCasts(receiver: receiver, listener: listener)
    }

    /// tvOS stops the server's sockets while the app is in the background, so it starts again each time
    func onForeground() {
        container.onAppForeground()
        server.resume()
    }

    func onBackground() {
        server.suspend()
        container.onAppBackground()
    }
}

/// Shows what a phone casts; Kotlin calls it on the main thread
private final class CastListener: NSObject, Shared.TvCastListener {
    private let router: TVRouter

    init(router: TVRouter) { self.router = router }

    func onOpenTab(tabId: String) {
        MainActor.assumeIsolated { router.showCast(tabId: tabId) }
    }

    func onStop() {
        MainActor.assumeIsolated { router.goHome() }
    }
}

/// The screens' ViewModels: the shared Kotlin ones, or in debug builds with `-fakes` on the command line those over sample data
/// (`SharedStubs`), for UI tests and screenshots
@MainActor
enum TVScreens {
    static var useFakes: Bool {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains("-fakes")
        #else
        false
        #endif
    }
    /// Made, and the sample data with it, only when a screen of the fakes is
    private static let fakes: any ViewModelFactory = {
        #if DEBUG
        let arguments = ProcessInfo.processInfo.arguments
        // `-free` shows the edition without Pro
        #if FREE
        FakeStore.shared.proAvailable = false
        #else
        FakeStore.shared.proAvailable = !arguments.contains("-free")
        #endif
        FakeStore.shared.isPlus = arguments.contains("-pro")
        if arguments.contains("-signedOut") { FakeStore.shared.isSignedIn = false }
        FakeStore.shared.tabs[wideTab.tabId] = wideTab
        return SampleViewModelFactory.shared
        #else
        preconditionFailure("The fakes are only in debug builds")
        #endif
    }()
    /// A staff 240 characters wide, which only fits the screen if it's shrunk
    private static let wideTab = SharedStubs.Tab(
        tabId: "tv-wide-staff", songId: "tv-wide-staff", songName: "Wide staff", artistName: "Tabs Lite", type: "Tabs",
        content: "[tab]" + ["e", "B", "G", "D", "A", "E"].map { "\($0)|" + String(repeating: "--3---0-", count: 29) + "----|end" }.joined(separator: "\n") + "[/tab]"
    )
    private static var kotlin: Shared.IosViewModels { TVSharedApp.shared.viewModels }

    static func home() -> any HomeViewModeling { useFakes ? fakes.home() : HomeAdapter(kotlin.home(recentlyPlayedName: L.s("saved_search_recently_played"))) }

    static func search(_ query: String) -> any SearchViewModeling {
        let definition = SearchDefinition(query: query)
        return useFakes ? fakes.search(definition: definition) : SearchAdapter(kotlin.search(definition: definition.kotlin))
    }

    static func artistSongs(_ artistId: String, name: String) -> any SearchViewModeling {
        useFakes ? fakes.artistSongs(artistId: artistId, artistName: name) : SearchAdapter(kotlin.artistSongs(artistId: artistId, artistName: name))
    }

    static func settings() -> any AdvancedSettingsViewModeling {
        useFakes ? fakes.advancedSettings() : AdvancedSettingsAdapter(kotlin.advancedSettings())
    }

    static func account() -> TVAccountModel {
        if useFakes { return TVAccountModel(account: fakes.account()) }
        let account = kotlin.account()
        return TVAccountModel(account: AccountAdapter(account), kotlin: account)
    }

    static func songVersions(_ songId: String) -> any SongVersionViewModeling {
        useFakes ? fakes.songVersions(songId: songId, type: nil) : SongVersionAdapter(kotlin.songVersions(songId: songId, type: nil))
    }

    static func playlist(_ playlistId: Int) -> any PlaylistViewModeling {
        useFakes ? fakes.playlist(playlistId: playlistId) : PlaylistAdapter(kotlin.playlist(playlistId: Int32(playlistId)))
    }

    /// The tab screen of a `.tab` or `.playlistEntry` route
    static func tab(_ route: TVRoute) -> TVTabModel {
        let tabId: String?
        let entryId: Int?
        var fromPhone = false
        switch route {
        case .tab(let id, let isCast): (tabId, entryId, fromPhone) = (id, nil, isCast)
        case .playlistEntry(let id): (tabId, entryId) = (nil, id)
        case .song, .artist, .playlist, .account: preconditionFailure("\(route) isn't a tab")
        }
        if useFakes {
            return TVTabModel(viewModel: entryId.map { fakes.playlistEntry(entryId: $0) } ?? fakes.tab(tabId: tabId ?? "", openedWithInvite: false, openedFromLink: false))
        }
        let tab = if let entryId {
            kotlin.playlistEntry(entryId: Int32(entryId))
        } else if fromPhone {
            kotlin.castTab(tabId: tabId ?? "")
        } else {
            kotlin.tab(tabId: tabId ?? "", openedWithInvite: false, openedFromLink: false)
        }
        return TVTabModel(viewModel: TabAdapter(tab)) { scroller in
            Shared.TvTabRemote(receiver: TVSharedApp.shared.receiver, tabId: tabId, viewModel: tab, scroller: scroller)
        }
    }
}

/// Names a file for the shared adapters, as in the iPhone app; an Apple TV has no files to pick
enum PickedFiles {
    static func document(_ url: URL) -> String { url.absoluteString }
}
