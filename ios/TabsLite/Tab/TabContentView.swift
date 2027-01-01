import SharedStubs
import SwiftUI

/// A line of tab content, as the id `TabContentView` gives it for scrolling to
struct FollowAnchor: Hashable {
    var block: Int
    var line: Int
    /// The column it's in, as every column of a song has all of its lines
    var column = 0
}

/// The space between a song's lines and sections, in points (`TabUiState.compactSpacing`)
struct TabSpacing: Equatable {
    /// Between blocks
    var block: CGFloat
    /// Above a new section, as a part of the text size
    var section: Double
    /// Between a block's lines
    var line: CGFloat
    /// Between the rows a line wraps to
    var wrap: CGFloat
    /// Between chords and their lyrics, as a part of the text size; negative as a line of text has room above and below its letters
    var chords: CGFloat
    /// How tall an empty line of plain text is, as a part of the text size
    var emptyLine: CGFloat

    /// The usual space
    static let normal = TabSpacing(block: 4, section: 0.8, line: 4, wrap: 2, chords: 0, emptyLine: 1)
    /// Less of it, to fit more on the screen
    static let compact = TabSpacing(block: 1, section: 0.4, line: 1, wrap: 0, chords: -0.2, emptyLine: 0.5)

    /// The gap above a block
    func above(first: Bool, section: Bool, fontSize: Double) -> CGFloat {
        (first ? 0 : block) + (section ? CGFloat(fontSize * self.section) : 0)
    }

    /// The gap between chords and their lyrics, for text `size` points big
    func chord(_ size: CGFloat) -> CGFloat { chords * size }

    /// About how tall a line of lyrics with its chords is, for text `size` points big
    func chordLineHeight(_ size: CGFloat) -> CGFloat { 2.4 * size + chord(size) + line }
}

/// Where each block of tab content is, by its index (`TabContentView.onBlockFrames`)
struct BlockFramesKey: PreferenceKey {
    static let defaultValue: [Int: CGRect] = [:]
    static func reduce(value: inout [Int: CGRect], nextValue: () -> [Int: CGRect]) {
        value.merge(nextValue()) { $1 }
    }
}

/// Tab content (`TabContentBlockView.kt`): tablature and chord charts in monospaced lines that shrink to fit, then
/// scroll sideways, instead of wrapping, lyric lines with chords above their letters that wrap between words, and plain text
/// with inline chords. Chords are links that open the chord sheet; other links open with `openURL`. Chords shown
/// simplified are underlined with dots, except on a TV, where they can't be opened to see what the tab has.
struct TabContentView: View {
    let blocks: [TabContentBlock]
    let fontSize: Double
    let fontStyle: FontStyle
    let notation: ChordNotation
    /// A chord was tapped, with the one the tab has there if the chord is simplified
    let onChordClick: (String, String?) -> Void
    var spacing = TabSpacing.normal
    /// How far tablature that's wider than the view shrinks to fit it, as a part of the text size; past that it scrolls
    /// sideways. 0 on a TV, where nothing can scroll it.
    var smallestTablature: Double = Self.smallestTablature
    /// How wide the view will be, where that's known before it's laid out
    var knownWidth: CGFloat? = nil
    /// Which column of the song this is, for its lines' ids
    var column = 0
    /// Where the chord being played is while following chords, which is filled in
    var playing: TabTextPosition? = nil
    /// Where each block is in the `TabContentView.coordinateSpace`, for following chords (`FollowChordsScroller`)
    var onBlockFrames: (([Int: CGRect]) -> Void)? = nil
    /// Set while following chords: a chord (`.exact`) or the text near one was tapped, to follow from there. Chords
    /// then open from the menu a long press on their line shows.
    var onFollowTap: ((TabTextPosition, SeekPrecision) -> Void)? = nil
    /// Opens a link in the tab, or returns false to leave it to the system
    var opensLink: (URL) -> Bool = { _ in false }
    @Environment(\.openURL) private var openURL

