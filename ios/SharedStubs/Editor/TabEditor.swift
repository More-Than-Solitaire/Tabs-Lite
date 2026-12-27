import Foundation

// A line-for-line Swift port of `com.gbros.tabslite.data.tab.editor` (TabDocument.kt, EditorContent.kt, TabMarkup.kt,
// TabStaff.kt, TabDocumentOps.kt). The editor screens draw these types: on the Kotlin code the adapter converts
// Kotlin's editor state to them (`CreateAdapters.swift`) and Kotlin does the editing, while the fake editor
// (`FakeCreateTabViewModel`, which the screenshots and UI tests run) edits with the functions here.
// `TabEditorTests` ports the Kotlin tests, to keep the two alike. Offsets are UTF-16 code units, as Kotlin string
// indices are.

// MARK: - Document

/// `TabDocument`: content split into blocks inside a `[tab]` wrapper (chords drawn above the next character) or
/// outside one (chords drawn inline)
public struct TabDocument: Hashable, Sendable {
    public var blocks: [EditorBlock]
    public init(blocks: [EditorBlock]) { self.blocks = blocks }

    /// A document with a single empty line, ready to type in
    public static func empty() -> TabDocument { TabDocument(blocks: [EditorBlock(inTab: true, lines: [.chord(ChordLine(""))])]) }
}

/// `EditorBlock`
public struct EditorBlock: Hashable, Sendable {
    public var inTab: Bool
    public var lines: [EditorLine]
    public init(inTab: Bool, lines: [EditorLine]) { self.inTab = inTab; self.lines = lines }
}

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
    public var isRaw: Bool { if case .raw = self { true } else { false } }

    var isBlankLine: Bool { text.isBlankText && (chordLine?.chords.isEmpty ?? true) }
}

/// `ChordLine`: lyrics (or any text) with chords placed above characters, sorted by offset
public struct ChordLine: Hashable, Sendable {
    public var text: String
    public var chords: [PlacedChord]
    public init(_ text: String, chords: [PlacedChord] = []) { self.text = text; self.chords = chords }

    /// Whether this line looks like a section header such as `[Chorus]`
    public var isSectionHeader: Bool { chords.isEmpty && Rx.sectionHeader.matchesWhole(text.trimmingCharacters(in: .whitespacesAndNewlines)) }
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

/// `CopiedText`: text copied or cut in the editor with the chords above it, which the pasteboard doesn't keep
public struct CopiedText: Hashable, Sendable {
    /// The content it was copied from, to tell a cut from a later edit
    public var from: EditorContent
    public var selection: DocSelection
    /// The first and last only as far as they were selected
    public var lines: [DocLine]
    /// What the pasteboard has
    public var text: String { lines.map(\.line.text).joined(separator: "\n") }
}

/// `ClipState`: what `editSection` needs to tell whether an edit cut or pasted `copied`
public struct ClipState: Sendable {
    public var copied: CopiedText
    /// What was selected before the edit, or nil if nothing had the cursor
    public var selection: DocSelection?
    /// Where the cursor is after the edit, as an offset in the section's new text
    public var cursor: Int
    public init(copied: CopiedText, selection: DocSelection?, cursor: Int) { self.copied = copied; self.selection = selection; self.cursor = cursor }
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
    public let sections: [EditorSection]

    public init(lines: [DocLine]) {
        self.lines = lines
        self.sections = Self.buildSections(lines)
    }

    /// The distinct chord names used anywhere, in order of first appearance
    public var usedChords: [String] {
        var seen = Set<String>()
        return lines.flatMap { $0.line.chordLine?.chords.map(\.name) ?? [] }.filter { seen.insert($0).inserted }
    }

    public func textOf(_ section: EditorSection) -> String {
        lines[section.start..<section.end].map(\.line.text).joined(separator: "\n")
    }

    public func sectionIndexOf(_ position: DocPosition) -> Int? {
        if let index = sections.firstIndex(where: { position.line >= $0.start && position.line < $0.end }) { return index }
        return sections.firstIndex { $0.start == $0.end && $0.start == position.line }
    }

    public func offsetIn(_ section: EditorSection, _ position: DocPosition) -> Int {
        var offset = 0
        var i = section.start
        while i < min(position.line, section.end) { offset += lines[i].line.text.u16Count + 1; i += 1 }
        let lineLength = lines.indices.contains(position.line) ? lines[position.line].line.text.u16Count : 0
        return offset + position.column.clamped(0, lineLength)
    }

    public func positionIn(_ section: EditorSection, _ offset: Int) -> DocPosition {
        Self.positionIn(textOf(section), firstLine: section.start, offset: offset)
    }

    /// Text that was cut and pasted takes its chords along, if `clip` says what was copied
    public func editSection(_ sectionIndex: Int, _ newText: String, clip: ClipState? = nil) -> EditorContent {
        guard sections.indices.contains(sectionIndex) else { return self }
        let section = sections[sectionIndex]
        let known = clip.flatMap { clipEdit(section, newText, $0) }
        var source = self
        // the chords of the text that was cut or pasted over go with it
        if let known, known.start < known.end {
            source = withoutChords(DocSelection(start: positionIn(section, known.start), end: positionIn(section, known.end)))
        }
        let old = Array(source.lines[section.start..<section.end])
        let newOrigin = old.isEmpty ? neighbourOrigin(section.start) : newTabBlock()
        let edited = Self.editLines(old, newText, newOrigin, known).map(reclassify)
        return EditorContent(lines: Array(lines[0..<section.start]) + edited + Array(lines[section.end...]))
    }

    /// The text of `selection` with its chords, or nil if it has none (then the pasteboard is enough)
    public func copyText(_ selection: DocSelection) -> CopiedText? {
        let start = selection.start, end = selection.end
        guard start.line >= 0, start.line <= end.line, end.line < lines.count else { return nil }
        let copied = (start.line...end.line).map { i -> DocLine in
            let text = lines[i].line.text
            let length = text.u16Count
            let from = i == start.line ? start.column.clamped(0, length) : 0
            let to = i == end.line ? end.column.clamped(from, length) : length
            let part = (text as NSString).substring(with: NSRange(location: from, length: to - from))
            var docLine = lines[i]
            switch docLine.line {
            case .raw:
                docLine.line = .raw(RawLine(part))
            case .chord(let line):
                let chords = line.chords.filter { Self.isCopied($0, length, from, to) }.map { PlacedChord(offset: $0.offset - from, name: $0.name) }
                docLine.line = .chord(ChordLine(part, chords: chords))
            }
            return docLine
        }
        return copied.contains { !Self.chordsIn($0).isEmpty } ? CopiedText(from: self, selection: selection, lines: copied) : nil
    }

