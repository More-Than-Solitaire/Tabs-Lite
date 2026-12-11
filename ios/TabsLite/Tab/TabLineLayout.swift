import Foundation
import SharedStubs

/// A chord drawn above a character of a line, by the character's column
struct ChordPlacement: Hashable {
    var column: Int
    var name: String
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
}

/// A piece of a lyric line, with the chord drawn above its start (if any)
struct LyricSegment: Hashable {
    var chord: String?
    var text: String
    /// The text ends inside a word that the next segment continues, so a gap left by a wide chord gets a dash
    var splitsWord = false
}

/// Lays out tab content blocks for drawing: turns UTF-16 span offsets into lines and columns, keeps chord names
/// from overlapping, and splits lyric lines into pieces that can wrap without separating chords from their words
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
                current = TabLine()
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
            case .chord(let name, _):
                lines[start.line].chords.append(ChordPlacement(column: start.column, name: name))
            case .link(let url):
                guard let end = positions[span.end], end.line == start.line else { continue }
                lines[start.line].links.append(LinkPlacement(start: start.column, end: end.column, url: url))
            }
        }
        for i in lines.indices { lines[i].chords.sort { $0.column < $1.column } }
        return lines
    }

    /// Move chords right where they'd run into the chord before them, keeping at least one space between names
    static func chordRow(_ chords: [ChordPlacement], display: (String) -> String = { $0 }) -> [ChordPlacement] {
        var placed: [ChordPlacement] = []
        var nextFree = 0
        for chord in chords.sorted(by: { $0.column < $1.column }) {
            let column = max(chord.column, nextFree)
            placed.append(ChordPlacement(column: column, name: chord.name))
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

    /// Split a lyric line into pieces that start at a word or a chord, so it can wrap between words while
    /// each chord stays above its letter. Spaces stay at the end of the piece before them.
    static func segments(_ line: TabLine) -> [LyricSegment] {
        let characters = Array(line.text)
        var chordsAt: [Int: String] = [:]
        for chord in line.chords {
            let column = min(chord.column, characters.count)
            chordsAt[column] = chordsAt[column].map { $0 + " " + chord.name } ?? chord.name
        }
        var breaks = Set(chordsAt.keys)
        for i in characters.indices where i > 0 && characters[i - 1] == " " && characters[i] != " " {
            breaks.insert(i)
        }
        breaks.insert(0)
        let starts = breaks.filter { $0 <= characters.count }.sorted()
        var segments: [LyricSegment] = []
        for (n, start) in starts.enumerated() {
            let end = n + 1 < starts.count ? starts[n + 1] : characters.count
            let text = start < end ? String(characters[start..<end]) : ""
            if text.isEmpty && chordsAt[start] == nil { continue }
            let splitsWord = start < end && end < characters.count && characters[end - 1] != " " && characters[end] != " "
            segments.append(LyricSegment(chord: chordsAt[start], text: text, splitsWord: splitsWord))
        }
        return segments
    }

    /// Whether a line is a section header such as `[Chorus]`
    static func isSectionHeader(_ text: String) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespaces)
        return trimmed.count > 2 && trimmed.hasPrefix("[") && trimmed.hasSuffix("]") && !trimmed.dropFirst().dropLast().contains("[")
    }

    /// The link a chord name is drawn with, so tapping it opens the chord sheet through `openURL`
    static func chordURL(_ name: String) -> URL {
        var components = URLComponents()
        components.scheme = "tabslite-chord"
        components.host = "chord"
        components.queryItems = [URLQueryItem(name: "name", value: name)]
        return components.url!
    }

    /// The chord name in a link made by `chordURL`, or nil for other links
    static func chordName(in url: URL) -> String? {
        guard url.scheme == "tabslite-chord" else { return nil }
        return URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "name" }?.value
    }
}
