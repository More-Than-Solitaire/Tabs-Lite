// Adapters for creating tabs (INTEGRATION.md, section 3): the tab editor, with its song picker, whose visual editor
// state (`EditorContent`) is converted line by line
import Foundation
import Observation
import Shared
import SharedStubs

final class CreateTabAdapter: ViewModelAdapter<Shared.CreateTabViewModel, Shared.CreateTabUiState, SharedStubs.CreateTabUiState>, CreateTabViewModeling {
    init(_ kotlin: Shared.CreateTabViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.CreateTabUiState($0) }
    }

    func dismissTabGuideCard() { kotlin.dismissTabGuideCard() }
    func makeNewVersion(openReview: Bool) { kotlin.makeNewVersion(openReview: openReview) }
    func retryTabLoad() { kotlin.retryTabLoad() }
    func retrySongDetails() { kotlin.retrySongDetails() }
    func loadLatestVersion() { kotlin.loadLatestVersion() }
    func difficultyUpdated(difficulty: SharedStubs.TabDifficulty) { kotlin.difficultyUpdated(difficulty: difficulty.sameCase(in: Shared.TabDifficulty.self)) }
    func kindUpdated(kind: SharedStubs.NewTabKind) { kotlin.kindUpdated(kind: kind.sameCase(in: Shared.NewTabKind.self)) }
    func capoUpdated(capo: Int) { kotlin.capoUpdated(capo: Int32(capo)) }
    func versionDescriptionUpdated(versionDescription: String) { kotlin.versionDescriptionUpdated(versionDescription: versionDescription) }
    func summaryUpdated(summary: String) { kotlin.summaryUpdated(summary: summary) }
    func keepPrivateUpdated(keepPrivate: Bool) { kotlin.keepPrivateUpdated(keepPrivate: keepPrivate) }
    func tuningUpdated(tuning: SharedStubs.TabTuning) { kotlin.tuningUpdated(tuning: tuning.sameCase(in: Shared.TabTuning.self)) }
    func tuningSheetClosed() { kotlin.tuningSheetClosed() }
    func songQueryUpdated(query: String) { kotlin.songQueryUpdated(query: query) }
    func songPicked(song: SharedStubs.SongChoice) {
        kotlin.songPicked(song: Shared.SongChoice(songId: song.songId, songName: song.songName, artistName: song.artistName))
    }
    func newSongUpdated(songName: String, artistName: String, genre: SharedStubs.SongGenre) {
        // Kotlin/Native prefixes methods named new... with "do", which Objective-C would treat as returning a new object
        kotlin.doNewSongUpdated(songName: songName, artistName: artistName, genre: genre.sameCase(in: Shared.SongGenre.self))
    }
    func newSongPicked() { kotlin.doNewSongPicked() }
    func submitTab() { kotlin.submitTab() }
    func saveDraft() { kotlin.saveDraft() }
    func keepDraftInBackground() { kotlin.keepDraftInBackground() }
    func keepDraftForSignIn() { kotlin.keepDraftForSignIn() }
    func saveDraftInPlace() { kotlin.saveDraftInPlace() }
    func discardDraft() { kotlin.discardDraft() }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
    func onUserMessageAction(action: SharedStubs.UserMessage.Action) {
        kotlin.onUserMessageAction(action: action.sameCase(in: Shared.UserMessage.Action.self))
    }

    func sectionTextChanged(sectionIndex: Int, text: String, selection: SharedStubs.TextSelection, composition: SharedStubs.TextSelection?) {
        kotlin.sectionTextChanged(sectionIndex: Int32(sectionIndex), text: text, selection: selection.kotlin, composition: composition?.kotlin)
    }
    func textCopied() { kotlin.textCopied() }
    func placeCursorAtEnd() { kotlin.placeCursorAtEnd() }
    func addChordAtCursor(name: String) { kotlin.addChordAtCursor(name: name) }
    func selectChord(line: Int, chordIndex: Int) { kotlin.selectChord(line: Int32(line), chordIndex: Int32(chordIndex)) }
    func deselectChord() { kotlin.deselectChord() }
    func renameChord(line: Int, chordIndex: Int, name: String) { kotlin.renameChord(line: Int32(line), chordIndex: Int32(chordIndex), name: name) }
    func moveChord(line: Int, chordIndex: Int, delta: Int) { kotlin.moveChord(line: Int32(line), chordIndex: Int32(chordIndex), delta: Int32(delta)) }
    func moveChordTo(line: Int, chordIndex: Int, to position: SharedStubs.DocPosition) {
        kotlin.moveChordTo(line: Int32(line), chordIndex: Int32(chordIndex), to: Shared.DocPosition(line: Int32(position.line), column: Int32(position.column)))
    }
    func removeChord(line: Int, chordIndex: Int) { kotlin.removeChord(line: Int32(line), chordIndex: Int32(chordIndex)) }
    func insertSectionHeader(name: String) { kotlin.insertSectionHeader(name: name) }
    func insertTablature() { kotlin.insertTablature() }
    func staffCellTapped(sectionIndex: Int, line: Int, column: Int) { kotlin.staffCellTapped(sectionIndex: Int32(sectionIndex), line: Int32(line), column: Int32(column)) }
    func fretPadKey(key: SharedStubs.FretPadKey) { kotlin.fretPadKey(key: key.kotlin) }
    func closeFretPad() { kotlin.closeFretPad() }
    func editStaffAsText(sectionIndex: Int) { kotlin.editStaffAsText(sectionIndex: Int32(sectionIndex)) }
    func deleteStaff(sectionIndex: Int) { kotlin.deleteStaff(sectionIndex: Int32(sectionIndex)) }
    func changeStaffTuning(sectionIndex: Int, kind: SharedStubs.NewTabKind, tuning: SharedStubs.TabTuning?, wholeTab: Bool) {
        kotlin.changeStaffTuning(sectionIndex: Int32(sectionIndex), kind: kind.sameCase(in: Shared.NewTabKind.self), tuning: tuning.map { $0.sameCase(in: Shared.TabTuning.self) }, wholeTab: wholeTab)
    }
    func undo() { kotlin.undo() }
    func redo() { kotlin.redo() }
}

