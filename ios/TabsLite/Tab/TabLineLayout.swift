import Foundation
import SharedStubs

/// A chord drawn above a character of a line, by the character's column
struct ChordPlacement: Hashable {
    var column: Int
    var name: String
    /// The chord the tab has here, if `name` is a simpler one shown in its place
    var original: String? = nil
}

/// A link in a line, by character columns (end exclusive)
struct LinkPlacement: Hashable {
    var start: Int
    var end: Int
    var url: String
}

/// One line of a `[tab]` block, with its chords and links placed by character column
struct TabLine: Hashable {
    var text = ""
    var chords: [ChordPlacement] = []
    var links: [LinkPlacement] = []
    /// The UTF-16 offset of its first character in the block's text
    var start = 0

    /// The UTF-16 offset in the block's text of the character at a column, or the line's end if it's past that
    func offset(ofColumn column: Int) -> Int { start + text.prefix(max(column, 0)).utf16.count }
}

/// A place in the tab's content: a block, and a UTF-16 offset in its text, as `ChordEvent` has them
struct TabTextPosition: Hashable {
    var block: Int
    var offset: Int
}

/// A chord in a `LyricWord`, by its character offset from the word's start
struct WordChord: Hashable {
    var offset: Int
    var name: String
    /// As in `ChordPlacement`
    var original: String? = nil
}

/// A word of a lyric line, or a run of spaces, with the chords drawn above it. A word with chords is drawn as
/// one piece at least as wide as its chords, so the room for chords goes between words and never splits one.
struct LyricWord: Hashable {
    var text: String
    var chords: [WordChord] = []

    /// The UTF-16 offset in the word of a chord on it
    func offset(of chord: WordChord) -> Int { text.prefix(chord.offset).utf16.count }

    /// The UTF-16 offset in the word that comes after all its chords and before the next word's
    var lastOffset: Int { max(text.utf16.count - 1, chords.last.map { offset(of: $0) } ?? 0) }
}

/// Lays out tab content blocks for drawing: turns UTF-16 span offsets into lines and columns, keeps chord names
/// from overlapping, and splits lyric lines into words that can wrap without separating chords from them
enum TabLineLayout {
    /// Split a block into lines, placing each span at a character column of its line
    static func lines(_ block: TabContentBlock) -> [TabLine] {
        var lines: [TabLine] = []
        var current = TabLine()
        var column = 0
        var offset = 0
        // the line and column of the character starting at each UTF-16 offset
        var positions: [Int: (line: Int, column: Int)] = [:]
        for character in block.text {
            positions[offset] = (lines.count, column)
            if character.isNewline {
                lines.append(current)
                current = TabLine(start: offset + character.utf16.count)
                column = 0
            } else {
                current.text.append(character)
                column += 1
            }
            offset += character.utf16.count
        }
        positions[offset] = (lines.count, column)
        lines.append(current)

        for span in block.spans {
            guard let start = positions[span.start] else { continue }
            switch span.kind {
            case .chord(let name, _, let original):
                lines[start.line].chords.append(ChordPlacement(column: start.column, name: name, original: original))
            case .link(let url):
                guard let end = positions[span.end], end.line == start.line else { continue }
                lines[start.line].links.append(LinkPlacement(start: start.column, end: end.column, url: url))
            }
        }
        for i in lines.indices { lines[i].chords.sort { $0.column < $1.column } }
        return lines
    }

    /// The line of `text` (as `lines` splits it) holding the character at a UTF-16 offset
    static func lineIndex(ofOffset target: Int, in text: String) -> Int {
        var line = 0
        var offset = 0
        for character in text {
            if offset >= target { break }
            if character.isNewline { line += 1 }
            offset += character.utf16.count
        }
        return line
    }

    /// Move chords right where they'd run into the chord before them, keeping at least one space between names
    static func chordRow(_ chords: [ChordPlacement], display: (String) -> String = { $0 }) -> [ChordPlacement] {
        var placed: [ChordPlacement] = []
        var nextFree = 0
        for chord in chords.sorted(by: { $0.column < $1.column }) {
            let column = max(chord.column, nextFree)
            placed.append(ChordPlacement(column: column, name: chord.name, original: chord.original))
            nextFree = column + display(chord.name).count + 1
        }
        return placed
    }

    /// The chord row as text: each chord's displayed name at its column
    static func chordRowText(_ chords: [ChordPlacement], display: (String) -> String = { $0 }) -> String {
        var text = ""
        for chord in chordRow(chords, display: display) {
            text += String(repeating: " ", count: max(chord.column - text.count, 0))
            text += display(chord.name)
        }
        return text
    }

