// The app on the shared Kotlin code: the `AppContainer` with the iOS platform services, and the factory that
// wraps its ViewModels in adapters.
import Foundation
import Shared
import SharedStubs

/// The shared Kotlin `AppContainer` for this process, made at launch with the iOS implementations of the
/// platform interfaces (`createIosAppContainer`). The `TabsLiteFree` target has no StoreKit, Google Cast or
/// WebRTC. INTEGRATION.md, section 4, says how each is implemented.
final class SharedApp {
    static let shared = SharedApp()

    let container: Shared.AppContainer
    let viewModels: Shared.IosViewModels

    private init() {
        _ = FirebaseSetup.isConfigured
        let sentry = SentrySetup.isEnabled
        let firestore = FirebaseFirestoreBridge()
        let functions = FirebaseFunctionsBridge()
        let auth = BridgedAccountAuth(bridge: FirebaseAuthBridge())
        #if FREE
        // no Pro, so nothing to buy or cast with
        let edition = Shared.Edition.free
        let purchases: (any Shared.ProPurchases)? = nil
        let castTransport: (any Shared.CastTransport)? = nil
        #else
        GoogleCastSetup.start()
        let edition = Shared.Edition.full
        let purchases: (any Shared.ProPurchases)? = BridgedProPurchases(bridge: StoreKitService())
        let castTransport: (any Shared.CastTransport)? = IosCastTransportKt.createIosCastTransport(
            googleCast: GoogleCastBridge(),
            firestore: firestore,
            signedInUid: { auth.currentUser.value?.uid }
        )
        #endif
        let backend = BridgedTabsBackend(firestore: firestore, functions: functions, signedInUid: { auth.currentUser.value?.uid })
        container = IosAppContainerKt.createIosAppContainer(
            edition: edition,
            backend: backend,
            auth: auth,
            googleSignIn: BridgedGoogleSignIn(bridge: GoogleSignInService.shared),
            passkeys: BridgedPasskeys(bridge: PasskeyService()),
            entitlements: BridgedEntitlementSource(firestore: firestore),
            sponsorships: BridgedSponsorshipSource(firestore: firestore),
            accountFunctions: BridgedAccountFunctions(functions: functions),
            purchases: purchases,
            remotePlaylists: BridgedRemotePlaylistStore(firestore: firestore),
            remoteTags: BridgedRemoteItemStore(firestore: firestore, items: RemoteTags.shared),
            remoteSavedSearches: BridgedRemoteItemStore(firestore: firestore, items: RemoteSavedSearches.shared),
            documents: PickedDocumentFiles(),
            folders: PickedDocumentFolders(),
            tabPdfWriter: IosTabPdfWriter(),
            feedback: SentryFeedbackSender(),
            newAudioInput: { BridgedAudioInput(bridge: MicrophoneService()) },
            newAudioOutput: { SpeakerOutput() },
            errorReporter: sentry ? SentryErrorReporter() : nil,
            metrics: sentry ? SentryMetricsSink() : nil,
            castTransport: castTransport
        )
        viewModels = IosViewModels(app: container)
        // the account, playlists, default rows and Popular tabs (HomeActivity does this once storage is free)
        container.startBackgroundWork()
    }

    /// The app came to the foreground: retry downloads that failed in the background
    func onForeground() { container.onAppForeground() }

    /// The app went to the background: send the tab views not counted yet, before iOS may stop it
    func onBackground() { container.onAppBackground() }
}

/// Which ViewModels the app uses: the shared Kotlin ones, or in debug builds the fakes over sample data (`SharedStubs`,
/// and `SampleViewModelFactory`) for SwiftUI previews, UI tests (`-fakes`) and unit tests
enum ViewModelSource {
    /// `-fakes` on the command line, or running unit tests (whose host app shouldn't touch the network)
    static var useFakes: Bool {
        #if DEBUG
        LaunchArguments.current.fakes || ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil
        #else
        false
        #endif
    }

