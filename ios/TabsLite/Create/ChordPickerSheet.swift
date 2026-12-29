import SharedStubs
import SwiftUI

/// Pick a chord (`ChordPickerDialog.kt`): the chords already in the tab, common chords, or any name typed in
struct ChordPickerSheet: View {
    let title: String
    var initialChord = ""
    var usedChords: [String] = []
    let onPick: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(L.s("label_create_tab_chord"), text: $name)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .onSubmit(pick)
                }
                if !usedChords.isEmpty {
                    Section {
                        FlowLayout(spacing: 8, lineSpacing: 8) {
                            ForEach(usedChords, id: \.self) { chord in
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
                Section {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 6)) {
                        ForEach(CommonChords.kinds, id: \.self) { kind in
                            ForEach(CommonChords.roots, id: \.self) { root in
                                Button(root + kind) {
                                    name = root + kind
                                    pick()
                                }
                                .buttonStyle(.bordered)
                                .font(.callout.monospaced())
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
        .onAppear { name = initialChord }
    }

    private func pick() {
        // braces would break the chord's markup (`{ch:A}}`), as Android's ChordPickerDialog keeps out
        let chord = sanitizeChordName(name)
        guard !chord.isEmpty else { return }
        onPick(chord)
        dismiss()
    }
}
