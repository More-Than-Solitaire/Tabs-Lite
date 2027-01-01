import SharedStubs
import SwiftUI

/// Pick a chord (`ChordPickerDialog.kt`): any name typed in, or a suggestion, from the chords already in the tab and
/// common ones, that starts with it
struct ChordPickerSheet: View {
    let title: String
    let usedChords: [String]
    let onPick: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @FocusState private var isTyping: Bool

    init(title: String, initialChord: String = "", usedChords: [String] = [], onPick: @escaping (String) -> Void) {
        self.title = title
        self.usedChords = usedChords
        self.onPick = onPick
        _name = State(initialValue: initialChord)
    }

    private var suggestions: [String] { CommonChords.suggestions(typed: name, usedChords: usedChords) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(L.s("label_create_tab_chord"), text: $name)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.done)
                        .focused($isTyping)
                        .onSubmit(pick)
                        // typing replaces the chord that's being changed
                        .onReceive(NotificationCenter.default.publisher(for: UITextField.textDidBeginEditingNotification)) { note in
                            (note.object as? UITextField)?.selectAll(nil)
                        }
                }
                if !suggestions.isEmpty {
                    Section {
                        FlowLayout(spacing: 8, lineSpacing: 8) {
                            ForEach(suggestions, id: \.self) { chord in
                                Button(chord) {
                                    name = chord
                                    pick()
                                }
                                .buttonStyle(.bordered)
                                .font(.callout.monospaced().bold())
                            }
                        }
                    }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done"), action: pick).disabled(sanitizeChordName(name).isEmpty) }
            }
        }
        .presentationDetents([.medium, .large])
        .onAppear { isTyping = true }
    }

    private func pick() {
        // braces would break the chord's markup (`{ch:A}}`), as Android's ChordPickerDialog keeps out
        let chord = sanitizeChordName(name)
        guard !chord.isEmpty else { return }
        onPick(chord)
        dismiss()
    }
}