    /// The coordinate space `onBlockFrames` reports in: name the scroll view's content with it
    static let coordinateSpace = "tabContent"
    /// The smallest tablature gets where it can scroll sideways, as a part of the text size; smaller is hard to read
    static let smallestTablature = 0.6

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(blocks.enumerated()), id: \.offset) { index, block in
                blockView(block, index: index)
                    .padding(.top, spaceAbove(block, index: index))
                    .background {
                        if onBlockFrames != nil {
                            GeometryReader { proxy in
                                Color.clear.preference(key: BlockFramesKey.self, value: [index: proxy.frame(in: .named(Self.coordinateSpace))])
                            }
                        }
                    }
            }
        }
        .onPreferenceChange(BlockFramesKey.self) { frames in onBlockFrames?(frames) }
        .frame(maxWidth: .infinity, alignment: .leading)
        .environment(\.followsTaps, onFollowTap != nil)
        .environment(\.openURL, OpenURLAction { url in
            if let onFollowTap, let position = TabLineLayout.position(in: url) {
                onFollowTap(position, TabLineLayout.chordName(in: url) == nil ? .near : .exact)
                return .handled
            }
            if let chord = TabLineLayout.chordName(in: url) {
                onChordClick(chord, TabLineLayout.chordOriginal(in: url))
                return .handled
            }
            return opensLink(url) ? .handled : .systemAction(url)
        })
    }

    /// The gap before `block`: none for one with nothing to show in the view mode
    private func spaceAbove(_ block: TabContentBlock, index: Int) -> CGFloat {
        if block.text.isEmpty { return 0 }
        return spacing.above(first: index == 0, section: block.spaceBefore, fontSize: fontSize)
    }

    /// Each line has a `FollowAnchor` id, which `ScrollViewReader` scrolls to while following chords
    @ViewBuilder private func blockView(_ block: TabContentBlock, index: Int) -> some View {
        let playingOffset = playing?.block == index ? playing?.offset : nil
        if block.text.isEmpty {
            // kept, since blocks are counted by their index, but takes no room
            Color.clear.frame(height: 0).id(FollowAnchor(block: index, line: 0, column: column))
        } else if block.tab && block.monospace {
            MonospacedBlock(
                lines: TabLineLayout.lines(block), index: index, column: column, size: scaledSize,
                smallest: smallestTablature, knownWidth: knownWidth, notation: notation, playingOffset: playingOffset
            )
        } else if block.tab {
            // a VStack, so the block is one view for its frame (`onBlockFrames`)
            VStack(alignment: .leading, spacing: spacing.line) {
                ForEach(Array(TabLineLayout.lines(block).enumerated()), id: \.offset) { line, content in
                    LyricLine(line: content, block: index, font: textFont, chordFont: chordFont, chordGap: spacing.chord(scaledSize), wrapGap: spacing.wrap, notation: notation, playingOffset: playingOffset)
                        .id(FollowAnchor(block: index, line: line, column: column))
                }
            }
        } else {
            // plain text wraps as one Text, so its lines can't be told apart
            PlainBlock(block: block, index: index, font: textFont, emptyLineFont: emptyLineFont, notation: notation, playingOffset: playingOffset)
                .id(FollowAnchor(block: index, line: 0, column: column))
        }
    }

    /// How big text of `fontSize` is in points, with the user's text size setting
    static func pointSize(_ fontSize: Double) -> CGFloat { UIFontMetrics.default.scaledValue(for: fontSize) }

    private var scaledSize: CGFloat { Self.pointSize(fontSize) }
    /// The font of plain text's empty lines, or nil for that of the others
    private var emptyLineFont: Font? { spacing.emptyLine == 1 ? nil : .system(size: scaledSize * spacing.emptyLine) }
    private var monospaced: Font { .system(size: scaledSize, design: .monospaced) }
    private var textFont: Font { fontStyle == .mono ? monospaced : .system(size: scaledSize) }
    private var chordFont: Font { (fontStyle == .mono ? Font.system(size: scaledSize, design: .monospaced) : .system(size: scaledSize)).bold() }
}

