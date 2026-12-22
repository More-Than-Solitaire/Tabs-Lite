import SharedStubs
import SwiftUI

/// The settings that apply to the whole app; a tab's own are beside it (`TVTabSettings`)
struct TVSettingsPage: View {
    @State private var viewModel: (any AdvancedSettingsViewModeling)?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                if let viewModel {
                    TVOptionMenu(
                        label: L.s("ios_appearance_title"), options: ThemeSelection.allCases, selected: viewModel.state.appTheme, name: \.label,
                        onSelect: { viewModel.setAppTheme(theme: $0) }
                    )
                    TVOptionMenu(
                        label: L.s("chord_notation_title"), options: ChordNotation.allCases, selected: viewModel.state.chordNotation, name: \.label,
                        onSelect: { viewModel.setChordNotation(notation: $0) }
                    )
                    Text(L.s("chord_notation_description")).font(.callout).foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: 1100)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 60)
        }
        .onAppear { if viewModel == nil { viewModel = TVScreens.settings() } }
    }
}