    /// Split a lyric line into words and runs of spaces, with each chord in the word of the character it's on, so
    /// the line can wrap between words. A run of spaces is also split where a chord sits on it, so chords over
    /// spaces (as on a line of only chords) each get their own room.
    static func words(_ line: TabLine) -> [LyricWord] {
        let characters = Array(line.text)
        let chords = line.chords.sorted { $0.column < $1.column }
        let chordColumns = Set(chords.map(\.column))
        func isSpace(_ i: Int) -> Bool { characters[i] == " " }

        var starts = [0]
        for i in characters.indices where i > 0 {
            if isSpace(i) != isSpace(i - 1) || (isSpace(i) && chordColumns.contains(i)) { starts.append(i) }
        }

        var words: [LyricWord] = []
        var next = 0 // index of the next chord to place
        for (n, start) in starts.enumerated() {
            // the last word also takes any chord past the end of the text
            let end = n + 1 < starts.count ? starts[n + 1] : Int.max
            let text = start < characters.count ? String(characters[start..<min(end, characters.count)]) : ""
            var wordChords: [WordChord] = []
            while next < chords.count && chords[next].column < end {
                wordChords.append(WordChord(offset: min(chords[next].column, characters.count) - start, name: chords[next].name, original: chords[next].original))
                next += 1
            }
            if text.isEmpty && wordChords.isEmpty { continue }
            words.append(LyricWord(text: text, chords: wordChords))
        }
        return words
    }

    /// How many characters the longest of `lines` has, with its row of chords, in a monospaced font
    static func longestLine(_ lines: [TabLine], notation: ChordNotation) -> Int {
        lines.map { line in
            let chords = chordRow(line.chords, display: notation.display).last.map { $0.column + notation.display($0.name).count } ?? 0
            return max(line.text.trimmingCharacters(in: .newlines).count, chords)
        }.max() ?? 0
    }

    /// How many characters the longest line that can't wrap has, or 0 if every line can
    static func longestFixedLine(_ blocks: [TabContentBlock]) -> Int {
        blocks.filter(\.monospace).flatMap { $0.text.components(separatedBy: "\n") }
            .map { line in line.count - line.reversed().prefix(while: \.isWhitespace).count }
            .max() ?? 0
    }

    /// Whether a line is a section header such as `[Chorus]`
    static func isSectionHeader(_ text: String) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespaces)
        return trimmed.count > 2 && trimmed.hasPrefix("[") && trimmed.hasSuffix("]") && !trimmed.dropFirst().dropLast().contains("[")
    }

    /// The link a chord name is drawn with, so tapping it opens the chord sheet through `openURL`. `original` is the
    /// chord the tab has there if `name` is a simpler one, and `position` where it is, to follow the chords from.
    static func chordURL(_ name: String, original: String? = nil, at position: TabTextPosition? = nil) -> URL {
        chordLink("chord", [URLQueryItem(name: "name", value: name), URLQueryItem(name: "original", value: original)] + items(position))
    }

    /// Opened when the text at `position` is tapped, to follow the chords from there
    static func positionURL(_ position: TabTextPosition) -> URL { chordLink("position", items(position)) }

    private static func items(_ position: TabTextPosition?) -> [URLQueryItem] {
        guard let position else { return [] }
        return [URLQueryItem(name: "block", value: String(position.block)), URLQueryItem(name: "offset", value: String(position.offset))]
    }

    private static func chordLink(_ host: String, _ items: [URLQueryItem]) -> URL {
        var components = URLComponents()
        components.scheme = "tabslite-chord"
        components.host = host
        components.queryItems = items.filter { $0.value != nil }
        return components.url!
    }

    /// Where a link made by `chordURL` or `positionURL` is, or nil if it doesn't say or is another link
    static func position(in url: URL) -> TabTextPosition? {
        guard let block = queryItem("block", in: url).flatMap({ Int($0) }), let offset = queryItem("offset", in: url).flatMap({ Int($0) }) else { return nil }
        return TabTextPosition(block: block, offset: offset)
    }

    /// The chord name in a link made by `chordURL`, or nil for other links
    static func chordName(in url: URL) -> String? { queryItem("name", in: url) }

    /// The chord the tab has where a link made by `chordURL` is, or nil if its chord is as written
    static func chordOriginal(in url: URL) -> String? { queryItem("original", in: url) }

    private static func queryItem(_ name: String, in url: URL) -> String? {
        guard url.scheme == "tabslite-chord" else { return nil }
        return URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == name }?.value
    }
}
