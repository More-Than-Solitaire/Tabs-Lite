import Foundation
import SharedStubs

/// A line of lyrics or plain text in a PDF (`PdfLine` in `TabPdf.kt`)
struct TabPdfLine: Equatable {
    /// A chord, by UTF-16 offsets in the line's text
    struct Chord: Equatable {
        var start: Int
        /// The end of what it covers: the character it's above, or an inline one's name in the text
        var end: Int
        var name: String
        /// Whether it's drawn in place of the text it covers, rather than above it
        var inline = false
    }

    var text = ""
    var chords: [Chord] = []
}

/// Fits a tab's lines to the width of a PDF page, which can't scroll (`layoutMonospaceBlock`, `wrapLine` and the functions with
/// them in Android's `TabPdf.kt`). Columns are characters of the monospaced font tablature is drawn in.
enum TabPdfLayout {
    /// How a block whose columns must line up is drawn: at `fontSize`, as one or more `chunks` one under the other,
    /// each a slice of the same columns of every line
    struct Monospace: Equatable {
        var fontSize: Double
        var chunks: [[TabLine]]
    }

    /// How many columns `line` needs: its text, or as far as the chords above it reach, whichever is wider
    static func columns(_ line: TabLine, display: (String) -> String) -> Int {
        var text = line.text[...]
        while text.last?.isWhitespace == true { text.removeLast() }
        let chords = TabLineLayout.chordRow(line.chords, display: display).last.map { $0.column + display($0.name).count } ?? 0
        return max(text.count, chords)
    }

    /// Lay out tablature or a chord chart to fit `availableWidth`: at `maxFontSize`, or smaller if that's what it takes,
    /// or, if it would need less than `minFontSize`, at that size and cut into chunks of as many columns as fit.
    /// - Parameter charWidth: how wide a character is for each point of font size
    static func monospace(
        _ lines: [TabLine], display: (String) -> String, charWidth: Double, availableWidth: Double, maxFontSize: Double, minFontSize: Double
    ) -> Monospace {
        let widest = lines.map { columns($0, display: display) }.max() ?? 0
        let widthAtMax = Double(widest) * charWidth * maxFontSize
        guard widest > 0, widthAtMax > availableWidth else { return Monospace(fontSize: maxFontSize, chunks: [lines]) }
        let fitted = maxFontSize * availableWidth / widthAtMax
        if fitted >= minFontSize { return Monospace(fontSize: fitted, chunks: [lines]) }
        let columnsPerChunk = max(Int(availableWidth / (charWidth * minFontSize)), 1)
        return Monospace(fontSize: minFontSize, chunks: chunks(lines, columnsPerChunk: columnsPerChunk))
    }

    /// Cut every line at the same columns, so each chunk keeps the block's alignment. A chord goes with the chunk its
    /// column is in.
    static func chunks(_ lines: [TabLine], columnsPerChunk: Int) -> [[TabLine]] {
        // a chord at the end of a line is just past its text, so it may need a chunk of its own
        let widest = lines.map { max($0.text.count, ($0.chords.map(\.column).max() ?? -1) + 1) }.max() ?? 0
        let count = max((widest + columnsPerChunk - 1) / columnsPerChunk, 1)
        return (0..<count).map { chunk in
            lines.map { slice($0, from: chunk * columnsPerChunk, to: (chunk + 1) * columnsPerChunk) }
        }
    }

    /// The lines of a block whose columns don't have to line up. A chord on a line break goes with the line before it.
    static func lines(_ block: TabContentBlock) -> [TabPdfLine] {
        var lines: [TabPdfLine] = []
        var start = 0
        for text in block.text.replacingOccurrences(of: "\r\n", with: " \n").components(separatedBy: "\n") {
            let length = text.utf16.count
            let chords = block.spans.compactMap { span -> TabPdfLine.Chord? in
                guard case .chord(let name, let inline, _) = span.kind, (start...start + length).contains(span.start) else { return nil }
                return TabPdfLine.Chord(start: span.start - start, end: min(span.end - start, length), name: name, inline: inline)
            }
            lines.append(TabPdfLine(text: text, chords: chords.sorted { $0.start < $1.start }))
            start += length + 1
        }
        return lines
    }

