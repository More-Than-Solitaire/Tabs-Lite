// Rules of the shared Kotlin code that the screens and the router ask for directly, rather than through a UI state.
// Each only converts between Swift and Kotlin types, so the screens don't import `Shared`.
import Foundation
import Shared
import SharedStubs

/// What the views tell the usage metrics about Tabs Lite Pro (`ProReports.kt`)
enum ProReports {
    /// Something says it needs Pro, in the message with this key; `inTuner` if it's one of the tuner's
    static func promptShown(_ message: String, inTuner: Bool = false) { Shared.ProReports.shared.promptShown(message: message, inTuner: inTuner) }

    /// A page turner turned the page or started autoscroll, or the keyboard moved to another song in the playlist
    static func pageTurnerUsed() { Shared.ProReports.shared.pageTurnerUsed() }
}

/// Links to tabs on tabslite.com
enum TabLink {
    /// The link to the tab with this ID
    static func link(tabId: String) -> String { Shared.TabLink.shared.link(tabId: tabId) }

    /// The ID to load for one from a link, since old links have Ultimate Guitar's bare numbers
    static func normalizeTabId(_ tabId: String) -> String { Shared.TabLink.shared.normalizeTabId(tabId: tabId) }
}

extension SharedStubs.SharingRules {
    /// The `invite` secret in a tab or playlist link's query, or nil if it has none that looks right
    static func inviteSecret(in url: URL) -> String? {
        URLComponents(url: url, resolvingAgainstBaseURL: false)?
            .queryItems?
            .first { $0.name == "invite" }?
            .value
            .flatMap { Shared.SharingRules.shared.isSecret(text: $0) ? $0 : nil }
    }
}

extension SharedStubs.DraftSummary {
    /// What to open the tab editor for to carry on from the draft, along with `editor` itself (`EditorSubject`)
    var opensFor: (songId: String?, startingTabId: String?, editTabId: String?, editOwn: Bool) {
        let subject = kotlin.opensFor
        return (subject.songId, subject.startingTabId, subject.editTabId, subject.editOwn)
    }
}

extension SharedStubs.ChordQuality {
    /// The Kotlin quality this mirrors
    private var kotlin: Shared.ChordQuality { sameCase(in: Shared.ChordQuality.self) }

    /// What follows the root in the chord's name, such as `m7`; empty for a major chord
    var suffix: String { kotlin.suffix }

    /// How often this kind of chord shows up in songs
    var commonness: SharedStubs.ChordCommonness { kotlin.commonness.sameCase(in: SharedStubs.ChordCommonness.self) }
}

extension SharedStubs.ChordNotation {
    /// A chord's English name (like Bbm7/D, or a note like F#) in this notation; anything that isn't a chord, like N.C., is left as it is
    func display(_ chord: String) -> String {
        // laying out a tab asks this for every chord, and most tabs are in English, so don't convert those to Kotlin and back
        self == .english ? chord : sameCase(in: Shared.ChordNotation.self).display(chord: chord)
    }
}

extension SharedStubs.Note {
    /// The note's name without its octave as `notation` writes it, e.g. "A" (or "La")
    static func name(midi: Int, useFlats: Bool, notation: SharedStubs.ChordNotation) -> String {
        notation.display(name(midi: midi, useFlats: useFlats))
    }

    /// The note's name with its octave as `notation` writes it, e.g. "E2" (or "Mi2")
    static func nameWithOctave(midi: Int, useFlats: Bool, notation: SharedStubs.ChordNotation) -> String {
        "\(name(midi: midi, useFlats: useFlats, notation: notation))\(octave(midi: midi))"
    }
}

/// The chords the chord picker suggests
enum CommonChords {
    /// Those that start with what was `typed`, the tab's `usedChords` first
    static func suggestions(typed: String, usedChords: [String]) -> [String] {
        Shared.CommonChords.shared.suggestions(typed: typed, usedChords: usedChords)
    }
}

/// What a tag's chip is drawn with, as 0xRRGGBB, readable on a light or dark screen
struct TagChipColors {
    /// What the chip is filled with
    let background: Int
    /// Its text and icons
    let text: Int

