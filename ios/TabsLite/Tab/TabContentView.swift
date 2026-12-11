import SharedStubs
import SwiftUI

/// Tab content (`TabContentBlockView.kt`): tablature and chord charts in monospaced lines that scroll sideways
/// instead of wrapping, lyric lines with chords above their letters that wrap between words, and plain text
/// with inline chords. Chords are links that open the chord sheet; other links open with `openURL`.
///
/// On an iPad it can show the blocks in pages of columns (`TabColumnsLayout`), like a songbook.
struct TabContentView: View {
    let blocks: [TabContentBlock]
    let fontSize: Double
    let fontStyle: FontStyle
    let notation: ChordNotation
    /// How many columns to show the tab in: more than one shows it in pages `pageHeight` tall
    var columns = 1
    var pageHeight: CGFloat = 0
    /// Set to where the pages are, in columns
    var pages: TabPagePositions? = nil
    let onChordClick: (String) -> Void
    @Environment(\.openURL) private var openURL

    var body: some View {
        Group {
            if columns > 1, let pages {
                TabColumnsLayout(columns: columns, pageHeight: pageHeight, keepWithNext: blocks.map(TabPageLayout.isHeading), positions: pages) {
                    ForEach(Array(blocks.enumerated()), id: \.offset) { _, block in
                        // one subview a block, so a block is never split between columns
                        VStack(alignment: .leading, spacing: 4) {
                            blockView(block)
                        }
                        .padding(.top, block.spaceBefore ? fontSize * 0.8 : 0)
                    }
                }
                .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { pages.top = $0 }
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(Array(blocks.enumerated()), id: \.offset) { _, block in
                        blockView(block)
                            .padding(.top, block.spaceBefore ? fontSize * 0.8 : 0)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .environment(\.openURL, OpenURLAction { url in
            if let chord = TabLineLayout.chordName(in: url) {
                onChordClick(chord)
                return .handled
            }
            return .systemAction(url)
        })
    }

    @ViewBuilder private func blockView(_ block: TabContentBlock) -> some View {
        if block.tab && block.monospace {
            ScrollView(.horizontal, showsIndicators: false) {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(TabLineLayout.lines(block).enumerated()), id: \.offset) { _, line in
                        MonospacedLine(line: line, font: monospaced, notation: notation)
                    }
                }
                .padding(.trailing)
            }
        } else if block.tab {
            ForEach(Array(TabLineLayout.lines(block).enumerated()), id: \.offset) { _, line in
                LyricLine(line: line, font: textFont, chordFont: chordFont, notation: notation)
            }
        } else {
            PlainBlock(block: block, font: textFont, notation: notation)
        }
    }

    private var scaledSize: CGFloat { UIFontMetrics.default.scaledValue(for: fontSize) }
    private var monospaced: Font { .system(size: scaledSize, design: .monospaced) }
    private var textFont: Font { fontStyle == .mono ? monospaced : .system(size: scaledSize) }
    private var chordFont: Font { (fontStyle == .mono ? Font.system(size: scaledSize, design: .monospaced) : .system(size: scaledSize)).bold() }
}

/// A line of tablature or a chord chart, with its chords on a row above it, column for column
private struct MonospacedLine: View {
    let line: TabLine
    let font: Font
    let notation: ChordNotation

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !line.chords.isEmpty {
                Text(chordRow)
                    .font(font.bold())
                    .fixedSize()
            }
            // a line of only chords (over spaces) needs no text line under it
            if line.chords.isEmpty || !line.text.allSatisfy({ $0.isWhitespace }) {
                Text(lineText)
                    .font(font)
                    .fixedSize()
                    .lineLimit(1)
            }
        }
    }

    private var chordRow: AttributedString {
        var row = AttributedString()
        var length = 0
        for chord in TabLineLayout.chordRow(line.chords, display: notation.display) {
            row += AttributedString(String(repeating: " ", count: max(chord.column - length, 0)))
            length = max(chord.column, length)
            var name = AttributedString(notation.display(chord.name))
            name.link = TabLineLayout.chordURL(chord.name)
            row += name
            length += notation.display(chord.name).count
        }
        return row
    }

    private var lineText: AttributedString {
        // an empty line still takes a line's height
        var text = AttributedString(line.text.isEmpty ? " " : line.text)
        for link in line.links {
            guard link.end <= line.text.count, let url = URL(string: link.url) else { continue }
            let start = text.characters.index(text.startIndex, offsetBy: link.start)
            let end = text.characters.index(text.startIndex, offsetBy: link.end)
            text[start..<end].link = url
        }
        return text
    }
}