    /// The chords of a line; none if it's tablature or nil
    private static func chordsIn(_ docLine: DocLine?) -> [PlacedChord] { docLine?.line.chordLine?.chords ?? [] }

    /// Whether `chord`, on a line of `length`, is above its characters `[from, to)`; one past the last character goes with it
    private static func isCopied(_ chord: PlacedChord, _ length: Int, _ from: Int, _ to: Int) -> Bool {
        chord.offset >= from && (chord.offset < to || to == length)
    }

    /// This content without the chords of `selection`
    private func withoutChords(_ selection: DocSelection) -> EditorContent {
        var newLines = lines
        for i in selection.start.line...selection.end.line {
            guard newLines.indices.contains(i), var line = newLines[i].line.chordLine else { continue }
            let length = line.text.u16Count
            let from = i == selection.start.line ? selection.start.column : 0
            let to = i == selection.end.line ? selection.end.column : length
            line.chords.removeAll { Self.isCopied($0, length, from, to) }
            newLines[i].line = .chord(line)
        }
        return EditorContent(lines: newLines)
    }

    /// `KnownEdit`: an edit whose place is known, rather than worked out from the text
    struct KnownEdit {
        /// `[start, end)` of the old text was replaced
        var start: Int
        var end: Int
        var pasted: [DocLine]
    }

    /// The edit that made `section`'s text `newText`, if it cut or pasted what was copied; otherwise nil
    private func clipEdit(_ section: EditorSection, _ newText: String, _ clip: ClipState) -> KnownEdit? {
        let oldText = textOf(section)
        func offsets(_ selection: DocSelection) -> Range<Int>? {
            guard selection.start.line >= section.start, selection.end.line < section.end else { return nil }
            let start = offsetIn(section, selection.start)
            return start..<max(start, offsetIn(section, selection.end))
        }

        if clip.copied.from == self, let range = offsets(clip.copied.selection),
           newText == oldText.u16Replacing(range.lowerBound, range.upperBound, with: "") {
            return KnownEdit(start: range.lowerBound, end: range.upperBound, pasted: [])
        }

        let text = clip.copied.text
        let oldLength = oldText.u16Count
        let start = clip.cursor - text.u16Count
        let end = oldLength - (newText.u16Count - clip.cursor)
        // a single letter is more likely typed than pasted
        guard text.u16Count >= 2, start >= 0, end >= start, end <= oldLength,
              newText == oldText.u16Replacing(start, end, with: text) else { return nil }
        // finishing a word that was copied also ends with its text; only a paste replaces what was selected, or nothing
        guard start == end || clip.selection.flatMap(offsets) == start..<end else { return nil }
        return KnownEdit(start: start, end: end, pasted: clip.copied.lines)
    }

    public func addChord(line: Int, column: Int, name: String) -> EditorContent {
        let clean = sanitizeChordName(name)
        guard !clean.isEmpty else { return self }
        return chordsAbove(line).updateChordLine(line) { l in
            var l = l
            l.chords = (l.chords + [PlacedChord(offset: max(column, 0), name: clean)]).stableSorted(by: \.offset)
            return l
        }
    }

    /// This content with a line of text to put a chord on, and where on it: `position` itself if it's on text, or else the
    /// line below its staff (a new one, unless an empty one is there already) or a new line at the end
    public func withTextLine(at position: DocPosition) -> (EditorContent, DocPosition) {
        let current = lines.indices.contains(position.line) ? lines[position.line].line : nil
        if current?.chordLine != nil { return (self, position) }
        let at = current == nil ? lines.count : indexBelow(position.line)
        if lines.indices.contains(at), lines[at].line.chordLine != nil, lines[at].line.isBlankLine { return (self, DocPosition(line: at, column: 0)) }
        var newLines = lines
        newLines.insert(DocLine(line: .chord(ChordLine("")), origin: neighbourOrigin(at)), at: at)
        return (EditorContent(lines: newLines), DocPosition(line: at, column: 0))
    }

    /// The chord above the letter after `cursor` (or past the end of its line, if the cursor is there), or else above the
    /// one before it, as a tap on a letter can put the cursor at either side; nil if there's none
    public func chordAt(_ cursor: DocPosition) -> ChordPlace? {
        guard lines.indices.contains(cursor.line), let line = lines[cursor.line].line.chordLine else { return nil }
        let length = line.text.u16Count
        let index = line.chords.firstIndex { min($0.offset, length) == cursor.column }
            ?? line.chords.firstIndex { Self.letterUnder(line.text, $0)?.upperBound == cursor.column }
        return index.map { ChordPlace(line: cursor.line, chordIndex: $0) }
    }

    /// Where the cursor goes for `chord`: before the letter it's above, or at the end of its line; nil if there's no such chord
    public func cursorAt(_ chord: ChordPlace) -> DocPosition? {
        guard let line = chordLine(of: chord) else { return nil }
        return DocPosition(line: chord.line, column: min(line.chords[chord.chordIndex].offset, line.text.u16Count))
    }

    /// The name of `chord`, or nil if there's no such chord
    public func nameOf(_ chord: ChordPlace) -> String? { chordLine(of: chord)?.chords[chord.chordIndex].name }

    /// Whether the edit that made `section`'s text `newText`, leaving the cursor at `newCursor`, deleted the letter under
    /// `chord`, and maybe more
    public func deletesLetterUnder(_ chord: ChordPlace, _ section: EditorSection, _ newText: String, newCursor: Int) -> Bool {
        guard let line = chordLine(of: chord), let letter = Self.letterUnder(line.text, line.chords[chord.chordIndex]) else { return false }
        let lineStart = offsetIn(section, DocPosition(line: chord.line, column: 0))
        let oldText = textOf(section)
        let end = newCursor + oldText.u16Count - newText.u16Count
        guard newCursor <= lineStart + letter.lowerBound, end >= lineStart + letter.upperBound, end <= oldText.u16Count else { return false }
        return newText == oldText.u16Replacing(newCursor, end, with: "")
    }

