import SharedStubs
import SwiftUI

@main
struct TabsLiteApp: App {
    /// The ViewModels' source: the shared Kotlin code, or fakes over sample data with `-fakes` (see
    /// `ViewModelSource`)
    @State private var factory: any ViewModelFactory = ViewModelSource.makeFactory()
    @State private var router = Router(launchArguments: ProcessInfo.processInfo.arguments)
    @Environment(\.scenePhase) private var scenePhase

    init() {
        // the fakes start with a free account; screenshots of the Pro states launch with `-pro`
        if ScreenshotOptions.pro { FakeStore.shared.isPlus = true }
        // screenshots of a tab with its chords pinned
        if ScreenshotOptions.pinChords { FakeStore.shared.settings.pinChords = true }
        #if FOSS
        // the edition without accounts, on the fakes too
        FakeStore.shared.accountsAvailable = false
        #endif
    }

    var body: some Scene {
        WindowGroup {
            RootView(factory: factory)
                .environment(router)
                .onOpenURL { url in
                    if !SignInLinks.handle(url, router: router) { router.open(url) }
                }
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    if let url = activity.webpageURL, !SignInLinks.handle(url, router: router) { router.open(url) }
                }
        }
        .commands { AppCommands(router: router) }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active, !ViewModelSource.useFakes { SharedApp.shared.onForeground() }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active, !ViewModelSource.useFakes { SharedApp.shared.onForeground() }
        }
    }
}
