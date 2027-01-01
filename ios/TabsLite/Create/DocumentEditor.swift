import GameController
import SharedStubs
import SwiftUI
import UIKit

/// The visual tab editor (`DocumentEditor.kt`): the content as one document to write in, with chords drawn above
/// the text and tablature in staves of its own, and a bar of chords and sections to insert at the cursor. While a
/// staff has the cursor, the fret pad takes the keyboard's place.
struct DocumentEditorView: View {
    let state: CreateTabUiState
    let actions: any DocumentEditorActions
    @State private var chordPicker: ChordPickerRequest?
    /// The staff whose instrument or tuning is being changed
    @State private var tuningStaff: StaffTuningRequest?
    /// Whether a text field had the focus when undo or redo was last tapped: without, they'd open the keyboard
    @State private var wasTyping = true
    @State private var fretPadDisplay = FretPadDisplay.shown
    @Environment(Router.self) private var router
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    private var content: EditorContent { state.editor.content }

    private var selectedSection: Int? { state.editor.selection.flatMap { content.sectionIndexOf($0.start) } }

    private var showsPad: Bool { state.editor.fretPadOpen && fretPadDisplay.showsPad }

    /// A phone held sideways is too short for the pad under the staff
    private var padBeside: Bool { showsPad && verticalSizeClass == .compact }

    private var history: EditorUndoRedo {
        EditorUndoRedo(
            canUndo: state.editor.canUndo,
            canRedo: state.editor.canRedo,
            undo: {
                finishComposing()
                wasTyping = UIResponder.isTyping
                actions.undo()
            },
            redo: {
                finishComposing()
                wasTyping = UIResponder.isTyping
                actions.redo()
            }
        )
    }

