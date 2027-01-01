import SharedStubs
import SwiftUI

/// Signs a TV in to this phone's account by the code it shows (`TvApprovalScreen.kt`), opened by the QR code on the TV. A link only
/// fills the code in: somebody could send one with their own TV's code, to get into the account of whoever opens it.
struct TvApprovalScreen: View {
    let viewModel: any TvApprovalViewModeling
    @Environment(Router.self) private var router
    /// What the field shows, with any dash the user typed
    @State private var code = ""
    @FocusState private var isTyping: Bool

    private var state: TvApprovalUiState { viewModel.state }

    var body: some View {
        Form {
            if !state.isSignedIn {
                Section {
                    Text(L.s("tv_approve_sign_in_first"))
                    Button(L.s("action_sign_in")) { router.push(.signIn) }
                }
            } else if state.result == .approved {
                Label(L.s("tv_approve_done"), systemImage: "checkmark.circle.fill")
            } else {
                approval
            }
        }
        .readableWidth()
        .navigationTitle(L.s("tv_approve_title"))
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { if code.isEmpty { code = state.formattedCode } }
    }

    /// The code, whose account the TV gets into, and the button that approves it
    @ViewBuilder private var approval: some View {
        Section {
            TextField(L.s("tv_approve_code_label"), text: Binding(get: { code }, set: {
                code = $0.uppercased()
                viewModel.onCodeChange(code: $0)
            }))
            .font(.title2.monospaced())
            .textInputAutocapitalization(.characters)
            .autocorrectionDisabled()
            .keyboardType(.asciiCapable)
            // Done only closes the keyboard: approving lets the TV into the account, so it takes the button that says so
            .submitLabel(.done)
            .focused($isTyping)
            .disabled(state.isBusy)
        } header: {
            Text(L.s("tv_approve_code_label"))
        } footer: {
            switch state.result {
            case .wrongCode: Text(L.s("tv_approve_wrong_code")).foregroundStyle(.red)
            case .failed: Text(L.s("tv_approve_failed")).foregroundStyle(.red)
            case .alreadyApproved: Text(L.s("tv_approve_already"))
            case .approved, nil: EmptyView()
            }
        }
        Section {
            Text(L.s("tv_approve_warning"))
            if let email = state.signedInEmail { Text(L.s("tv_approve_account", email)) }
            Button(action: approve) {
                HStack {
                    Text(L.s("tv_approve_action"))
                    Spacer()
                    if state.isBusy { ProgressView() }
                }
            }
            .disabled(!state.canApprove)
        }
    }

    private func approve() {
        isTyping = false
        viewModel.approve()
    }
}

#if DEBUG
#Preview {
    NavigationStack { TvApprovalScreen(viewModel: SampleViewModelFactory.shared.tvApproval(linkCode: "BCDFGHJK")) }
        .environment(Router())
}
#endif