    /// The chip of a tag with the color `hex` (`SongTag.color`), on a dark screen or a light one
    init(hex: String, dark: Bool) {
        let colors = Shared.TagChipColors.companion.of(hex: hex, dark: dark)
        background = Int(colors.background)
        text = Int(colors.text)
    }
}

extension SharedStubs.SearchTextButton {
    /// What a tap leaves of `text`, with `selection` (in UTF-16 units; empty for a cursor) selected, and where the cursor goes
    func type(in text: String, selection: Range<Int>) -> (text: String, cursor: Int) {
        let typed = sameCase(in: Shared.SearchTextButton.self)
            .type(text: text, selectionStart: Int32(selection.lowerBound), selectionEnd: Int32(selection.upperBound))
        return (typed.text, Int(typed.cursor))
    }
}

/// How a tab is laid out in landscape and on an iPad, in points
enum TabPageLayout {
    private static let kotlin = Shared.TabPageLayout.shared

    /// Whether the space is landscape, which remembers whether the chords are pinned apart from portrait
    static func isLandscape(_ space: CGSize) -> Bool { kotlin.isLandscape(widthDp: Float(space.width), heightDp: Float(space.height)) }

    /// Whether pinned chords go down the side rather than in a row across the top
    static func chordsInRail(_ space: CGSize) -> Bool { kotlin.chordsInRail(widthDp: Float(space.width), heightDp: Float(space.height)) }

    /// How many chords across the rail is until the user chooses its width, in a `space` of this size
    static func chordRailColumns(space: CGSize, oneColumnHeight: CGFloat, availableHeight: CGFloat) -> Int {
        let most = kotlin.maxChordRailColumns(smallestScreenWidthDp: Float(min(space.width, space.height)))
        return Int(kotlin.chordRailColumns(maxColumns: most, oneColumnHeight: Int32(oneColumnHeight), availableHeight: Int32(availableHeight)))
    }

    /// The most chords across the user can make the rail, at least 1
    static func widestChordRail(availableWidth: CGFloat, chordWidth: CGFloat, gap: CGFloat, chordCount: Int) -> Int {
        Int(kotlin.widestChordRail(availableWidth: Float(availableWidth), chordWidth: Float(chordWidth), gap: Float(gap), chordCount: Int32(chordCount)))
    }

    /// How many chords across the rail becomes when its edge is dragged `distance` outwards (negative makes it narrower);
    /// 0 is dragged shut, which unpins them
    static func draggedChordRailColumns(startColumns: Int, distance: CGFloat, columnWidth: CGFloat, widest: Int) -> Int {
        Int(kotlin.draggedChordRailColumns(startColumns: Int32(startColumns), distance: Float(distance), columnWidth: Float(columnWidth), widest: Int32(widest)))
    }

    /// The most rows the user can make the chords pinned in portrait, at least 1
    static func tallestPinnedChords(availableHeight: CGFloat, rowHeight: CGFloat, gap: CGFloat, chordCount: Int) -> Int {
        Int(kotlin.tallestPinnedChords(availableHeight: Float(availableHeight), rowHeight: Float(rowHeight), gap: Float(gap), chordCount: Int32(chordCount)))
    }

    /// How many chords go across each of `rows` rows, at least 1; only the last row can have fewer
    static func pinnedChordsPerRow(rows: Int, chordCount: Int) -> Int {
        Int(kotlin.pinnedChordsPerRow(rows: Int32(rows), chordCount: Int32(chordCount)))
    }

    /// How many rows the pinned chords become when their edge is dragged `distance` down (negative makes them shorter);
    /// 0 is dragged shut, which unpins them. `rowHeight` includes the gap.
    static func draggedPinnedChordRows(startRows: Int, distance: CGFloat, rowHeight: CGFloat, tallest: Int) -> Int {
        Int(kotlin.draggedPinnedChordRows(startRows: Int32(startRows), distance: Float(distance), rowHeight: Float(rowHeight), tallest: Int32(tallest)))
    }
}
