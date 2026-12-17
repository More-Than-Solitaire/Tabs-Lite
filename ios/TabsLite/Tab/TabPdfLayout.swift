import Foundation

/// Fits a tab's lines to the width of a PDF page, which can't scroll (`layoutMonospaceBlock` and the functions with it
/// in Android's `TabPdf.kt`). Columns are characters of the monospaced font the PDF is drawn in.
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

    /// Wrap a line of lyrics or plain text between words onto lines of at most `columns`, each chord staying above its
    /// letter. Only a word longer than a line is split.
    static func wrap(_ line: TabLine, columns: Int) -> [TabLine] {
        let characters = Array(line.text)
        var pieces: [TabLine] = []
        var start = 0
        while characters.count - start > columns {
            // after the last space that fits, so it ends this line rather than starting the next; a space just past the
            // end may hang over the margin
            let end = (start + 1...start + columns).last { characters[$0] == " " }.map { $0 + 1 } ?? start + columns
            pieces.append(slice(line, from: start, to: end))
            start = end
        }
        // the last piece also takes any chord past the end of the text
        if start < characters.count || pieces.isEmpty || line.chords.contains(where: { $0.column >= start }) {
            pieces.append(slice(line, from: start, to: .max))
        }
        return pieces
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
