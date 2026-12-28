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

    private var content: EditorContent { state.editor.content }

    private var selectedSection: Int? { state.editor.selection.flatMap { content.sectionIndexOf($0.start) } }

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
        VStack(spacing: 0) {
            GeometryReader { viewport in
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
            }

            Divider()
            if state.editor.fretPadOpen && fretPadDisplay.showsPad {
                FretPadView(history: history, onKey: { actions.fretPadKey(key: $0) }, onDone: { actions.closeFretPad() })
                    .transition(.move(edge: .bottom))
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
        .animation(.snappy, value: state.editor.fretPadOpen)
        .animation(.snappy, value: fretPadDisplay)
        .background {
            if state.editor.fretPadOpen {
                FretKeyCatcher(cursor: state.editor.selection) { key in
                    fretPadDisplay = fretPadDisplay.afterTyping
                    actions.fretPadKey(key: key)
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

/// The staff at `sectionIndex` whose instrument or tuning is being changed
private struct StaffTuningRequest: Identifiable {
    let sectionIndex: Int
    var id: Int { sectionIndex }
}

/// Asks which instrument and tuning a staff of tablature is for, and whether the rest of the tab is too
/// (`StaffTuningSheet.kt`)
private struct StaffTuningSheet: View {
    /// The tunings the tab can have as it is
    let tunings: [TabTuning]
    let canChangeInstrument: Bool
    /// Whether changing the whole tab renames the strings under other notes
    let otherStavesHaveNotes: Bool
    /// The tuning is nil for drums, which have none
    let onChange: (_ kind: NewTabKind, _ tuning: TabTuning?, _ wholeTab: Bool) -> Void
    private let currentInstrument: NewTabKind
    @State private var instrument: NewTabKind
    @State private var tuning: TabTuning?
    @Environment(\.dismiss) private var dismiss

    init(kind: NewTabKind, tuning: TabTuning?, tunings: [TabTuning], canChangeInstrument: Bool, otherStavesHaveNotes: Bool, onChange: @escaping (_ kind: NewTabKind, _ tuning: TabTuning?, _ wholeTab: Bool) -> Void) {
        self.tunings = tunings
        self.canChangeInstrument = canChangeInstrument
        self.otherStavesHaveNotes = otherStavesHaveNotes
        self.onChange = onChange
        // tablature in a chords tab is for guitar
        currentInstrument = canChangeInstrument && !kind.isTabs ? .guitarTabs : kind
        _instrument = State(initialValue: currentInstrument)
        _tuning = State(initialValue: tuning)
    }

    private var options: [TabTuning] { instrument == currentInstrument ? tunings : instrument.tunings }
    private var fits: Bool { options.isEmpty || options.contains { $0 == tuning } }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TablatureInstrumentPickers(kind: $instrument, tuning: $tuning, tunings: options, canChangeInstrument: canChangeInstrument)
                } footer: {
                    Text(L.s("hint_change_staff_tuning"))
                }
                Section {
                    Button(L.s("action_change_whole_tab")) { change(wholeTab: true) }
                    Button(L.s("action_change_only_this_tablature")) { change(wholeTab: false) }
                } footer: {
                    if otherStavesHaveNotes { Text(L.s("message_other_tablature_has_notes")) }
                }
                .disabled(!fits)
            }
            .navigationTitle(L.s(canChangeInstrument ? "action_change_instrument_or_tuning" : "action_change_tuning"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
            .onChange(of: instrument) {
                if !fits { tuning = options.first }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func change(wholeTab: Bool) {
        onChange(instrument, options.isEmpty ? nil : tuning, wholeTab)
        dismiss()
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

private extension UIResponder {
    /// The first responder, as `noteFirstResponder` found it
    private static weak var firstResponder: UIResponder?

    /// Whether a text field or view has the focus, and so the keyboard
    static var isTyping: Bool {
        firstResponder = nil
        UIApplication.shared.sendAction(#selector(noteFirstResponder), to: nil, from: nil, for: nil)
        return firstResponder is any UITextInput
    }

    @objc private func noteFirstResponder() { UIResponder.firstResponder = self }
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

// MARK: - Chords above text

/// A chord drawn above the text: the `chordIndex`th chord of document line `line`, at column `offset` of it; above
/// character `anchor` of the section's text (UTF-16), or `extraColumns` characters past it when it's past the end
/// of its line
struct ChordMark: Hashable {
    let line: Int
    let chordIndex: Int
    let name: String
    let offset: Int
    let anchor: Int
    let extraColumns: Int

    static func marks(_ content: EditorContent, _ section: EditorSection) -> [ChordMark] {
        var marks: [ChordMark] = []
        var lineStart = 0
        for line in section.start..<section.end {
            let editorLine = content.lines[line].line
            let length = editorLine.text.utf16.count
            for (index, chord) in (editorLine.chordLine?.chords ?? []).enumerated() {
                let column = min(chord.offset, length)
                marks.append(ChordMark(line: line, chordIndex: index, name: chord.name, offset: chord.offset, anchor: lineStart + column, extraColumns: chord.offset - column))
            }
            lineStart += length + 1
        }
        return marks
    }

    /// Where the `chordIndex`th of a line's chords (at `offsets`, in order) ends up after moving it `delta` columns:
    /// `EditorContent.moveChord` keeps a line's chords sorted by offset (stably, and never before column 0), so
    /// moving one past another changes its index
    static func indexAfterMove(offsets: [Int], chordIndex: Int, delta: Int) -> Int {
        guard let moved = offsetsAfterMovingChord(offsets, chordIndex: chordIndex, delta: delta) else { return chordIndex }
        let order = moved.indices.sorted { (moved[$0], $0) < (moved[$1], $1) }
        return order.firstIndex(of: chordIndex) ?? chordIndex
    }
}

/// A section of text with its chords drawn in the room above each line. A tap only ever moves the cursor, on a chord
/// to the letter it's above, which selects it; holding a chord, or just beside it, opens its menu.
struct ChordTextEditor: UIViewRepresentable {
    let text: String
    let selection: Range<Int>?
    /// `DocumentEditorState.revision`: the view takes `text` and `selection` only when it goes up
    let revision: Int
    let marks: [ChordMark]
    /// The chord to highlight, or nil for none
    let selectedChord: ChordPlace?
    let showPlaceholder: Bool
    let focus: FocusRequest
    let history: EditorUndoRedo
    let onChange: (String, Range<Int>, Range<Int>?) -> Void
    /// The selected text is about to be copied or cut
    let onCopy: () -> Void
    let onChangeChord: (ChordMark) -> Void
    let onMoveChord: (ChordMark, Int) -> Void
    let onDeleteChord: (ChordMark) -> Void
    /// A chord was tapped, and the cursor is at it
    let onSelectChord: (ChordMark) -> Void
    let onFocused: () -> Void

    func makeUIView(context: Context) -> ChordTextUIView {
        let view = ChordTextUIView()
        view.delegate = context.coordinator
        view.accessibilityHint = L.s("message_visual_editor_hint_hold")
        context.coordinator.restyle = { ($0 as? ChordTextUIView)?.restyle() }
        return view
    }

    func updateUIView(_ view: ChordTextUIView, context: Context) {
        let coordinator = context.coordinator
        coordinator.onChange = onChange
        coordinator.onFocus = onFocused
        view.onCopy = onCopy
        view.onSelectChord = onSelectChord
        view.editorUndoManager.history = history
        view.placeholder = showPlaceholder ? L.s("hint_visual_editor_line") : nil
        coordinator.sync(view, text: text, selection: selection, revision: revision) { view.setStyledText($0) }
        view.setMarks(marks, selected: selectedChord) { [weak view] mark in
            // the menu stays open to move the chord again, unless moving it re-sorted its line's chords: the menu
            // would then act on whichever chord took its place
            let move = { (delta: Int) in
                view?.chordWillMove(mark, by: delta)
                onMoveChord(mark, delta)
            }
            return UIMenu(title: mark.name, children: [
                UIAction(title: L.s("action_change_chord"), image: UIImage(systemName: "pencil")) { _ in onChangeChord(mark) },
                UIAction(title: L.s("action_move_chord_left"), image: UIImage(systemName: "arrow.left"), attributes: .keepsMenuPresented) { _ in move(-1) },
                UIAction(title: L.s("action_move_chord_right"), image: UIImage(systemName: "arrow.right"), attributes: .keepsMenuPresented) { _ in move(1) },
                UIAction(title: L.s("generic_action_delete"), image: UIImage(systemName: "trash"), attributes: .destructive) { _ in onDeleteChord(mark) },
            ])
        }
        coordinator.syncFocus(view, focus)
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: ChordTextUIView, context: Context) -> CGSize? {
        let width = proposal.width ?? 320
        return CGSize(width: width, height: uiView.sizeThatFits(CGSize(width: width, height: .greatestFiniteMagnitude)).height)
    }

    func makeCoordinator() -> EditorTextCoordinator { EditorTextCoordinator() }
}

/// The text view behind `ChordTextEditor`, on TextKit 1 so chords can be placed from the glyph layout
final class ChordTextUIView: UITextView, ContentTextInput {
    /// The selected text is about to be copied or cut: the pasteboard only gets the text, without its chords
    var onCopy: (() -> Void)?
    /// A chord was tapped, and the cursor is at it
    var onSelectChord: ((ChordMark) -> Void)?
    var placeholder: String? {
        didSet {
            placeholderLabel.text = placeholder
            updatePlaceholder()
        }
    }
    let editorUndoManager = EditorUndoManager()
    override var undoManager: UndoManager? { editorUndoManager }
    private let placeholderLabel = UILabel()
    private var marks: [ChordMark] = []
    private var buttons: [ChordButton] = []
    private(set) var monoFont = EditorFont.mono()
    private var charWidth: CGFloat { EditorFont.charWidth(monoFont) }
    private var lineHeight: CGFloat { (monoFont.pointSize * EditorFont.lineHeightMultiple).rounded() }

    init() {
        let storage = NSTextStorage()
        let layout = NSLayoutManager()
        storage.addLayoutManager(layout)
        let container = NSTextContainer(size: CGSize(width: 0, height: CGFloat.greatestFiniteMagnitude))
        container.widthTracksTextView = true
        container.lineFragmentPadding = 0
        layout.addTextContainer(container)
        super.init(frame: .zero, textContainer: container)
        isScrollEnabled = false
        backgroundColor = .clear
        textContainerInset = .zero
        autocapitalizationType = .sentences
        smartQuotesType = .no
        smartDashesType = .no
        // a space added around pasted words would make them differ from what was copied, losing their chords
        smartInsertDeleteType = .no
        typingAttributes = baseAttributes(bold: false)
        placeholderLabel.textColor = .placeholderText
        placeholderLabel.isUserInteractionEnabled = false
        placeholderLabel.isAccessibilityElement = false
        addSubview(placeholderLabel)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

    // MARK: text and style

    override func copy(_ sender: Any?) {
        onCopy?()
        super.copy(sender)
    }

    override func cut(_ sender: Any?) {
        onCopy?()
        super.cut(sender)
    }

    private func baseAttributes(bold: Bool) -> [NSAttributedString.Key: Any] {
        let paragraph = NSMutableParagraphStyle()
        paragraph.minimumLineHeight = lineHeight
        paragraph.maximumLineHeight = lineHeight
        return [.font: bold ? EditorFont.mono(bold: true) : monoFont, .foregroundColor: UIColor.label, .paragraphStyle: paragraph]
    }

    func setStyledText(_ text: String) {
        monoFont = EditorFont.mono()
        attributedText = NSAttributedString(string: text, attributes: baseAttributes(bold: false))
        restyle()
    }

    private static let heading = try! NSRegularExpression(pattern: #"^\s*\[[^\[\]]+\]\s*$"#, options: [.anchorsMatchLines])

    /// Bold lines that are section headings such as `[Chorus]`, without moving any characters
    func restyle() {
        let full = NSRange(location: 0, length: textStorage.length)
        textStorage.beginEditing()
        textStorage.setAttributes(baseAttributes(bold: false), range: full)
        for match in Self.heading.matches(in: textStorage.string, range: full) {
            textStorage.addAttribute(.font, value: EditorFont.mono(bold: true), range: match.range)
        }
        textStorage.endEditing()
        typingAttributes = baseAttributes(bold: false)
        updatePlaceholder()
        setNeedsLayout()
    }

    private func updatePlaceholder() {
        placeholderLabel.isHidden = placeholder == nil || textStorage.length > 0
    }

    // MARK: chords

    func setMarks(_ marks: [ChordMark], selected: ChordPlace? = nil, menu: (ChordMark) -> UIMenu) {
        self.marks = marks
        while buttons.count < marks.count {
            var configuration = UIButton.Configuration.plain()
            configuration.contentInsets = NSDirectionalEdgeInsets(top: 1, leading: 3, bottom: 1, trailing: 3)
            let button = ChordButton(configuration: configuration)
            // a tap moves the cursor, so the menu opens when the chord is held
            button.addTarget(self, action: #selector(chordTapped(_:event:)), for: .touchUpInside)
            addSubview(button)
            buttons.append(button)
        }
        while buttons.count > marks.count { buttons.removeLast().removeFromSuperview() }
        for (button, mark) in zip(buttons, marks) {
            var title = AttributedString(mark.name)
            title.uiKit.font = UIFontMetrics(forTextStyle: .body).scaledFont(for: .monospacedSystemFont(ofSize: EditorFont.size - 1, weight: .bold))
            button.configuration?.attributedTitle = title
            button.tintColor = .tintColor
            let isSelected = selected == ChordPlace(line: mark.line, chordIndex: mark.chordIndex)
            button.configuration?.background.backgroundColor = isSelected ? UIColor.tintColor.withAlphaComponent(0.25) : .clear
            button.accessibilityTraits = isSelected ? [.button, .selected] : .button
            button.menu = menu(mark)
            button.accessibilityLabel = mark.name
        }
        setNeedsLayout()
    }

    /// `mark`'s menu moved it: close the menu if that re-sorts its line's chords, since the chord button it belongs
    /// to will then show another chord
    func chordWillMove(_ mark: ChordMark, by delta: Int) {
        let line = marks.filter { $0.line == mark.line }.sorted { $0.chordIndex < $1.chordIndex }
        guard ChordMark.indexAfterMove(offsets: line.map(\.offset), chordIndex: mark.chordIndex, delta: delta) != mark.chordIndex,
              let index = marks.firstIndex(where: { $0.line == mark.line && $0.chordIndex == mark.chordIndex }),
              buttons.indices.contains(index) else { return }
        buttons[index].contextMenuInteraction?.dismissMenu()
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        placeholderLabel.font = monoFont
        placeholderLabel.sizeToFit()
        placeholderLabel.frame.origin = CGPoint(x: textContainerInset.left, y: textContainerInset.top + lineHeight - placeholderLabel.frame.height)
        layoutChords()
    }

    private struct Place { var lineTop: CGFloat; var baseline: CGFloat; var x: CGFloat }

    private func layoutChords() {
        guard !marks.isEmpty, marks.count == buttons.count else { return }
        layoutManager.ensureLayout(for: textContainer)
        let places = marks.indices.map { ($0, place(marks[$0])) }.sorted { ($0.1.lineTop, $0.1.x) < ($1.1.lineTop, $1.1.x) }
        var lastRight: [CGFloat: CGFloat] = [:]
        for (i, place) in places {
            let button = buttons[i]
            let size = button.intrinsicContentSize
            var left = max(place.x, lastRight[place.lineTop] ?? 0)
            left = min(left, max(bounds.width - textContainerInset.left - size.width, 0))
            lastRight[place.lineTop] = left + size.width + 4
            let top = max(place.baseline - monoFont.ascender - size.height, place.lineTop)
            button.frame = CGRect(x: left + textContainerInset.left, y: top + textContainerInset.top, width: size.width, height: size.height)
        }
    }

    private func place(_ mark: ChordMark) -> Place {
        let length = textStorage.length
        let anchor = min(max(mark.anchor, 0), length)
        let extra = CGFloat(mark.extraColumns) * charWidth
        if anchor < length {
            let glyph = layoutManager.glyphIndexForCharacter(at: anchor)
            let line = layoutManager.lineFragmentRect(forGlyphAt: glyph, effectiveRange: nil)
            let location = layoutManager.location(forGlyphAt: glyph)
            return Place(lineTop: line.minY, baseline: line.minY + location.y, x: line.minX + location.x + extra)
        }
        let extraLine = layoutManager.extraLineFragmentRect
        if length == 0 || !extraLine.isEmpty {
            // an empty last line
            let line = extraLine.isEmpty ? CGRect(x: 0, y: 0, width: 0, height: lineHeight) : extraLine
            return Place(lineTop: line.minY, baseline: line.maxY + monoFont.descender, x: line.minX + extra)
        }
        let glyph = layoutManager.glyphIndexForCharacter(at: length - 1)
        let line = layoutManager.lineFragmentRect(forGlyphAt: glyph, effectiveRange: nil)
        let glyphRect = layoutManager.boundingRect(forGlyphRange: NSRange(location: glyph, length: 1), in: textContainer)
        return Place(lineTop: line.minY, baseline: line.minY + layoutManager.location(forGlyphAt: glyph).y, x: glyphRect.maxX + extra)
    }

    /// Put the cursor before the letter the tapped chord is above. A tap beside the chord is the text's own.
    @objc private func chordTapped(_ button: ChordButton, event: UIEvent?) {
        if let touch = event?.touches(for: button)?.first, !button.bounds.contains(touch.location(in: button)) { return }
        guard let index = buttons.firstIndex(of: button), marks.indices.contains(index) else { return }
        becomeFirstResponder()
        selectedRange = NSRange(location: min(marks[index].anchor, textStorage.length), length: 0)
        onSelectChord?(marks[index])
    }

    /// The chord nearest to `point` among those that can be held from there, or nil. While text is selected, only from on
    /// the chord: the room around it would be in the way of the selection's handles.
    private func chordButton(near point: CGPoint) -> ChordButton? {
        func distance(_ button: ChordButton) -> CGFloat {
            let frame = button.frame
            return hypot(max(frame.minX - point.x, point.x - frame.maxX, 0), max(frame.minY - point.y, point.y - frame.maxY, 0))
        }
        let reach = selectedRange.length > 0 ? .zero : ChordButton.reach
        return buttons.filter { $0.frame.insetBy(dx: -reach.width, dy: -reach.height).contains(point) }.min { distance($0) < distance($1) }
    }

    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
        let hit = super.hitTest(point, with: event)
        return hit == nil ? nil : chordButton(near: point) ?? hit
    }

    /// The text's own taps and long presses would take a touch on a chord from its button and menu. Beside a chord, only
    /// its long presses would.
    override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        if gestureRecognizer.view === self, !(gestureRecognizer is UIPanGestureRecognizer) {
            let point = gestureRecognizer.location(in: self)
            if let button = chordButton(near: point), gestureRecognizer is UILongPressGestureRecognizer || button.frame.contains(point) {
                return false
            }
        }
        return super.gestureRecognizerShouldBegin(gestureRecognizer)
    }
}

/// A chord above the text, which `ChordTextUIView` also gives the touches just beside it
final class ChordButton: UIButton {
    /// How far beside, and above or below, a chord it can still be held; any further below, a word under a chord
    /// couldn't be held to select it
    static let reach = CGSize(width: 20, height: 8)

    /// A button keeps the taps on it from the views it's in, but one beside the chord is for the text
    override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        if gestureRecognizer is UITapGestureRecognizer, gestureRecognizer.view !== self, !bounds.contains(gestureRecognizer.location(in: self)) {
            return true
        }
        return super.gestureRecognizerShouldBegin(gestureRecognizer)
    }
}

// MARK: - Shared text view plumbing

/// A text view the tab's content is written in (rather than one of its details), whose keyboard can have the
/// details' room
protocol ContentTextInput: UITextView {}

/// A plain text view the content is written in
final class ContentTextView: UITextView, ContentTextInput {
    let editorUndoManager = EditorUndoManager()
    override var undoManager: UndoManager? { editorUndoManager }
}

/// Reports a text view's text, selection and the text the keyboard is composing (its marked text), and keeps the
/// view in step with the state without disturbing that composition
final class EditorTextCoordinator: NSObject, UITextViewDelegate {
    var onChange: (String, Range<Int>, Range<Int>?) -> Void = { _, _, _ in }
    var onFocus: () -> Void = {}
    var restyle: ((UITextView) -> Void)?
    /// Scroll the text view's scrolling container to keep the caret in sight (it doesn't scroll itself)
    var revealsCaret = false
    private var isUpdating = false
    private var handledFocusRequest = 0
    /// The revision the view last took the text of, nil until it has
    private var shownRevision: Int?
    /// What was reported last, nil once the view has taken a new revision
    private var reported: Report?

    /// What the view shows, as `onChange` is told
    private struct Report: Equatable {
        let text: String
        let selection: Range<Int>
        let composition: Range<Int>?
    }

    /// Show `text` and `selection` if `revision` went up since the view last took them. Otherwise the view keeps
    /// what it shows: what it reported reaches the state a moment later, by which time more may have been typed.
    func sync(_ view: UITextView, text: String, selection: Range<Int>?, revision: Int, setText: (String) -> Void) {
        // the keyboard is composing: the view has the newest text
        guard view.markedTextRange == nil, shownRevision != revision else { return }
        shownRevision = revision
        reported = nil
        isUpdating = true
        defer { isUpdating = false }
        if view.text != text { setText(text) }
        if let selection {
            let length = (text as NSString).length
            let start = min(selection.lowerBound, length)
            let range = NSRange(location: start, length: min(selection.upperBound, length) - start)
            if view.selectedRange != range { view.selectedRange = range }
        }
    }

    func syncFocus(_ view: UITextView, _ focus: FocusRequest) {
        if focus.resign {
            if view.isFirstResponder { DispatchQueue.main.async { view.resignFirstResponder() } }
            return
        }
        guard focus.request != handledFocusRequest else { return }
        handledFocusRequest = focus.request
        if focus.wanted && focus.request > 0 && !view.isFirstResponder {
            DispatchQueue.main.async { view.becomeFirstResponder() }
        }
    }

    func textViewDidChange(_ textView: UITextView) {
        if textView.markedTextRange == nil { restyle?(textView) }
        report(textView)
        revealCaretSoon(textView)
    }

    func textViewDidChangeSelection(_ textView: UITextView) {
        report(textView)
        revealCaretSoon(textView)
    }

    /// Once the view has been laid out again (it widens as lines get longer), scroll it into sight
    func revealCaretSoon(_ textView: UITextView) {
        guard revealsCaret else { return }
        DispatchQueue.main.async { [weak textView] in
            if let textView { Self.revealCaret(textView) }
        }
    }

    /// Scroll the nearest scroll view `view` is in so its caret, and a couple of characters around it, are in sight
    static func revealCaret(_ view: UITextView) {
        guard view.isFirstResponder, let position = view.selectedTextRange?.end else { return }
        var ancestor = view.superview
        while let candidate = ancestor, !(candidate is UIScrollView) { ancestor = candidate.superview }
        guard let scrollView = ancestor as? UIScrollView else { return }
        let margin = EditorFont.charWidth(view.font ?? EditorFont.mono()) * 2
        let caret = view.caretRect(for: position).insetBy(dx: -margin, dy: 0)
        scrollView.scrollRectToVisible(view.convert(caret, to: scrollView), animated: false)
    }

    func textViewDidBeginEditing(_ textView: UITextView) {
        if !isUpdating { onFocus() }
    }

    private func report(_ textView: UITextView) {
        guard !isUpdating else { return }
        let range = textView.selectedRange
        var composition: Range<Int>?
        if let marked = textView.markedTextRange {
            let start = textView.offset(from: textView.beginningOfDocument, to: marked.start)
            composition = start..<textView.offset(from: textView.beginningOfDocument, to: marked.end)
        }
        // an edit is reported for the selection and again for the text; the state may have changed it (Backspace after a
        // chord deletes the chord), so the second would be taken for another edit
        let report = Report(text: textView.text, selection: range.location..<(range.location + range.length), composition: composition)
        guard report != reported else { return }
        reported = report
        onChange(report.text, report.selection, report.composition)
    }
}

// MARK: - Tablature

/// A staff of tablature as text to type in (`StaffField`): monospace lines that keep their alignment, scrolled
/// sideways rather than wrapped, following the caret
struct StaffTextEditor: View {
    let text: String
    let selection: Range<Int>?
    let revision: Int
    let focus: FocusRequest
    let history: EditorUndoRedo
    let onChange: (String, Range<Int>, Range<Int>?) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            StaffTextView(text: text, selection: selection, revision: revision, focus: focus, history: history, onChange: onChange)
                .padding(8)
        }
        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 6))
        .padding(.vertical, 4)
    }
}

private struct StaffTextView: UIViewRepresentable {
    let text: String
    let selection: Range<Int>?
    let revision: Int
    let focus: FocusRequest
    let history: EditorUndoRedo
    let onChange: (String, Range<Int>, Range<Int>?) -> Void

    func makeUIView(context: Context) -> ContentTextView {
        let view = ContentTextView()
        view.isScrollEnabled = false
        view.backgroundColor = .clear
        view.textContainerInset = .zero
        view.textContainer.lineFragmentPadding = 0
        view.textContainer.lineBreakMode = .byClipping
        view.autocapitalizationType = .none
        view.autocorrectionType = .no
        view.spellCheckingType = .no
        view.smartQuotesType = .no
        view.smartDashesType = .no
        view.keyboardType = .asciiCapable
        view.delegate = context.coordinator
        context.coordinator.revealsCaret = true
        return view
    }

    func updateUIView(_ view: ContentTextView, context: Context) {
        context.coordinator.onChange = onChange
        view.editorUndoManager.history = history
        view.font = EditorFont.mono()
        context.coordinator.sync(view, text: text, selection: selection, revision: revision) { view.text = $0 }
        context.coordinator.syncFocus(view, focus)
        context.coordinator.revealCaretSoon(view)
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: ContentTextView, context: Context) -> CGSize? {
        let font = EditorFont.mono()
        // what the view shows, which is ahead of `text` while typing
        let lines = (uiView.text ?? text).components(separatedBy: "\n")
        let widest = CGFloat(lines.map(\.utf16.count).max() ?? 0) * EditorFont.charWidth(font)
        return CGSize(width: max(widest + EditorFont.charWidth(font) * 2, proposal.width.map { $0 - 16 } ?? 200, 200), height: CGFloat(lines.count) * font.lineHeight + 4)
    }

    func makeCoordinator() -> EditorTextCoordinator { EditorTextCoordinator() }
}

/// A staff of tablature shown as a grid (`TabStaffGrid`): tapping a cell puts the cursor there for the fret pad.
/// Lines keep their alignment and scroll sideways rather than wrapping.
struct TabStaffGrid: View {
    let lines: [String]
    let cursor: StaffCursor?
    let onCellTapped: (_ line: Int, _ column: Int) -> Void
    let onEditAsText: () -> Void
    /// What the menu calls `onChangeTuning`, or nil to leave it out
    var changeTuningLabel: String? = nil
    var onChangeTuning: () -> Void = {}
    let onDelete: () -> Void
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        let font = EditorFont.mono()
        let charWidth = EditorFont.charWidth(font)
        let lineHeight = ceil(font.lineHeight)
        HStack(alignment: .top, spacing: 0) {
            ScrollViewReader { proxy in
                ScrollView(.horizontal, showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(lines.indices, id: \.self) { i in
                            Text(verbatim: lines[i].isEmpty ? " " : lines[i])
                                .font(.system(size: font.pointSize, design: .monospaced))
                                .fixedSize()
                                .frame(height: lineHeight, alignment: .leading)
                        }
                    }
                    .background(alignment: .topLeading) {
                        if let cursor, lines.indices.contains(cursor.line) {
                            let text = lines[cursor.line]
                            // a two-digit fret is one note: highlight both digits
                            let wide = text.isDigit(at: cursor.column) && text.isDigit(at: cursor.column + 1)
                            RoundedRectangle(cornerRadius: 2)
                                .fill(Color.accentColor.opacity(0.3))
                                .frame(width: charWidth * (wide ? 2 : 1), height: lineHeight)
                                // before the padding, so scrolling to it centers the cell, not everything left of it
                                .id("staff-cursor")
                                .padding(.leading, CGFloat(cursor.column) * charWidth)
                                .padding(.top, CGFloat(cursor.line) * lineHeight)
                        }
                    }
                    .contentShape(Rectangle())
                    .onTapGesture { location in
                        onCellTapped(Int(location.y / lineHeight), Int(location.x / charWidth))
                    }
                    .padding(8)
                }
                .onChange(of: cursor) {
                    guard cursor != nil else { return }
                    withAnimation { proxy.scrollTo("staff-cursor", anchor: .center) }
                }
            }
            Menu {
                Button(L.s("action_edit_as_text"), systemImage: "character.cursor.ibeam", action: onEditAsText)
                if let changeTuningLabel { Button(changeTuningLabel, systemImage: "tuningfork", action: onChangeTuning) }
                Button(L.s("action_delete_tablature"), systemImage: "trash", role: .destructive, action: onDelete)
            } label: {
                Image(systemName: "ellipsis.circle")
                    .imageScale(.large)
                    .padding(10)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel(L.s("generic_action_more"))
        }
        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 6))
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(lines.joined(separator: "\n"))
        .accessibilityAction(named: L.s("action_edit_as_text"), onEditAsText)
        .accessibilityAction(named: L.s("action_delete_tablature"), onDelete)
        .accessibilityAction { onCellTapped(0, 0) }
    }
}

private extension String {
    func isDigit(at index: Int) -> Bool {
        let units = Array(utf16)
        guard units.indices.contains(index) else { return false }
        return (48...57).contains(units[index])
    }
}

// MARK: - Bars under the editor

/// Keys for writing tablature, shown instead of the keyboard while a staff has the cursor (`FretPad.kt`): frets,
/// techniques, moving the cursor, and adding or removing columns
struct FretPadView: View {
    let history: EditorUndoRedo
    let onKey: (FretPadKey) -> Void
    let onDone: () -> Void

    var body: some View {
        VStack(spacing: 6) {
            HStack {
                UndoRedoButtons(history: history)
                Text(L.s("message_fret_pad_hint"))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
                Spacer()
                Button(L.s("generic_action_done"), action: onDone).bold()
            }
            .padding(.horizontal, 8)
            keyRow {
                ForEach(Array(1...9) + [0], id: \.self) { digit in
                    PadKey(label: "\(digit)") { onKey(.digit(digit)) }
                }
            }
            keyRow {
                ForEach(Array(TabStaff.symbols), id: \.self) { symbol in
                    PadKey(label: String(symbol)) { onKey(.symbol(symbol)) }
                }
                PadKey(label: "|", description: L.s("action_add_bar_line")) { onKey(.bar) }
            }
            keyRow {
                PadKey(systemImage: "arrow.left", description: L.s("action_previous_column"), isArrow: true) { onKey(.left) }
                PadKey(systemImage: "arrow.up", description: L.s("action_string_above"), isArrow: true) { onKey(.up) }
                PadKey(systemImage: "arrow.down", description: L.s("action_string_below"), isArrow: true) { onKey(.down) }
                PadKey(systemImage: "arrow.right", description: L.s("action_next_column"), isArrow: true) { onKey(.right) }
                PadKey(systemImage: "plus", description: L.s("action_insert_column")) { onKey(.insertColumn) }
                PadKey(systemImage: "minus", description: L.s("action_delete_column")) { onKey(.deleteColumn) }
                PadKey(systemImage: "delete.left", description: L.s("action_clear_note")) { onKey(.clear) }
            }
        }
        .padding(.horizontal, 6)
        .padding(.vertical, 8)
        .background(Color(.systemGroupedBackground))
    }

    private func keyRow<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        HStack(spacing: 5) { content() }
    }
}

private struct PadKey: View {
    var label: String? = nil
    var systemImage: String? = nil
    var description: String? = nil
    /// A key that moves the cursor stands out from those that write
    var isArrow = false
    let action: () -> Void
    @State private var taps = 0

    var body: some View {
        Button {
            taps += 1
            action()
        } label: {
            Group {
                if let systemImage {
                    Image(systemName: systemImage).font(.body.weight(.medium))
                } else {
                    Text(verbatim: label ?? "").font(.title3.monospaced())
                }
            }
            .frame(maxWidth: .infinity, minHeight: 44)
        }
        .buttonStyle(PadKeyStyle(isArrow: isArrow))
        .sensoryFeedback(.selection, trigger: taps)
        .accessibilityLabel(description ?? label ?? "")
    }
}

private struct PadKeyStyle: ButtonStyle {
    let isArrow: Bool

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(isArrow ? AnyShapeStyle(Color(.systemBackground)) : AnyShapeStyle(.primary))
            .background(
                RoundedRectangle(cornerRadius: 8)
                    .fill(isArrow ? Color.accentColor.opacity(configuration.isPressed ? 0.7 : 1) : configuration.isPressed ? Color(.systemGray3) : Color(.secondarySystemGroupedBackground))
                    .shadow(color: .black.opacity(0.15), radius: 0, x: 0, y: 1)
            )
    }
}

/// Undo and Redo, each disabled while there's nothing for it to do
struct UndoRedoButtons: View {
    let history: EditorUndoRedo

    var body: some View {
        HStack(spacing: 0) {
            button("generic_action_undo", systemImage: "arrow.uturn.backward", action: history.undo)
                .keyboardShortcut("z", modifiers: .command)
                .disabled(!history.canUndo)
            button("generic_action_redo", systemImage: "arrow.uturn.forward", action: history.redo)
                .keyboardShortcut("z", modifiers: [.command, .shift])
                .disabled(!history.canRedo)
        }
    }

    private func button(_ key: String, systemImage: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(L.s(key))
    }
}

/// The bar under the editor (`EditorChordBar`): Undo and Redo, which stay put, and beside them a section heading, the
/// chords already in the tab, a new chord, or a staff of tablature, each added at the cursor
struct EditorChordBar: View {
    let history: EditorUndoRedo
    let usedChords: [String]
    let onInsertChord: (String) -> Void
    let onNewChord: () -> Void
    let onInsertSection: (String) -> Void
    let onInsertTablature: () -> Void

    static let sectionKeys = ["section_intro", "section_verse", "section_pre_chorus", "section_chorus", "section_bridge", "section_solo", "section_outro"]

    var body: some View {
        HStack(spacing: 0) {
            UndoRedoButtons(history: history)
                .padding(.leading, 4)
            Divider().frame(height: 24)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    Menu {
                        ForEach(Self.sectionKeys, id: \.self) { key in
                            Button(L.s(key)) { onInsertSection(L.s(key)) }
                        }
                    } label: {
                        Label(L.s("action_add_section"), systemImage: "plus")
                    }
                    ForEach(usedChords, id: \.self) { chord in
                        Button { onInsertChord(chord) } label: {
                            Text(verbatim: chord).bold().foregroundStyle(.tint)
                        }
                        .accessibilityLabel(L.s("action_insert_chord") + " " + chord)
                    }
                    Button(action: onNewChord) { Label(L.s("label_create_tab_chord"), systemImage: "plus") }
                    Button(action: onInsertTablature) { Label(L.s("action_add_tablature"), systemImage: "plus") }
                }
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .padding(.horizontal)
                .padding(.vertical, 8)
            }
        }
        .background(.bar)
    }
}

