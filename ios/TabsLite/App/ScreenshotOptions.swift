import Foundation
import UIKit

/// Launch arguments for CI screenshots of the Tabs Lite Pro gates, besides the ones `Router` and
/// `LaunchOptions` read (`ios/scripts/screenshots.sh`)
enum ScreenshotOptions {
    enum Sheet: String {
        case simplify, tunerSettings, sharePlaylist, shareTab, songPicker
    }

    private static var arguments: [String] { ProcessInfo.processInfo.arguments }

    /// `-pro`: start with a Tabs Lite Pro account instead of a free one
    static var pro: Bool { arguments.contains("-pro") }

    /// `-pinChords`: start with the tab's chords pinned
    static var pinChords: Bool { arguments.contains("-pinChords") }

    /// `-landscape`: turn the window to landscape when it opens (the simulator can't be turned from the command
    /// line)
    static var landscape: Bool { arguments.contains("-landscape") }

    /// Ask for the window to be turned to landscape, for `-landscape`
    static func turnToLandscape() {
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        scene?.requestGeometryUpdate(.iOS(interfaceOrientations: .landscapeRight)) { _ in }
    }

    /// `-openSheet <name>`: open this sheet when its screen appears (the tab screen's simplify sheet, the
    /// tuner's settings, a private tab's or playlist's share sheet, a new tab's song picker)
    static var sheet: Sheet? {
        guard let i = arguments.firstIndex(of: "-openSheet"), i + 1 < arguments.count else { return nil }
        return Sheet(rawValue: arguments[i + 1])
    }
}
