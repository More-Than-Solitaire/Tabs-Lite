import Foundation
import SharedStubs

/// Launch arguments for CI screenshots of the Tabs Lite Pro gates, besides the ones `Router` and
/// `LaunchOptions` read (`ios/scripts/screenshots.sh`)
enum ScreenshotOptions {
    enum Sheet: String {
        case simplify, tunerSettings, sharePlaylist, shareTab, songPicker
    }

    private static var arguments: [String] { ProcessInfo.processInfo.arguments }

    /// `-pro`: start with a Tabs Lite Pro account instead of a free one
    static var pro: Bool { arguments.contains("-pro") }

    /// `-tabColumns <auto|one|two>`: the Columns on tablets setting the fakes start with
    static var tabColumns: TabColumns? {
        guard let i = arguments.firstIndex(of: "-tabColumns"), i + 1 < arguments.count else { return nil }
        return TabColumns(rawValue: arguments[i + 1])
    }

    /// `-pinChords`: start with the tab's chords pinned
    static var pinChords: Bool { arguments.contains("-pinChords") }

    /// `-fontSize <points>`: the text size the fakes' tabs start at on a phone (zoomed in, a sample tab fills
    /// more than a page)
    static var fontSize: Double? {
        guard let i = arguments.firstIndex(of: "-fontSize"), i + 1 < arguments.count else { return nil }
        return Double(arguments[i + 1])
    }

    /// `-openSheet <name>`: open this sheet when its screen appears (the tab screen's simplify sheet, the
    /// tuner's settings, a private tab's or playlist's share sheet, a new tab's song picker)
    static var sheet: Sheet? {
        guard let i = arguments.firstIndex(of: "-openSheet"), i + 1 < arguments.count else { return nil }
        return Sheet(rawValue: arguments[i + 1])
    }
}