    /// The line `chord` is on, or nil if there's no such chord
    private func chordLine(of chord: ChordPlace) -> ChordLine? {
        guard lines.indices.contains(chord.line), let line = lines[chord.line].line.chordLine, line.chords.indices.contains(chord.chordIndex) else { return nil }
        return line
    }

    /// The columns of the letter of `text` that `chord` is above, or nil if it's above a space or past the end
    private static func letterUnder(_ text: String, _ chord: PlacedChord) -> Range<Int>? {
        let ns = text as NSString
        guard chord.offset < ns.length else { return nil }
        let range = ns.rangeOfComposedCharacterSequence(at: chord.offset)
        guard !ns.substring(with: range).isBlankText else { return nil }
        // Kotlin counts an accent written as its own character apart from its letter
        let isPair = UTF16.isLeadSurrogate(ns.character(at: chord.offset)) && chord.offset + 1 < ns.length
        return chord.offset..<(chord.offset + (isPair ? 2 : 1))
    }

    public func renameChord(line: Int, chordIndex: Int, name: String) -> EditorContent {
        let clean = sanitizeChordName(name)
        guard !clean.isEmpty else { return self }
        return updateChordLine(line) { l in
            var l = l
            if l.chords.indices.contains(chordIndex) { l.chords[chordIndex].name = clean }
            return l
        }
    }

    /// Moves a chord by `delta` characters, pushing any chord it lands on (and those in the way of that one) further
    /// the same way; if one pushed left would go below column zero, nothing moves (`EditorContent.moveChord`)
    public func moveChord(line: Int, chordIndex: Int, delta: Int) -> EditorContent {
        updateChordLine(line) { l in
            var l = l
            guard let offsets = offsetsAfterMovingChord(l.chords.map(\.offset), chordIndex: chordIndex, delta: delta) else { return l }
            for i in l.chords.indices { l.chords[i].offset = offsets[i] }
            l.chords = l.chords.stableSorted(by: \.offset)
            return l
        }
    }

    public func removeChord(line: Int, chordIndex: Int) -> EditorContent {
        updateChordLine(line) { l in
            var l = l
            if l.chords.indices.contains(chordIndex) { l.chords.remove(at: chordIndex) }
            return l
        }
    }

    /// Put a heading such as `[Chorus]` at `line` (on it if it's empty, otherwise below it), followed by an empty
    /// line to write in. Returns the new content and the position of that empty line.
    public func insertSectionHeader(line: Int, name: String) -> (EditorContent, DocPosition) {
        let origin = textOrigin(line)
        let header = DocLine(line: .chord(ChordLine("[\(name)]")), origin: origin)
        let empty = DocLine(line: .chord(ChordLine("")), origin: origin)
        var newLines = lines
        let headerAt: Int
        if lines.indices.contains(line), lines[line].line.isBlankLine {
            newLines[line] = header
            headerAt = line
        } else {
            headerAt = indexBelow(line)
            newLines.insert(header, at: headerAt)
        }
        newLines.insert(empty, at: headerAt + 1)
        return (EditorContent(lines: newLines), DocPosition(line: headerAt + 1, column: 0))
    }

    /// Insert `staff` lines of tablature below `line`, or below its whole staff if it's in one. Returns the new content
    /// and the start of the staff.
    public func insertStaff(line: Int, staff: [String]) -> (EditorContent, DocPosition) {
        let at = indexBelow(line)
        let origin = lines.indices.contains(line) && lines[line].origin.inTab ? lines[line].origin : newTabBlock()
        var newLines = lines
        // staves without an empty line between them count as one, so writing in either would change both
        let gap = DocLine(line: .chord(ChordLine("")), origin: origin)
        let gapBefore = isStaffLine(at - 1) ? [gap] : []
        let gapAfter = isStaffLine(at) ? [gap] : []
        newLines.insert(contentsOf: gapBefore + staff.map { DocLine(line: .raw(RawLine($0)), origin: origin) } + gapAfter, at: at)
        return (EditorContent(lines: newLines), DocPosition(line: at + gapBefore.count, column: 0))
    }

    /// Where a line inserted below `line` goes: after the whole staff if `line` is in one
    private func indexBelow(_ line: Int) -> Int {
        var index = (line + 1).clamped(0, lines.count)
        if isStaffLine(line) { while isStaffLine(index) { index += 1 } }
        return index
    }

    /// Whether the line at `index` is tablature; false if there's no such line
    private func isStaffLine(_ index: Int) -> Bool {
        guard lines.indices.contains(index), case .raw(let raw) = lines[index].line else { return false }
        return TabMarkup.isTablatureLine(raw.text)
    }

    /// Put `removed` back at `index` of `afterRemoval`, the content just after it was removed, which may have been
    /// edited since. Returns where it is now too.
    public func restoreLines(index: Int, removed: [DocLine], afterRemoval: EditorContent) -> (EditorContent, Int) {
        let unchangedBefore = zip(lines, afterRemoval.lines).prefix { $0.0.line == $0.1.line }.count
        let at = index <= unchangedBefore ? index : max(lines.count - (afterRemoval.lines.count - index), unchangedBefore)
        return (EditorContent(lines: Array(lines[..<at]) + removed + Array(lines[at...])), at)
    }

    /// Replace the lines from `start` with `texts`, one for one, as tablature (raw lines)
    public func replaceLines(start: Int, texts: [String]) -> EditorContent {
        var newLines = lines
        for (i, text) in texts.enumerated() where newLines.indices.contains(start + i) {
            newLines[start + i].line = .raw(RawLine(text))
        }
        return EditorContent(lines: newLines)
    }

    /// The text of each line of the staff at `sectionIndex`, or nil if that isn't a staff
    private func staffLines(_ sectionIndex: Int) -> [String]? {
        guard sections.indices.contains(sectionIndex), sections[sectionIndex].kind == .staff else { return nil }
        return lines[sections[sectionIndex].start..<sections[sectionIndex].end].map(\.line.text)
    }

    /// Whether a staff other than the one at `sectionIndex` has notes written in it
    public func hasNotesOutside(sectionIndex: Int) -> Bool {
        sections.indices.contains { $0 != sectionIndex && (staffLines($0).map(TabStaff.hasNotes) ?? false) }
    }

