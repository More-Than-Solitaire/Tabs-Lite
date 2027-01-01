import SwiftUI

extension EnvironmentValues {
    /// The signed in account's email address, or nil if signed out (set by `RootView`)
    @Entry var accountEmail: String?
}

/// Send feedback to the developer (`FeedbackSheet.kt`), without the screenshot Android can attach
struct FeedbackSheet: View {
    /// The sheet's title, which says what the feedback is about
    let title: String
    /// Called with what was written and the address to answer, if one was given, before the sheet closes
    let onSend: (_ message: String, _ email: String?) -> Void
    @Environment(\.dismiss) private var dismiss
    /// The address the email field starts with
    @Environment(\.accountEmail) private var accountEmail
    @State private var message = ""
    @State private var email = ""
    /// Whether the question whether to throw away what was written is shown
    @State private var asksToDiscard = false

    /// What was written, without spaces around it
    private var trimmedMessage: String { message.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(L.s("feedback_hint_message"), text: $message, axis: .vertical)
                        .lineLimit(4...10)
                } footer: {
                    Text(L.s("feedback_description"))
                }
                Section {
                    TextField(L.s("feedback_hint_email"), text: $email)
                        .keyboardType(.emailAddress)
                        .textContentType(.emailAddress)
                        .textInputAutocapitalization(.never)
                } footer: {
                    Text(L.s("feedback_email_supporting"))
                }
                Section {
                    Text(L.s("feedback_disclosure")).font(.footnote).foregroundStyle(.secondary)
                }
            }
            .onAppear { if email.isEmpty { email = accountEmail ?? "" } }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("feedback_action_cancel")) { if trimmedMessage.isEmpty { dismiss() } else { asksToDiscard = true } }
                        .confirmationDialog(L.s("feedback_discard_title"), isPresented: $asksToDiscard, titleVisibility: .visible) {
                            Button(L.s("feedback_discard_confirm"), role: .destructive) { dismiss() }
                            Button(L.s("feedback_discard_keep"), role: .cancel) {}
                        } message: {
                            Text(L.s("feedback_discard_message"))
                        }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("feedback_action_send")) {
                        let address = email.trimmingCharacters(in: .whitespaces)
                        onSend(trimmedMessage, address.isEmpty ? nil : address)
                        dismiss()
                    }
                    .disabled(trimmedMessage.isEmpty)
                }
            }
        }
        // a swipe would throw away what was written without asking
        .interactiveDismissDisabled(!trimmedMessage.isEmpty)
    }
}
