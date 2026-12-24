import Foundation

// Port of data/tab/editor/EditorHistory.kt, for the fake editor

/// What the tab editor had at one moment, which undo and redo go back to
public struct EditorSnapshot: Hashable, Sendable {
    public let content: EditorContent
    /// Where the cursor or selection was, or nil if it wasn't placed
    public let selection: DocSelection?
    /// The markup, kept because writing `content` again can wrap lines differently from the tab it came from
    public let markup: String
    /// Whether the staff with the cursor was shown as text to type in
    public let staffAsText: Bool

    public init(content: EditorContent, selection: DocSelection?, markup: String, staffAsText: Bool = false) {
        self.content = content
        self.selection = selection
        self.markup = markup
        self.staffAsText = staffAsText
    }

    /// The text of the whole document, its lines joined with line breaks, in UTF-16 as Kotlin counts it
    fileprivate var text: [UInt16] { Array(content.lines.map(\.line.text).joined(separator: "\n").utf16) }

    /// The offset of the cursor (or the start of the selection) in `text`, or nil if it isn't placed
    fileprivate var cursorOffset: Int? {
        guard let start = selection?.start else { return nil }
        return content.lines.prefix(start.line).reduce(0) { $0 + $1.line.text.utf16.count + 1 } + start.column
    }
}

/// What undo and redo go back to in the tab editor
public struct EditorHistory: Hashable, Sendable {
    /// Letters typed or deleted one after another, which are undone together; `end` is the offset in the document of
    /// the last one
    private struct TypingRun: Hashable, Sendable { let isDeleting: Bool; let end: Int }

    /// How many edits can be undone
    public static let maxSteps = 100

    /// The editor before each edit that can be undone, oldest first
    private var undoSteps: [EditorSnapshot] = []
    /// The editor after each undone edit, the next to redo last
    private var redoSteps: [EditorSnapshot] = []
    /// The typing the next letter can join, or nil if it starts a step of its own
    private var run: TypingRun?

    public init() {}

    public var canUndo: Bool { !undoSteps.isEmpty }
    public var canRedo: Bool { !redoSteps.isEmpty }

    /// An edit to the editor as it was `before` is a step of its own
    public mutating func edited(before: EditorSnapshot) {
        undoSteps = (undoSteps + [before]).suffix(Self.maxSteps)
        joined()
    }

    /// An edit that's undone together with the last one
    public mutating func joined() {
        redoSteps = []
        run = nil
    }

    /// The text went from `before` to `after`: a step for each word typed, run of letters deleted, or paste. With
    /// `isComposing`, the keyboard is or was still composing a word, which it may insert or correct at once.
    public mutating func typed(before: EditorSnapshot, after: EditorSnapshot, isComposing: Bool) {
        let change = TextChange(before, after)
        let isDeleting = change.insertedCount == 0
        let wasSelected = before.selection.map { $0.start != $0.end } ?? false
        let isTyping = isDeleting ? !wasSelected : change.insertedCount == 1 || isComposing
        var joinsRun = false
        if let run, isTyping, !wasSelected, run.isDeleting == isDeleting {
            if isDeleting {
                joinsRun = change.start == run.end || change.end == run.end
            } else if change.start == change.end {
                joinsRun = change.start == run.end && !change.startsWord
            } else {
                joinsRun = isComposing && change.end <= run.end && !change.startsWord
            }
        }
        // a correction earlier in the word leaves the cursor after the word
        let lettersAfter = joinsRun ? max(0, (run?.end ?? 0) - change.end) : 0
        if joinsRun { joined() } else { edited(before: before) }
        run = isTyping ? TypingRun(isDeleting: isDeleting, end: change.start + change.insertedCount + lettersAfter) : nil
    }

    /// Goes back to before the last edit, given the editor as it is now, and returns the editor then; nil if there's
    /// nothing to undo
    public mutating func undo(current: EditorSnapshot) -> EditorSnapshot? {
        guard let step = undoSteps.popLast() else { return nil }
        redoSteps.append(current)
        run = nil
        return step
    }

    /// Makes the edit undone last again, given the editor as it is now, and returns the editor then; nil if there's
    /// nothing to redo
    public mutating func redo(current: EditorSnapshot) -> EditorSnapshot? {
        guard let step = redoSteps.popLast() else { return nil }
        undoSteps.append(current)
        run = nil
        return step
    }

    /// The one change that turns one text into another: what's from `start` to `end` was replaced
    private struct TextChange {
        let start: Int
        let end: Int
        let insertedCount: Int
        /// Whether a word begins in what was inserted
        let startsWord: Bool

        init(_ before: EditorSnapshot, _ after: EditorSnapshot) {
            let old = before.text
            let new = after.text
            let shorter = min(old.count, new.count)
            // the cursor tells which of several equal letters was typed or deleted
            let limit = min(shorter, before.cursorOffset ?? .max, after.cursorOffset ?? .max)
            var start = 0
            while start < limit && old[start] == new[start] { start += 1 }
            var unchangedAfter = 0
            while unchangedAfter < shorter - start && old[old.count - 1 - unchangedAfter] == new[new.count - 1 - unchangedAfter] { unchangedAfter += 1 }
            let end = old.count - unchangedAfter
            let inserted = new[start..<(new.count - unchangedAfter)]
            // correcting a word's first letter doesn't start another word
            let letters = Array((end == start ? new[max(0, start - 1)..<start] : []) + inserted)
            func isSpace(_ unit: UInt16) -> Bool { Unicode.Scalar(unit)?.properties.isWhitespace ?? false }
            self.start = start
            self.end = end
            insertedCount = inserted.count
            startsWord = inserted.contains(10) || zip(letters, letters.dropFirst()).contains { isSpace($0) && !isSpace($1) }
        }
    }
}
