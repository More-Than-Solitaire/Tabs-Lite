import SharedStubs
import SwiftUI

@main
struct TabsLiteApp: App {
    /// The ViewModels' source: fakes over sample data until `:shared` exists (see INTEGRATION.md)
    @State private var factory: any ViewModelFactory = FakeViewModelFactory(services: FakeViewModelFactory.fakeServices(pdf: UIKitTabPdfRenderer()))
    @State private var router = Router(launchArguments: ProcessInfo.processInfo.arguments)

    init() {
        // the fakes start with a free account; screenshots of the Pro states launch with `-pro`
        if ScreenshotOptions.pro { FakeStore.shared.isPlus = true }
    }

    var body: some Scene {
        WindowGroup {
            RootView(factory: factory)
                .environment(router)
                .onOpenURL { url in router.open(url) }
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    if let url = activity.webpageURL { router.open(url) }
                }
        }
    }
}