// MARK: - Conversions

extension SharedStubs.TextSelection {
    init(_ selection: Shared.TextSelection) { self.init(Int(selection.start), Int(selection.end)) }
    var kotlin: Shared.TextSelection { Shared.TextSelection(start: Int32(start), end: Int32(end)) }
}

extension SharedStubs.FretPadKey {
    var kotlin: any Shared.FretPadKey {
        switch self {
        case .digit(let digit): Shared.FretPadKeyDigit(digit: Int32(digit))
        case .symbol(let symbol): Shared.FretPadKeySymbol(symbol: symbol.utf16.first ?? 0)
        case .clear: Shared.FretPadKeyClear.shared
        case .left: Shared.FretPadKeyLeft.shared
        case .right: Shared.FretPadKeyRight.shared
        case .up: Shared.FretPadKeyUp.shared
        case .down: Shared.FretPadKeyDown.shared
        case .insertColumn: Shared.FretPadKeyInsertColumn.shared
        case .deleteColumn: Shared.FretPadKeyDeleteColumn.shared
        case .bar: Shared.FretPadKeyBar.shared
        }
    }
}

extension SharedStubs.SongPickerState {
    init(_ state: Shared.SongPickerState) {
        self.init()
        query = state.query
        results = state.results.map { SharedStubs.SongChoice(songId: $0.songId, songName: $0.songName, artistName: $0.artistName) }
        searchState = SharedStubs.LoadingState(state.searchState)
        newSongName = state.newSongName
        newSongArtist = state.newSongArtist
        newSongGenre = state.newSongGenre.sameCase(in: SharedStubs.SongGenre.self)
        artistMatch = state.artistMatch.sameCase(in: SharedStubs.ArtistMatch.self)
        revision = Int(state.revision)
    }
}

extension SharedStubs.EditorContent {
    init(_ content: Shared.EditorContent) {
        self.init(lines: content.lines.map { docLine in
            let line: SharedStubs.EditorLine = switch onEnum(of: docLine.line) {
            case .chordLine(let chords):
                .chord(SharedStubs.ChordLine(chords.text, chords: chords.chords.map { SharedStubs.PlacedChord(offset: Int($0.offset), name: $0.name) }))
            case .rawLine(let raw):
                .raw(SharedStubs.RawLine(raw.text))
            }
            return SharedStubs.DocLine(line: line, origin: SharedStubs.LineOrigin(block: Int(docLine.origin.block), inTab: docLine.origin.inTab))
        }, sections: content.sections.map { section in
            SharedStubs.EditorSection(kind: section.kind == .staff ? .staff : .text, start: Int(section.start), end: Int(section.end))
        })
    }