    /// The staves at `sectionIndex`, or all of them if it's nil, with their strings renamed to `strings` (lowest first)
    public func renameStrings(to strings: [String], sectionIndex: Int?) -> EditorContent {
        EditorContent(lines: sections.indices.flatMap { index -> [DocLine] in
            let old = Array(lines[sections[index].start..<sections[index].end])
            guard sectionIndex == nil || sectionIndex == index, let texts = staffLines(index), let origin = old.first?.origin else { return old }
            return TabStaff.renameStrings(texts, to: strings).map { DocLine(line: .raw(RawLine($0)), origin: origin) }
        })
    }

    public func removeLines(start: Int, end: Int) -> EditorContent {
        guard start >= 0, start <= end, end <= lines.count else { return self }
        return EditorContent(lines: Array(lines[0..<start]) + Array(lines[end...]))
    }

    public func toDocument() -> TabDocument {
        guard let first = lines.first else { return .empty() }
        var blocks: [EditorBlock] = []
        var current: [EditorLine] = []
        var origin = first.origin
        for docLine in lines {
            if docLine.origin != origin {
                blocks.append(EditorBlock(inTab: origin.inTab, lines: current))
                current = []
                origin = docLine.origin
            }
            current.append(docLine.line)
        }
        blocks.append(EditorBlock(inTab: origin.inTab, lines: current))
        return TabDocument(blocks: blocks)
    }

    public static func fromDocument(_ document: TabDocument) -> EditorContent {
        EditorContent(lines: document.blocks.enumerated().flatMap { index, block in
            block.lines.map { DocLine(line: $0, origin: LineOrigin(block: index, inTab: block.inTab)) }
        })
    }

    public static func fromMarkup(_ content: String) -> EditorContent { fromDocument(TabMarkup.parse(content)) }

    private func updateChordLine(_ line: Int, _ transform: (ChordLine) -> ChordLine) -> EditorContent {
        guard lines.indices.contains(line), let chordLine = lines[line].line.chordLine else { return self }
        var newLines = lines
        newLines[line].line = .chord(transform(chordLine))
        return EditorContent(lines: newLines)
    }

    private func textOrigin(_ line: Int) -> LineOrigin { lines.indices.contains(line) ? lines[line].origin : neighbourOrigin(line) }

    private func neighbourOrigin(_ index: Int) -> LineOrigin {
        if lines.indices.contains(index - 1), lines[index - 1].origin.inTab { return lines[index - 1].origin }
        return newTabBlock()
    }

    /// A `[tab]` block no line is in yet
    private func newTabBlock() -> LineOrigin { LineOrigin(block: nextBlockId(), inTab: true) }

    /// Puts `line` in a `[tab]` block for its first chord: outside one the tab screen would put the chord between the
    /// words, not above them. A line that already has chords between its words stays as it is.
    private func chordsAbove(_ line: Int) -> EditorContent {
        guard lines.indices.contains(line), !lines[line].origin.inTab, lines[line].line.chordLine?.chords.isEmpty == true else { return self }
        var newLines = lines
        newLines[line].origin = newTabBlock()
        return EditorContent(lines: newLines)
    }

    private func nextBlockId() -> Int { (lines.map(\.origin.block).max() ?? -1) + 1 }

    /// A line that now looks like tablature becomes a raw line in a `[tab]` block, and a raw line that no longer
    /// does is read for chords again
    private func reclassify(_ docLine: DocLine) -> DocLine {
        switch docLine.line {
        case .chord(let line) where TabMarkup.isTablatureLine(line.text):
            let origin = docLine.origin.inTab ? docLine.origin : newTabBlock()
            return DocLine(line: .raw(RawLine(TabMarkup.serializeLine(docLine.line))), origin: origin)
        case .raw(let line) where !TabMarkup.isTablatureLine(line.text):
            return DocLine(line: TabMarkup.parseLine(line.text), origin: docLine.origin)
        default:
            return docLine
        }
    }

    private static func buildSections(_ lines: [DocLine]) -> [EditorSection] {
        var staff = lines.map { if case .raw(let raw) = $0.line { TabMarkup.isTablatureLine(raw.text) } else { false } }
        // empty lines between two staff lines join the staff
        var i = 0
        while i < lines.count {
            if !staff[i] && lines[i].line.isBlankLine && i > 0 && staff[i - 1] {
                var j = i
                while j < lines.count && !staff[j] && lines[j].line.isBlankLine { j += 1 }
                if j < lines.count && staff[j] { for k in i..<j { staff[k] = true } }
                i = j
            } else {
                i += 1
            }
        }
        var sections: [EditorSection] = []
        var start = 0
        if !lines.isEmpty {
            for index in 1...lines.count where index == lines.count || staff[index] != staff[start] {
                sections.append(EditorSection(kind: staff[start] ? .staff : .text, start: start, end: index))
                start = index
            }
        }
        if sections.last?.kind ?? .staff == .staff {
            sections.append(EditorSection(kind: .text, start: lines.count, end: lines.count))
        }
        return sections
    }

    public static func positionIn(_ text: String, firstLine: Int, offset: Int) -> DocPosition {
        let units = Array(text.utf16)
        let at = offset.clamped(0, units.count)
        var line = 0
        var lineStart = 0
        for i in 0..<at where units[i] == newline {
            line += 1
            lineStart = i + 1
        }
        return DocPosition(line: firstLine + line, column: at - lineStart)
    }

