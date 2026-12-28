import SharedStubs
import SwiftUI

/// The keys to choose from: a sheet on an iPhone, a popover on an iPad
struct KeyList: View {
    let picker: KeyPickerState
    /// The user picked a key, which may be the one shown
    let onPick: (KeyChoice) -> Void

    var body: some View {
        NavigationStack {
            List(picker.choices, id: \.self) { choice in
                Button { onPick(choice) } label: { KeyChoiceLabel(picker: picker, choice: choice) }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(choice.isSameKey(as: picker.keys.current) ? .isSelected : [])
            }
            .navigationTitle(L.s("tab_choose_key"))
            .navigationBarTitleDisplayMode(.inline)
        }
        .frame(minWidth: 340, minHeight: 420)
        .presentationDetents([.medium, .large])
    }
}
