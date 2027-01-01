import SharedStubs
import SwiftUI
import UIKit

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
        view.accessibilityHint = L.s("ios_editor_hint")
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
            return [
                ChordAction(title: L.s("action_change_chord"), systemImage: "pencil") { onChangeChord(mark) },
                ChordAction(title: L.s("action_move_chord_left"), systemImage: "arrow.left", attributes: .keepsMenuPresented) { move(-1) },
                ChordAction(title: L.s("action_move_chord_right"), systemImage: "arrow.right", attributes: .keepsMenuPresented) { move(1) },
                ChordAction(title: L.s("generic_action_delete"), systemImage: "trash", attributes: .destructive) { onDeleteChord(mark) },
            ]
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

    /// Draws the chords, each with what can be done to it in the menu that holding it opens
    func setMarks(_ marks: [ChordMark], selected: ChordPlace? = nil, actions: (ChordMark) -> [ChordAction]) {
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
            button.setActions(actions(mark), title: mark.name)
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

/// Something to do to a chord
struct ChordAction {
    let title: String
    let systemImage: String
    /// How its menu item looks, and whether the menu stays open after it
    var attributes: UIMenuElement.Attributes = []
    let perform: () -> Void
}

/// A chord above the text, which `ChordTextUIView` also gives the touches just beside it
final class ChordButton: UIButton {
    /// How far beside, and above or below, a chord it can still be held; any further below, a word under a chord
    /// couldn't be held to select it
    static let reach = CGSize(width: 20, height: 8)

    /// Puts `actions` in the menu that holding the chord opens, and in VoiceOver's actions, as it may not offer a held menu's
    func setActions(_ actions: [ChordAction], title: String) {
        menu = UIMenu(title: title, children: actions.map { action in
            UIAction(title: action.title, image: UIImage(systemName: action.systemImage), attributes: action.attributes) { _ in action.perform() }
        })
        accessibilityCustomActions = actions.map { action in
            UIAccessibilityCustomAction(name: action.title) { _ in
                action.perform()
                return true
            }
        }
    }

    /// A button keeps the taps on it from the views it's in, but one beside the chord is for the text
    override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        if gestureRecognizer is UITapGestureRecognizer, gestureRecognizer.view !== self, !bounds.contains(gestureRecognizer.location(in: self)) {
            return true
        }
        return super.gestureRecognizerShouldBegin(gestureRecognizer)
    }
}
