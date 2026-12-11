import Foundation

/// How a tab's content is laid out on large screens (`com.gbros.tabslite.ui.tab.TabPageLayout`; keep the two in
/// step): its default text size, and where the pinned chords go
public enum TabPageLayout {
    /// The narrowest screen (by its shortest side) that's treated as a tablet, which gets bigger default text
    public static let largeScreenMinWidth: Double = 600

    /// How much bigger the default text is on a tablet: 16 to about 21, readable on a music stand
    public static let largeScreenTextScale: Double = 1.3

    /// The text size a tab starts at (unless the user zoomed it), from the system's default text size and the
    /// length of the screen's shortest side
    public static func defaultFontSize(systemDefault: Double, smallestScreenWidth: Double) -> Double {
        smallestScreenWidth >= largeScreenMinWidth ? systemDefault * largeScreenTextScale : systemDefault
    }

    /// Whether pinned chords go in a rail down the side rather than a strip across the top: in a landscape window
    /// (`width` more than `height`), where a strip would take height from the tab
    public static func chordsInRail(width: Double, height: Double) -> Bool { width > height }

    /// The most chord diagrams across the pinned chord rail can be: two on a tablet, one on a phone
    public static func maxChordRailColumns(smallestScreenWidth: Double) -> Int {
        smallestScreenWidth >= largeScreenMinWidth ? 2 : 1
    }

    /// How many chord diagrams across the pinned chord rail is: one, unless the chords in one column
    /// (`oneColumnHeight`, their heights and the gaps between them) are taller than the rail has room for
    /// (`availableHeight`), when it's `maxColumns`
    public static func chordRailColumns(maxColumns: Int, oneColumnHeight: Double, availableHeight: Double) -> Int {
        oneColumnHeight > availableHeight ? max(maxColumns, 1) : 1
    }
}