/// Tablature or a chord chart, which scrolls sideways if it's wider than the view, after shrinking as far as `smallest`
private struct MonospacedBlock: View {
    let lines: [TabLine]
    let index: Int
    let column: Int
    let size: CGFloat
    /// The smallest it gets, as a part of `size`
    let smallest: Double
    let knownWidth: CGFloat?
    let notation: ChordNotation
    /// Where the chord being played is in the block, or nil if it isn't in it
    let playingOffset: Int?
    @State private var width: CGFloat = 0

    var body: some View {
        let shownSize = smallest < 1 ? fittedSize : size
        let font = Font.system(size: shownSize, design: .monospaced)
        let characterWidth = Self.characterWidth(shownSize)
        // it only has an indicator when it still doesn't fit
        ScrollView(.horizontal) {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(lines.enumerated()), id: \.offset) { line, content in
                    MonospacedLine(line: content, block: index, font: font, characterWidth: characterWidth, notation: notation, playingOffset: playingOffset)
                        .id(FollowAnchor(block: index, line: line, column: column))
                }
            }
        }
        // says there's more at the side, which nothing else does
        .scrollIndicatorsFlash(onAppear: true)
        .onGeometryChange(for: CGFloat.self) { $0.size.width.rounded() } action: { width = $0 }
    }

    private var fittedSize: CGFloat {
        let longest = TabLineLayout.longestLine(lines, notation: notation)
        let width = knownWidth ?? self.width
        guard width > 0, longest > 0 else { return size }
        // a little less, so rounding doesn't cut off the last one
        let fitting: CGFloat = size * width / (Self.characterWidth(size) * CGFloat(longest)) * 0.98
        return max(min(size, fitting), size * CGFloat(smallest))
    }

    /// How wide every character is at a font size
    private static func characterWidth(_ size: CGFloat) -> CGFloat {
        ("0" as NSString).size(withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: size, weight: .regular)]).width
    }
}

