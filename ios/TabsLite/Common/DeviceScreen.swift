import SharedStubs
import UIKit

/// The device's screen, for what's different on an iPad
enum DeviceScreen {
    /// Whether this is an iPad
    static var isTablet: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    /// The length of the screen's shortest side, in points (0 before the app has a window): an iPad's tabs start
    /// with bigger text (`TabPageLayout.defaultFontSize`)
    static var smallestWidth: Double {
        let screen = UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.screen }.first
        guard let bounds = screen?.bounds else { return 0 }
        return Double(min(bounds.width, bounds.height))
    }

    /// Whether the screen is tablet-sized (its shortest side at least 600 points)
    static var isTabletSized: Bool { smallestWidth >= TabPageLayout.largeScreenMinWidth }
}