    /// Replace `old` lines with the lines of `newText`, moving each chord with the character it's above (see the
    /// Kotlin `EditorContent.editLines` for the rules)
    static func editLines(_ old: [DocLine], _ newText: String, _ newOrigin: LineOrigin, _ known: KnownEdit? = nil) -> [DocLine] {
        let oldText = old.map(\.line.text).joined(separator: "\n")
        if oldText == newText && !old.isEmpty { return old }
        let newTexts = newText.components(separatedBy: "\n")
        let pasted = known?.pasted ?? []
        if old.isEmpty {
            return newTexts.enumerated().map { i, text in
                DocLine(line: .chord(ChordLine(text, chords: chordsIn(pasted.indices.contains(i) ? pasted[i] : nil))), origin: newOrigin)
            }
        }

        let o = Array(oldText.utf16), n = Array(newText.utf16)
        let maxCommon = min(o.count, n.count)
        var prefix = 0
        while prefix < maxCommon && o[prefix] == n[prefix] { prefix += 1 }
        var suffix = 0
        while suffix < maxCommon - prefix && o[o.count - 1 - suffix] == n[n.count - 1 - suffix] { suffix += 1 }
        if let known {
            prefix = known.start
            suffix = o.count - known.end
        }
        let oldEnd = o.count - suffix
        let newEnd = n.count - suffix

        let start = positionIn(oldText, firstLine: 0, offset: prefix)
        let oldStop = positionIn(oldText, firstLine: 0, offset: oldEnd)
        let newStop = positionIn(newText, firstLine: 0, offset: newEnd)
        let first = start.line
        let replacedSpansLines = o[prefix..<oldEnd].contains(newline)
        let startsAtLineEnd = start.column == old[first].line.text.u16Count

        var chordsByLine = Array(repeating: [PlacedChord](), count: newStop.line - first + 1)
        func chordsOf(_ i: Int) -> [PlacedChord] { chordsIn(old[i]) }
        // typing at the end of a line puts the text under a chord there
        let endChordsStay = startsAtLineEnd && first == oldStop.line

        if known != nil {
            // its place is certain, so the chords around it can't be mistaken for ones in it
            chordsByLine[0] += chordsOf(first).filter { $0.offset < start.column || endChordsStay }
            if !endChordsStay {
                chordsByLine[chordsByLine.count - 1] += chordsOf(oldStop.line).filter { $0.offset >= oldStop.column }
                    .map { PlacedChord(offset: $0.offset - oldStop.column + newStop.column, name: $0.name) }
            }
            for (i, line) in pasted.enumerated() {
                chordsByLine[i] += chordsIn(line).map { PlacedChord(offset: $0.offset + (i == 0 ? start.column : 0), name: $0.name) }
            }
        } else if first == oldStop.line && first == newStop.line {
            chordsByLine[0] += shiftChords(oldText: old[first].line.text, newText: newTexts[first], chords: chordsOf(first))
        } else {
            for i in first...oldStop.line {
                for chord in chordsOf(i) {
                    if i == first && chord.offset < start.column {
                        chordsByLine[0].append(chord)
                    } else if i == first && startsAtLineEnd {
                        chordsByLine[0].append(chord)
                    } else if i == oldStop.line && chord.offset >= oldStop.column {
                        chordsByLine[chordsByLine.count - 1].append(PlacedChord(offset: chord.offset - oldStop.column + newStop.column, name: chord.name))
                    } else if !replacedSpansLines {
                        chordsByLine[0].append(PlacedChord(offset: start.column, name: chord.name))
                    }
                }
            }
        }

        let firstOrigin = old[first].origin
        let lastOrigin = old[oldStop.line].origin
        let keepsStart = !(old[first].line.text as NSString).substring(to: start.column).isBlankText
            || chordsOf(first).contains { $0.offset < start.column || startsAtLineEnd }
        let keepsEnd = !(old[oldStop.line].line.text as NSString).substring(from: oldStop.column).isBlankText
            || (!endChordsStay && chordsOf(oldStop.line).contains { $0.offset >= oldStop.column })
        func originOf(_ i: Int, _ line: EditorLine) -> LineOrigin {
            var kept: [LineOrigin] = []
            if i == first && keepsStart { kept.append(firstOrigin) }
            if i == newStop.line && keepsEnd { kept.append(lastOrigin) }
            if let origin = kept.first(where: \.inTab) ?? kept.first { return origin }
            // an empty line is only a gap, wherever it is
            if line.isBlankLine { return firstOrigin }
            if pasted.indices.contains(i - first), !pasted[i - first].origin.inTab {
                return firstOrigin.inTab ? LineOrigin(block: newOrigin.block + 1, inTab: false) : firstOrigin
            }
            return [firstOrigin, lastOrigin].first(where: \.inTab) ?? newOrigin
        }
        let middle = (first...newStop.line).map { i -> DocLine in
            let previous: EditorLine? = i <= oldStop.line && old.indices.contains(i) ? old[i].line : nil
            let chords = chordsByLine[i - first].stableSorted(by: \.offset)
            let line: EditorLine = previous?.isRaw == true && chords.isEmpty ? .raw(RawLine(newTexts[i])) : .chord(ChordLine(newTexts[i], chords: chords))
            return DocLine(line: line, origin: originOf(i, line))
        }
        return Array(old[0..<first]) + middle + Array(old[(oldStop.line + 1)...])
    }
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

/// `shiftChords`: move the chords of a line whose text changed, keeping each above the same character
func shiftChords(oldText: String, newText: String, chords: [PlacedChord]) -> [PlacedChord] {
    if oldText == newText { return chords }
    let o = Array(oldText.utf16), n = Array(newText.utf16)
    let maxCommon = min(o.count, n.count)
    var prefix = 0
    while prefix < maxCommon && o[prefix] == n[prefix] { prefix += 1 }
    var suffix = 0
    while suffix < maxCommon - prefix && o[o.count - 1 - suffix] == n[n.count - 1 - suffix] { suffix += 1 }
    let oldRegionEnd = o.count - suffix
    let delta = n.count - o.count
    return chords.map { chord in
        let newOffset: Int
        if chord.offset < prefix { newOffset = chord.offset }
        else if suffix == 0 && chord.offset >= o.count { newOffset = chord.offset }
        else if chord.offset >= oldRegionEnd { newOffset = chord.offset + delta }
        else { newOffset = prefix }
        return PlacedChord(offset: max(newOffset, 0), name: chord.name)
    }
}

// MARK: - Markup

/// `TabMarkup`: converts between stored tab markup and `TabDocument`
public enum TabMarkup {
    private static let chordStart = "{ch:"
    private static let chordEnd = "}"
    private static let tabStart = "[tab]"
    private static let tabEnd = "[/tab]"

    /// Whether `line` looks like guitar tablature, e.g. `e|-----0---|`
    public static func isTablatureLine(_ line: String) -> Bool { Rx.tablature.containsMatch(line) }

