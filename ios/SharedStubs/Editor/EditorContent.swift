import Foundation

// What the tab editor's screens draw: Swift mirrors of `com.gbros.tabslite.data.tab.editor`. Kotlin does the editing, and
// `CreateAdapters.swift` converts its content to these. Offsets are UTF-16 code units, as Kotlin string indices are.

/// `EditorLine`, a sealed interface of `ChordLine` and `RawLine` in Kotlin
public enum EditorLine: Hashable, Sendable {
    case chord(ChordLine)
    case raw(RawLine)

    /// The visible text of the line, without chord markup
    public var text: String {
        switch self {
        case .chord(let line): line.text
        case .raw(let line): line.text
        }
    }

    public var chordLine: ChordLine? { if case .chord(let line) = self { line } else { nil } }
}

/// `ChordLine`: lyrics (or any text) with chords placed above characters, sorted by offset
public struct ChordLine: Hashable, Sendable {
    public var text: String
    public var chords: [PlacedChord]
    public init(_ text: String, chords: [PlacedChord] = []) { self.text = text; self.chords = chords }
}

/// `RawLine`: a line kept verbatim, such as tablature or a line with a malformed chord tag
public struct RawLine: Hashable, Sendable {
    public var text: String
    public init(_ text: String) { self.text = text }
}

/// `PlacedChord`: a chord above the character at `offset`; past the end of the text it goes after the last character
public struct PlacedChord: Hashable, Sendable {
    public var offset: Int
    public var name: String
    public init(offset: Int, name: String) { self.offset = offset; self.name = name }
}

// MARK: - Editor content

/// `LineOrigin`: which block of the stored markup a line belongs to
public struct LineOrigin: Hashable, Sendable {
    public var block: Int
    public var inTab: Bool
    public init(block: Int, inTab: Bool) { self.block = block; self.inTab = inTab }
}

/// `DocLine`
public struct DocLine: Hashable, Sendable {
    public var line: EditorLine
    public var origin: LineOrigin
    public init(line: EditorLine, origin: LineOrigin) { self.line = line; self.origin = origin }
}

/// `DocPosition`: a line, and a character in it
public struct DocPosition: Hashable, Sendable {
    public var line: Int
    public var column: Int
    public init(line: Int, column: Int) { self.line = line; self.column = column }
}

/// `DocSelection`: the cursor, or selected text. `start` is never after `end`.
public struct DocSelection: Hashable, Sendable {
    public var start: DocPosition
    public var end: DocPosition
    public init(start: DocPosition, end: DocPosition? = nil) { self.start = start; self.end = end ?? start }
}

/// `ChordPlace`: which chord of the document it is, the `chordIndex`th of `line`
public struct ChordPlace: Hashable, Sendable {
    public let line: Int
    public let chordIndex: Int
    public init(line: Int, chordIndex: Int) { self.line = line; self.chordIndex = chordIndex }
}

/// `EditorSection`: lines `[start, end)` shown as one piece, text to write in or a staff of tablature
public struct EditorSection: Hashable, Sendable {
    public enum Kind: Hashable, Sendable { case text, staff }
    public var kind: Kind
    public var start: Int
    public var end: Int
    public init(kind: Kind, start: Int, end: Int) { self.kind = kind; self.start = start; self.end = end }
}

/// `EditorContent`: every line of the document in order, split into text and staff sections
public struct EditorContent: Hashable, Sendable {
    public let lines: [DocLine]
    /// Kotlin's
    public let sections: [EditorSection]

    public init(lines: [DocLine], sections: [EditorSection]) {
        self.lines = lines
        self.sections = sections
    }

    /// A single empty line, ready to type in
    public static let empty = EditorContent(
        lines: [DocLine(line: .chord(ChordLine("")), origin: LineOrigin(block: 0, inTab: true))],
        sections: [EditorSection(kind: .text, start: 0, end: 1)]
    )

    /// The distinct chord names used anywhere, in order of first appearance
    public var usedChords: [String] {
        var seen = Set<String>()
        return lines.flatMap { $0.line.chordLine?.chords.map(\.name) ?? [] }.filter { seen.insert($0).inserted }
    }

    /// The text of `section`, its lines joined with line breaks
    public func textOf(_ section: EditorSection) -> String {
        lines[section.start..<section.end].map(\.line.text).joined(separator: "\n")
    }

    /// The index of the section `position` is in, or nil if there's no such line
    public func sectionIndexOf(_ position: DocPosition) -> Int? {
        if let index = sections.firstIndex(where: { position.line >= $0.start && position.line < $0.end }) { return index }
        return sections.firstIndex { $0.start == $0.end && $0.start == position.line }
    }

    /// Where `position` is in `textOf(section)`
    public func offsetIn(_ section: EditorSection, _ position: DocPosition) -> Int {
        let before = lines[section.start..<max(section.start, min(position.line, section.end))].reduce(0) { $0 + $1.line.text.utf16.count + 1 }
        let lineLength = lines.indices.contains(position.line) ? lines[position.line].line.text.utf16.count : 0
        return before + min(max(position.column, 0), lineLength)
    }

    /// The name of `chord`, or nil if there's no such chord
    public func nameOf(_ chord: ChordPlace) -> String? {
        guard lines.indices.contains(chord.line), let line = lines[chord.line].line.chordLine, line.chords.indices.contains(chord.chordIndex) else { return nil }
        return line.chords[chord.chordIndex].name
    }
}

/// `StaffCursor`: `line` of a staff section, `column` characters in
public struct StaffCursor: Hashable, Sendable {
    public var line: Int
    public var column: Int
    public init(line: Int, column: Int) { self.line = line; self.column = column }
}

/// `TabStaff`
public enum TabStaff {
    /// Symbols a cell can hold besides fret numbers: hammer-on, pull-off, slides, bend, release, vibrato, muted
    public static let symbols = "hp/\\br~x"
}

/// The offsets of a line's chords (in order) after moving the `chordIndex`th by `delta`, as `EditorContent.moveChord`
/// works them out: a chord landing on another pushes it, and any in the way of that one, the same way. Nil when
/// nothing moves (no such chord, no delta, or one pushed left would go below column zero).
public func offsetsAfterMovingChord(_ offsets: [Int], chordIndex: Int, delta: Int) -> [Int]? {
    guard offsets.indices.contains(chordIndex), delta != 0 else { return nil }
    var moved = offsets
    moved[chordIndex] = max(moved[chordIndex] + delta, 0)
    if delta > 0 {
        for i in (chordIndex + 1)..<max(moved.count, chordIndex + 1) { moved[i] = max(moved[i], moved[i - 1] + 1) }
    } else {
        for i in stride(from: chordIndex - 1, through: 0, by: -1) { moved[i] = min(moved[i], moved[i + 1] - 1) }
    }
    return moved.contains(where: { $0 < 0 }) ? nil : moved
}

/// `sanitizeChordName`: remove characters that would break the chord markup
public func sanitizeChordName(_ name: String) -> String {
    // by scalar, since Swift counts "\r\n" as one Character, equal to neither "\r" nor "\n"
    var scalars = String.UnicodeScalarView()
    scalars.append(contentsOf: name.unicodeScalars.filter { !"{}\n\r".unicodeScalars.contains($0) })
    return String(scalars).trimmingCharacters(in: .whitespacesAndNewlines)
}
