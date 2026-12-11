import Foundation

/// How a tab's content is laid out on large screens (`com.gbros.tabslite.ui.tab.TabPageLayout`; keep the two in
/// step): its default text size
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
}