/// A line of tablature or a chord chart, with its chords on a row above it, column for column
private struct MonospacedLine: View {
    let line: TabLine
    /// The index of the block it's in
    let block: Int
    let font: Font
    let characterWidth: CGFloat
    let notation: ChordNotation
    /// Where the chord being played is in the block
    let playingOffset: Int?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !line.chords.isEmpty {
                Text(chordRow)
                    .font(font.bold())
                    .fixedSize()
                    .overlay(alignment: .bottomLeading) { simplifiedDots }
            }
            // a line of only chords (over spaces) needs no text line under it
            if line.chords.isEmpty || !line.text.allSatisfy({ $0.isWhitespace }) {
                Text(lineText)
                    .font(font)
                    .fixedSize()
                    .lineLimit(1)
            }
        }
        .followsFrom(block: block) { line.offset(ofColumn: Int($0.x / characterWidth)) }
        .chordCharts(line.chords, notation: notation)
        // VoiceOver already reads a line without chords as one, and a link in it needs to stay one
        .readsAsOneLine(
            line.text, chords: line.chords, at: TabTextPosition(block: block, offset: line.start), notation: notation,
            isOn: !line.chords.isEmpty && line.links.isEmpty
        )
    }

    /// The dots under the row's simplified chords, each after as many spaces as the row has before it
    @ViewBuilder private var simplifiedDots: some View {
        #if !os(tvOS)
        // an overlay only aligns its views as a group, which would center each chord's dots on the others'
        ZStack(alignment: .bottomLeading) {
            ForEach(TabLineLayout.chordRow(line.chords, display: notation.display).filter { $0.original != nil }, id: \.self) { chord in
                HStack(spacing: 0) {
                    Text(String(repeating: "\u{00A0}", count: chord.column)).hidden()
                    Text(notation.display(chord.name)).hidden().simplifiedChordDots()
                }
                .font(font.bold())
                .fixedSize()
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        #endif
    }

    private var chordRow: AttributedString {
        var row = AttributedString()
        var length = 0
        // in the row a chord can be to the right of its place in the text, which is where to follow from
        for (chord, placed) in zip(TabLineLayout.chordRow(line.chords, display: notation.display), line.chords.sorted { $0.column < $1.column }) {
            row += AttributedString(String(repeating: " ", count: max(chord.column - length, 0)))
            length = max(chord.column, length)
            var name = AttributedString(notation.display(chord.name))
            let position = TabTextPosition(block: block, offset: line.offset(ofColumn: placed.column))
            name.link = TabLineLayout.chordURL(chord.name, original: chord.original, at: position)
            #if os(tvOS)
            // tvOS doesn't color links
            name.foregroundColor = .accentColor
            #endif
            if position.offset == playingOffset { name.swiftUI.backgroundColor = .playingChord }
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

/// A line of lyrics with chords above their letters, wrapping between words. Words are never split: a word's chords
/// move right where they'd run into each other, and the word takes up as much room as its chords.
private struct LyricLine: View {
    let line: TabLine
    /// The index of the block it's in
    let block: Int
    let font: Font
    let chordFont: Font
    /// The gaps between chords and their lyrics, and between the rows the line wraps to
    let chordGap: CGFloat, wrapGap: CGFloat
    let notation: ChordNotation
    /// Where the chord being played is in the block
    let playingOffset: Int?

    var body: some View {
        if TabLineLayout.isSectionHeader(line.text) {
            Text(line.text).font(font.weight(.semibold)).foregroundStyle(.secondary).accessibilityAddTraits(.isHeader)
                .followsFrom(block: block) { _ in line.start }
        } else {
            let words = TabLineLayout.words(line)
            let starts = words.reduce(into: [line.start]) { $0.append($0[$0.count - 1] + $1.text.utf16.count) }
            let hasChords = words.contains { !$0.chords.isEmpty }
            FlowLayout(spacing: 0, lineSpacing: wrapGap) {
                ForEach(Array(words.enumerated()), id: \.offset) { index, word in
                    VStack(alignment: .leading, spacing: chordGap) {
                        if !word.chords.isEmpty {
                            WordChords(word: word, position: TabTextPosition(block: block, offset: starts[index]), font: font, chordFont: chordFont, notation: notation, playingOffset: playingOffset)
                        } else if hasChords {
                            Text("\u{00A0}").font(chordFont)
                        }
                        // wraps only if the word is wider than the whole line
                        Text(word.text.replacingOccurrences(of: " ", with: "\u{00A0}")).font(font)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    // the word's end, so a tap on a word with a chord over its middle follows from that chord
                    .followsFrom(block: block) { _ in starts[index] + word.lastOffset }
                }
            }
            .followsFrom(block: block) { _ in line.offset(ofColumn: line.text.count) }
            .chordCharts(line.chords, notation: notation)
            .readsAsOneLine(line.text, chords: line.chords, at: TabTextPosition(block: block, offset: line.start), notation: notation)
        }
    }
}

/// A word's chords in order, each over its letter unless the chord before it is in the way, when it moves right.
/// Each chord follows a slot as wide as the wider of the word's text up to its letter (drawn invisibly) and the
/// chords before it with a space, so this works in any font. A space after the last chord keeps the next word's
/// chords clear of it. Chords too wide for the line wrap instead.
private struct WordChords: View {
    let word: LyricWord
    /// Where the word starts
    let position: TabTextPosition
    let font: Font
    let chordFont: Font
    let notation: ChordNotation
    /// Where the chord being played is in the block
    let playingOffset: Int?

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(alignment: .firstTextBaseline, spacing: 0) {
                slot(word.chords.count - 1)
                chord(word.chords[word.chords.count - 1])
                gap
            }
            .fixedSize()
            FlowLayout(spacing: 0, lineSpacing: 0) {
                ForEach(Array(word.chords.enumerated()), id: \.offset) { _, wordChord in
                    HStack(spacing: 0) {
                        chord(wordChord)
                        gap
                    }
                }
            }
        }
    }

    /// The room before chord `index`: the text up to its letter, or the chords before it, whichever is wider
    private func slot(_ index: Int) -> AnyView {
        let prefix = String(Array(word.text).prefix(word.chords[index].offset))
        return AnyView(
            ZStack(alignment: Alignment(horizontal: .leading, vertical: .firstTextBaseline)) {
                Text(prefix.replacingOccurrences(of: " ", with: "\u{00A0}")).font(font).hidden()
                if index > 0 {
                    HStack(alignment: .firstTextBaseline, spacing: 0) {
                        slot(index - 1)
                        chord(word.chords[index - 1])
                        gap
                    }
                }
            }
        )
    }

    @ViewBuilder private func chord(_ wordChord: WordChord) -> some View {
        #if os(tvOS)
        // a link would take the remote's focus, one chord at a time
        Text(notation.display(wordChord.name)).font(chordFont).foregroundStyle(Color.accentColor)
        #else
        let chordPosition = TabTextPosition(block: position.block, offset: position.offset + word.offset(of: wordChord))
        Link(destination: TabLineLayout.chordURL(wordChord.name, original: wordChord.original, at: chordPosition)) {
            Text(notation.display(wordChord.name)).font(chordFont).simplifiedChordDots(wordChord.original != nil)
        }
        .background {
            if chordPosition.offset == playingOffset { RoundedRectangle(cornerRadius: 4).fill(Color.playingChord).padding(.horizontal, -2) }
        }
        .accessibilityLabel(notation.display(wordChord.name))
        .accessibilityValue(wordChord.original != nil ? L.s("chord_shown_simplified") : "")
        #endif
    }

    private var gap: some View {
        Text("\u{00A0}").font(chordFont).accessibilityHidden(true)
    }
}

/// Text outside `[tab]` sections, wrapping normally, with inline chords and links
private struct PlainBlock: View {
    let block: TabContentBlock
    /// The block's index
    let index: Int
    let font: Font
    /// The font of empty lines, which sets how tall they are, or nil for `font`
    let emptyLineFont: Font?
    let notation: ChordNotation
    /// Where the chord being played is in the block
    let playingOffset: Int?
    @State private var height: CGFloat = 0

    var body: some View {
        if TabLineLayout.isSectionHeader(block.text) {
            Text(block.text).font(font.weight(.semibold)).foregroundStyle(.secondary).accessibilityAddTraits(.isHeader)
                .followsFrom(block: index) { _ in 0 }
        } else {
            text
                .onGeometryChange(for: CGFloat.self) { $0.size.height.rounded() } action: { height = $0 }
                // wrapped text doesn't say which letter was tapped, so go by how far down it is
                .followsFrom(block: index) { height > 0 ? Int(CGFloat(block.text.utf16.count) * $0.y / height) : 0 }
                .chordCharts(chords, notation: notation)
        }
    }

    /// The block's chords in order, by their place in its text
    private var chords: [ChordPlacement] {
        block.spans.compactMap { span in
            if case .chord(let name, _, let original) = span.kind { return ChordPlacement(column: span.start, name: name, original: original) }
            return nil
        }
    }

    @ViewBuilder private var text: some View {
        #if os(tvOS)
        Text(attributed).font(font)
        #else
        if #available(iOS 18.0, *), pieces.contains(where: \.simplified) {
            pieces.reduce(Text(verbatim: "")) { text, piece in
                text + (piece.simplified ? Text(piece.text).customAttribute(SimplifiedChordMark()) : Text(piece.text))
            }
            .font(font)
            .textRenderer(SimplifiedChordRenderer())
        } else {
            Text(attributed).font(font)
        }
        #endif
    }

    /// The text in one string. iOS 17 can't draw dots of our own in text that wraps, so it gets the system's.
    private var attributed: AttributedString {
        pieces.reduce(into: AttributedString()) { result, piece in
            var text = piece.text
            #if !os(tvOS)
            if piece.simplified { text.swiftUI.underlineStyle = Text.LineStyle(pattern: .dot) }
            #endif
            result += text
        }
    }

    /// The text in order, with each simplified chord a piece of its own
    private var pieces: [(text: AttributedString, simplified: Bool)] {
        let lines = TabLineLayout.lines(TabContentBlock(text: block.text, spans: block.spans.filter { !$0.kind.isChord }, tab: false))
        var pieces: [(text: AttributedString, simplified: Bool)] = []
        // inline chords cover their name in the text: rebuild each line, swapping names for links
        let chordSpans = block.spans.compactMap { span -> (Int, Int, String, String?)? in
            if case .chord(let name, _, let original) = span.kind { return (span.start, span.end, name, original) }
            return nil
        }
        let utf16 = Array(block.text.utf16)
        var cursor = 0
        for (start, end, name, original) in chordSpans.sorted(by: { $0.0 < $1.0 }) where start >= cursor && end <= utf16.count {
            pieces.append((linked(String(decoding: utf16[cursor..<start], as: UTF16.self), lines: lines), false))
            var chord = AttributedString(notation.display(name))
            chord.link = TabLineLayout.chordURL(name, original: original, at: TabTextPosition(block: index, offset: start))
            #if os(tvOS)
            // tvOS doesn't color links
            chord.foregroundColor = .accentColor
            #endif
            if start == playingOffset { chord.swiftUI.backgroundColor = .playingChord }
            chord.inlinePresentationIntent = .stronglyEmphasized
            pieces.append((chord, original != nil))
            // the span also covers the non-breaking space after the name (`TabContent.kt`), keeping it off the next word
            pieces.append((AttributedString("\u{00A0}"), false))
            cursor = end
        }
        pieces.append((linked(String(decoding: utf16[cursor...], as: UTF16.self), lines: lines), false))
        return pieces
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
        if let emptyLineFont {
            var previous: Character?
            for index in attributed.characters.indices {
                let character = attributed.characters[index]
                // the end of an empty line, which is all there is on it
                if character == "\n" && previous == "\n" {
                    attributed[index..<attributed.characters.index(after: index)].font = emptyLineFont
                }
                previous = character
            }
        }
        return attributed
    }
}

extension Color {
    /// What the chord being played is filled in with, light enough to read the chord's name on
    fileprivate static let playingChord = Color.accentColor.opacity(0.25)
}

private struct FollowsTapsKey: EnvironmentKey {
    static let defaultValue = false
}

extension EnvironmentValues {
    /// Whether taps on the tab say where the player is (`TabContentView.onFollowTap`)
    fileprivate var followsTaps: Bool {
        get { self[FollowsTapsKey.self] }
        set { self[FollowsTapsKey.self] = newValue }
    }
}

extension View {
    /// While following chords, a tap follows from the offset in block `block` that `offset` gives for its location.
    /// Links in the view still get their own taps.
    @ViewBuilder fileprivate func followsFrom(block: Int, offset: @escaping (CGPoint) -> Int) -> some View {
        #if os(tvOS)
        self
        #else
        modifier(FollowTapTarget(block: block, offset: offset))
        #endif
    }

    /// While following chords, when a tap doesn't open them, a long press lists `chords` to open
    @ViewBuilder fileprivate func chordCharts(_ chords: [ChordPlacement], notation: ChordNotation) -> some View {
        #if os(tvOS)
        self
        #else
        modifier(ChordChartsMenu(chords: chords, notation: notation))
        #endif
    }

    /// With VoiceOver or Switch Control, makes the view one element that reads the line's `text`, with its `chords` as actions, rather than
    /// one for each word and chord. Without them each chord stays an element, which Voice Control and the UI tests tap by name.
    @ViewBuilder fileprivate func readsAsOneLine(
        _ text: String, chords: [ChordPlacement], at position: TabTextPosition, notation: ChordNotation, isOn: Bool = true
    ) -> some View {
        #if os(tvOS)
        self
        #else
        modifier(OneLineElement(text: text, chords: chords, position: position, notation: notation, isOn: isOn))
        #endif
    }
}

#if !os(tvOS)
/// `View.followsFrom`
private struct FollowTapTarget: ViewModifier {
    let block: Int
    let offset: (CGPoint) -> Int
    @Environment(\.followsTaps) private var followsTaps
    @Environment(\.openURL) private var openURL

    func body(content: Content) -> some View {
        content
            .contentShape(Rectangle())
            // turned off with the mask, since adding and removing the gesture would lose tablature's sideways scroll
            .gesture(
                SpatialTapGesture().onEnded { tap in
                    openURL(TabLineLayout.positionURL(TabTextPosition(block: block, offset: offset(tap.location))))
                },
                including: followsTaps ? .all : .subviews
            )
    }
}

/// `View.chordCharts`
private struct ChordChartsMenu: ViewModifier {
    let chords: [ChordPlacement]
    let notation: ChordNotation
    @Environment(\.followsTaps) private var followsTaps
    @Environment(\.openURL) private var openURL

    func body(content: Content) -> some View {
        // with nothing in it, there's no menu
        content.contextMenu {
            if followsTaps {
                ForEach(chords.distinct, id: \.self) { chord in
                    // a link with no position opens the chord
                    Button { openURL(TabLineLayout.chordURL(chord.name, original: chord.original)) } label: {
                        Label(notation.display(chord.name), systemImage: "guitars")
                    }
                }
            }
        }
    }
}

extension [ChordPlacement] {
    /// Each different chord once, in order
    fileprivate var distinct: [ChordPlacement] {
        var seen = Set<String>()
        return filter { seen.insert($0.name).inserted }
    }
}

/// `View.readsAsOneLine`
private struct OneLineElement: ViewModifier {
    let text: String
    let chords: [ChordPlacement]
    /// Where the line starts
    let position: TabTextPosition
    let notation: ChordNotation
    let isOn: Bool
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOverEnabled
    @Environment(\.accessibilitySwitchControlEnabled) private var switchControlEnabled
    @Environment(\.followsTaps) private var followsTaps
    @Environment(\.openURL) private var openURL

    func body(content: Content) -> some View {
        if isOn && (voiceOverEnabled || switchControlEnabled) {
            content
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(spoken)
                .accessibilityHidden(spoken.isEmpty)
                // otherwise a double tap would tap whatever is in the middle of the line
                .accessibilityAction { if followsTaps { openURL(TabLineLayout.positionURL(position)) } }
                .accessibilityActions {
                    ForEach(chords.distinct, id: \.self) { chord in
                        // a link with no position opens the chord
                        Button(notation.display(chord.name)) { openURL(TabLineLayout.chordURL(chord.name, original: chord.original)) }
                    }
                }
        } else {
            content
        }
    }

    /// The line's words, or its chords if it has only those
    private var spoken: String {
        let words = text.trimmingCharacters(in: .whitespaces)
        return words.isEmpty ? chords.map { notation.display($0.name) }.joined(separator: ", ") : words
    }
}

/// Dots across the bottom of a simplified chord's name, spaced to start and end with it: the system's dotted underline
/// has a fixed spacing, which looks like a dash and a dot under a narrow letter
private struct SimplifiedChordDots: Shape {
    /// How wide a dot is
    static let size: CGFloat = 2

    nonisolated func path(in rect: CGRect) -> Path {
        let length = max(rect.width - Self.size, 0)
        let gaps = max((length / (Self.size * 2)).rounded(), 1)
        return Path { path in
            for i in 0...Int(gaps) {
                let x = rect.minX + length * CGFloat(i) / gaps
                path.addEllipse(in: CGRect(x: x, y: rect.maxY - Self.size, width: Self.size, height: Self.size))
            }
        }
    }
}

extension View {
    /// Draws dots under a chord's name if it's `simplified`
    fileprivate func simplifiedChordDots(_ simplified: Bool = true) -> some View {
        overlay { if simplified { SimplifiedChordDots().fill(Color.accentColor) } }
    }
}

/// Marks a simplified chord in text that `SimplifiedChordRenderer` draws
@available(iOS 18.0, *)
private struct SimplifiedChordMark: TextAttribute {}

/// Draws text as usual, with dots under the chords marked with `SimplifiedChordMark`
@available(iOS 18.0, *)
private struct SimplifiedChordRenderer: TextRenderer {
    func draw(layout: Text.Layout, in context: inout GraphicsContext) {
        for line in layout {
            context.draw(line)
            for run in line where run[SimplifiedChordMark.self] != nil {
                context.fill(SimplifiedChordDots().path(in: run.typographicBounds.rect), with: .color(.accentColor))
            }
        }
    }
}
#endif
