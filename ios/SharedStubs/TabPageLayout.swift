import Foundation

/// How a tab's content is laid out on large screens (`com.gbros.tabslite.ui.tab.TabPageLayout`; keep the two in
/// step): its default text size, and the pages of columns it's split into when it's shown in more than one
/// column.
///
/// In columns, a tab reads like a printed songbook: the first column top to bottom, then the next, and each page
/// is as tall as the screen, so scrolling (or a page turner) by a page shows the next set of columns. Blocks are
/// never split between columns.
public enum TabPageLayout {
    /// The narrowest screen (by its shortest side) that's treated as a tablet, which gets bigger default text
    public static let largeScreenMinWidth: Double = 600

    /// How much bigger the default text is on a tablet: 16 to about 21, readable on a music stand
    public static let largeScreenTextScale: Double = 1.3

    /// The longest a block can be and still be a heading (like "[Chorus]" or "Verse 2:"), which is kept in the
    /// same column as the block after it
    private static let maxHeadingLength = 40

    /// The text size a tab starts at (unless the user zoomed it), from the system's default text size and the
    /// length of the screen's shortest side
    public static func defaultFontSize(systemDefault: Double, smallestScreenWidth: Double) -> Double {
        smallestScreenWidth >= largeScreenMinWidth ? systemDefault * largeScreenTextScale : systemDefault
    }

    /// Whether `block` is a heading, kept with the block after it rather than left alone at the bottom of a column
    public static func isHeading(_ block: TabContentBlock) -> Bool {
        if block.tab || block.monospace { return false }
        let text = block.text.trimmingCharacters(in: .whitespacesAndNewlines)
        return !text.isEmpty && text.count <= maxHeadingLength && !text.contains("\n")
    }

    /// Split blocks with the given `heights` into columns at most `columnHeight` tall, `columns` to a page. A
    /// block taller than a column gets a column to itself. A block that `keepWithNext` (a heading) moves to the
    /// next column with the block after it when that one doesn't fit.
    ///
    /// - Returns: the pages, each a list of up to `columns` columns of block indexes. The last page can have
    ///   fewer columns.
    public static func paginate(
        heights: [Double],
        columnHeight: Double,
        columns: Int,
        keepWithNext: (Int) -> Bool = { _ in false }
    ) -> [[Range<Int>]] {
        if heights.isEmpty { return [] }
        if columnHeight <= 0 || columns < 1 { return [[heights.indices]] }

        var allColumns: [Range<Int>] = []
        var start = 0
        var used = 0.0
        var i = 0
        while i < heights.count {
            let height = heights[i]
            let doesntFit = used + height > columnHeight
            let headingAlone = keepWithNext(i) && i + 1 < heights.count && used + height + heights[i + 1] > columnHeight
            if i > start && (doesntFit || headingAlone) {
                // start a new column with this block
                allColumns.append(start..<i)
                start = i
                used = 0
                continue
            }
            used += height
            i += 1
        }
        allColumns.append(start..<heights.count)
        return stride(from: 0, to: allColumns.count, by: columns).map { Array(allColumns[$0..<min($0 + columns, allColumns.count)]) }
    }

    /// Where a page turner's forward or back press scrolls to, when the tab is shown in pages starting at
    /// `pageTops` (in the order they're shown) and the screen shows from `scrollOffset`: the top of the next
    /// page, or of this page or the one before it. Nil if there's no page that way, so the press scrolls as it
    /// does without columns. A page top within `slop` of `scrollOffset` counts as the page being shown, so a
    /// page a few points off isn't turned to again.
    public static func pageTurnTarget(pageTops: [Double], scrollOffset: Double, forward: Bool, slop: Double = 0) -> Double? {
        forward ? pageTops.first { $0 > scrollOffset + slop } : pageTops.last { $0 < scrollOffset - slop }
    }
}
