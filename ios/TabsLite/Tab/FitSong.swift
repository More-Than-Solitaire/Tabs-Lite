import Shared
import SharedStubs
import SwiftUI
import UIKit

/// Works out how tall a tab is at any text size without laying it out, close to what `TabContentView` makes of it. Laying it out for
/// every size there is to try would hold up the screen.
struct TabContentMeasurer {
    /// Something that wraps as one: how wide it is per point of text size, and whether it has chords above it
    private struct Word {
        var width: CGFloat
        var hasChords = false
        var isSpace = false
    }

    /// What a block takes up
    private enum Block {
        /// Nothing, as the view mode leaves out all of it
        case hidden
        /// Tablature or a chord chart: how many rows it has, and how wide the longest is per point of text size
        case fixed(rows: Int, width: CGFloat)
        /// Lines that wrap between words
        case wrapping(lines: [[Word]])
    }

    /// The text size words are measured at
    private static let referenceSize: CGFloat = 20
    /// The smallest tablature gets, as a part of the text size, for a tab to count as fitting
    static let smallestTablature = 0.6

    private let blocks: [(block: Block, spaceBefore: Bool)]
    private let spacing: TabSpacing
    /// How tall a line of text is per point of text size
    private let lineHeight: CGFloat

    init(blocks: [SharedStubs.TabContentBlock], fontStyle: SharedStubs.FontStyle, notation: SharedStubs.ChordNotation, spacing: TabSpacing) {
        let size = Self.referenceSize
        let mono = UIFont.monospacedSystemFont(ofSize: size, weight: .regular)
        let font = fontStyle == .mono ? mono : UIFont.systemFont(ofSize: size)
        let chordFont = fontStyle == .mono ? UIFont.monospacedSystemFont(ofSize: size, weight: .bold) : UIFont.boldSystemFont(ofSize: size)
        func width(_ text: String, _ font: UIFont) -> CGFloat { (text as NSString).size(withAttributes: [.font: font]).width / size }

        self.spacing = spacing
        lineHeight = font.lineHeight / size
        self.blocks = blocks.map { block -> (block: Block, spaceBefore: Bool) in
            if block.text.isEmpty { return (.hidden, false) }
            if block.tab && block.monospace {
                let lines = TabLineLayout.lines(block)
                let rows = lines.reduce(0) { rows, line in
                    let hasText = line.chords.isEmpty || !line.text.allSatisfy(\.isWhitespace)
                    return rows + (line.chords.isEmpty ? 0 : 1) + (hasText ? 1 : 0)
                }
                return (.fixed(rows: rows, width: width("0", mono) * CGFloat(TabLineLayout.longestLine(lines, notation: notation))), block.spaceBefore)
            }
            if block.tab {
                let gap = width("\u{00A0}", chordFont)
                let lines = TabLineLayout.lines(block).map { line in
                    TabLineLayout.words(line).map { word in
                        var end: CGFloat = 0
                        for chord in word.chords {
                            let before = width(String(word.text.prefix(chord.offset)), font)
                            end = max(end, before) + width(notation.display(chord.name), chordFont) + gap
                        }
                        return Word(width: max(width(word.text, font), end), hasChords: !word.chords.isEmpty)
                    }
                }
                return (.wrapping(lines: lines), block.spaceBefore)
            }
            let space = width(" ", font)
            let lines = block.text.components(separatedBy: "\n").map { line -> [Word] in
                line.split(separator: " ").flatMap { word -> [Word] in
                    [Word(width: width(String(word), font)), Word(width: space, isSpace: true)]
                }
            }
            return (.wrapping(lines: lines), block.spaceBefore)
        }
    }

    /// How tall the tab is `width` points wide with text `textSize` points big, or nil if tablature doesn't fit across
    func height(textSize: CGFloat, fontSize: Double, width: CGFloat) -> CGFloat? {
        let row = lineHeight * textSize
        var height: CGFloat = 0
        for (index, (block, spaceBefore)) in blocks.enumerated() {
            if case .hidden = block { continue }
            height += spacing.above(first: index == 0, section: spaceBefore, fontSize: fontSize)
            switch block {
            case .hidden: break
            case .fixed(let rows, let longest):
                let fitting: CGFloat = longest > 0 ? width / (longest * textSize) * 0.98 : 1
                let scale = min(fitting, 1)
                if scale < CGFloat(Self.smallestTablature) { return nil }
                height += CGFloat(rows) * row * scale
            case .wrapping(let lines):
                height += CGFloat(max(lines.count - 1, 0)) * spacing.line
                for line in lines {
                    let chords = line.contains(where: \.hasChords)
                    let rows = Self.rows(line, width: width / textSize)
                    let rowHeight: CGFloat = chords ? 2 * row + spacing.chord(textSize) : row
                    height += CGFloat(rows) * rowHeight
                    height += CGFloat(rows - 1) * spacing.wrap
                }
            }
        }
        return height
    }

    /// How many rows `words` wrap to in `width`, per point of text size
    private static func rows(_ words: [Word], width: CGFloat) -> Int {
        var rows = 1
        var x: CGFloat = 0
        for word in words {
            if x > 0 && x + word.width > width {
                // spaces hang off the end of a line of plain text
                if word.isSpace { continue }
                rows += 1
                x = 0
            }
            x += word.width
            if x > width && !word.isSpace {
                // wider than the whole line, it wraps in itself
                rows += Int(x / width)
                x = x.truncatingRemainder(dividingBy: width)
            }
        }
        return rows
    }
}