    /// A text field keeps its own text while the keyboard is composing a word, so it wouldn't show what was undone
    private func finishComposing() {
        UIApplication.shared.sendAction(#selector(UITextInput.unmarkText), to: nil, from: nil, for: nil)
    }

    var body: some View {
        HStack(spacing: 0) {
            VStack(spacing: 0) {
                GeometryReader { viewport in
                    ScrollViewReader { scroll in
                        ScrollView {
                            VStack(alignment: .leading, spacing: 0) {
                                Text(L.s("message_visual_editor_hint_hold"))
                                    .font(.footnote)
                                    .foregroundStyle(.secondary)
                                    .padding(.bottom, 8)
                                ForEach(Array(content.sections.enumerated()), id: \.offset) { index, section in
                                    sectionView(index: index, section: section)
                                }
                                // the text views are only as tall as their text, so the space below them needs its own tap
                                Color.clear
                                    .contentShape(Rectangle())
                                    .onTapGesture { actions.placeCursorAtEnd() }
                                    .accessibilityHidden(true)
                            }
                            .padding(.horizontal)
                            .padding(.vertical, 8)
                            .frame(minHeight: viewport.size.height, alignment: .top)
                        }
                        .scrollDismissesKeyboard(.interactively)
                        // the pad and the keyboard take the room the staff with the cursor may be in
                        .onChange(of: viewport.size) { showStaff(scroll) }
                        .onChange(of: selectedSection, initial: true) { showStaff(scroll) }
                    }
                }

                Divider()
                if showsPad {
                    if !padBeside { fretPad.transition(.move(edge: .bottom)) }
                } else if state.editor.fretPadOpen && fretPadDisplay == .replaced {
                    FretPadHiddenBar(history: history, onShow: { fretPadDisplay = .kept }, onClose: { fretPadDisplay = .hidden })
                } else if let chord = state.editor.selectedChord, let name = content.nameOf(chord) {
                    SelectedChordBar(
                        history: history,
                        name: name,
                        onMove: { actions.moveChord(line: chord.line, chordIndex: chord.chordIndex, delta: $0) },
                        onChange: { chordPicker = .rename(line: chord.line, chordIndex: chord.chordIndex, current: name) },
                        onDelete: { actions.removeChord(line: chord.line, chordIndex: chord.chordIndex) },
                        onClose: { actions.deselectChord() }
                    )
                } else {
                    EditorChordBar(
                        history: history,
                        usedChords: content.usedChords,
                        onInsertChord: { actions.addChordAtCursor(name: $0) },
                        onNewChord: { chordPicker = .addAtCursor },
                        onInsertSection: { actions.insertSectionHeader(name: $0) },
                        onInsertTablature: { actions.insertTablature() }
                    )
                }
            }
            if padBeside {
                Divider()
                ScrollView { fretPad }
                    .scrollBounceBehavior(.basedOnSize)
                    .background(Color(.systemGroupedBackground))
                    .transition(.move(edge: .trailing))
            }
        }
        .animation(.snappy, value: state.editor.fretPadOpen)
        .animation(.snappy, value: fretPadDisplay)
        .background {
            if state.editor.fretPadOpen {
                FretKeyCatcher(cursor: state.editor.selection) { key in
                    fretPadDisplay = fretPadDisplay.afterTyping
                    actions.fretPadKey(key: key)
                } onEscape: {
                    router.escape()
                }
                .frame(width: 0, height: 0)
                .accessibilityHidden(true)
            }
        }
        .onEscape(when: state.editor.fretPadOpen) { actions.closeFretPad() }
        // without the keyboard, the pad is the only way left to write frets
        .onReceive(NotificationCenter.default.publisher(for: .GCKeyboardDidDisconnect)) { _ in fretPadDisplay = .shown }
        .sheet(item: $chordPicker) { request in
            ChordPickerSheet(
                title: request.isRename ? L.s("action_change_chord") : L.s("title_add_chord"),
                initialChord: request.currentName,
                usedChords: content.usedChords
            ) { name in
                switch request {
                case .addAtCursor: actions.addChordAtCursor(name: name)
                case .rename(let line, let chordIndex, _): actions.renameChord(line: line, chordIndex: chordIndex, name: name)
                }
            }
        }
        .sheet(item: $tuningStaff) { request in
            StaffTuningSheet(
                kind: state.kind,
                tuning: state.tuning,
                tunings: state.tunings,
                canChangeInstrument: state.canChangeType,
                otherStavesHaveNotes: content.hasNotesOutside(sectionIndex: request.sectionIndex)
            ) { kind, tuning, wholeTab in
                actions.changeStaffTuning(sectionIndex: request.sectionIndex, kind: kind, tuning: tuning, wholeTab: wholeTab)
            }
        }
    }

    private var fretPad: some View {
        FretPadView(history: history, onKey: { actions.fretPadKey(key: $0) }, onDone: { actions.closeFretPad() })
    }

    /// Scrolls to the staff the fret pad writes in, if it's out of sight
    private func showStaff(_ scroll: ScrollViewProxy) {
        if state.editor.fretPadOpen, let selectedSection { scroll.scrollTo(selectedSection) }
    }

    /// What a staff's menu calls changing its tuning, or nil if there's nothing to change
    private var changeTuningLabel: String? {
        if state.canChangeType { return L.s("action_change_instrument_or_tuning") }
        return state.tunings.isEmpty ? nil : L.s("action_change_tuning")
    }

    @ViewBuilder
    private func sectionView(index: Int, section: EditorSection) -> some View {
        let text = content.textOf(section)
        let holdsSelection = selectedSection == index
        let selection: Range<Int>? = holdsSelection ? state.editor.selection.map { content.offsetIn(section, $0.start)..<content.offsetIn(section, $0.end) } : nil
        let showsField = section.kind == .text || (state.editor.staffAsText && holdsSelection)
        let focus = FocusRequest(request: state.editor.focusRequest, wanted: holdsSelection && showsField && !state.editor.fretPadOpen && (wasTyping || !state.editor.cursorFromHistory), resign: state.editor.fretPadOpen)
        let revision = state.editor.revision
        let onChange: (String, Range<Int>, Range<Int>?) -> Void = { newText, range, composition in
            actions.sectionTextChanged(
                sectionIndex: index,
                text: newText,
                selection: TextSelection(range.lowerBound, range.upperBound),
                composition: composition.map { TextSelection($0.lowerBound, $0.upperBound) }
            )
        }

        switch section.kind {
        case .text:
            ChordTextEditor(
                text: text,
                selection: selection,
                revision: revision,
                marks: ChordMark.marks(content, section),
                selectedChord: state.editor.selectedChord,
                showPlaceholder: content.sections.count == 1,
                focus: focus,
                history: history,
                onChange: onChange,
                onCopy: { actions.textCopied() },
                onChangeChord: { mark in chordPicker = .rename(line: mark.line, chordIndex: mark.chordIndex, current: mark.name) },
                onMoveChord: { mark, delta in actions.moveChord(line: mark.line, chordIndex: mark.chordIndex, delta: delta) },
                onDropChord: { mark, line, column in
                    actions.moveChordTo(line: mark.line, chordIndex: mark.chordIndex, to: DocPosition(line: section.start + line, column: column))
                },
                onDeleteChord: { mark in actions.removeChord(line: mark.line, chordIndex: mark.chordIndex) },
                onSelectChord: { mark in actions.selectChord(line: mark.line, chordIndex: mark.chordIndex) },
                onFocused: { actions.closeFretPad() }
            )
        case .staff:
            if showsField {
                StaffTextEditor(text: text, selection: selection, revision: revision, focus: focus, history: history, onChange: onChange)
            } else {
                let lines = (section.start..<section.end).map { content.lines[$0].line.text }
                TabStaffGrid(
                    lines: lines,
                    cursor: holdsSelection && state.editor.fretPadOpen ? state.editor.selection.map { StaffCursor(line: $0.start.line - section.start, column: $0.start.column) } : nil,
                    onCellTapped: { line, column in actions.staffCellTapped(sectionIndex: index, line: line, column: column) },
                    onEditAsText: { actions.editStaffAsText(sectionIndex: index) },
                    changeTuningLabel: changeTuningLabel,
                    onChangeTuning: { tuningStaff = StaffTuningRequest(sectionIndex: index) },
                    onDelete: { actions.deleteStaff(sectionIndex: index) }
                )
            }
        }
    }
}

/// Why the chord picker is open
private enum ChordPickerRequest: Identifiable {
    case addAtCursor
    case rename(line: Int, chordIndex: Int, current: String)

