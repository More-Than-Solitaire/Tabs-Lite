import Foundation
import Observation

/// Stands in for `CreateTabViewModel`, with its visual editor logic ported as is so the editor behaves as it does
/// on Android. The song picker searches the fake store's songs, and submitting adds the tab (and a new song) to it.
@Observable
public final class FakeCreateTabViewModel: CreateTabViewModeling {
    private let store: FakeStore
    /// The song the tab is for; nil while none is picked, or the picked song is new and not added yet
    private var songId: String?
    /// The tab a fix is for, or the user's own tab being changed in place
    private let editTabId: String?
    private var form = CreateTabUiState()
    private var original: String = ""
    /// The name and artist of the song the editor opened for, which `retrySongDetails` fills in
    private var songDetails = (name: "", artist: "")

    /// `TuningRequest`: why the tuning sheet is open
    private enum TuningRequest { case tablature, insertTablature }
    private var tuningRequest: TuningRequest?

    /// The last digit written with the fret pad, which a second digit can join to make a two-digit fret
    private struct LastDigit { let cursor: StaffCursor; let digit: Int; let time: TimeInterval }
    @ObservationIgnored private var lastDigit: LastDigit?
    private static let twoDigitWindow: TimeInterval = 1
    private let clock: () -> TimeInterval

