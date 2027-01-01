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
/// to the letter it's above, which selects it; holding a chord, or just beside it, opens its menu, and dragging it from
/// there moves it, also to another section's text.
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
    /// A chord, maybe another section's, was dropped on this section's `line`th line, above its `column`th character
    let onDropChord: (_ mark: ChordMark, _ line: Int, _ column: Int) -> Void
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
        view.onDropChord = onDropChord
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
    /// A chord was dropped on a line of this text, above the character at a column of it
    var onDropChord: ((_ mark: ChordMark, _ line: Int, _ column: Int) -> Void)?
    var placeholder: String? {
        didSet {
            placeholderLabel.text = placeholder
            updatePlaceholder()
        }
    }
    let editorUndoManager = EditorUndoManager()
    override var undoManager: UndoManager? { editorUndoManager }
    private let placeholderLabel = UILabel()
    /// Where a chord being dragged would go, hidden while none is over the text
    private let dropCaret = UIView()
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
        dropCaret.backgroundColor = .tintColor
        dropCaret.isUserInteractionEnabled = false
        dropCaret.isHidden = true
        addSubview(dropCaret)
        addInteraction(UIDropInteraction(delegate: self))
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
            let drag = UIDragInteraction(delegate: self)
            // off by default on an iPhone
            drag.isEnabled = true
            button.addInteraction(drag)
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

    /// Where a chord goes: above the `column`th character of the `line`th line of the text
    struct DropTarget: Equatable {
        let line: Int
        /// In UTF-16; past the end of the line for a chord after its last word
        let column: Int
        /// The caret to show there
        let caret: CGRect
    }

    /// Where a chord whose left edge is dropped at `point` goes: the nearest character of the nearest line
    func dropTarget(at point: CGPoint) -> DropTarget {
        layoutManager.ensureLayout(for: textContainer)
        let x = point.x - textContainerInset.left
        let y = point.y - textContainerInset.top
        let text = textStorage.string as NSString
        func target(line: Int, column: Int, x: CGFloat, in rect: CGRect) -> DropTarget {
            DropTarget(line: line, column: column, caret: CGRect(x: x - 1, y: rect.minY, width: 2, height: lineHeight).offsetBy(dx: textContainerInset.left, dy: textContainerInset.top))
        }
        let extraLine = layoutManager.extraLineFragmentRect
        if text.length == 0 || (!extraLine.isEmpty && y >= extraLine.minY) {
            // an empty last line
            let column = max(Int((x / charWidth).rounded()), 0)
            return target(line: text.components(separatedBy: "\n").count - 1, column: column, x: CGFloat(column) * charWidth, in: CGRect(x: 0, y: extraLine.minY, width: 0, height: lineHeight))
        }

        // the row it's on, which is part of a line that wraps
        var glyphs = NSRange()
        let rect = layoutManager.lineFragmentRect(forGlyphAt: layoutManager.glyphIndex(for: CGPoint(x: 0, y: max(y, 0)), in: textContainer), effectiveRange: &glyphs)
        let row = layoutManager.characterRange(forGlyphRange: glyphs, actualGlyphRange: nil)
        var lineStart = 0, lineEnd = 0
        text.getLineStart(&lineStart, end: nil, contentsEnd: &lineEnd, for: NSRange(location: row.location, length: 0))
        let line = text.substring(to: lineStart).components(separatedBy: "\n").count - 1
        let rowEnd = min(NSMaxRange(row), lineEnd)

        var nearest = (column: 0, x: rect.minX)
        var index = row.location
        while index < rowEnd {
            let left = rect.minX + layoutManager.location(forGlyphAt: layoutManager.glyphIndexForCharacter(at: index)).x
            if index == row.location || abs(left - x) < abs(nearest.x - x) { nearest = (index - lineStart, left) }
            index = NSMaxRange(text.rangeOfComposedCharacterSequence(at: index))
        }
        // past the last word; the end of any other row is the start of the next one
        if rowEnd == lineEnd {
            let end = rowEnd > row.location ? layoutManager.boundingRect(forGlyphRange: layoutManager.glyphRange(forCharacterRange: NSRange(location: row.location, length: rowEnd - row.location), actualCharacterRange: nil), in: textContainer).maxX : rect.minX
            if abs(end - x) < abs(nearest.x - x) || x > end {
                let extra = max(Int(((x - end) / charWidth).rounded()), 0)
                nearest = (lineEnd - lineStart + extra, end + CGFloat(extra) * charWidth)
            }
        }
        return target(line: line, column: nearest.column, x: nearest.x, in: rect)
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

/// What dragging a chord carries, only within the app
private struct DraggedChord {
    let mark: ChordMark
    /// How far right of the chord's left edge the finger holds it
    let grabX: CGFloat
}

extension ChordTextUIView: UIDragInteractionDelegate, UIDropInteractionDelegate {
    func dragInteraction(_ interaction: UIDragInteraction, itemsForBeginning session: any UIDragSession) -> [UIDragItem] {
        guard let button = interaction.view as? ChordButton, let index = buttons.firstIndex(of: button), marks.indices.contains(index) else { return [] }
        // nothing in it for other apps, or for a text view's own drops
        let item = UIDragItem(itemProvider: NSItemProvider())
        item.localObject = DraggedChord(mark: marks[index], grabX: session.location(in: button).x)
        return [item]
    }

    func dragInteraction(_ interaction: UIDragInteraction, sessionIsRestrictedToDraggingApplication session: any UIDragSession) -> Bool { true }

    private func draggedChord(_ session: any UIDropSession) -> DraggedChord? {
        session.localDragSession?.items.first?.localObject as? DraggedChord
    }

    private func dropTarget(of chord: DraggedChord, _ session: any UIDropSession) -> DropTarget {
        let finger = session.location(in: self)
        return dropTarget(at: CGPoint(x: finger.x - chord.grabX, y: finger.y))
    }

    func dropInteraction(_ interaction: UIDropInteraction, canHandle session: any UIDropSession) -> Bool { draggedChord(session) != nil }

    func dropInteraction(_ interaction: UIDropInteraction, sessionDidUpdate session: any UIDropSession) -> UIDropProposal {
        guard let chord = draggedChord(session) else { return UIDropProposal(operation: .cancel) }
        dropCaret.frame = dropTarget(of: chord, session).caret
        dropCaret.isHidden = false
        return UIDropProposal(operation: .move)
    }

    func dropInteraction(_ interaction: UIDropInteraction, sessionDidExit session: any UIDropSession) { dropCaret.isHidden = true }

    func dropInteraction(_ interaction: UIDropInteraction, sessionDidEnd session: any UIDropSession) { dropCaret.isHidden = true }

    func dropInteraction(_ interaction: UIDropInteraction, performDrop session: any UIDropSession) {
        dropCaret.isHidden = true
        guard let chord = draggedChord(session) else { return }
        let target = dropTarget(of: chord, session)
        onDropChord?(chord.mark, target.line, target.column)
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
