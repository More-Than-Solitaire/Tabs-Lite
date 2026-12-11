import SharedStubs
import SwiftUI
import UIKit

/// The device's screen, for what's different on an iPad
enum DeviceScreen {
    /// Whether this is an iPad, which can show the Columns on tablets setting
    static var isTablet: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    /// The length of the screen's shortest side, in points (0 before the app has a window): an iPad's tabs start
    /// with bigger text (`TabPageLayout.defaultFontSize`)
    static var smallestWidth: Double {
        let screen = UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.screen }.first
        guard let bounds = screen?.bounds else { return 0 }
        return Double(min(bounds.width, bounds.height))
    }
}

/// Where the pages of a tab shown in columns are, so a page turner and autoscroll can turn to them
/// (`TabPagePositions` in `TabColumnsLayout.kt`). Set each time the pages are laid out.
final class TabPagePositions {
    /// The top of each page, from the top of `TabColumnsLayout`
    var pageTops: [CGFloat] = []
    /// The height of a full page: the height of the screen the tab is shown in
    var pageHeight: CGFloat = 0
    /// Where the top of `TabColumnsLayout` is in the window, kept up to date as the tab scrolls
    var top: CGFloat = 0

    /// A page that's this close to the top of the screen is the page being shown, so a page turn goes past it
    static let pageTurnSlop: CGFloat = 8

    /// How far to scroll to turn to the next (or previous) page, with the screen showing from `visibleTop` (in
    /// the window), or nil if there's no page that way
    func turnDistance(forward: Bool, visibleTop: CGFloat) -> CGFloat? {
        let tops = pageTops.map { Double(top + $0 - visibleTop) }
        return TabPageLayout.pageTurnTarget(pageTops: tops, scrollOffset: 0, forward: forward, slop: Double(Self.pageTurnSlop)).map { CGFloat($0) }
    }
}

/// A tab's blocks in `columns` columns, in pages `pageHeight` tall (`TabColumnsLayout.kt`): the first column top
/// to bottom, then the next, and so on to the next page below. A block is never split between columns, and a
/// heading moves to the next column with the block after it (`TabPageLayout.paginate`). Each subview is one block.
struct TabColumnsLayout: Layout {
    let columns: Int
    /// The height of the screen the tab is shown in, so each page fills it
    let pageHeight: CGFloat
    /// Whether each block (by index) is a heading, kept with the block after it
    let keepWithNext: [Bool]
    /// Set to where the pages are, each time they're laid out
    let positions: TabPagePositions
    /// The space at the top and bottom of each page
    var topPadding: CGFloat = 8
    var bottomPadding: CGFloat = 16
    /// The gap between columns
    var columnGap: CGFloat = 32
    /// The space between blocks in a column, as in one column (`TabContentView`)
    var blockSpacing: CGFloat = 4

    /// The blocks' heights at column width and the pages they're split into. Not cached: a block's height
    /// changes with its text, which the layout isn't told about.
    struct Pages {
        var width: CGFloat
        var columnWidth: CGFloat
        var heights: [CGFloat]
        var pages: [[Range<Int>]]
        var pageTops: [CGFloat]
        var totalHeight: CGFloat
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let pages = arrange(width: proposal.width ?? 600, subviews: subviews)
        return CGSize(width: pages.width, height: pages.totalHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let pages = arrange(width: bounds.width, subviews: subviews)
        positions.pageTops = pages.pageTops
        positions.pageHeight = pageHeight
        for (pageIndex, page) in pages.pages.enumerated() {
            for (columnIndex, column) in page.enumerated() {
                let x = bounds.minX + CGFloat(columnIndex) * (pages.columnWidth + columnGap)
                var y = bounds.minY + pages.pageTops[pageIndex] + topPadding
                for index in column {
                    subviews[index].place(
                        at: CGPoint(x: x, y: y),
                        anchor: .topLeading,
                        proposal: ProposedViewSize(width: pages.columnWidth, height: pages.heights[index])
                    )
                    y += pages.heights[index] + blockSpacing
                }
            }
        }
    }

    private func arrange(width: CGFloat, subviews: Subviews) -> Pages {
        let columnWidth = max((width - columnGap * CGFloat(columns - 1)) / CGFloat(max(columns, 1)), 0)
        let heights = subviews.map { $0.sizeThatFits(ProposedViewSize(width: columnWidth, height: nil)).height }
        let pages = TabPageLayout.paginate(
            heights: heights.map { Double($0 + blockSpacing) },
            columnHeight: Double(pageHeight - topPadding - bottomPadding),
            columns: columns,
            keepWithNext: { $0 < keepWithNext.count && keepWithNext[$0] }
        )
        // every page fills the screen, except the last, and a page with a block taller than the screen is as tall
        // as that block
        let pageHeights = pages.enumerated().map { pageIndex, page -> CGFloat in
            let tallestColumn = page.map { column in column.reduce(CGFloat(0)) { $0 + heights[$1] + blockSpacing } }.max() ?? 0
            let contentHeight = topPadding + tallestColumn + bottomPadding
            return pageIndex == pages.count - 1 ? contentHeight : max(pageHeight, contentHeight)
        }
        var pageTops: [CGFloat] = []
        var y: CGFloat = 0
        for height in pageHeights {
            pageTops.append(y)
            y += height
        }
        return Pages(width: width, columnWidth: columnWidth, heights: heights, pages: pages, pageTops: pageTops, totalHeight: y)
    }
}