/// What takes `EditorChordBar`'s place while the chord `name` is selected (`SelectedChordBar`): Undo and Redo, and
/// buttons to change, move or delete the chord, or to go back to that bar
private struct SelectedChordBar: View {
    let history: EditorUndoRedo
    let name: String
    let onMove: (_ delta: Int) -> Void
    let onChange: () -> Void
    let onDelete: () -> Void
    let onClose: () -> Void

    var body: some View {
        HStack(spacing: 0) {
            UndoRedoButtons(history: history)
                .padding(.leading, 4)
            Divider().frame(height: 24)
            Text(verbatim: name)
                .bold()
                .foregroundStyle(.tint)
                .lineLimit(1)
                .padding(.horizontal, 8)
            Spacer(minLength: 0)
            button("action_move_chord_left", systemImage: "arrow.left") { onMove(-1) }
            button("action_move_chord_right", systemImage: "arrow.right") { onMove(1) }
            button("action_change_chord", systemImage: "pencil", action: onChange)
            button("generic_action_delete", systemImage: "trash", action: onDelete)
            button("generic_action_close", systemImage: "xmark", action: onClose)
        }
        .padding(.vertical, 4)
        .background(.bar)
    }

    private func button(_ key: String, systemImage: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(L.s(key))
    }
}

#Preview("Visual editor") {
    let viewModel = FakeCreateTabViewModel(songId: "song-amazing-grace", tabId: "sample-amazing-grace")
    return DocumentEditorView(state: viewModel.state, actions: viewModel)
}

#Preview("Fret pad") {
    FretPadView(history: EditorUndoRedo(canUndo: true), onKey: { _ in }, onDone: {})
}
