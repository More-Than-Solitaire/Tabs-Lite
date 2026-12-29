import SharedStubs
import SwiftUI
import UIKit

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
