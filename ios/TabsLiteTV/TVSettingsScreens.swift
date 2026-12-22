import SharedStubs
import SwiftUI

/// The settings that apply to the whole app; a tab's own are beside it (`TVTabSettings`)
struct TVSettingsPage: View {
    let home: any HomeViewModeling
    @Environment(TVRouter.self) private var router
    @State private var sendingFeedback = false
    @State private var viewModel: (any AdvancedSettingsViewModeling)?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                Button { router.open(.account) } label: {
                    Label(L.s(home.state.proAvailable ? "ios_account_and_pro_title" : "ios_account_title"), systemImage: "person.crop.circle").frame(maxWidth: .infinity, alignment: .leading)
                }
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
                Button { sendingFeedback = true } label: {
                    Label(L.s("feedback_title"), systemImage: "envelope").frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .frame(maxWidth: 1100)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 60)
        }
        .sheet(isPresented: $sendingFeedback) {
            TVFeedbackForm(heading: L.s("feedback_title")) { home.sendFeedback(message: $0, email: $1) }
        }
        .onAppear { if viewModel == nil { viewModel = TVScreens.settings() } }
    }
}
