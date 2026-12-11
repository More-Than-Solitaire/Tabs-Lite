// Adapters for creating songs and tabs (INTEGRATION.md, section 3): the song details, the start of creating a
// tab, and the tab editor, whose visual editor state (`EditorContent`) is converted line by line
import Foundation
import Observation
import Shared
import SharedStubs

@Observable
final class CreateSongAdapter: CreateSongViewModeling {
    private let kotlin: Shared.CreateSongViewModel
    private let lifetime: ViewModelLifetime
    private(set) var songName: String
    private(set) var state: SharedStubs.CreateSongUiState
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.CreateSongViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        songName = kotlin.songName
        state = SharedStubs.CreateSongUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.CreateSongUiState(value)
        }
    }

    deinit { lifetime.clear() }

    func songNameUpdated(name: String) {
        songName = name
        kotlin.songNameUpdated(name: name)
    }
    func songGenreUpdated(genre: SharedStubs.SongGenre) { kotlin.songGenreUpdated(genre: genre.sameCase(in: Shared.SongGenre.self)) }
    func artistNameUpdated(name: String) { kotlin.artistNameUpdated(name: name) }
    func createNewArtist() { kotlin.createNewArtist() }
    func createSong() { kotlin.createSong() }
}

/// The start of creating a tab: a search for its song, which needs an account to submit
@Observable
final class CreateTabStartAdapter: CreateTabStartViewModeling {
    private let kotlin: Shared.CreateTabStartViewModel
    private let lifetime: ViewModelLifetime
    let tabSearchBarViewModel: any TabSearchBarViewModeling
    private(set) var isSignedIn: Bool
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.CreateTabStartViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        tabSearchBarViewModel = TabSearchBarAdapter(kotlin.tabSearchBarViewModel)
        isSignedIn = kotlin.signedInUid.value != nil
        collector = StateCollector(kotlin.signedInUid) { [weak self] uid in
            self?.isSignedIn = uid != nil
        }
    }

    deinit { lifetime.clear() }
}

@Observable
final class CreateTabAdapter: CreateTabViewModeling {
    private let kotlin: Shared.CreateTabViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.CreateTabUiState
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.CreateTabViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.CreateTabUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.CreateTabUiState(value)
        }
    }

    deinit { lifetime.clear() }

    func difficultyUpdated(difficulty: SharedStubs.TabDifficulty) { kotlin.difficultyUpdated(difficulty: difficulty.sameCase(in: Shared.TabDifficulty.self)) }
    func capoUpdated(capo: Int) { kotlin.capoUpdated(capo: Int32(capo)) }
    func contentUpdated(content: String, selectionStart: Int, selectionEnd: Int) {
        kotlin.contentUpdated(content: content, selectionStart: Int32(selectionStart), selectionEnd: Int32(selectionEnd))
    }
    func versionDescriptionUpdated(versionDescription: String) { kotlin.versionDescriptionUpdated(versionDescription: versionDescription) }
    func summaryUpdated(summary: String) { kotlin.summaryUpdated(summary: summary) }
    func tuningUpdated(tuning: SharedStubs.TabTuning) { kotlin.tuningUpdated(tuning: tuning.sameCase(in: Shared.TabTuning.self)) }
    func tuningSheetClosed() { kotlin.tuningSheetClosed() }
    func insertChord(chord: String) { kotlin.insertChord(chord: chord) }
    func editorModeUpdated(mode: SharedStubs.EditorMode) { kotlin.editorModeUpdated(mode: mode.sameCase(in: Shared.EditorMode.self)) }
    func submitTab() { kotlin.submitTab() }

    func sectionTextChanged(sectionIndex: Int, text: String, selection: SharedStubs.TextSelection, composition: SharedStubs.TextSelection?) {
        kotlin.sectionTextChanged(sectionIndex: Int32(sectionIndex), text: text, selection: selection.kotlin, composition: composition?.kotlin)
    }
    func addChord(line: Int, column: Int, name: String) { kotlin.addChord(line: Int32(line), column: Int32(column), name: name) }
    func addChordAtCursor(name: String) { kotlin.addChordAtCursor(name: name) }
    func renameChord(line: Int, chordIndex: Int, name: String) { kotlin.renameChord(line: Int32(line), chordIndex: Int32(chordIndex), name: name) }
    func moveChord(line: Int, chordIndex: Int, delta: Int) { kotlin.moveChord(line: Int32(line), chordIndex: Int32(chordIndex), delta: Int32(delta)) }
    func removeChord(line: Int, chordIndex: Int) { kotlin.removeChord(line: Int32(line), chordIndex: Int32(chordIndex)) }
    func insertSectionHeader(name: String) { kotlin.insertSectionHeader(name: name) }
    func insertTablature() { kotlin.insertTablature() }
    func staffCellTapped(sectionIndex: Int, line: Int, column: Int) { kotlin.staffCellTapped(sectionIndex: Int32(sectionIndex), line: Int32(line), column: Int32(column)) }
    func fretPadKey(key: SharedStubs.FretPadKey) { kotlin.fretPadKey(key: key.kotlin) }
    func closeFretPad() { kotlin.closeFretPad() }
    func editStaffAsText(sectionIndex: Int) { kotlin.editStaffAsText(sectionIndex: Int32(sectionIndex)) }
    func deleteStaff(sectionIndex: Int) { kotlin.deleteStaff(sectionIndex: Int32(sectionIndex)) }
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

