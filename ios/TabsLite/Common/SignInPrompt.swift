import AuthenticationServices
import SharedStubs
import SwiftUI

extension EnvironmentValues {
    /// Makes the ViewModel of the popup that asks to sign in (`signInPrompt`)
    @Entry var makeSignInPrompt: (() -> any SignInPromptViewModeling)? = nil
}

extension View {
    /// Says what was just tapped needs a free account (`message`, the key of a string, or nil) and signs in right there
    /// (`SignInPrompt.kt`), then calls `onSignedIn`
    func signInPrompt(_ message: Binding<String?>, alternative: SignInAlternative? = nil, onSignedIn: @escaping () -> Void = {}) -> some View {
        modifier(SignInPromptModifier(message: message, alternative: alternative, onSignedIn: onSignedIn))
    }
}

/// A button of the popup that goes on without an account; `action` closes the popup
struct SignInAlternative {
    let label: String
    let action: () -> Void
}

/// Shows the popup over the screen while there's a message
private struct SignInPromptModifier: ViewModifier {
    @Binding var message: String?
    let alternative: SignInAlternative?
    let onSignedIn: () -> Void
    @Environment(\.makeSignInPrompt) private var makeSignInPrompt
    /// Whether the popup closed because the user signed in; what they were doing waits until it's gone, since it may open another
    @State private var signedIn = false

    func body(content: Content) -> some View {
        content.sheet(isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } }), onDismiss: {
            if signedIn { onSignedIn() }
            signedIn = false
        }) {
            if let makeSignInPrompt, let message {
                WithViewModel(make: makeSignInPrompt) { viewModel in
                    SignInPromptSheet(viewModel: viewModel, message: message, alternative: alternative) {
                        signedIn = true
                        self.message = nil
                    }
                }
            }
        }
    }
}

/// What the account is needed for, and the ways to sign in
private struct SignInPromptSheet: View {
    let viewModel: any SignInPromptViewModeling
    let message: String
    let alternative: SignInAlternative?
    let onSignedIn: () -> Void
    @Environment(\.dismiss) private var dismiss

    private var state: SignInPromptUiState { viewModel.state }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text(L.s(message))
                    if let alternative { Button(alternative.label, action: alternative.action) }
                }
                if let error = state.errorMessage {
                    Section { Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(.red) }
                }
                SignInSection(viewModel: viewModel, arePasskeysAvailable: state.arePasskeysAvailable, emailLinkSentTo: state.emailLinkSentTo)
            }
            .disabled(state.isBusy)
            .overlay { if state.isBusy { ProgressView() } }
            .navigationTitle(L.s("account_free_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_cancel")) { dismiss() } }
            }
        }
        // closing it would cancel the end of signing in
        .interactiveDismissDisabled(state.isBusy)
        .onChange(of: state.isSignedIn && !state.isBusy) { _, isDone in if isDone { onSignedIn() } }
        .onDisappear { viewModel.onDismiss() }
    }
}

/// The ways to sign in, on the account screen and in the popup
struct SignInSection: View {
    let viewModel: any SigningIn
    let arePasskeysAvailable: Bool
    let emailLinkSentTo: String?
    /// Finishes signing in with a link that was opened, once the user has typed its address again; nil if none is waiting for that
    var onFinishEmailSignIn: ((String) -> Void)?
    @State private var email = ""
    @State private var appleNonce = ""
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        Section {
            SignInWithAppleButton(.signIn) { request in
                request.requestedScopes = [.email]
                let nonce = AppleNonce.make()
                appleNonce = nonce.raw
                request.nonce = nonce.hashed
            } onCompletion: { result in
                switch result {
                case .success(let authorization):
                    if let credential = authorization.credential as? ASAuthorizationAppleIDCredential,
                       let token = credential.identityToken.flatMap({ String(data: $0, encoding: .utf8) }) {
                        viewModel.signInWithApple(idToken: token, rawNonce: appleNonce)
                    } else {
                        viewModel.onAppleSignInFailed(code: "NO_TOKEN")
                    }
                case .failure(let error):
                    let isCancelled = (error as? ASAuthorizationError)?.code == .canceled
                    viewModel.onAppleSignInFailed(code: isCancelled ? nil : "APPLE_\((error as NSError).code)")
                }
            }
            .signInWithAppleButtonStyle(colorScheme == .dark ? .white : .black)
            // the style is only read when the button is made
            .id(colorScheme)
            .frame(height: 48)
            .listRowInsets(EdgeInsets())

            Button { viewModel.signInWithGoogle() } label: {
                Label {
                    Text(L.s("account_action_sign_in_google"))
                } icon: {
                    Image("GoogleLogo").resizable().scaledToFit().frame(width: 18, height: 18)
                }
                .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)

            if arePasskeysAvailable {
                Button { viewModel.signInWithPasskey() } label: {
                    Label(L.s("account_action_sign_in_passkey"), systemImage: "person.badge.key.fill").frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
            }

            if let emailLinkSentTo {
                Text(L.s("account_email_link_sent", emailLinkSentTo)).font(.footnote)
            }
            if onFinishEmailSignIn != nil {
                Text(L.s("account_email_link_confirm_prompt")).font(.footnote)
            }
            TextField(L.s("account_email_label"), text: $email)
                .keyboardType(.emailAddress)
                .textContentType(.emailAddress)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            Button(L.s(onFinishEmailSignIn != nil ? "account_action_finish_sign_in" : "account_action_send_email_link")) {
                if let onFinishEmailSignIn { onFinishEmailSignIn(email) } else { viewModel.sendEmailLink(email: email) }
            }
            .disabled(!email.contains("@"))
            Text(L.s("terms_agree_sign_in")).font(.footnote)
            Link(L.s("terms_of_use"), destination: URL(string: "https://tabslite.com/terms")!).font(.footnote)
        } header: {
            Text(L.s("action_sign_in"))
        }
    }
}
