import Foundation
import SharedStubs

/// The launch arguments the app reads. They're all for CI: the UI tests and `ios/scripts/screenshots.sh` pass
/// them to start on a screen, with a sheet open, on the fakes.
struct LaunchArguments {
    /// The arguments this process was launched with
    static let current = LaunchArguments(ProcessInfo.processInfo.arguments)

    enum Sheet: String {
        case simplify, tunerSettings, sharePlaylist, shareTab, songPicker, tabGuide, remote, cast, editTab, versions, tags, textAndLayout, keys, keyCalculator, deleteAccount, proNeeded
    }

    private let arguments: [String]

    init(_ arguments: [String]) { self.arguments = arguments }

    /// `-fakes`: run on sample data and fake backends instead of the real ones; does nothing in a release build
    var fakes: Bool { has("-fakes") }

    /// `-noAnimations`: UIKit's animations, like sheets and screens sliding in, end at once; does nothing in a release build
    var noAnimations: Bool { has("-noAnimations") }

    /// `-readyFile <path>`: create this file once the first screen has appeared (the simulator lets apps write the Mac's
    /// files); does nothing in a release build
    var readyFile: String? { value(after: "-readyFile") }

    /// `-restoreScreens`: keep the open screens on the fakes too, and open on them unless `-route` or `-tab` says where to start
    var restoresScreens: Bool { has("-restoreScreens") }

    /// `-pro`: start with a Tabs Lite Pro account instead of a free one
    var pro: Bool { has("-pro") }

    /// `-admin`: the fakes' user is an admin, with admin mode on
    var admin: Bool { has("-admin") }

    /// `-responses`: moderators have answered about some of the fakes' tabs, one of them the user's own
    var responses: Bool { has("-responses") }

    /// `-drafts`: the fakes' user has unfinished tabs
    var drafts: Bool { has("-drafts") }

    /// `-tabChangedSinceDraft`: with `-drafts`, the tab the fakes' drafted fix is for has changed since
    var tabChangedSinceDraft: Bool { has("-tabChangedSinceDraft") }

    /// `-songLoadFails`: the fakes' tab editor can't load its song's details until it tries again
    var songLoadFails: Bool { has("-songLoadFails") }

    /// `-filterFavorites`: Favorites starts with its filter open
    var filtersFavorites: Bool { has("-filterFavorites") }

    /// `-casting`: the fakes are connected to a TV, so a tab opens with the remote's bar under it (with `-pro`)
    var casting: Bool { has("-casting") }

    /// `-pinChords`: the fakes start with the chords pinned
    var pinChords: Bool { has("-pinChords") }

    /// `-hiddenAutoscroll`: the fakes hide the bars and the autoscroll button while autoscrolling (with `-pro`)
    var hiddenAutoscroll: Bool { has("-hiddenAutoscroll") }

    /// `-chordCalibration offered|calibrating`: tabs the fakes open start in follow chords mode with the message
    /// offering to calibrate, or calibrating
    var chordCalibration: FakeChordCalibration? { value(after: "-chordCalibration").flatMap(FakeChordCalibration.init(rawValue:)) }

    /// `-starredTuning <tuning ID>`: the fakes' tuner is on this tuning, which is starred
    var starredTuning: String? { value(after: "-starredTuning") }

    /// `-landscape`: turn the phone on its side; does nothing in a release build
    var landscape: Bool { has("-landscape") }

    /// `-tvTab <tab ID>`: with `-casting`, the TV shows this tab instead of the one open on the phone
    var tvTab: String? { value(after: "-tvTab") }

    /// `-tab settings`: start with the settings open
    var opensSettings: Bool { value(after: "-tab") == "settings" }

    /// `-signedOut`: the fakes start with nobody signed in
    var signedOut: Bool { has("-signedOut") }

    /// `-tab <name>`: start on this tab of the tab bar (an `AppTab`)
    var tab: AppTab? { value(after: "-tab").flatMap(AppTab.init(rawValue:)) }

    /// `-route <url>`: open this link's screen at launch
    var route: URL? { value(after: "-route").flatMap { URL(string: $0) } }

    /// `-laterRoutes "<url> <url>"`: the links that open one after another, each time a UI test asks (`LaterRoutes`)
    var laterRoutes: [URL] { value(after: "-laterRoutes")?.split(separator: " ").compactMap { URL(string: String($0)) } ?? [] }

    /// `-openChord <name>`: open the chord sheet for this chord when a tab opens
    var openChord: String? { value(after: "-openChord") }

    /// `-openChordOriginal <name>`: with `-openChord`, the chord the tab has there, as if the other were simplified
    var openChordOriginal: String? { value(after: "-openChordOriginal") }

    /// `-simplifyLevel <0-4>`: simplify chords this far when a tab opens
    var simplifyLevel: Int? { value(after: "-simplifyLevel").flatMap { Int($0) } }

    /// `-columns 2|3|auto`: the fakes show songs in this many columns, where there's room
    var columns: SongColumns? {
        switch value(after: "-columns") {
        case "2": .two
        case "3": .three
        case "auto": .auto
        default: nil
        }
    }

    /// `-viewMode lyricsOnly|chordMap`: show tabs this way
    var viewMode: TabViewMode? {
        switch value(after: "-viewMode") {
        case "lyricsOnly": .lyricsOnly
        case "chordMap": .chordMap
        default: nil
        }
    }

    /// `-backquoteIsEscape`: a backquote does what Esc does (`HeldKey`)
    var backquoteIsEscape: Bool { has("-backquoteIsEscape") }

    /// `-fitSong`: the fakes fit songs on the page
    var fitsSong: Bool { has("-fitSong") }

    /// `-compact`: the fakes show songs with less space
    var compact: Bool { has("-compact") }

    /// `-fretPad`: put the cursor in the first staff of tablature when the tab editor opens, which opens the fret pad
    var openFretPad: Bool { has("-fretPad") }

    /// `-openSheet <name>`: open this sheet when its screen appears (the tab screen's simplify sheet or, casting,
    /// its remote pulled up, the tuner's settings, a private tab's or playlist's share sheet, a new tab's song picker,
    /// the picker of TVs, a tab's versions, tags, easier keys or key calculator, the question before deleting the account,
    /// or the popup that says an advanced setting needs Pro)
    var sheet: Sheet? { value(after: "-openSheet").flatMap(Sheet.init(rawValue:)) }

    private func has(_ flag: String) -> Bool { arguments.contains(flag) }

    private func value(after flag: String) -> String? {
        guard let index = arguments.firstIndex(of: flag), index + 1 < arguments.count else { return nil }
        return arguments[index + 1]
    }
}