extension SharedStubs.CreateSongUiState {
    init(_ state: Shared.CreateSongUiState) {
        self.init()
        artistName = state.artistName
        artistFetchState = SharedStubs.LoadingState(state.artistFetchState)
        songGenre = state.songGenre.sameCase(in: SharedStubs.SongGenre.self)
        songCreationState = SharedStubs.LoadingState(state.songCreationState)
        newSongId = state.newSongId
        canCreate = state.canCreate
        isSignedIn = state.isSignedIn
    }
}

extension SharedStubs.EditorContent {
    init(_ content: Shared.EditorContent) {
        self.init(lines: content.lines.map { docLine in
            let line: SharedStubs.EditorLine = if let chords = docLine.line as? Shared.ChordLine {
                .chord(SharedStubs.ChordLine(chords.text, chords: chords.chords.map { SharedStubs.PlacedChord(offset: Int($0.offset), name: $0.name) }))
            } else {
                .raw(SharedStubs.RawLine((docLine.line as? Shared.RawLine)?.text ?? ""))
            }
            return SharedStubs.DocLine(line: line, origin: SharedStubs.LineOrigin(block: Int(docLine.origin.block), inTab: docLine.origin.inTab))
        })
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
        composition = state.composition.map(SharedStubs.TextSelection.init)
        focusRequest = Int(state.focusRequest)
        fretPadOpen = state.fretPadOpen
        staffAsText = state.staffAsText
        revision = Int(state.revision)
    }
}

extension SharedStubs.CreateTabUiState {
    init(_ state: Shared.CreateTabUiState) {
        self.init()
        mode = switch state.mode {
        case .newTab, .editOwn: .newTab
        case .newVersion: .newVersion
        case .suggestFix: .suggestFix
        }
        songName = state.songName
        artistName = state.artistName
        difficulty = state.difficulty.sameCase(in: SharedStubs.TabDifficulty.self)
        tuning = state.tuning.map { $0.sameCase(in: SharedStubs.TabTuning.self) }
        capo = Int(state.capo)
        askForTuning = state.askForTuning
        editorMode = state.editorMode.sameCase(in: SharedStubs.EditorMode.self)
        preview = state.preview.map(SharedStubs.TabContentBlock.init)
        fontStyle = state.fontStyle.sameCase(in: SharedStubs.FontStyle.self)
        submissionStatus = SharedStubs.LoadingState(state.submissionStatus)
        createdTabId = state.createdTabId
        problems = state.problems.map { $0.sameCase(in: SharedStubs.SubmitProblem.self) }
        isSignedIn = state.isSignedIn
        hasPendingFix = state.hasPendingFix
        content = state.content
        selectionStart = Int(state.selectionStart)
        selectionEnd = Int(state.selectionEnd)
        contentRevision = Int(state.contentRevision)
        versionDescription = state.versionDescription
        summary = state.summary
        detailsRevision = Int(state.detailsRevision)
        editor = SharedStubs.DocumentEditorState(state.editor)
    }
}
