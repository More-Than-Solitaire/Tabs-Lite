import SharedStubs
import SwiftUI

/// The keys to choose from: a sheet on an iPhone, a popover on an iPad
struct KeyList: View {
    let picker: KeyPickerState
    /// The user picked a key, which may be the one shown
    let onPick: (KeyChoice) -> Void
    /// Whether all twelve keys are shown, rather than only the easier ones
    @State private var showingAll = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    rows(picker.choices)
                } footer: {
                    if picker.noEasierKey { Text(L.s("tab_no_easier_key")) }
                }
                Section {
                    if showingAll { rows(picker.otherKeys) }
                    Button(L.s(showingAll ? "tab_show_fewer_keys" : "tab_show_all_keys")) { withAnimation { showingAll.toggle() } }
                }
            }
            .navigationTitle(L.s("tab_choose_key"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
        .frame(minWidth: 340, minHeight: 420)
        .presentationDetents([.medium, .large])
    }

    private func rows(_ choices: [KeyChoice]) -> some View {
        ForEach(choices, id: \.self) { choice in
            Button { onPick(choice) } label: { KeyChoiceLabel(picker: picker, choice: choice) }
                .buttonStyle(.plain)
                .accessibilityAddTraits(choice.isSameKey(as: picker.keys.current) ? .isSelected : [])
        }
    }
}