    /// `EditorContent.hasNotesOutside`: whether a staff other than the one at `sectionIndex` has notes written in it
    func hasNotesOutside(sectionIndex: Int) -> Bool {
        sections.indices.contains { index in
            let section = sections[index]
            return index != sectionIndex && section.kind == .staff
                && Shared.TabStaff.shared.hasNotes(lines: lines[section.start..<section.end].map(\.line.text))
        }
    }
}

extension SharedStubs.DocPosition {
    init(_ position: Shared.DocPosition) { self.init(line: Int(position.line), column: Int(position.column)) }
}

extension SharedStubs.DocumentEditorState {
    init(_ state: Shared.DocumentEditorState) {
        self.init()
        content = SharedStubs.EditorContent(state.content)
        selection = state.selection.map { SharedStubs.DocSelection(start: SharedStubs.DocPosition($0.start), end: SharedStubs.DocPosition($0.end)) }
        selectedChord = state.selectedChord.map { SharedStubs.ChordPlace(line: Int($0.line), chordIndex: Int($0.chordIndex)) }
        composition = state.composition.map(SharedStubs.TextSelection.init)
        focusRequest = Int(state.focusRequest)
        cursorFromHistory = state.cursorFromHistory
        fretPadOpen = state.fretPadOpen
        staffAsText = state.staffAsText
        revision = Int(state.revision)
        canUndo = state.canUndo
        canRedo = state.canRedo
    }
}

extension SharedStubs.CreateTabUiState {
    init(_ state: Shared.CreateTabUiState) {
        self.init()
        mode = switch state.mode {
        case .newTab: .newTab
        case .editOwn: .editOwn
        case .newVersion: .newVersion
        case .suggestFix: .suggestFix
        }
        songName = state.songName
        artistName = state.artistName
        songIsNew = state.songIsNew
        canChangeSong = state.canChangeSong
        songPicker = SharedStubs.SongPickerState(state.songPicker)
        type = state.type.sameCase(in: SharedStubs.TabType.self)
        instrumentId = state.instrumentId
        kind = state.kind.sameCase(in: SharedStubs.NewTabKind.self)
        canChangeType = state.canChangeType
        difficulty = state.difficulty.sameCase(in: SharedStubs.TabDifficulty.self)
        tuning = state.tuning.map { $0.sameCase(in: SharedStubs.TabTuning.self) }
        tunings = state.tunings.map { $0.sameCase(in: SharedStubs.TabTuning.self) }
        capo = Int(state.capo)
        askForTuning = state.askForTuning
        preview = state.preview.map(SharedStubs.TabContentBlock.init)
        fontStyle = state.fontStyle.sameCase(in: SharedStubs.FontStyle.self)
        showTabGuideCard = state.showTabGuideCard
        isBigFix = state.isBigFix
        fixLimit = state.fixLimit.map { $0.sameCase(in: SharedStubs.FixLimit.self) }
        isAdmin = state.isAdmin
        isOwnTabPrivate = state.isOwnTabPrivate
        wasPublished = state.wasPublished
        newVersionOf = state.newVersionOf.map { SharedStubs.NewVersionOf(songId: $0.songId, tabId: $0.tabId, openReview: $0.openReview, draft: $0.draft) }
        submissionStatus = SharedStubs.LoadingState(state.submissionStatus)
        createdTabId = state.createdTabId
        problems = state.problems.map { $0.sameCase(in: SharedStubs.SubmitProblem.self) }
        isSignedIn = state.isSignedIn
        hasPendingFix = state.hasPendingFix
        declinedReason = state.declinedReason
        replacesEarlierFix = state.replacesEarlierFix
        isSavedDraft = state.isSavedDraft
        draftSaved = state.draftSaved
        draftsToOffer = Int(state.draftsToOffer)
        tabChangedSinceDraft = state.tabChangedSinceDraft
        songLoadFailed = state.songLoadFailed
        hasUnsavedChanges = state.hasUnsavedChanges
        keepPrivate = state.keepPrivate
        canChangePrivacy = state.canChangePrivacy
        content = state.content
        versionDescription = state.versionDescription
        summary = state.summary
        detailsRevision = Int(state.detailsRevision)
        editor = SharedStubs.DocumentEditorState(state.editor)
        tabLoad = state.tabLoad.sameCase(in: SharedStubs.TabLoad.self)
        userMessage = state.userMessage.map(SharedStubs.UserMessage.init)
    }
}