    static func makeFactory() -> any ViewModelFactory {
        #if DEBUG
        if useFakes {
            return SampleViewModelFactory.shared
        }
        #endif
        return SharedViewModelFactory(app: .shared)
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

    func home() -> any HomeViewModeling { HomeAdapter(kotlin.home(recentlyPlayedName: L.savedSearchName(nil))) }
    func search(definition: SharedStubs.SearchDefinition) -> any SearchViewModeling { SearchAdapter(kotlin.search(definition: definition.kotlin)) }
    func savedSearch(id: Int) -> any SearchViewModeling { SearchAdapter(kotlin.savedSearch(id: Int32(id))) }
    func artistSongs(artistId: String, artistName: String) -> any SearchViewModeling { SearchAdapter(kotlin.artistSongs(artistId: artistId, artistName: artistName)) }

    func songVersions(songId: String, type: SharedStubs.TabType?) -> any SongVersionViewModeling {
        SongVersionAdapter(kotlin.songVersions(songId: songId, type: type?.sameCase(in: Shared.TabType.self)))
    }
    func tab(tabId: String, openedWithInvite: Bool, openedFromLink: Bool) -> any TabViewModeling {
        TabAdapter(kotlin.tab(tabId: tabId, openedWithInvite: openedWithInvite, openedFromLink: openedFromLink))
    }
    func playlistEntry(entryId: Int) -> any TabViewModeling {
        TabAdapter(TabPlace.isHandedOver(to: entryId) ? kotlin.addedPlaylistEntry(entryId: Int32(entryId)) : kotlin.playlistEntry(entryId: Int32(entryId)))
    }
    func playlist(playlistId: Int) -> any PlaylistViewModeling { PlaylistAdapter(kotlin.playlist(playlistId: Int32(playlistId))) }
    func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling { SharedPlaylistAdapter(kotlin.sharedPlaylist(shareId: shareId)) }
    func createTab(songId: String?, tabId: String?, editTabId: String?, editOwn: Bool, importFile: URL?, songQuery: String?, draft: String?) -> any CreateTabViewModeling {
        CreateTabAdapter(kotlin.createTab(songId: songId, tabId: tabId, editTabId: editTabId, importFile: importFile.map { PickedFiles.document($0) }, editOwn: editOwn, songQuery: songQuery, draft: draft))
    }
    func tuner() -> any TunerViewModeling { TunerAdapter(kotlin.tuner()) }
    func tuningPicker(instrument: SharedStubs.TunerInstrument?) -> any TuningPickerViewModeling {
        TuningPickerAdapter(kotlin.tuningPicker(instrument: instrument?.sameCase(in: Shared.TunerInstrument.self)))
    }
    func advancedSettings() -> any AdvancedSettingsViewModeling { AdvancedSettingsAdapter(kotlin.advancedSettings()) }
    func reviewResponses() -> any ReviewResponsesViewModeling { ReviewResponsesAdapter(kotlin.reviewResponses()) }
    func drafts() -> any DraftsViewModeling { DraftsAdapter(kotlin.drafts()) }
    func manageTags() -> any ManageTagsViewModeling { ManageTagsAdapter(kotlin.manageTags()) }
    func account() -> any AccountViewModeling { AccountAdapter(kotlin.account()) }
    func signInPrompt() -> any SignInPromptViewModeling { SignInPromptAdapter(kotlin.signInPrompt()) }
    func tvApproval(linkCode: String?) -> any TvApprovalViewModeling { TvApprovalAdapter(kotlin.tvApproval(linkCode: linkCode)) }
    func join(target: SharedStubs.SharingRules.Target, id: String, secret: String) -> any JoinViewModeling {
        switch target {
        case .tab: JoinAdapter(kotlin.joinTab(id: id, secret: secret), target: target)
        case .playlist: JoinAdapter(kotlin.joinPlaylist(id: id, secret: secret), target: target)
        }
    }
    func tabSharing(tabId: String) -> any TabSharingViewModeling { TabSharingAdapter(kotlin.tabSharing(tabId: tabId)) }
    func sponsorNotice() -> any SponsorNoticeViewModeling { SponsorNoticeAdapter(kotlin.sponsorNotice()) }
    func castBar() -> any CastBarViewModeling { CastBarAdapter(kotlin.castBar()) }
    func castPicker() -> any CastPickerViewModeling { CastPickerAdapter(kotlin.castPicker()) }
}
