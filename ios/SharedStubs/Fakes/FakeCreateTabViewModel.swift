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
        form.contentRevision = 1
        form.detailsRevision = 1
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

    /// `setContent`: replace the content, with the cursor at `cursor`, so the text editor shows it
    private func setContent(_ text: String, cursor: Int = 0) {
        form.content = text
        form.selectionStart = cursor
        form.selectionEnd = cursor
        form.contentRevision += 1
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
        let start = min(form.selectionStart, form.selectionEnd).clamped(0, ns.length)
        let end = max(form.selectionStart, form.selectionEnd).clamped(start, ns.length)
        setContent(ns.replacingCharacters(in: NSRange(location: start, length: end - start), with: text), cursor: start + text.utf16.count)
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

    // MARK: Visual editor state

    /// Set while taking in what a field reported, which it already shows, so it needs no new revision
    @ObservationIgnored private var takingInTyping = false

    /// `updateEditor`: every change the ViewModel makes itself goes up a revision
    private func updateEditor(_ change: (inout DocumentEditorState) -> Void) {
        var changed = form.editor
        change(&changed)
        if !takingInTyping && changed != form.editor { changed.revision = form.editor.revision + 1 }
        form.editor = changed
    }

    private var editor: EditorContent {
        get { form.editor.content }
        set { updateEditor { $0.content = newValue } }
    }

    private var editorSelection: DocSelection? {
        get { form.editor.selection }
        set { updateEditor { $0.selection = newValue } }
    }

    private var editorComposition: TextSelection? {
        get { form.editor.composition }
        set { updateEditor { $0.composition = newValue } }
    }

    private var editorFocusRequest: Int {
        get { form.editor.focusRequest }
        set { updateEditor { $0.focusRequest = newValue } }
    }

    private var fretPadOpen: Bool {
        get { form.editor.fretPadOpen }
        set { updateEditor { $0.fretPadOpen = newValue } }
    }

    private var staffAsText: Bool {
        get { form.editor.staffAsText }
        set { updateEditor { $0.staffAsText = newValue } }
    }

    // MARK: IDocumentEditorActions

    public func sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?) {
        guard let section = editor.sections[safe: sectionIndex] else { return }
        let textsBefore = editor.sections.map { editor.textOf($0) }
        let textChanged = text != textsBefore[sectionIndex]
        let stavesBefore = editor.sections.filter { $0.kind == .staff }.count
        // what the field reported is what it already shows, so it needs no new revision unless the edit changes more
        takingInTyping = true
        defer { takingInTyping = false }
        if textChanged { editor = editor.editSection(sectionIndex, text) }
        // the edited section's lines start where they did, so the field's selection maps onto them directly
        let start = EditorContent.positionIn(text, firstLine: section.start, offset: selection.min)
        editorSelection = DocSelection(start: start, end: EditorContent.positionIn(text, firstLine: section.start, offset: selection.max))
        editorComposition = composition
        fretPadOpen = false
        if section.kind == .text { staffAsText = false }
        if textChanged {
            writeEditorContent()
            // typing a line of tablature moves it into a staff of its own; the cursor goes with it, to keep typing
            if editor.sectionIndexOf(start) != sectionIndex {
                editorComposition = nil
                staffAsText = true
                editorFocusRequest += 1
            }
            let stavesAfter = editor.sections.filter { $0.kind == .staff }.count
            if stavesAfter > stavesBefore && form.tuning == nil && tuningRequest == nil { tuningRequest = .tablature }
        }
        // the edit reshaped the sections (tablature moved into a staff, say): every field shows the new content
        var expected = textsBefore
        expected[sectionIndex] = text
        if editor.sections.map({ editor.textOf($0) }) != expected || editor.sectionIndexOf(start) != sectionIndex {
            form.editor.revision += 1
        }
    }

    public func staffCellTapped(sectionIndex: Int, line: Int, column: Int) {
        guard let section = editor.sections[safe: sectionIndex], section.kind == .staff else { return }
        let lines = staffLines(section)
        lastDigit = nil
        guard lines.indices.contains(line), TabStaff.isStringLine(lines[line]) else {
            // a line that isn't a string of a staff can only be edited as text
            editStaffAsText(sectionIndex: sectionIndex)
            return
        }
        let cursor = TabStaff.clamp(lines, StaffCursor(line: line, column: column))
        editorSelection = DocSelection(start: DocPosition(line: section.start + cursor.line, column: cursor.column))
        editorComposition = nil
        staffAsText = false
        fretPadOpen = true
    }

    public func fretPadKey(key: FretPadKey) {
        guard let position = editorSelection?.start,
              let index = editor.sectionIndexOf(position),
              editor.sections[index].kind == .staff else { return }
        let section = editor.sections[index]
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
            editor = editor.replaceLines(start: section.start, texts: edit.lines)
            writeEditorContent()
        }
        editorSelection = DocSelection(start: DocPosition(line: section.start + edit.cursor.line, column: edit.cursor.column))
    }

    public func closeFretPad() {
        fretPadOpen = false
        lastDigit = nil
    }

    public func editStaffAsText(sectionIndex: Int) {
        guard let section = editor.sections[safe: sectionIndex] else { return }
        if let position = editorSelection?.start, editor.sectionIndexOf(position) == sectionIndex {} else {
            editorSelection = DocSelection(start: DocPosition(line: section.start, column: 0))
        }
        editorComposition = nil
        fretPadOpen = false
        staffAsText = true
        editorFocusRequest += 1
    }

    public func deleteStaff(sectionIndex: Int) {
        guard let section = editor.sections[safe: sectionIndex], section.kind == .staff else { return }
        fretPadOpen = false
        staffAsText = false
        editor = editor.removeLines(start: section.start, end: section.end)
        editorSelection = nil
        editorComposition = nil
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
        let (content, cursor) = editor.insertSectionHeader(line: cursorOrEnd().line, name: name)
        moveCursorAfterEdit(content, cursor)
    }

    public func insertTablature() {
        // the staff's strings are named after the tuning, so choose that first
        guard let tuning = form.tuning else { tuningRequest = .insertTablature; return }
        let staff = TabStaff.emptyStaff(TabStaff.stringNames(tuning.strings))
        let (content, cursor) = editor.insertStaff(line: cursorOrEnd().line, staff: staff)
        moveCursorAfterEdit(content, DocPosition(line: cursor.line, column: TabStaff.firstColumn(staff[0])))
        staffAsText = false
        fretPadOpen = true
        lastDigit = nil
    }

    // MARK: private

    private func staffLines(_ section: EditorSection) -> [String] { (section.start..<section.end).map { editor.lines[$0].line.text } }

    /// The cursor in the visual editor, or the end of the content if it hasn't been placed
    private func cursorOrEnd() -> DocPosition {
        if let start = editorSelection?.start { return start }
        let line = max(editor.lines.count - 1, 0)
        return DocPosition(line: line, column: editor.lines[safe: line]?.line.text.utf16.count ?? 0)
    }

    private func moveCursorAfterEdit(_ content: EditorContent, _ cursor: DocPosition) {
        editor = content
        editorSelection = DocSelection(start: cursor)
        editorComposition = nil
        editorFocusRequest += 1
        writeEditorContent()
    }

    private func editEditor(_ edit: (EditorContent) -> EditorContent) {
        editor = edit(editor)
        writeEditorContent()
    }

    /// Show `markup` in the visual editor
    private func startEditing(_ markup: String) {
        editor = EditorContent.fromMarkup(markup)
        editorSelection = nil
        editorComposition = nil
    }

    private func writeEditorContent() { setContent(TabMarkup.serialize(editor.toDocument())) }
}

extension Array {
    subscript(safe index: Int) -> Element? { indices.contains(index) ? self[index] : nil }
}