    /// Wrap a line of lyrics or plain text onto lines of at most `availableWidth`, as `width` measures them with their chords, between words
    /// where it can. Each chord goes with its character.
    static func wrap(_ line: TabPdfLine, availableWidth: CGFloat, width: (TabPdfLine) -> CGFloat) -> [TabPdfLine] {
        let text = line.text as NSString
        var pieces: [TabPdfLine] = []
        var from = 0
        func piece(_ to: Int) -> TabPdfLine {
            TabPdfLine(
                text: text.substring(with: NSRange(location: from, length: to - from)),
                // the last piece also has the chords past the end of the text
                chords: line.chords.filter { $0.start >= from && ($0.start < to || to == text.length) }
                    .map { TabPdfLine.Chord(start: $0.start - from, end: $0.end - from, name: $0.name, inline: $0.inline) }
            )
        }
        func isSpace(_ i: Int) -> Bool { UnicodeScalar(text.character(at: i)).map(CharacterSet.whitespaces.contains) ?? false }
        while width(piece(text.length)) > availableWidth {
            var fitting: Int?
            var betweenWords: Int?
            for to in (from + 1)..<max(text.length, from + 1) {
                // neither a chord nor an emoji is split
                if line.chords.contains(where: { $0.start < to && to < $0.end }) || text.rangeOfComposedCharacterSequence(at: to).location != to { continue }
                if width(piece(to)) > availableWidth { break }
                fitting = to
                if isSpace(to - 1) && !isSpace(to) { betweenWords = to }
            }
            guard let to = betweenWords ?? fitting else { break }
            pieces.append(piece(to))
            from = to
        }
        return pieces + [piece(text.length)]
    }

    /// A line of lyrics or plain text with a place for everything on it
    struct LaidOutLine: Equatable {
        /// Something to draw in one go
        struct Run: Equatable {
            var text: String
            /// How far from the line's start it is
            var x: CGFloat
            var isChord = false
            /// Whether it's above the line rather than on it
            var isAbove = false
        }

        var runs: [Run] = []
        /// Where it ends, with its chords but without spaces at the end
        var width: CGFloat = 0
    }

    /// Place a line's text and chords: each chord above its character, or in place of its name if it's inline. Where chords would overlap, the
    /// later one and the rest of the line move right.
    static func layOut(
        _ line: TabPdfLine, display: (String) -> String, textWidth: (String) -> CGFloat, chordWidth: (String) -> CGFloat
    ) -> LaidOutLine {
        let text = line.text as NSString
        var laidOut = LaidOutLine()
        var x: CGFloat = 0
        /// Where the chord above furthest right ends, and where the next one may start
        var chordsEnd: CGFloat = 0, nextChord: CGFloat = 0
        /// The run that text right after it is added to, so that a line is drawn in as few as it can be
        var open: Int?
        func add(_ from: Int, _ to: Int) {
            guard to > from else { return }
            let piece = text.substring(with: NSRange(location: from, length: to - from))
            if let open { laidOut.runs[open].text += piece } else { laidOut.runs.append(.init(text: piece, x: x)) }
            let run = open ?? laidOut.runs.count - 1
            open = run
            x = laidOut.runs[run].x + textWidth(laidOut.runs[run].text)
        }

        var done = 0
        for chord in line.chords {
            // a chord on the line break has no character under it
            let start = min(max(chord.start, done), text.length)
            let end = min(max(chord.end, start), text.length)
            add(done, start)
            let name = display(chord.name)
            if chord.inline {
                laidOut.runs.append(.init(text: name, x: x, isChord: true))
                // it covers the space that keeps it off the next word too
                let covered = text.substring(with: NSRange(location: start, length: end - start))
                x += chordWidth(covered.hasSuffix("\u{00A0}") ? name + "\u{00A0}" : name)
                open = nil
            } else {
                if x < nextChord {
                    x = nextChord
                    open = nil
                }
                laidOut.runs.append(.init(text: name, x: x, isChord: true, isAbove: true))
                chordsEnd = x + chordWidth(name)
                nextChord = x + chordWidth(name + " ")
                add(start, end)
            }
            done = end
        }
        add(done, text.length)

        var textEnd = x
        if let open {
            var last = laidOut.runs[open].text
            while last.last?.isWhitespace == true { last.removeLast() }
            textEnd = laidOut.runs[open].x + textWidth(last)
        }
        laidOut.width = max(textEnd, chordsEnd)
        return laidOut
    }

    /// The chord row above `line` as text. Chords that would reach past `maxColumns` are moved left, as little as they
    /// can, to end there.
    static func chordRowText(_ line: TabLine, maxColumns: Int, display: (String) -> String) -> String {
        var placed = TabLineLayout.chordRow(line.chords, display: display)
        var limit = maxColumns
        for i in placed.indices.reversed() {
            let length = display(placed[i].name).count
            if placed[i].column + length > limit { placed[i].column = max(limit - length, 0) }
            limit = placed[i].column - 1
        }
        var text = ""
        for chord in placed {
            text += String(repeating: " ", count: max(chord.column - text.count, 0)) + display(chord.name)
        }
        return text
    }

    /// Columns `from` up to `to` of a line, with the chords above them
    private static func slice(_ line: TabLine, from: Int, to: Int) -> TabLine {
        TabLine(
            text: String(line.text.dropFirst(from).prefix(to - from)),
            chords: line.chords.filter { $0.column >= from && $0.column < to }.map { ChordPlacement(column: $0.column - from, name: $0.name) }
        )
    }
}
