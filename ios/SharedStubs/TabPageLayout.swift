import Foundation

/// `ui.tab.TabPageLayout`: how a tab is laid out in landscape and on an iPad (a test checks the rules are Kotlin's)
public enum TabPageLayout {
    /// The shortest side of the space for a tab from which it's treated as a tablet's
    public static let largeScreenMinWidth: Double = 600

    /// Whether the space is landscape, which remembers whether the chords are pinned apart from portrait
    public static func isLandscape(width: Double, height: Double) -> Bool { width > height }

    /// Whether pinned chords go down the side rather than in a row across the top, where they'd take height from
    /// the tab: when the space is landscape
    public static func chordsInRail(width: Double, height: Double) -> Bool { isLandscape(width: width, height: height) }

    /// The most chords across the rail can be until the user chooses its width
    public static func maxChordRailColumns(smallestWidth: Double) -> Int { smallestWidth >= largeScreenMinWidth ? 2 : 1 }

    /// How many chords across the rail is until the user chooses its width: one if they fit in one column
    public static func chordRailColumns(maxColumns: Int, oneColumnHeight: Int, availableHeight: Int) -> Int {
        oneColumnHeight > availableHeight ? max(maxColumns, 1) : 1
    }

    /// The most chords across the user can make the rail: as many as fit, but no more than the tab has
    public static func widestChordRail(availableWidth: Double, chordWidth: Double, gap: Double, chordCount: Int) -> Int {
        max(min(Int((availableWidth + gap) / (chordWidth + gap)), chordCount), 1)
    }

    /// How many chords across the rail becomes when its edge is dragged `distance` outwards (negative makes it
    /// narrower): the nearest whole number of chords, 0 if dragged shut, which unpins them (ANDROID-71)
    public static func draggedChordRailColumns(startColumns: Int, distance: Double, columnWidth: Double, widest: Int) -> Int {
        // halves round up, as Kotlin's roundToInt does
        min(max(Int((Double(startColumns) + distance / columnWidth + 0.5).rounded(.down)), 0), max(widest, 1))
    }
}