    var id: String {
        switch self {
        case .addAtCursor: "cursor"
        case .rename(let line, let index, _): "rename-\(line)-\(index)"
        }
    }

    var isRename: Bool { if case .rename = self { true } else { false } }
    var currentName: String { if case .rename(_, _, let current) = self { current } else { "" } }
}

/// Whether a text field should take or give up the focus. `request` goes up each time the editor moves the cursor
/// itself (`DocumentEditorState.focusRequest`).
struct FocusRequest: Equatable {
    var request: Int
    var wanted: Bool
    var resign: Bool
}

/// The editor's undo and redo, and whether there's anything for them to do
struct EditorUndoRedo {
    var canUndo = false
    var canRedo = false
    var undo: () -> Void = {}
    var redo: () -> Void = {}
}

/// The undo manager of the editor's text views: the system's undo and redo (shaking the phone, the three-finger swipe,
/// ⌘Z) go to the editor's own history, since a text view's only knows its text and not the chords above it
final class EditorUndoManager: UndoManager {
    var history = EditorUndoRedo()

    override init() {
        super.init()
        disableUndoRegistration()
    }

    override var canUndo: Bool { history.canUndo }
    override var canRedo: Bool { history.canRedo }
    override func undo() { history.undo() }
    override func redo() { history.redo() }
    // would turn registration back on
    override func removeAllActions() {}
}

/// Font metrics shared by the editor's text, staves and chords
enum EditorFont {
    static let size: CGFloat = 16
    /// How tall each line of text is, as a multiple of the font size: the room above the letters holds the chords
    static let lineHeightMultiple: CGFloat = 2.4

    static func mono(bold: Bool = false) -> UIFont {
        UIFontMetrics(forTextStyle: .body).scaledFont(for: .monospacedSystemFont(ofSize: size, weight: bold ? .bold : .regular))
    }

    static func charWidth(_ font: UIFont) -> CGFloat { ("0" as NSString).size(withAttributes: [.font: font]).width }
}