    public init(store: FakeStore = .shared, songId: String?, tabId: String? = nil, editTabId: String? = nil, editOwn: Bool = false, songQuery: String? = nil, draft: String? = nil, clock: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }) {
        self.store = store
        self.songId = songId
        self.editTabId = editTabId
        self.clock = clock
        form.mode = editTabId != nil ? (editOwn ? .editOwn : .suggestFix) : tabId != nil ? .newVersion : .newTab
        form.canChangeSong = form.mode == .newTab
        form.canChangeType = form.mode == .newTab || form.mode == .newVersion
        form.showTabGuideCard = form.canChangeType
        // the limits are Kotlin's (`FixLimit.of`), so the fakes' tabs all have the usual one
        if form.mode == .suggestFix { form.fixLimit = .anyMistake }
        if let songId {
            let song = store.tabs.values.first { $0.songId == songId }
            let created = store.newSongs[songId]
            songDetails = (song?.songName ?? created?.name ?? "", song?.artistName ?? created?.artist ?? "")
            form.songLoadFailed = store.songLoadFails
            if !store.songLoadFails { showSongDetails() }
        } else if let songQuery, !songQuery.trimmingCharacters(in: .whitespaces).isEmpty {
            form.songPicker.query = songQuery
            form.songPicker.newSongName = songQuery
            form.songPicker.revision += 1
            searchSongs(songQuery)
        }
        if let prefill = (editTabId ?? tabId).flatMap({ store.tabs[$0] }) {
            form.content = prefill.content
            form.capo = prefill.capo
            form.difficulty = TabDifficulty(rawValue: prefill.difficulty) ?? .notSet
            form.kind = NewTabKind.of(prefill.tabType, instrumentId: prefill.instrument)
            form.type = editTabId != nil ? prefill.tabType ?? .chords : form.kind.type
            // a fix keeps a tuning that doesn't fit its type, for the review sheet to flag; a new version drops it
            let tuning = TabTuning.allCases.first { $0.notes == prefill.tuning }
            form.tuning = tunings.isEmpty || (editTabId == nil && !tunings.contains { $0 == tuning }) ? nil : tuning
            if editTabId != nil { form.versionDescription = prefill.versionDescription }
        }
        original = form.content
        // the fakes keep only a draft's first line
        if let draft = store.drafts.first(where: { $0.editor == draft }) {
            form.isSavedDraft = true
            if form.mode == .newTab { form.content = draft.firstLine }
            if store.tabsChangedSinceDrafts && editTabId != nil {
                form.tabChangedSinceDraft = true
                form.content += "\n\n[Outro]\n" + draft.firstLine
            }
        }
        form.detailsRevision = 1
        startEditing(form.content)
    }

    public var state: CreateTabUiState {
        var state = form
        state.isSignedIn = store.isSignedIn
        state.fontStyle = store.settings.fontStyle
        state.askForTuning = tuningRequest != nil
        state.tunings = tunings
        state.preview = TabContentParser.parse(form.content)
        var problems: [SubmitProblem] = []
        if songId == nil && !form.songIsNew { problems.append(.noSong) }
        else if form.songName.isEmpty || form.artistName.isEmpty { problems.append(.songNotLoaded) }
        if form.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { problems.append(.noContent) }
        if form.difficulty == .notSet { problems.append(.noDifficulty) }
        if !tunings.isEmpty && form.tuning == nil { problems.append(.noTuning) }
        if let tuning = form.tuning, !tunings.contains(tuning) { problems.append(.tuningDoesNotFitType) }
        if !CreateTabUiState.capoRange.contains(form.capo) { problems.append(.capoOutOfRange) }
        if form.mode == .newVersion && form.versionDescription.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { problems.append(.noDescription) }
        if form.versionDescription.count > 5000 { problems.append(.descriptionTooLong) }
        if form.summary.count > 500 { problems.append(.summaryTooLong) }
        if (form.mode == .suggestFix || form.mode == .editOwn) && form.content == original { problems.append(.nothingChanged) }
        state.problems = problems
        state.draftsToOffer = form.mode == .newTab && !form.isSavedDraft && form.content.isEmpty ? store.drafts.count : 0
        // `FixSize` is Kotlin's; losing half of the tab is enough to show the offer
        state.isBigFix = form.mode == .suggestFix && form.content.count * 2 < original.count
        return state
    }

    /// The tunings the tab can have: its kind's, or for a fix or the user's own tab, its type's
    private var tunings: [TabTuning] { form.canChangeType ? form.kind.tunings : TabTuning.forType(form.type) }

    // MARK: CreateTabActions

    public func dismissTabGuideCard() { form.showTabGuideCard = false }
    /// The fakes don't save drafts, so the new version opens with the tab as it is
    public func makeNewVersion(openReview: Bool) {
        guard form.mode == .suggestFix, let songId, let editTabId else { return }
        form.newVersionOf = NewVersionOf(songId: songId, tabId: editTabId, openReview: openReview)
    }
    public func retryTabLoad() {}
    public func retrySongDetails() {
        guard form.songLoadFailed else { return }
        form.songLoadFailed = false
        showSongDetails()
    }
    private func showSongDetails() {
        form.songName = songDetails.name
        form.artistName = songDetails.artist
    }
    public func loadLatestVersion() {
        guard form.tabChangedSinceDraft else { return }
        form.tabChangedSinceDraft = false
        form.isSavedDraft = false
        form.content = original
        form.detailsRevision += 1
        startEditing(original)
    }
    public func difficultyUpdated(difficulty: TabDifficulty) { form.difficulty = difficulty }
    public func kindUpdated(kind: NewTabKind) {
        guard form.canChangeType else { return }
        form.kind = kind
        form.type = kind.type
        if let tuning = form.tuning, !kind.tunings.contains(tuning) { form.tuning = nil }
    }
    public func capoUpdated(capo: Int) { form.capo = capo }

    public func versionDescriptionUpdated(versionDescription: String) { form.versionDescription = versionDescription }
    public func summaryUpdated(summary: String) { form.summary = summary }
    public func keepPrivateUpdated(keepPrivate: Bool) { form.keepPrivate = keepPrivate }

    public func tuningUpdated(tuning: TabTuning) {
        guard tunings.contains(tuning) else { return }
        let request = tuningRequest
        form.tuning = tuning
        tuningRequest = nil
        if request == .insertTablature { insertTablature() }
    }

    public func tuningSheetClosed() { tuningRequest = nil }

    /// `tuningToSend`: none for drums, which have no tuning
    private var tuningToSend: String? { tunings.isEmpty ? TabTuning.noTuning : form.tuning?.notes }

    // MARK: Song picker

    public func songQueryUpdated(query: String) {
        guard query != form.songPicker.query else { return }
        form.songPicker.query = query
        searchSongs(query)
    }

    /// Search the store's songs (and those added with tabs) at once; the Kotlin ViewModel waits for typing to pause
    private func searchSongs(_ query: String) {
        let trimmed = query.trimmingCharacters(in: .whitespaces)
        guard trimmed.count >= 2 else {
            form.songPicker.results = []
            form.songPicker.searchState = .notStarted
            return
        }
        var seen = Set<String>()
        let known = store.tabs.values.sorted { $0.votes > $1.votes }.map { SongChoice(songId: $0.songId, songName: $0.songName, artistName: $0.artistName) }
            + store.newSongs.map { SongChoice(songId: $0.key, songName: $0.value.name, artistName: $0.value.artist) }
        form.songPicker.results = known.filter { $0.songName.localizedCaseInsensitiveContains(trimmed) && seen.insert($0.songId).inserted }
        form.songPicker.searchState = .success
    }

    public func songPicked(song: SongChoice) {
        guard form.mode == .newTab else { return }
        songId = song.songId
        form.songName = song.songName
        form.artistName = song.artistName
        form.songIsNew = false
    }

    public func newSongUpdated(songName: String, artistName: String, genre: SongGenre) {
        form.songPicker.newSongName = songName
        form.songPicker.newSongArtist = artistName
        form.songPicker.newSongGenre = genre
        let artist = artistName.trimmingCharacters(in: .whitespaces)
        let known = store.tabs.values.contains { $0.artistName.caseInsensitiveCompare(artist) == .orderedSame }
            || store.newSongs.values.contains { $0.artist.caseInsensitiveCompare(artist) == .orderedSame }
        form.songPicker.artistMatch = artist.isEmpty ? .unknown : known ? .existing : .new
    }

    public func newSongPicked() {
        guard form.mode == .newTab, form.songPicker.canPickNewSong else { return }
        songId = nil
        form.songName = form.songPicker.newSongName.trimmingCharacters(in: .whitespaces)
        form.artistName = form.songPicker.newSongArtist.trimmingCharacters(in: .whitespaces)
        form.songIsNew = true
    }

    public func submitTab() {
        guard state.canSubmit, form.submissionStatus != .loading else { return }
        form.submissionStatus = .loading
        // the user's own tab is changed in place
        if form.mode == .editOwn, let editTabId, var tab = store.tabs[editTabId] {
            tab.content = form.content
            tab.versionDescription = form.versionDescription
            tab.difficulty = form.difficulty.rawValue
            tab.tuning = tuningToSend ?? tab.tuning
            tab.capo = form.capo
            store.tabs[editTabId] = tab
            form.submissionStatus = .success
            return
        }
        // a new song is only added along with its tab
        if songId == nil {
            let newSongId = "song-" + UUID().uuidString.prefix(8).lowercased()
            store.newSongs[newSongId] = (form.songName, form.artistName)
            songId = newSongId
            form.songIsNew = false
        }
        guard let songId else { return }
        let id = "user-" + UUID().uuidString.prefix(8).lowercased()
        store.tabs[id] = Tab(tabId: id, songId: songId, songName: form.songName, artistName: form.artistName, type: form.type.serverName, status: form.keepPrivate && form.mode != .suggestFix ? "private" : "pending", versionDescription: form.versionDescription, difficulty: form.difficulty.rawValue, tuning: tuningToSend ?? "E A D G B E", capo: form.capo, contributorUserName: "you", content: form.content)
        form.createdTabId = form.mode == .suggestFix ? nil : id
        form.hasPendingFix = form.mode == .suggestFix
        form.submissionStatus = .success
    }

    // the fake keeps no drafts
    public func keepDraftForSignIn() {}
    public func saveDraftInPlace() { form.userMessage = UserMessage(.messageTabDraftSaved) }
    public func discardDraft() {}

    // MARK: Messages

    public func onUserMessageShown() { form.userMessage = nil }
    public func onUserMessageAction(action: UserMessage.Action) {
        guard action == .undoDelete, let deleted = deletedStaff else { return }
        deletedStaff = nil
        let before = snapshot
        let (restored, at) = editor.restoreLines(index: deleted.index, removed: deleted.lines, afterRemoval: deleted.remaining)
        func moved(_ position: DocPosition) -> DocPosition {
            position.line >= at ? DocPosition(line: position.line + deleted.lines.count, column: position.column) : position
        }
        let selection = editorSelection.map { DocSelection(start: moved($0.start), end: moved($0.end)) }
        updateEditor {
            $0.content = restored
            $0.selection = selection
        }
        onEdited(before: before)
    }

    /// The staff deleted last: its lines, where they were, and the content without them
    @ObservationIgnored private var deletedStaff: (index: Int, lines: [DocLine], remaining: EditorContent)?

    // MARK: Editor state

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

    /// The fields don't show which chord is selected, so it needs no new revision
    private var selectedChord: ChordPlace? {
        get { form.editor.selectedChord }
        set { form.editor.selectedChord = newValue }
    }

    private var editorComposition: TextSelection? {
        get { form.editor.composition }
        set { updateEditor { $0.composition = newValue } }
    }

    private var editorFocusRequest: Int {
        get { form.editor.focusRequest }
        set {
            updateEditor {
                $0.focusRequest = newValue
                $0.cursorFromHistory = false
            }
        }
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
        let before = snapshot
        let isComposing = composition != nil || editorComposition != nil
        // what the field reported is what it already shows, so it needs no new revision unless the edit changes more
        takingInTyping = true
        defer { takingInTyping = false }
        // a word the keyboard is still composing was typed, even if it's the one that was copied
        let clip = composition == nil ? store.copiedText.map { ClipState(copied: $0, selection: editorSelection, cursor: selection.max) } : nil
        if textChanged {
            var source = editor
            if let chord = selectedChord, source.deletesLetterUnder(chord, section, text, newCursor: selection.max) {
                source = source.removeChord(line: chord.line, chordIndex: chord.chordIndex)
            }
            editor = source.editSection(sectionIndex, text, clip: clip)
        }
        // the edited section's lines start where they did, so the field's selection maps onto them directly
        let start = EditorContent.positionIn(text, firstLine: section.start, offset: selection.min)
        let selectionBefore = editorSelection
        editorSelection = DocSelection(start: start, end: EditorContent.positionIn(text, firstLine: section.start, offset: selection.max))
        if textChanged {
            selectedChord = nil
        } else if editorSelection != selectionBefore {
            selectedChord = selection.min == selection.max ? editor.chordAt(start) : nil
        }
        editorComposition = composition
        fretPadOpen = false
        if section.kind == .text { staffAsText = false }
        if textChanged {
            onEdited(before: before) { [snapshot] in $0.typed(before: before, after: snapshot, isComposing: isComposing) }
            // typing a line of tablature moves it into a staff of its own; the cursor goes with it, to keep typing
            if editor.sectionIndexOf(start) != sectionIndex {
                editorComposition = nil
                staffAsText = true
                editorFocusRequest += 1
            }
            let stavesAfter = editor.sections.filter { $0.kind == .staff }.count
            if stavesAfter > stavesBefore && form.tuning == nil && !tunings.isEmpty && tuningRequest == nil { tuningRequest = .tablature }
        }
        // the edit reshaped the sections (tablature moved into a staff, say): every field shows the new content
        var expected = textsBefore
        expected[sectionIndex] = text
        if editor.sections.map({ editor.textOf($0) }) != expected || editor.sectionIndexOf(start) != sectionIndex {
            form.editor.revision += 1
        }
    }

    /// iOS reports a copy or cut before it happens, while the text is still selected
    public func textCopied() {
        store.copiedText = editorSelection.flatMap { editor.copyText($0) }
    }

    public func placeCursorAtEnd() {
        guard let section = editor.sections.last else { return }
        let text = editor.textOf(section)
        editorSelection = DocSelection(start: EditorContent.positionIn(text, firstLine: section.start, offset: text.utf16.count))
        selectedChord = nil
        editorComposition = nil
        fretPadOpen = false
        staffAsText = false
        editorFocusRequest += 1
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
        selectedChord = nil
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
        let before = snapshot
        var joinsLastEdit = false
        let edit: StaffEdit
        switch key {
        case .digit(let digit):
            let now = clock()
            // a second digit tapped quickly on the same cell makes a two-digit fret
            if let previous = lastDigit, previous.cursor == cursor, now - previous.time < Self.twoDigitWindow, (1...2).contains(previous.digit) {
                lastDigit = nil
                joinsLastEdit = true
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
            onEdited(before: before) { if joinsLastEdit { $0.joined() } else { $0.edited(before: before) } }
        }
        editorSelection = DocSelection(start: DocPosition(line: section.start + edit.cursor.line, column: edit.cursor.column))
    }

    public func closeFretPad() {
        fretPadOpen = false
        lastDigit = nil
    }

    public func editStaffAsText(sectionIndex: Int) {
        guard let section = editor.sections[safe: sectionIndex] else { return }
        selectedChord = nil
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
        let before = snapshot
        selectedChord = nil
        fretPadOpen = false
        staffAsText = false
        let removed = Array(editor.lines[section.start..<section.end])
        editor = editor.removeLines(start: section.start, end: section.end)
        deletedStaff = (section.start, removed, editor)
        form.userMessage = UserMessage(.messageTablatureDeleted, action: .undoDelete)
        editorSelection = nil
        editorComposition = nil
        onEdited(before: before)
    }

    /// Undoing it leaves the tab's instrument and tuning as they are, unlike Kotlin's
    public func changeStaffTuning(sectionIndex: Int, kind: NewTabKind, tuning: TabTuning?, wholeTab: Bool) {
        // a chords tab with a staff in it is for guitar already
        let newKind = kind == .guitarTabs && form.kind == .chords ? form.kind : kind
        if wholeTab && newKind != form.kind && !form.canChangeType { return }
        let type = newKind == form.kind ? form.type : newKind.type
        let tunings = newKind == form.kind ? self.tunings : newKind.tunings
        if !tunings.isEmpty && !tunings.contains(where: { $0 == tuning }) { return }
        let before = snapshot
        if wholeTab {
            form.kind = newKind
            form.type = type
            form.tuning = tunings.isEmpty ? nil : tuning
        }
        let strings = tunings.isEmpty ? ["B", "S", "HH", "C"] : tuning?.strings ?? []
        selectedChord = nil
        fretPadOpen = false
        staffAsText = false
        editorSelection = nil
        editorComposition = nil
        editor = editor.renameStrings(to: strings, sectionIndex: wholeTab ? nil : sectionIndex)
        onEdited(before: before)
    }

    // MARK: Undo and redo

    @ObservationIgnored private var history = EditorHistory()

    /// The editor as it is now, for `history`
    private var snapshot: EditorSnapshot {
        EditorSnapshot(content: editor, selection: editorSelection, markup: form.content, staffAsText: staffAsText)
    }

    /// Write the editor's content to the markup, and `record` how to undo it, unless it's still as it was `before`
    private func onEdited(before: EditorSnapshot, record: ((inout EditorHistory) -> Void)? = nil) {
        guard editor != before.content else { return }
        writeEditorContent()
        if let record { record(&history) } else { history.edited(before: before) }
        showHistory()
    }

    private func showHistory() {
        form.editor.canUndo = history.canUndo
        form.editor.canRedo = history.canRedo
    }

    public func undo() {
        if let step = history.undo(current: snapshot) { goTo(step) }
    }

    public func redo() {
        if let step = history.redo(current: snapshot) { goTo(step) }
    }

    /// Show the editor as it was at a step of the history
    private func goTo(_ step: EditorSnapshot) {
        let sectionBefore = editorSelection.flatMap { editor.sectionIndexOf($0.start) }
        let section = step.selection.flatMap { step.content.sectionIndexOf($0.start) }
        let isInStaff = section.map { step.content.sections[$0].kind == .staff } ?? false
        lastDigit = nil
        // the message's button would put the staff back a second time
        deletedStaff = nil
        if form.userMessage?.action == .undoDelete { form.userMessage = nil }
        updateEditor {
            $0.content = step.content
            $0.selection = step.selection
            $0.selectedChord = nil
            $0.composition = nil
            $0.staffAsText = step.staffAsText && isInStaff && !$0.fretPadOpen
            // closing the fret pad leaves the keyboard closed, which would open under a finger still tapping Undo
            if section != sectionBefore && !$0.fretPadOpen { $0.focusRequest += 1 }
            $0.cursorFromHistory = true
            $0.fretPadOpen = $0.fretPadOpen && isInStaff
        }
        form.content = step.markup
        showHistory()
    }

    public func addChordAtCursor(name: String) {
        guard !sanitizeChordName(name).isEmpty else { return }
        let cursor = cursorOrEnd()
        let (withLine, at) = editor.withTextLine(at: cursor)
        editEditor { _ in withLine.addChord(line: at.line, column: at.column, name: name) }
        // the cursor goes along to a new line, so the next chord goes there too
        if at != cursor {
            editorSelection = DocSelection(start: at)
            staffAsText = false
        }
    }

    public func selectChord(line: Int, chordIndex: Int) {
        let chord = ChordPlace(line: line, chordIndex: chordIndex)
        selectedChord = editor.cursorAt(chord) == nil ? nil : chord
    }

    public func deselectChord() { selectedChord = nil }

    public func renameChord(line: Int, chordIndex: Int, name: String) { editEditor(keeping: ChordPlace(line: line, chordIndex: chordIndex)) { $0.renameChord(line: line, chordIndex: chordIndex, name: name) } }
    public func moveChord(line: Int, chordIndex: Int, delta: Int) { editEditor(keeping: ChordPlace(line: line, chordIndex: chordIndex)) { $0.moveChord(line: line, chordIndex: chordIndex, delta: delta) } }
    public func removeChord(line: Int, chordIndex: Int) { editEditor { $0.removeChord(line: line, chordIndex: chordIndex) } }

    public func insertSectionHeader(name: String) {
        let before = snapshot
        let (content, cursor) = editor.insertSectionHeader(line: cursorOrEnd().line, name: name)
        moveCursorAfterEdit(content, cursor)
        onEdited(before: before)
    }

    public func insertTablature() {
        // the staff's strings are named after the tuning, so choose that first; drums have none, so their lines are the kit's
        let lines: [String]
        if tunings.isEmpty {
            lines = ["B", "S", "HH", "C"]
        } else {
            guard let tuning = form.tuning else { tuningRequest = .insertTablature; return }
            lines = tuning.strings
        }
        let staff = TabStaff.emptyStaff(TabStaff.stringNames(lines))
        let before = snapshot
        let (content, cursor) = editor.insertStaff(line: cursorOrEnd().line, staff: staff)
        moveCursorAfterEdit(content, DocPosition(line: cursor.line, column: TabStaff.firstColumn(staff[0])))
        onEdited(before: before)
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
        selectedChord = nil
        editorComposition = nil
        editorFocusRequest += 1
    }

    /// `chord` stays selected if it is, and the cursor goes with it
    private func editEditor(keeping chord: ChordPlace? = nil, _ edit: (EditorContent) -> EditorContent) {
        let before = snapshot
        editor = edit(editor)
        if selectedChord != chord { selectedChord = nil }
        if let selectedChord, let cursor = editor.cursorAt(selectedChord) { editorSelection = DocSelection(start: cursor) }
        onEdited(before: before)
    }

    /// Show `markup` in the editor
    private func startEditing(_ markup: String) {
        history = EditorHistory()
        showHistory()
        editor = EditorContent.fromMarkup(markup)
        selectedChord = nil
        editorSelection = nil
        editorComposition = nil
    }

    private func writeEditorContent() { form.content = TabMarkup.serialize(editor.toDocument()) }
}

extension Array {
    subscript(safe index: Int) -> Element? { indices.contains(index) ? self[index] : nil }
}
