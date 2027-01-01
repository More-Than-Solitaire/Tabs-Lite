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
        modifier(AccountPromptModifier(message: message, needsPro: false, alternative: alternative, onGetPro: {}, onReady: onSignedIn))
    }

    /// The popup of `proNeededAlert`, which also counts it: use that one
    func proNeededPrompt(_ message: Binding<String?>, onGetPro: @escaping () -> Void, onUnlocked: @escaping () -> Void) -> some View {
        modifier(AccountPromptModifier(message: message, needsPro: true, alternative: nil, onGetPro: onGetPro, onReady: onUnlocked))
    }
}

/// A button of the popup that goes on without an account; `action` closes the popup
struct SignInAlternative {
    let label: String
    let action: () -> Void
}

/// Shows the popup over the screen while there's a message
private struct AccountPromptModifier: ViewModifier {
    /// How the popup closed, other than by the user giving up
    private enum Outcome {
        /// The account has what's needed
        case ready
        /// The user wants to get Pro
        case getPro
    }

    @Binding var message: String?
    /// Whether it takes Pro rather than any account
    let needsPro: Bool
    let alternative: SignInAlternative?
    let onGetPro: () -> Void
    let onReady: () -> Void
    @Environment(\.makeSignInPrompt) private var makeSignInPrompt
    /// What to do once the popup is gone, since that may open another; nil if the user closed it
    @State private var outcome: Outcome?

    func body(content: Content) -> some View {
        content.sheet(isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } }), onDismiss: {
            let closedFor = outcome
            self.outcome = nil
            switch closedFor {
            case .ready: onReady()
            case .getPro: onGetPro()
            case nil: break
            }
        }) {
            if let makeSignInPrompt, let message {
                WithViewModel(make: makeSignInPrompt) { viewModel in
                    AccountPromptSheet(
                        viewModel: viewModel, message: message, needsPro: needsPro, alternative: alternative,
                        onGetPro: { close(.getPro) }, onReady: { close(.ready) }
                    )
                }
            }
        }
    }

    private func close(_ outcome: Outcome) {
        self.outcome = outcome
        message = nil
    }
}

/// What the account or Pro is needed for, then the ways to sign in, or once signed in to an account without Pro a button to get it
private struct AccountPromptSheet: View {
    let viewModel: any SignInPromptViewModeling
    let message: String
    /// Whether it takes Pro rather than any account
    let needsPro: Bool
    let alternative: SignInAlternative?
    let onGetPro: () -> Void
    /// Called once the account has what's needed
    let onReady: () -> Void
    @Environment(\.dismiss) private var dismiss

    private var state: SignInPromptUiState { viewModel.state }

    /// Whether the account has what's needed; not while it's still busy, as closing would cancel the end of signing in
    private var isReady: Bool { state.isSignedIn && !state.isBusy && (!needsPro || state.isPlus) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text(needsPro ? L.proNeeded(message) : L.s(message))
                    if needsPro && !state.isSignedIn { Text(signInFirst) }
                    if let alternative { Button(alternative.label, action: alternative.action) }
                    if needsPro && state.isSignedIn && !state.isCheckingPro && !state.isPlus {
                        Button(action: onGetPro) { Text(L.s("plus_action_get")).frame(maxWidth: .infinity) }
                            .buttonStyle(.tintProminent)
                            .listRowSeparator(.hidden)
                    }
                }
                if let error = state.errorMessage {
                    Section { Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(.red) }
                }
                if !state.isSignedIn {
                    SignInSection(viewModel: viewModel, arePasskeysAvailable: state.arePasskeysAvailable, emailLinkSentTo: state.emailLinkSentTo)
                }
            }
            .disabled(state.isBusy)
            .overlay { if state.isBusy || (needsPro && state.isCheckingPro) { ProgressView() } }
            .navigationTitle(L.s(needsPro ? "plus_title" : "account_free_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_cancel")) { dismiss() } }
            }
        }
        // signed in, there's only a sentence and a button
        .presentationDetents(needsPro && state.isSignedIn ? [.medium, .large] : [.large])
        .interactiveDismissDisabled(state.isBusy)
        .onChange(of: isReady) { _, isReady in if isReady { onReady() } }
        .goesOnAfterSignIn(while: !state.isSignedIn)
        .onDisappear { viewModel.onDismiss() }
    }

    /// That accounts are free, or if someone pays for everyone's Pro, that signing in is all it takes
    private var signInFirst: String {
        guard let until = state.proSponsoredUntil else { return L.s("pro_prompt_sign_in_first") }
        return L.s("sponsor_sign_in_to_get", until.formatted(date: .long, time: .omitted))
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
            .frame(height: 50)
            .clipShape(Capsule())
            .listRowSeparator(.hidden)

            Button { viewModel.signInWithGoogle() } label: {
                Label {
                    Text(L.s("account_action_sign_in_google"))
                } icon: {
                    Image("GoogleLogo").resizable().scaledToFit().frame(width: 18, height: 18)
                }
                .frame(maxWidth: .infinity)
            }
            .signInButtonStyle()

            if arePasskeysAvailable {
                Button { viewModel.signInWithPasskey() } label: {
                    Label(L.s("account_action_sign_in_passkey"), systemImage: "person.badge.key.fill").frame(maxWidth: .infinity)
                }
                .signInButtonStyle()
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

private extension View {
    /// The shape and size of Apple's button, so none of the ways to sign in stands out
    func signInButtonStyle() -> some View {
        buttonStyle(.bordered)
            .buttonBorderShape(.capsule)
            .controlSize(.large)
            .listRowSeparator(.hidden)
    }
}