    public static func parse(_ content: String) -> TabDocument {
        let normalized = content.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
        var blocks: [EditorBlock] = []
        var blankLineBefore = false

        func addSegment(_ segment: String, inTab: Bool) {
            let trimmed = segment.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty {
                blankLineBefore = blankLineBefore || hasBlankLine(segment)
                return
            }
            blankLineBefore = blankLineBefore || hasBlankLine(String(segment.prefix { $0.isWhitespace }))
            let lines = trimmed.components(separatedBy: "\n").map(parseLine)
            blocks.append(EditorBlock(inTab: inTab, lines: blankLineBefore && !blocks.isEmpty ? [.chord(ChordLine(""))] + lines : lines))
            blankLineBefore = hasBlankLine(String(segment.reversed().prefix { $0.isWhitespace }.reversed()))
        }

        let ns = normalized as NSString
        var lastIndex = 0
        for match in Rx.tabBlock.matches(in: normalized, range: NSRange(location: 0, length: ns.length)) {
            addSegment(ns.substring(with: NSRange(location: lastIndex, length: match.range.location - lastIndex)), inTab: false)
            addSegment(ns.substring(with: match.range(at: 1)), inTab: true)
            lastIndex = match.range.location + match.range.length
        }
        addSegment(ns.substring(from: lastIndex), inTab: false)
        return blocks.isEmpty ? .empty() : TabDocument(blocks: blocks)
    }

    /// Convert a document to markup. Each lyric line in a `[tab]` block gets its own wrapper; runs of raw lines
    /// (tablature) share one.
    public static func serialize(_ document: TabDocument) -> String {
        var pieces: [String] = []
        var blankLineBefore = false

        func emit(_ piece: String, blankBefore: Bool) {
            if (blankLineBefore || blankBefore) && !pieces.isEmpty { pieces.append("") }
            pieces.append(piece)
            blankLineBefore = false
        }

        for block in document.blocks {
            if block.inTab {
                let (groups, blankAfter) = groupTabLines(block.lines)
                for group in groups {
                    emit(tabStart + group.lines.map(serializeLine).joined(separator: "\n") + tabEnd, blankBefore: group.blankBefore)
                }
                blankLineBefore = blankLineBefore || blankAfter
            } else {
                guard let first = block.lines.firstIndex(where: { !$0.isBlankLine }), let last = block.lines.lastIndex(where: { !$0.isBlankLine }) else {
                    blankLineBefore = true
                    continue
                }
                emit(block.lines[first...last].map(serializeLine).joined(separator: "\n"), blankBefore: first > 0)
                blankLineBefore = last < block.lines.count - 1
            }
        }
        return pieces.joined(separator: "\n")
    }

    private final class TabLineGroup {
        let blankBefore: Bool
        var lines: [EditorLine] = []
        init(blankBefore: Bool) { self.blankBefore = blankBefore }
    }

    private static func groupTabLines(_ lines: [EditorLine]) -> ([TabLineGroup], Bool) {
        var groups: [TabLineGroup] = []
        var rawRun: TabLineGroup?
        var chordsOnlyGroup: TabLineGroup?
        var blankLineBefore = false

        func newGroup(_ line: EditorLine) -> TabLineGroup {
            let group = TabLineGroup(blankBefore: blankLineBefore)
            group.lines.append(line)
            groups.append(group)
            blankLineBefore = false
            return group
        }

        for (index, line) in lines.enumerated() {
            let pendingChordsOnly = chordsOnlyGroup
            chordsOnlyGroup = nil
            if line.isBlankLine {
                let nextLine = lines[(index + 1)...].first { !$0.isBlankLine }
                if let run = rawRun, nextLine?.isRaw == true {
                    run.lines.append(line)
                } else {
                    rawRun = nil
                    blankLineBefore = true
                }
            } else if line.isRaw {
                if let run = rawRun { run.lines.append(line) } else { rawRun = newGroup(line) }
            } else if let pending = pendingChordsOnly, !isChordsOnly(line) {
                rawRun = nil
                pending.lines.append(line)
            } else {
                rawRun = nil
                let group = newGroup(line)
                if isChordsOnly(line) { chordsOnlyGroup = group }
            }
        }
        return (groups, blankLineBefore)
    }

    private static func isChordsOnly(_ line: EditorLine) -> Bool {
        guard let chordLine = line.chordLine else { return false }
        return chordLine.text.isBlankText && !chordLine.chords.isEmpty
    }

    static func parseLine(_ line: String) -> EditorLine {
        if isTablatureLine(line) || hasUnclosedChordTag(line) { return .raw(RawLine(line)) }
        let ns = line as NSString
        var text = ""
        var chords: [PlacedChord] = []
        var index = 0
        while true {
            let start = ns.range(of: chordStart, range: NSRange(location: index, length: ns.length - index)).location
            if start == NSNotFound { break }
            let afterStart = start + (chordStart as NSString).length
            let end = ns.range(of: chordEnd, range: NSRange(location: afterStart, length: ns.length - afterStart)).location
            text += ns.substring(with: NSRange(location: index, length: start - index))
            chords.append(PlacedChord(offset: text.u16Count, name: ns.substring(with: NSRange(location: afterStart, length: end - afterStart))))
            index = end + (chordEnd as NSString).length
        }
        text += ns.substring(from: index)
        return .chord(ChordLine(text, chords: chords))
    }

    static func serializeLine(_ line: EditorLine) -> String {
        switch line {
        case .raw(let raw):
            return raw.text
        case .chord(let chordLine):
            let maxOffset = chordLine.chords.map(\.offset).max() ?? 0
            let result = NSMutableString(string: chordLine.text.u16PadEnd(maxOffset))
            // insert from the right so earlier offsets stay valid; reversed so same-offset chords keep their order
            for chord in chordLine.chords.stableSorted(by: \.offset).reversed() {
                result.insert(chordStart + chord.name + chordEnd, at: chord.offset)
            }
            return result as String
        }
    }

    private static func hasUnclosedChordTag(_ line: String) -> Bool {
        let ns = line as NSString
        var index = 0
        while true {
            let start = ns.range(of: chordStart, range: NSRange(location: index, length: ns.length - index)).location
            if start == NSNotFound { return false }
            let afterStart = start + (chordStart as NSString).length
            let end = ns.range(of: chordEnd, range: NSRange(location: afterStart, length: ns.length - afterStart)).location
            if end == NSNotFound { return true }
            index = end + 1
        }
    }

