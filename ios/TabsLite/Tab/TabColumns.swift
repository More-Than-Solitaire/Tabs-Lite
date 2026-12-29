import Shared
import SharedStubs
import SwiftUI

/// Where a song's columns are, from Kotlin's `SongColumnsLayout`: each shows the part of the song after the one before, and
/// repeats a line, so one cut at the end of a column is whole at the start of the next
struct TabColumnsLayout: Equatable {
    /// How many columns there are, at least 1
    let count: Int
    /// How wide each is, in points
    let width: CGFloat
    /// The room between them
    let gap: CGFloat
    /// How much further down the song each column is than the one before
    let stride: CGFloat
    /// How much of the end of a column the next one repeats
    let overlap: CGFloat
    /// How much of the song can be read at once
    let readableHeight: CGFloat

    /// How much of the song the columns after the first show
    var heightAfterFirst: CGFloat { CGFloat(count - 1) * stride }

    /// The columns for `chosen` on a `page` clear of the bars, with text `textSize` points big, as many as fit with
    /// `countedTextSize`. `longestFixedLine` is how many characters the longest line that can't wrap has.
    init(chosen: SharedStubs.SongColumns, page: CGSize, textSize: CGFloat, countedTextSize: CGFloat? = nil, longestFixedLine: Int, overlap: CGFloat) {
        let fitting = Shared.SongColumnsLayout.companion.columnCount(
            chosen: chosen.sameCase(in: Shared.SongColumns.self),
            widthDp: Float(page.width),
            textSizeDp: Float(countedTextSize ?? textSize),
            longestFixedLine: Int32(longestFixedLine)
        )
        // text so big that a column is only a line or two would barely move on from one column to the next
        let count = page.height < overlap * 3 ? 1 : max(Int(fitting), 1)
        let gap = CGFloat(Shared.SongColumnsLayout.companion.GAP_DP)
        self.count = count
        self.gap = gap
        self.width = max((page.width - gap * CGFloat(count - 1)) / CGFloat(count), 0)
        self.overlap = overlap
        stride = max(page.height - overlap, 0)
        readableHeight = CGFloat(count - 1) * stride + page.height
    }

    /// The most columns the user can pick in `width` points, at least 1
    static func mostColumns(width: CGFloat) -> Int {
        Int(Shared.SongColumnsLayout.companion.mostColumns(widthDp: Float(max(width, 0))))
    }
}

/// The content of the tab's scroll view, in columns: the same tab in each, further up in every next one, so they all scroll
/// together. `strip` makes it for a column; only the first is read by VoiceOver.
struct InTabColumns<Strip: View>: View {
    let layout: TabColumnsLayout
    @ViewBuilder let strip: (_ column: Int) -> Strip
    /// How tall the whole tab is
    @State private var stripHeight: CGFloat = 0

    var body: some View {
        HStack(alignment: .top, spacing: layout.gap) {
            ForEach(0..<layout.count, id: \.self) { column in
                strip(column)
                    .fixedSize(horizontal: false, vertical: true)
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { if column == 0 { stripHeight = $0 } }
                    .frame(width: layout.count == 1 ? nil : layout.width, alignment: .topLeading)
                    .offset(y: -CGFloat(column) * layout.stride)
                    .accessibilityHidden(column > 0)
            }
        }
        // the end of the tab is in the last column when scrolled down all the way
        .frame(height: layout.count == 1 ? nil : max(stripHeight - layout.heightAfterFirst, 1), alignment: .top)
    }
}

/// Over the tab's scroll view, between its columns: a line, and a fade where a column ends or starts partway through a line
struct TabColumnEdges: View {
    let layout: TabColumnsLayout

    /// How tall the fade at the start of a column is
    private static let fadeIn: CGFloat = 12
    /// How much of what's under the end of a column is hidden, where the next column repeats it
    private static let repeatedCover = 0.85
    /// How far the background reaches under the bars, more than any of them is tall
    private static let underBars: CGFloat = 300

    var body: some View {
        if layout.count > 1 {
            HStack(spacing: layout.gap) {
                ForEach(0..<layout.count, id: \.self) { edges(column: $0).frame(width: layout.width) }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }

    private func edges(column: Int) -> some View {
        let background = Color(.systemBackground)
        return VStack(spacing: 0) {
            if column > 0 {
                LinearGradient(colors: [background, background.opacity(0)], startPoint: .top, endPoint: .bottom)
                    .frame(height: Self.fadeIn)
                    // the bars are see-through while the tab is at its top
                    .overlay(alignment: .top) { background.frame(height: Self.underBars).offset(y: -Self.underBars) }
            }
            Spacer(minLength: 0)
            if column < layout.count - 1 {
                LinearGradient(colors: [background.opacity(0), background.opacity(Self.repeatedCover)], startPoint: .top, endPoint: .bottom)
                    .frame(height: layout.overlap)
                    .overlay(alignment: .bottom) { background.frame(height: Self.underBars).offset(y: Self.underBars) }
            }
        }
        .overlay(alignment: .leading) {
            if column > 0 {
                Rectangle().fill(Color(.separator)).frame(width: 1).padding(.vertical, Self.fadeIn).offset(x: -layout.gap / 2)
            }
        }
    }
}
