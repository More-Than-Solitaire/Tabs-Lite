import SharedStubs
import SwiftUI
import UIKit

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
private struct UndoRedoButtons: View {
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
struct SelectedChordBar: View {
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

#Preview("Fret pad") {
    FretPadView(history: EditorUndoRedo(canUndo: true), onKey: { _ in }, onDone: {})
}