    private static func hasBlankLine(_ whitespace: String) -> Bool { Rx.blankLine.containsMatch(whitespace) }
}

// MARK: - Tablature staff

/// `StaffCursor`: `line` of a staff section, `column` characters in
public struct StaffCursor: Hashable, Sendable {
    public var line: Int
    public var column: Int
    public init(line: Int, column: Int) { self.line = line; self.column = column }
}

/// `StaffEdit`: a staff section after a change, and where the cursor is
public struct StaffEdit: Hashable, Sendable {
    public var lines: [String]
    public var cursor: StaffCursor
}

/// `TabStaff`: editing tablature as a grid. Changes to a column apply to every string of its staff, so it stays
/// aligned. Nothing assumes six strings.
public enum TabStaff {
    private static let filler: Character = "-"
    private static let bar: Character = "|"

    /// Symbols a cell can hold besides fret numbers: hammer-on, pull-off, slides, bend, release, vibrato, muted
    public static let symbols = "hp/\\br~x"

    /// Whether `line` is a string of a staff (`TablatureTranspose.isStaffLine`)
    public static func isStringLine(_ line: String) -> Bool { StaffLine.isStaffLine(line) }

    /// The names to write at the start of each string, highest first, from the tuning's strings (lowest first)
    public static func stringNames(_ strings: [String]) -> [String] {
        var names = Array(strings.reversed())
        if names.count > 1 && names.dropFirst().contains(where: { $0.caseInsensitiveCompare(names[0]) == .orderedSame }) {
            names[0] = names[0].lowercased()
        }
        let width = names.map(\.u16Count).max() ?? 0
        return names.map { $0.u16PadEnd(width) }
    }

    public static func emptyStaff(_ names: [String], width: Int = 24) -> [String] {
        names.map { $0 + String(bar) + String(repeating: filler, count: width) + String(bar) }
    }

    /// The first column of `line` that holds notes: just after the bar following the string name
    public static func firstColumn(_ line: String) -> Int {
        let i = line.u16IndexOf("|")
        return i == -1 ? 0 : i + 1
    }

    public static func staffOf(_ lines: [String], _ line: Int) -> ClosedRange<Int> {
        guard lines.indices.contains(line), isStringLine(lines[line]) else { return line...line }
        var first = line
        while first > 0 && isStringLine(lines[first - 1]) { first -= 1 }
        var last = line
        while last < lines.count - 1 && isStringLine(lines[last + 1]) { last += 1 }
        return first...last
    }

    /// Whether anything is written on the strings in `lines`, besides dashes and bars
    public static func hasNotes(_ lines: [String]) -> Bool {
        lines.contains { isStringLine($0) && $0.dropFirst(firstColumn($0)).contains { $0.isLetter || $0.isNumber } }
    }

    /// `lines` with each staff's strings named after `strings` (lowest first), counted from the lowest one. Simpler than
    /// Kotlin's, which also knows staves with only some of the strings: only the fakes run this.
    public static func renameStrings(_ lines: [String], to strings: [String]) -> [String] {
        let names = stringNames(strings)
        var renamed: [String] = []
        var i = 0
        while i < lines.count {
            let staff = Array(lines[staffOf(lines, i)])
            i += staff.count
            guard isStringLine(staff[0]) else {
                renamed += staff
                continue
            }
            let bodies = staff.map { String(bar) + $0.dropFirst(firstColumn($0)) }
            let empty = String(bodies[0].map { $0 == bar ? bar : filler })
            let kept = Array(repeating: empty, count: max(0, names.count - bodies.count)) + bodies.suffix(names.count)
            renamed += zip(names, kept).map { $0 + $1 }
        }
        return renamed
    }

    public static func clamp(_ lines: [String], _ cursor: StaffCursor) -> StaffCursor {
        guard !lines.isEmpty else { return StaffCursor(line: 0, column: 0) }
        let line = cursor.line.clamped(0, lines.count - 1)
        let text = lines[line]
        let last = max(lastColumn(text), firstColumn(text))
        return StaffCursor(line: line, column: cursor.column.clamped(firstColumn(text), last))
    }

    public static func writeFret(_ lines: [String], _ cursor: StaffCursor, _ fret: Int) -> StaffEdit { write(lines, cursor, String(max(fret, 0))) }
    public static func writeSymbol(_ lines: [String], _ cursor: StaffCursor, _ symbol: Character) -> StaffEdit { write(lines, cursor, String(symbol)) }
    public static func clear(_ lines: [String], _ cursor: StaffCursor) -> StaffEdit { write(lines, cursor, String(filler)) }
    public static func insertColumn(_ lines: [String], _ cursor: StaffCursor) -> StaffEdit { insert(lines, cursor, filler) }

    public static func addBar(_ lines: [String], _ cursor: StaffCursor) -> StaffEdit {
        var edit = insert(lines, cursor, bar)
        edit.cursor.column += 1
        return edit
    }

    public static func deleteColumn(_ lines: [String], _ cursor: StaffCursor) -> StaffEdit {
        let at = clamp(lines, cursor)
        let staff = staffOf(lines, at.line)
        // keep at least one column to write in
        if lastColumn(lines[at.line]) <= firstColumn(lines[at.line]) { return StaffEdit(lines: lines, cursor: at) }
        let newLines = lines.enumerated().map { i, line in
            staff.contains(i) && at.column < line.u16Count ? line.u16Replacing(at.column, at.column + 1, with: "") : line
        }
        return StaffEdit(lines: newLines, cursor: clamp(newLines, at))
    }

    /// Move the cursor by `columns`, and by `strings` strings. Moving right past the last column adds one.
    public static func move(_ lines: [String], _ cursor: StaffCursor, columns: Int, strings: Int = 0) -> StaffEdit {
        let at = clamp(lines, cursor)
        var line = at.line
        let step = strings < 0 ? -1 : 1
        for _ in 0..<abs(strings) {
            var next = line + step
            while lines.indices.contains(next) && !isStringLine(lines[next]) { next += step }
            if lines.indices.contains(next) { line = next }
        }
        let target = StaffCursor(line: line, column: at.column + columns)
        if columns > 0 && isStringLine(lines[line]) && target.column > lastColumn(lines[line]) {
            return insertColumn(lines, StaffCursor(line: line, column: lastColumn(lines[line]) + 1))
        }
        return StaffEdit(lines: lines, cursor: clamp(lines, target))
    }