/// A line of lyrics with chords above their letters, wrapping between words
private struct LyricLine: View {
    let line: TabLine
    let font: Font
    let chordFont: Font
    let notation: ChordNotation

    var body: some View {
        if TabLineLayout.isSectionHeader(line.text) {
            Text(line.text).font(font.weight(.semibold)).foregroundStyle(.secondary)
        } else {
            let segments = TabLineLayout.segments(line)
            let hasChords = segments.contains { $0.chord != nil }
            FlowLayout(spacing: 0, lineSpacing: 2) {
                ForEach(Array(segments.enumerated()), id: \.offset) { _, segment in
                    VStack(alignment: .leading, spacing: 0) {
                        if hasChords {
                            if let chord = segment.chord {
                                Link(destination: TabLineLayout.chordURL(chord)) {
                                    Text(notation.display(chord) + "\u{00A0}").font(chordFont)
                                }
                                .accessibilityLabel(notation.display(chord))
                            } else {
                                Text("\u{00A0}").font(chordFont)
                            }
                        }
                        Text(segment.text.replacingOccurrences(of: " ", with: "\u{00A0}")).font(font)
                    }
                    .fixedSize()
                }
            }
        }
    }
}

/// Text outside `[tab]` sections, wrapping normally, with inline chords and links
private struct PlainBlock: View {
    let block: TabContentBlock
    let font: Font
    let notation: ChordNotation

    var body: some View {
        if TabLineLayout.isSectionHeader(block.text) {
            Text(block.text).font(font.weight(.semibold)).foregroundStyle(.secondary)
        } else {
            Text(attributed).font(font)
        }
    }

    private var attributed: AttributedString {
        let lines = TabLineLayout.lines(TabContentBlock(text: block.text, spans: block.spans.filter { !$0.kind.isChord }, tab: false))
        var result = AttributedString()
        // inline chords cover their name in the text: rebuild each line, swapping names for links
        let chordSpans = block.spans.compactMap { span -> (Int, Int, String)? in
            if case .chord(let name, _) = span.kind { return (span.start, span.end, name) }
            return nil
        }
        let utf16 = Array(block.text.utf16)
        var cursor = 0
        for (start, end, name) in chordSpans.sorted(by: { $0.0 < $1.0 }) where start >= cursor && end <= utf16.count {
            result += linked(String(decoding: utf16[cursor..<start], as: UTF16.self), lines: lines)
            var chord = AttributedString(notation.display(name))
            chord.link = TabLineLayout.chordURL(name)
            chord.inlinePresentationIntent = .stronglyEmphasized
            result += chord
            cursor = end
        }
        result += linked(String(decoding: utf16[cursor...], as: UTF16.self), lines: lines)
        return result
    }

    /// Plain text with any URLs it contains made into links
    private func linked(_ text: String, lines: [TabLine]) -> AttributedString {
        var attributed = AttributedString(text)
        let urls = lines.flatMap(\.links).map(\.url)
        for url in urls {
            let shown = url.replacingOccurrences(of: "https://", with: "")
            for candidate in [url, shown] {
                if let range = attributed.range(of: candidate), let link = URL(string: url) {
                    attributed[range].link = link
                    break
                }
            }
        }
        return attributed
    }
}