/// While songs are to fit on the page (`TabUiState.fitSongOnPage`), finds the biggest text size at which all of this one is on
/// it at once and passes it to the ViewModel, again whenever the song or the page changes (`FitText.kt`). It scrolls to the song's
/// first line when it's turned on, and when the size changes after the user scrolled to the song.
struct SongFitter: ViewModifier {
    let viewModel: any TabViewModeling
    /// The room for the tab, clear of the bars and its margins
    let page: CGSize
    let autoscroll: AutoscrollDriver
    /// Where each block is in the scroll view's content
    let blockFrames: () -> [Int: CGRect]
    /// The ID of the tab that has its size, so can be seen
    @Binding var sizedTabId: String?
    /// Whether the song was on the screen with fitting off, so turning it on is the user's doing rather than how the tab opened
    @State private var seenUnfitted = false
    @State private var fittedBefore = false
    /// The user's text size setting, which the tab's text grows with
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    /// The smallest text size there is, in sp (`TabSettings.FONT_SIZES_SP`)
    private static let smallestSize = 6.0
    /// How long the page has to keep its size before the song is fitted to it again, as rotating changes it all along
    private static let settleTime = Duration.milliseconds(150)
    /// How long to wait for the text to have its new size before scrolling to the start of the song
    private static let resizeTimeout = Duration.seconds(1)

    /// Everything the size depends on
    private struct Request: Equatable {
        var fit: Bool
        var tabId: String?
        var content: [SharedStubs.TabContentBlock]
        var columns: SharedStubs.SongColumns
        var page: CGSize
        var fontStyle: SharedStubs.FontStyle
        var notation: SharedStubs.ChordNotation
        var isCompact: Bool
        var dynamicTypeSize: DynamicTypeSize
    }

    func body(content: Content) -> some View {
        let state = viewModel.state
        let request = Request(
            fit: state.fitSongOnPage,
            tabId: state.tab?.tabId,
            content: state.content,
            columns: state.songColumns,
            page: page,
            fontStyle: state.fontStyle,
            notation: state.chords.chordNotation,
            isCompact: state.compactSpacing,
            dynamicTypeSize: dynamicTypeSize
        )
        content.task(id: request) { await fit(request) }
    }

    @MainActor private func fit(_ request: Request) async {
        guard !request.content.isEmpty else { return }
        guard request.fit else {
            seenUnfitted = true
            sizedTabId = request.tabId
            return
        }
        guard page.width > 0, page.height > 0 else { return }
        if fittedBefore {
            do { try await Task.sleep(for: Self.settleTime) } catch { return }
        }
        let size = Self.largestSize(request)
        let resized = size.map { abs($0 - viewModel.state.fontSizeSp) > 0.01 } ?? false
        let wasAtSong = isAtSong
        viewModel.onFitTextSize(fontSizeSp: size)
        if let size {
            let deadline = ContinuousClock.now + Self.resizeTimeout
            while abs(viewModel.state.fontSizeSp - size) > 0.01, ContinuousClock.now < deadline {
                do { try await Task.sleep(for: .milliseconds(20)) } catch { return }
            }
        }
        sizedTabId = request.tabId
        fittedBefore = true
        let turnedOn = seenUnfitted
        seenUnfitted = false
        guard size != nil, turnedOn || (resized && wasAtSong) else { return }
        // the blocks report where they are once they're laid out at the new size
        do { try await Task.sleep(for: .milliseconds(100)) } catch { return }
        if let first = blockFrames()[0] { autoscroll.scrollToTop(of: first) }
    }

    /// Whether the song's first line is at the top of the screen or above it
    private var isAtSong: Bool {
        guard let scrollView = autoscroll.scrollView, let first = blockFrames()[0] else { return false }
        return scrollView.contentOffset.y + scrollView.adjustedContentInset.top >= first.minY - 1
    }

    /// The biggest text size, in sp, at which the whole song fits, or nil if it doesn't at any
    @MainActor private static func largestSize(_ request: Request) -> Double? {
        let spacing: TabSpacing = request.isCompact ? .compact : .normal
        let measurer = TabContentMeasurer(blocks: request.content, fontStyle: request.fontStyle, notation: request.notation, spacing: spacing)
        let longestFixedLine = TabLineLayout.longestFixedLine(request.content)
        func layout(_ size: Double) -> TabColumnsLayout {
            let textSize = TabContentView.pointSize(size)
            return TabColumnsLayout(
                chosen: request.columns, page: request.page, textSize: textSize,
                longestFixedLine: longestFixedLine, overlap: spacing.chordLineHeight(textSize)
            )
        }
        let estimate = Shared.TabPageLayout.shared.largestTextSize { candidate in
            let size = Double(candidate.floatValue)
            let columns = layout(size)
            let height = measurer.height(textSize: TabContentView.pointSize(size), fontSize: size, width: columns.width)
            return KotlinBoolean(bool: height.map { $0 <= columns.readableHeight } ?? false)
        }
        guard var size = estimate.map({ Double($0.floatValue) }) else { return nil }
        // the estimate can be a line off, so check it on the real thing
        for _ in 0..<10 {
            let columns = layout(size)
            let view = TabContentView(
                blocks: request.content, fontSize: size, fontStyle: request.fontStyle, notation: request.notation, onChordClick: { _, _ in },
                spacing: spacing, smallestTablature: TabContentMeasurer.smallestTablature, knownWidth: columns.width
            )
            let host = UIHostingController(rootView: view.frame(width: columns.width))
            let height = host.sizeThatFits(in: CGSize(width: columns.width, height: .greatestFiniteMagnitude)).height
            if height <= columns.readableHeight { return size }
            if size <= smallestSize { return nil }
            let ratio = Double(columns.readableHeight / height).squareRoot()
            let shrink = min(max(ratio, 0.85), 0.98)
            size = max(size * shrink, smallestSize)
        }
        return nil
    }
}