    /// The last column that holds notes: before the closing bar, if the line has one
    private static func lastColumn(_ line: String) -> Int {
        let trimmed = line.u16TrimEnd()
        let length = trimmed.u16Count
        return trimmed.hasSuffix(String(bar)) && length - 1 >= firstColumn(line) ? length - 2 : length - 1
    }

    private static func insert(_ lines: [String], _ cursor: StaffCursor, _ c: Character) -> StaffEdit {
        var at = clamp(lines, cursor)
        if cursor.column > at.column { at.column = cursor.column }
        let staff = staffOf(lines, at.line)
        let newLines = lines.enumerated().map { i, line in
            guard staff.contains(i) else { return line }
            return line.u16PadEnd(at.column).u16Replacing(at.column, at.column, with: String(c))
        }
        return StaffEdit(lines: newLines, cursor: StaffCursor(line: at.line, column: at.column))
    }

    private static func write(_ lines: [String], _ cursor: StaffCursor, _ value: String) -> StaffEdit {
        guard !lines.isEmpty else { return StaffEdit(lines: lines, cursor: StaffCursor(line: 0, column: 0)) }
        var current = lines
        let at = clamp(current, cursor)
        // the cursor is on a bar (or there's no room): make a column for the note
        let here = current[at.line].u16At(at.column)
        if here == nil || here == "|" {
            current = insert(current, at, filler).lines
        }
        var text = current[at.line]
        // writing over a two-digit fret clears its second digit
        if text.u16At(at.column)?.isAsciiDigit == true && text.u16At(at.column + 1)?.isAsciiDigit == true {
            text = text.u16Replacing(at.column + 1, at.column + 2, with: String(filler))
        }
        let cells = value.u16Count
        if cells > 1 {
            let next = text.u16At(at.column + 1)
            if next == nil || next != filler {
                // no room on this string: widen the column on every string
                current[at.line] = text
                current = insert(current, StaffCursor(line: at.line, column: at.column + 1), filler).lines
                text = current[at.line]
            }
        }
        text = text.u16Replacing(at.column, at.column + cells, with: value)
        current[at.line] = text
        return StaffEdit(lines: current, cursor: at)
    }
}

/// `TablatureTranspose.isStaffLine`: an optional string name, then only tab characters with at least two dashes
enum StaffLine {
    static func isStaffLine(_ line: String) -> Bool {
        var text = line
        if text.hasSuffix("\r") { text.removeLast() }
        if text.hasSuffix("[/tab]") { text.removeLast(6) }
        if text.hasPrefix("[tab]") { text.removeFirst(5) }
        text = Rx.chordTag.replace(in: text, with: "")
        let ns = text as NSString
        let from = Rx.stringName.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)).map { $0.range.location + $0.range.length } ?? 0
        let to = Rx.repeatMark.firstMatch(in: text, range: NSRange(location: from, length: ns.length - from)).map { $0.range.location + 1 } ?? ns.length
        let body = ns.substring(with: NSRange(location: from, length: to - from))
        return Rx.tabBody.matchesWhole(body) && body.filter { $0 == "-" }.count >= 2
    }
}

// MARK: - Helpers

private let newline = UInt16(UInt8(ascii: "\n"))

enum Rx {
    static let sectionHeader = re(#"\[[^\[\]]+\]"#)
    static let tablature = re(#"\|.*-{2,}|-{2,}.*\|"#)
    static let tabBlock = re(#"\[tab\](.*?)\[/tab\]"#, [.dotMatchesLineSeparators])
    static let blankLine = re(#"\n[ \t]*\n"#)
    static let chordTag = re(#"\{ch:[^}]*\}"#)
    static let stringName = re(#"^\s*[A-Ga-g][#b]?(?=[\s|:])"#)
    static let tabBody = re(#"^[-0-9|:hpbrstvxX/\\~()<>\[\].*=^PHBRST ]*$"#)
    static let repeatMark = re(#"\|\s*\(?\s*(?:[xX]\s*\d+|\d+\s*[xX])\s*\)?\s*$"#)

    private static func re(_ pattern: String, _ options: NSRegularExpression.Options = []) -> NSRegularExpression {
        // the patterns are constants, so a failure here is a programming error caught by the tests
        try! NSRegularExpression(pattern: pattern, options: options)
    }
}

extension NSRegularExpression {
    func containsMatch(_ s: String) -> Bool { firstMatch(in: s, range: NSRange(location: 0, length: (s as NSString).length)) != nil }
    func matchesWhole(_ s: String) -> Bool {
        guard let m = firstMatch(in: s, options: [.anchored], range: NSRange(location: 0, length: (s as NSString).length)) else { return false }
        return m.range.length == (s as NSString).length
    }
    func replace(in s: String, with template: String) -> String {
        stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: template)
    }
}

extension String {
    /// Length in UTF-16 code units, as Kotlin's `String.length`
    var u16Count: Int { utf16.count }
    var isBlankText: Bool { allSatisfy { $0.isWhitespace } }

    func u16At(_ i: Int) -> Character? {
        let ns = self as NSString
        guard i >= 0, i < ns.length else { return nil }
        return Character(ns.substring(with: NSRange(location: i, length: 1)))
    }

    func u16Replacing(_ from: Int, _ to: Int, with replacement: String) -> String {
        (self as NSString).replacingCharacters(in: NSRange(location: from, length: to - from), with: replacement)
    }

    func u16PadEnd(_ length: Int) -> String {
        let count = u16Count
        return count >= length ? self : self + String(repeating: " ", count: length - count)
    }

    func u16IndexOf(_ s: String) -> Int {
        let r = (self as NSString).range(of: s)
        return r.location == NSNotFound ? -1 : r.location
    }

    func u16TrimEnd() -> String {
        var s = self
        while let last = s.last, last.isWhitespace { s.removeLast() }
        return s
    }
}

extension Int {
    func clamped(_ low: Int, _ high: Int) -> Int { Swift.min(Swift.max(self, low), high) }
}

extension Array {
    /// A sort that keeps equal elements in order, as Kotlin's `sortedBy` does
    func stableSorted<T: Comparable>(by key: KeyPath<Element, T>) -> [Element] {
        enumerated().sorted { a, b in
            let ka = a.element[keyPath: key], kb = b.element[keyPath: key]
            return ka == kb ? a.offset < b.offset : ka < kb
        }.map(\.element)
    }
}

extension Character {
    var isAsciiDigit: Bool { ("0"..."9").contains(self) }
}
