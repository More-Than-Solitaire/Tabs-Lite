import SharedStubs
import SwiftUI

@main
struct TabsLiteApp: App {
    /// The ViewModels' source: the shared Kotlin code, or fakes over sample data with `-fakes` (see
    /// `ViewModelSource`). One for the app; each window has its own `Router` (`WindowRoot`).
    @State private var factory: any ViewModelFactory = ViewModelSource.makeFactory()
    @Environment(\.scenePhase) private var scenePhase

    init() {
        #if DEBUG
        if ViewModelSource.useFakes { Self.setUpFakes() }
        if LaunchArguments.current.noAnimations { UIView.setAnimationsEnabled(false) }
        LaterRoutes.listen()
        #endif
        KeyWindow.startTracking()
    }

    /// Makes the current page's dot readable on a light sheet, where it's white by default. SwiftUI has no setting for it.
    /// Not in `init`: before UIKit has started, this makes the whole app's accent color the system's blue.
    private static func colorPageDots() {
        UIPageControl.appearance().currentPageIndicatorTintColor = UIColor(named: "AccentColor")
        UIPageControl.appearance().pageIndicatorTintColor = .tertiaryLabel
    }

    #if DEBUG
    /// Fills the fakes' store with what the launch arguments ask for
    private static func setUpFakes() {
        // the fakes start with a free account; screenshots of the Pro states launch with `-pro`
        if LaunchArguments.current.pro { FakeStore.shared.isPlus = true }
        if LaunchArguments.current.admin {
            FakeStore.shared.hasAdminRole = true
            FakeStore.shared.settings.adminMode = true
        }
        if LaunchArguments.current.responses { FakeStore.shared.answerSubmissions() }
        if LaunchArguments.current.drafts { FakeStore.shared.addDrafts() }
        FakeStore.shared.tabsChangedSinceDrafts = LaunchArguments.current.tabChangedSinceDraft
        FakeStore.shared.songLoadFails = LaunchArguments.current.songLoadFails
        if LaunchArguments.current.signedOut { FakeStore.shared.isSignedIn = false }
        if LaunchArguments.current.casting {
            FakeStore.shared.isCasting = true
            FakeStore.shared.tvTabId = LaunchArguments.current.tvTab
        }
        if LaunchArguments.current.pinChords { FakeStore.shared.settings.pinChords = true }
        FakeStore.shared.settings.starredTuningId = LaunchArguments.current.starredTuning
        if let columns = LaunchArguments.current.columns { FakeStore.shared.settings.songColumns = columns }
        if LaunchArguments.current.fitsSong { FakeStore.shared.settings.fitSongOnPage = true }
        if LaunchArguments.current.compact { FakeStore.shared.settings.compactSpacing = true }
        if LaunchArguments.current.hiddenAutoscroll {
            FakeStore.shared.settings.immersiveMode = .always
            FakeStore.shared.settings.autoscrollButtonOpacity = 0
        }
        if let calibration = LaunchArguments.current.chordCalibration {
            FakeStore.shared.chordCalibration = calibration
            FakeStore.shared.settings.autoscrollMode = .followChords
        }
        #if FREE
        // the edition without Pro, on the fakes too
        FakeStore.shared.proAvailable = false
        #endif
    }
    #endif

    var body: some Scene {
        // a window's value is the link it was opened with ("Open in New Window"), nil for the others
        WindowGroup(for: URL.self) { $link in
            WindowRoot(factory: factory, link: link)
                .onAppear { Self.colorPageDots() }
        }
        .commands { AppCommands() }
        .onChange(of: scenePhase) { _, phase in
            guard !ViewModelSource.useFakes else { return }
            if phase == .active { SharedApp.shared.onForeground() }
            if phase == .background { SharedApp.shared.onBackground() }
        }
    }
}

#if DEBUG
/// The links of `-laterRoutes`, which a UI test opens without launching the app again, which takes CI 10 seconds
enum LaterRoutes {
    /// Posted in the app when a test asks for the next link, and by the test as a Darwin notification, which reaches other apps
    static let asked = Notification.Name("com.gbros.tabslite.openNextRoute")
    /// The links that haven't been opened yet
    @MainActor private static var left = LaunchArguments.current.laterRoutes

    /// Posts `asked` here whenever a test does; only with `-laterRoutes`
    static func listen() {
        guard !LaunchArguments.current.laterRoutes.isEmpty else { return }
        CFNotificationCenterAddObserver(CFNotificationCenterGetDarwinNotifyCenter(), nil, { _, _, _, _, _ in
            DispatchQueue.main.async { NotificationCenter.default.post(name: LaterRoutes.asked, object: nil) }
        }, asked.rawValue as CFString, nil, .deliverImmediately)
    }

    /// The next link, which isn't returned again, or nil after the last
    @MainActor static func next() -> URL? { left.isEmpty ? nil : left.removeFirst() }
}
#endif

/// One window: its own selected tab and navigation stacks, and the links it's sent
struct WindowRoot: View {
    let factory: any ViewModelFactory
    @State private var router: Router
    /// The window's `SavedScreens`, which iOS keeps until the user closes the window or the app
    @SceneStorage("screens") private var savedScreens: Data?
    /// Whether the saved screens were opened, so they don't replace the ones opened since
    @State private var restored = false

    init(factory: any ViewModelFactory, link: URL?) {
        self.factory = factory
        _router = State(initialValue: Router.forNewWindow(opening: link))
    }

    /// Whether the window's screens are kept. The fakes' aren't, so each UI test starts on the first screen.
    private var keepsScreens: Bool { !ViewModelSource.useFakes || LaunchArguments.current.restoresScreens }

    /// Opens the screens the window had when iOS ended the app, the first time it's called. A link that launched the app opens over them.
    private func restoreOnce() {
        guard !restored else { return }
        restored = true
        guard keepsScreens, LaunchArguments.current.route == nil, LaunchArguments.current.tab == nil,
              let saved = SavedScreens.decode(savedScreens) else { return }
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) { router.restore(saved) }
    }

    /// Opens a link from outside the app
    private func open(_ url: URL) {
        // iOS doesn't say whether the window appears before or after it's sent the link
        restoreOnce()
        if !SignInLinks.handle(url, router: router) { router.open(url) }
    }

    var body: some View {
        RootView(factory: factory)
            .modifier(SignInNoticeModifier(inSettings: false))
            .environment(router)
            .onAppear(perform: restoreOnce)
            .onChange(of: router.savedScreens) { _, screens in
                if restored && keepsScreens { savedScreens = screens.encoded }
            }
            .onOpenURL(perform: open)
            #if DEBUG
            .onReceive(NotificationCenter.default.publisher(for: LaterRoutes.asked)) { _ in
                guard let url = LaterRoutes.next() else { return }
                router.closeEverything()
                router.open(url)
            }
            #endif
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                if let url = activity.webpageURL { open(url) }
            }
            // the menu commands (keyboard shortcuts) act on the window in front
            .focusedSceneValue(\.windowRouter, router)
            // links go to a window that's already open (the one in front) rather than opening a new one
            .handlesExternalEvents(preferring: ["*"], allowing: ["*"])
    }
}
