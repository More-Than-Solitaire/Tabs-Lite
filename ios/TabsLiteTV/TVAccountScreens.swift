import CoreImage.CIFilterBuiltins
import SharedStubs
import SwiftUI

/// The account: a code to sign in with, or who's signed in, with signing out and deleting it
struct TVAccountScreen: View {
    @State private var model: TVAccountModel?
    @State private var confirmingDelete = false

    var body: some View {
        ScrollView {
            if let model {
                content(model)
                    .frame(maxWidth: 1300, alignment: .leading)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 60)
            }
        }
        .toolbar(.hidden, for: .tabBar)
        .onAppear { if model == nil { model = TVScreens.account() } }
        .onDisappear { model?.stop() }
    }

    @ViewBuilder private func content(_ model: TVAccountModel) -> some View {
        let state = model.account.state
        VStack(alignment: .leading, spacing: 40) {
            Text(L.s("ios_account_title")).font(.title2)
            if state.isSignedIn {
                signedIn(model, state)
            } else {
                Text(L.s("ios_tv_account_prompt")).foregroundStyle(.secondary)
                TVSignInCode(state: model.signIn) { model.newCode() }
                    .onAppear { model.start() }
                    .onDisappear { model.stop() }
            }
        }
        .alert(L.s("error"), isPresented: Binding(get: { state.errorMessage != nil }, set: { if !$0 { model.account.dismissError() } })) {
            Button(L.s("generic_action_dismiss"), role: .cancel) { model.account.dismissError() }
        } message: {
            Text(L.s("account_error", state.errorMessage ?? ""))
        }
        .confirmationDialog(L.s("account_delete_confirm_title"), isPresented: $confirmingDelete, titleVisibility: .visible) {
            Button(L.s("account_action_delete"), role: .destructive) { model.account.deleteAccount() }
            Button(L.s("generic_action_cancel"), role: .cancel) {}
        } message: {
            Text(L.s("ios_account_delete_confirm_message_free"))
        }
    }

    @ViewBuilder private func signedIn(_ model: TVAccountModel, _ state: AccountUiState) -> some View {
        if let email = state.signedInEmail { Text(L.s("account_signed_in_as", email)) }
        if state.hasUnavailablePro { Text(L.s("ios_pro_unavailable")).foregroundStyle(.secondary) }
        HStack(spacing: 24) {
            Button(L.s("account_action_sign_out")) { model.account.signOut() }
            if !model.isDeletedOnPhone {
                // not `.destructive`, whose red text can't be read on its red button until it has focus
                Button(L.s("account_action_delete")) { confirmingDelete = true }
            }
            if state.isBusy { ProgressView() }
        }
        .disabled(state.isBusy)
        if model.isDeletedOnPhone { Text(L.s("ios_tv_delete_on_iphone")).font(.callout).foregroundStyle(.secondary) }
    }
}

/// The code to approve on a phone or computer, also as a QR code (`TvSignInCard.kt`)
private struct TVSignInCode: View {
    let state: TVSignInState
    let onNewCode: () -> Void

    var body: some View {
        HStack(spacing: 60) {
            VStack(alignment: .leading, spacing: 24) {
                Text(L.s("tv_sign_in_title")).font(.title3)
                switch state {
                case .starting: Text(L.s("tv_sign_in_getting_code"))
                case .offline: Text(L.s("tv_sign_in_offline"))
                case .paused:
                    Text(L.s("tv_sign_in_paused"))
                    Button(L.s("tv_sign_in_new_code"), action: onNewCode)
                case .showCode(let code, let site, _):
                    Text(L.s("tv_sign_in_instructions", site))
                    Text(code).font(.system(size: 90, weight: .bold, design: .monospaced)).foregroundStyle(Color.accentColor)
                    Text(L.s("tv_sign_in_waiting")).font(.callout).foregroundStyle(.secondary)
                }
            }
            Spacer()
            if case .showCode(_, _, let link) = state, let image = Self.qrCode(link) {
                Image(uiImage: image)
                    .interpolation(.none)
                    .resizable()
                    .frame(width: 320, height: 320)
                    .padding(24)
                    // black on white in either theme, or phones can't read it
                    .background(.white)
                    .accessibilityLabel(L.s("tv_sign_in_qr_description"))
            }
        }
    }

    private static func qrCode(_ text: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        guard let output = filter.outputImage, let image = CIContext().createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: image)
    }
}

/// What went wrong or could be better, sent to the developer, with an email address if the user wants a reply
struct TVFeedbackForm: View {
    let heading: String
    let onSend: (_ message: String, _ email: String?) -> Void
    @State private var message = ""
    @State private var email = ""
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 32) {
            Text(heading).font(.title3)
            TextField(L.s("feedback_hint_message"), text: $message)
            TextField(L.s("feedback_hint_email"), text: $email)
                .keyboardType(.emailAddress)
                .textContentType(.emailAddress)
            Text(L.s("feedback_disclosure")).font(.callout).foregroundStyle(.secondary)
            HStack(spacing: 24) {
                Button(L.s("feedback_action_send")) {
                    onSend(message, email.isEmpty ? nil : email)
                    dismiss()
                }
                .disabled(message.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                Button(L.s("feedback_action_cancel"), role: .cancel) { dismiss() }
            }
        }
        .frame(maxWidth: 1000)
        .padding(60)
    }
}
