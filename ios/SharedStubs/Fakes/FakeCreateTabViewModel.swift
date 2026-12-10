import Foundation
import Observation

/// Stands in for `CreateTabViewModel`, with its visual editor logic ported as is so the editor behaves as it does
/// on Android. Submitting adds the tab to the fake store.
@Observable
public final class FakeCreateTabViewModel: CreateTabViewModeling {
    private let store: FakeStore
    private let songId: String
    private var form = CreateTabUiState()
    private var original: String = ""

    /// `TuningRequest`: why the tuning sheet is open
    private enum TuningRequest { case tablature, insertTablature }
    private var tuningRequest: TuningRequest?

    /// The last digit written with the fret pad, which a second digit can join to make a two-digit fret
    private struct LastDigit { let cursor: StaffCursor; let digit: Int; let time: TimeInterval }
    @ObservationIgnored private var lastDigit: LastDigit?
    private static let twoDigitWindow: TimeInterval = 1
    private let clock: () -> TimeInterval

    public init(store: FakeStore = .shared, songId: String, tabId: String? = nil, editTabId: String? = nil, clock: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }) {
        self.store = store
        self.songId = songId
        self.clock = clock
        let song = store.tabs.values.first { $0.songId == songId }
        form.mode = editTabId != nil ? .suggestFix : tabId != nil ? .newVersion : .newTab
        let created = store.newSongs[songId]
        form.songName = song?.songName ?? created?.name ?? ""
        form.artistName = song?.artistName ?? created?.artist ?? ""
        if let prefill = (editTabId ?? tabId).flatMap({ store.tabs[$0] }) {
            form.content = prefill.content
            form.capo = prefill.capo
            form.difficulty = TabDifficulty(rawValue: prefill.difficulty) ?? .notSet
            form.tuning = TabTuning.allCases.first { $0.notes == prefill.tuning }
            if editTabId != nil { form.versionDescription = prefill.versionDescription }
        }
        original = form.content
        form.selectionStart = form.content.utf16.count
        form.selectionEnd = form.selectionStart
        startEditing(form.content)
    }

    public var state: CreateTabUiState {
        var state = form
        state.isSignedIn = store.isSignedIn
        state.fontStyle = store.settings.fontStyle
        state.askForTuning = tuningRequest != nil
        state.preview = TabContentParser.parse(form.content)
        var problems: [SubmitProblem] = []
        if form.songName.isEmpty || form.artistName.isEmpty { problems.append(.songNotLoaded) }
        if form.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { problems.append(.noContent) }
        if form.difficulty == .notSet { problems.append(.noDifficulty) }
        if form.tuning == nil { problems.append(.noTuning) }
        if !(0...24).contains(form.capo) { problems.append(.capoOutOfRange) }
        if form.versionDescription.count > 5000 { problems.append(.descriptionTooLong) }
        if form.summary.count > 500 { problems.append(.summaryTooLong) }
        if form.mode == .suggestFix && form.content == original { problems.append(.nothingChanged) }
        state.problems = problems
        return state
    }

    // MARK: CreateTabActions

    public func difficultyUpdated(difficulty: TabDifficulty) { form.difficulty = difficulty }
    public func capoUpdated(capo: Int) { form.capo = capo }

    public func contentUpdated(content: String, selectionStart: Int, selectionEnd: Int) {
        form.content = content
        form.selectionStart = selectionStart
        form.selectionEnd = selectionEnd
    }

    public func versionDescriptionUpdated(versionDescription: String) { form.versionDescription = versionDescription }
    public func summaryUpdated(summary: String) { form.summary = summary }

    public func tuningUpdated(tuning: TabTuning) {
        let request = tuningRequest
        form.tuning = tuning
        tuningRequest = nil
        if request == .insertTablature { insertTablature() }
    }

    public func tuningSheetClosed() { tuningRequest = nil }

    public func insertChord(chord: String) {
        guard !chord.isEmpty else { return }
        let text = "{ch:\(chord)}"
        let ns = form.content as NSString
        let start = form.selectionStart.clamped(0, ns.length)
        let end = form.selectionEnd.clamped(start, ns.length)
        contentUpdated(content: ns.replacingCharacters(in: NSRange(location: start, length: end - start), with: text), selectionStart: start + text.utf16.count, selectionEnd: start + text.utf16.count)
    }

    public func editorModeUpdated(mode: EditorMode) {
        if mode == .visual && form.editorMode != .visual { startEditing(form.content) }
        form.editorMode = mode
    }

    public func submitTab() {
        guard state.canSubmit else { return }
        form.submissionStatus = .loading
        let id = "user-" + UUID().uuidString.prefix(8).lowercased()
        store.tabs[id] = Tab(tabId: id, songId: songId, songName: form.songName, artistName: form.artistName, type: "Chords", status: "pending", versionDescription: form.versionDescription, difficulty: form.difficulty.rawValue, tuning: form.tuning?.notes ?? "E A D G B E", capo: form.capo, contributorUserName: "you", content: form.content)
        form.createdTabId = form.mode == .suggestFix ? nil : id
        form.hasPendingFix = form.mode == .suggestFix
        form.submissionStatus = .success
    }

    // MARK: IDocumentEditorActions

    public func sectionTextChanged(sectionIndex: Int, text: String, selectionStart: Int, selectionEnd: Int) {
        let editor = form.editor
        guard editor.sections.indices.contains(sectionIndex) else { return }
        let section = editor.sections[sectionIndex]
        let textChanged = text != editor.textOf(section)
        let stavesBefore = editor.sections.filter { $0.kind == .staff }.count
        if textChanged { form.editor = editor.editSection(sectionIndex, text) }
        // the edited section's lines start where they did, so the field's selection maps onto them directly
        let start = EditorContent.positionIn(text, firstLine: section.start, offset: min(selectionStart, selectionEnd))
        let end = EditorContent.positionIn(text, firstLine: section.start, offset: max(selectionStart, selectionEnd))
        form.editorSelection = DocSelection(start: start, end: end)
        form.fretPadOpen = false
        if section.kind == .text { form.staffAsText = false }
        guard textChanged else { return }
        writeEditorContent()
        // typing a line of tablature moves it into a staff of its own; the cursor goes with it, to keep typing
        if form.editor.sectionIndexOf(start) != sectionIndex {
            form.staffAsText = true
            form.editorFocusRequest += 1
        }
        let stavesAfter = form.editor.sections.filter { $0.kind == .staff }.count
        if stavesAfter > stavesBefore && form.tuning == nil && tuningRequest == nil { tuningRequest = .tablature }
    }

    public func staffCellTapped(sectionIndex: Int, line: Int, column: Int) {
        guard let section = form.editor.sections[safe: sectionIndex], section.kind == .staff else { return }
        let lines = staffLines(section)
        lastDigit = nil
        guard lines.indices.contains(line), TabStaff.isStringLine(lines[line]) else {
            // a line that isn't a string of a staff can only be edited as text
            editStaffAsText(sectionIndex: sectionIndex)
            return
        }
        let cursor = TabStaff.clamp(lines, StaffCursor(line: line, column: column))
        form.editorSelection = DocSelection(start: DocPosition(line: section.start + cursor.line, column: cursor.column))
        form.staffAsText = false
        form.fretPadOpen = true
    }

    public func fretPadKey(key: FretPadKey) {
        guard let position = form.editorSelection?.start,
              let index = form.editor.sectionIndexOf(position),
              form.editor.sections[index].kind == .staff else { return }
        let section = form.editor.sections[index]
        let lines = staffLines(section)
        let cursor = StaffCursor(line: position.line - section.start, column: position.column)
        let edit: StaffEdit
        switch key {
        case .digit(let digit):
            let now = clock()
            // a second digit tapped quickly on the same cell makes a two-digit fret
            if let previous = lastDigit, previous.cursor == cursor, now - previous.time < Self.twoDigitWindow, (1...2).contains(previous.digit) {
                lastDigit = nil
                edit = TabStaff.writeFret(lines, cursor, previous.digit * 10 + digit)
            } else {
                lastDigit = LastDigit(cursor: cursor, digit: digit, time: now)
                edit = TabStaff.writeFret(lines, cursor, digit)
            }
        case .symbol(let symbol): edit = TabStaff.writeSymbol(lines, cursor, symbol)
        case .clear: edit = TabStaff.clear(lines, cursor)
        case .left: edit = TabStaff.move(lines, cursor, columns: -1)
        case .right: edit = TabStaff.move(lines, cursor, columns: 1)
        case .up: edit = TabStaff.move(lines, cursor, columns: 0, strings: -1)
        case .down: edit = TabStaff.move(lines, cursor, columns: 0, strings: 1)
        case .insertColumn: edit = TabStaff.insertColumn(lines, cursor)
        case .deleteColumn: edit = TabStaff.deleteColumn(lines, cursor)
        case .bar: edit = TabStaff.addBar(lines, cursor)
        }
        if case .digit = key {} else { lastDigit = nil }
        if edit.lines != lines {
            form.editor = form.editor.replaceLines(start: section.start, texts: edit.lines)
            writeEditorContent()
        }
        form.editorSelection = DocSelection(start: DocPosition(line: section.start + edit.cursor.line, column: edit.cursor.column))
    }

    public func closeFretPad() {
        form.fretPadOpen = false
        lastDigit = nil
    }

    public func editStaffAsText(sectionIndex: Int) {
        guard let section = form.editor.sections[safe: sectionIndex] else { return }
        if let position = form.editorSelection?.start, form.editor.sectionIndexOf(position) == sectionIndex {} else {
            form.editorSelection = DocSelection(start: DocPosition(line: section.start, column: 0))
        }
        form.fretPadOpen = false
        form.staffAsText = true
        form.editorFocusRequest += 1
    }

    public func deleteStaff(sectionIndex: Int) {
        guard let section = form.editor.sections[safe: sectionIndex], section.kind == .staff else { return }
        form.fretPadOpen = false
        form.staffAsText = false
        form.editor = form.editor.removeLines(start: section.start, end: section.end)
        form.editorSelection = nil
        writeEditorContent()
    }

    public func addChord(line: Int, column: Int, name: String) { editEditor { $0.addChord(line: line, column: column, name: name) } }

    public func addChordAtCursor(name: String) {
        let cursor = cursorOrEnd()
        editEditor { $0.addChord(line: cursor.line, column: cursor.column, name: name) }
    }

    public func renameChord(line: Int, chordIndex: Int, name: String) { editEditor { $0.renameChord(line: line, chordIndex: chordIndex, name: name) } }
    public func moveChord(line: Int, chordIndex: Int, delta: Int) { editEditor { $0.moveChord(line: line, chordIndex: chordIndex, delta: delta) } }
    public func removeChord(line: Int, chordIndex: Int) { editEditor { $0.removeChord(line: line, chordIndex: chordIndex) } }

    public func insertSectionHeader(name: String) {
        let (content, cursor) = form.editor.insertSectionHeader(line: cursorOrEnd().line, name: name)
        moveCursorAfterEdit(content, cursor)
    }

    public func insertTablature() {
        // the staff's strings are named after the tuning, so choose that first
        guard let tuning = form.tuning else { tuningRequest = .insertTablature; return }
        let staff = TabStaff.emptyStaff(TabStaff.stringNames(tuning.strings))
        let (content, cursor) = form.editor.insertStaff(line: cursorOrEnd().line, staff: staff)
        moveCursorAfterEdit(content, DocPosition(line: cursor.line, column: TabStaff.firstColumn(staff[0])))
        form.staffAsText = false
        form.fretPadOpen = true
        lastDigit = nil
    }

    // MARK: private

    private func staffLines(_ section: EditorSection) -> [String] { (section.start..<section.end).map { form.editor.lines[$0].line.text } }

    /// The cursor in the visual editor, or the end of the content if it hasn't been placed
    private func cursorOrEnd() -> DocPosition {
        if let start = form.editorSelection?.start { return start }
        let line = max(form.editor.lines.count - 1, 0)
        return DocPosition(line: line, column: form.editor.lines[safe: line]?.line.text.utf16.count ?? 0)
    }

    private func moveCursorAfterEdit(_ content: EditorContent, _ cursor: DocPosition) {
        form.editor = content
        form.editorSelection = DocSelection(start: cursor)
        form.editorFocusRequest += 1
        writeEditorContent()
    }

    private func editEditor(_ edit: (EditorContent) -> EditorContent) {
        form.editor = edit(form.editor)
        writeEditorContent()
    }

    private func startEditing(_ markup: String) {
        form.editor = EditorContent.fromMarkup(markup)
        form.editorSelection = nil
    }

    private func writeEditorContent() {
        let markup = TabMarkup.serialize(form.editor.toDocument())
        contentUpdated(content: markup, selectionStart: markup.utf16.count, selectionEnd: markup.utf16.count)
    }
}

extension Array {
    subscript(safe index: Int) -> Element? { indices.contains(index) ? self[index] : nil }
}
