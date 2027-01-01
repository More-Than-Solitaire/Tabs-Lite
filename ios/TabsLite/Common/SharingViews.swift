import SharedStubs
import SwiftUI

// Sharing private tabs and playlists with people: joining with an invite link (`JoinSheet.kt`), making invite
// links and seeing who has access (`TabShareDialog.kt`, `PeopleWithAccess.kt`).

// MARK: - Joining with an invite

/// Joins a private tab or playlist opened from an invite link (`JoinSheet.kt`): asks the user to sign in, right there,
/// then for the name its owner sees
struct JoinSheet: View {
    let viewModel: any JoinViewModeling
    @Environment(\.makeSignInPrompt) private var makeSignInPrompt

    var body: some View {
        if let makeSignInPrompt {
            WithViewModel(make: makeSignInPrompt) { JoinForm(viewModel: viewModel, signIn: $0) }
        }
    }
}

/// What `JoinSheet` shows
private struct JoinForm: View {
    let viewModel: any JoinViewModeling
    /// The ways to sign in, for someone who isn't
    let signIn: any SignInPromptViewModeling
    @Environment(\.dismiss) private var dismiss
    /// What the field shows, taking the ViewModel's name when it changes it (the account's name)
    @State private var name = ""
    @State private var nameRevision: Int?
    @FocusState private var nameFocused: Bool

    private var state: JoinUiState { viewModel.state }
    /// Whether to show the ways to sign in, also until signing in has ended, which the account does a little after there's a user
    private var isSigningIn: Bool { !state.isSignedIn || signIn.state.isBusy }

    var body: some View {
        NavigationStack {
            Form {
                // only Pro subscribers can make invite links; an edition without Pro doesn't mention it
                if state.showSharedByPro {
                    Section {
                        Text(L.s(state.target == .tab ? "join_shared_by_pro_tab" : "join_shared_by_pro_playlist"))
                    }
                }
                if isSigningIn {
                    Section { Text(L.s("join_sign_in_description")) }
                    if let error = signIn.state.errorMessage {
                        Section { Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(.red) }
                    }
                    SignInSection(viewModel: signIn, arePasskeysAvailable: signIn.state.arePasskeysAvailable, emailLinkSentTo: signIn.state.emailLinkSentTo)
                } else if state.status == .checking {
                    Section {
                        ProgressView().frame(maxWidth: .infinity)
                    }
                } else {
                    Section {
                        TextField(L.s("label_join_name"), text: Binding(get: { name }, set: { name = $0; viewModel.onNameChange(name: $0) }))
                            .textInputAutocapitalization(.words)
                            .textContentType(.name)
                            .submitLabel(.join)
                            .focused($nameFocused)
                            .onSubmit { viewModel.join() }
                            .disabled(state.status == .joining)
                            .accessibilityIdentifier("join-name")
                    } header: {
                        Text(L.s("label_join_name"))
                    } footer: {
                        Text(L.s("join_name_description"))
                    }
                    if case .failed(let message) = state.status {
                        Section {
                            Label(L.s(message.rawValue), systemImage: "exclamationmark.triangle")
                                .foregroundStyle(.red)
                        }
                    }
                    Section {
                        Button { viewModel.join() } label: {
                            HStack(spacing: 8) {
                                if state.status == .joining { ProgressView() }
                                Text(L.s("action_join")).bold()
                            }
                            .frame(maxWidth: .infinity)
                        }
                        .disabled(!state.canJoin)
                        .accessibilityIdentifier("join-button")
                    }
                }
            }
            .disabled(signIn.state.isBusy)
            .overlay { if signIn.state.isBusy { ProgressView() } }
            .navigationTitle(L.s(state.target == .tab ? "join_title_tab" : "join_title_playlist"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_close")) { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        // closing it would cancel the end of signing in
        .interactiveDismissDisabled(signIn.state.isBusy)
        .onChange(of: isSigningIn, initial: true) { _, isSigningIn in SignInLinks.isSigningInToJoin = isSigningIn }
        .onDisappear {
            SignInLinks.isSigningInToJoin = false
            signIn.onDismiss()
        }
        .onChange(of: state.nameRevision, initial: true) { _, revision in
            guard revision != nameRevision else { return }
            nameRevision = revision
            name = state.name
        }
    }
}

/// Shows the join sheet over a screen opened from an invite link (`JoinWithInvite` on Android): open at first,
/// reopened by the screen's Join button after the user closes it, and gone once the user can open what was
/// shared
private struct JoinWithInviteModifier: ViewModifier {
    let viewModel: (any JoinViewModeling)?
    @Binding var isPresented: Bool
    let onJoined: () -> Void
    @State private var reported = false

    private var joined: Bool { viewModel?.state.status == .joined }

    func body(content: Content) -> some View {
        content
            .sheet(isPresented: Binding(get: { isPresented && viewModel != nil && !joined }, set: { isPresented = $0 })) {
                if let viewModel { JoinSheet(viewModel: viewModel) }
            }
            .onChange(of: joined, initial: true) { _, joined in
                if joined && !reported {
                    reported = true
                    onJoined()
                }
            }
    }
}

extension View {
    /// The join sheet for a screen opened from an invite link, when `viewModel` isn't nil
    func joinWithInvite(_ viewModel: (any JoinViewModeling)?, isPresented: Binding<Bool>, onJoined: @escaping () -> Void) -> some View {
        modifier(JoinWithInviteModifier(viewModel: viewModel, isPresented: isPresented, onJoined: onJoined))
    }
}

// MARK: - Inviting people

/// Making an invite link (Pro), and the link once it's made (`InviteSection.kt`); offers Pro without it, once
/// `isCheckingPro` is false. Rows of a `Form` section.
struct InviteSection: View {
    let isPro: Bool
    let isCheckingPro: Bool
    let inviteLink: String?
    let isCreatingInvite: Bool
    var enabled = true
    let onCreateInvite: () -> Void
    let onGetPro: () -> Void

    var body: some View {
        if !isPro && isCheckingPro {
            ProgressView().frame(maxWidth: .infinity)
        } else if !isPro {
            Text(L.s("message_invite_pro_needed")).foregroundStyle(.secondary)
                .onAppear { ProReports.promptShown("message_invite_pro_needed") }
            HStack {
                Button(L.s("plus_action_get"), action: onGetPro)
                Spacer()
                ProBadge(isPlus: false)
            }
        } else {
            if let inviteLink {
                VStack(alignment: .leading, spacing: 6) {
                    Text(L.s("invite_link_created")).font(.subheadline)
                    ShareLinkField(link: inviteLink)
                }
                if let url = URL(string: inviteLink) {
                    ShareLink(item: url) {
                        Label(L.s("playlist_action_send_link"), systemImage: "square.and.arrow.up")
                    }
                }
            }
            HStack {
                Button(action: onCreateInvite) {
                    HStack(spacing: 8) {
                        if isCreatingInvite { ProgressView() }
                        Label(L.s(inviteLink == nil ? "action_create_invite_link" : "action_create_another_invite_link"), systemImage: "person.badge.plus")
                    }
                }
                .disabled(!enabled || isCreatingInvite)
                Spacer()
                // inviting people is a Pro feature, which the user has
                ProBadge(isPlus: true)
            }
        }
    }
}

/// Who a private tab or playlist is shared with, by the name each person chose, for its owner, with a button to
/// remove each (`PeopleWithAccess.kt`). A `Form` section; `people` is nil until loaded, with `error` and a button to
/// try again if that failed.
struct PeopleWithAccessSection: View {
    let people: [SharingRules.Access]?
    let removing: Set<String>
    let error: MessageKey?
    let onRetry: () -> Void
    let onRemove: (_ uid: String) -> Void

    var body: some View {
        Section(L.s("label_people_with_access")) {
            if let error {
                Label(L.s(error.rawValue), systemImage: "exclamationmark.triangle").foregroundStyle(.red)
                Button(L.s("generic_action_try_again"), action: onRetry)
            }
            if let people {
                if people.isEmpty {
                    Text(L.s("people_with_access_empty")).foregroundStyle(.secondary)
                }
                ForEach(people) { person in
                    let name = person.name.trimmingCharacters(in: .whitespaces).isEmpty ? L.s("person_without_name") : person.name
                    HStack {
                        Label(name, systemImage: "person.crop.circle")
                            .lineLimit(1)
                        Spacer()
                        if removing.contains(person.uid) {
                            ProgressView()
                        } else {
                            Button { onRemove(person.uid) } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(Color.secondary)
                                    .imageScale(.large)
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel(L.s("action_remove_person", name))
                        }
                    }
                }
            } else if error == nil {
                ProgressView().frame(maxWidth: .infinity)
            }
        }
    }
}

/// Asks before removing someone from a private tab (`isTab`) or playlist (`RemovePersonDialog` in `PeopleWithAccess.kt`).
/// While invite links still work, which could let them back in, it offers cancelling them, replacing them with a new one
/// (Pro), or keeping them.
private struct RemovePersonSheet: View {
    let state: RemovePersonUiState
    let isTab: Bool
    let onConfirm: (InviteLinksChoice) -> Void
    let onDismiss: () -> Void

    private var name: String {
        state.person.name.trimmingCharacters(in: .whitespaces).isEmpty ? L.s("person_without_name") : state.person.name
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text(L.s(isTab ? "remove_person_tab" : "remove_person_playlist"))
                    if isTab && state.person.playlist != nil { Text(L.s("remove_person_through_playlist")) }
                    if state.checkFailed {
                        Label(L.s("remove_person_check_failed"), systemImage: "exclamationmark.triangle").foregroundStyle(.red)
                    } else if state.hasLiveInvites == nil {
                        HStack(spacing: 8) { ProgressView(); Text(L.s("remove_person_checking_links")) }
                    } else if state.hasLiveInvites == true {
                        Text(L.s("remove_person_live_links"))
                    }
                }
                if let hasLinks = state.hasLiveInvites {
                    Section {
                        if hasLinks {
                            Button(L.s("action_remove_cancel_links"), role: .destructive) { onConfirm(.cancel) }
                            if state.canMakeNewLink { Button(L.s("action_remove_new_link")) { onConfirm(.replace) } }
                            Button(L.s("action_remove_keep_links")) { onConfirm(.keep) }
                        } else {
                            Button(L.s("action_remove_person_confirm"), role: .destructive) { onConfirm(.keep) }
                        }
                    }
                }
            }
            .navigationTitle(L.s("remove_person_title", name))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_cancel"), action: onDismiss) }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

extension View {
    /// Asks before removing the person `state` is about, while it isn't nil
    func removePersonSheet(
        _ state: RemovePersonUiState?, isTab: Bool, onConfirm: @escaping (InviteLinksChoice) -> Void, onDismiss: @escaping () -> Void
    ) -> some View {
        sheet(isPresented: Binding(get: { state != nil }, set: { if !$0 { onDismiss() } })) {
            if let state { RemovePersonSheet(state: state, isTab: isTab, onConfirm: onConfirm, onDismiss: onDismiss) }
        }
    }
}

// MARK: - A private tab's share sheet

/// Shares a private tab with people (`TabShareDialog.kt`): an invite link (Pro), and for its author, who has
/// access with a button to remove each. Someone it's shared with can leave it instead.
struct TabShareSheet: View {
    let viewModel: any TabSharingViewModeling
    let onGetPro: () -> Void
    /// Called once the user stopped having access to the tab
    let onLeft: () -> Void
    @Environment(\.dismiss) private var dismiss

    private var state: TabSharingUiState { viewModel.state }

    var body: some View {
        NavigationStack {
            Form {
                // an edition without Pro can't invite people
                if state.proAvailable {
                    Section {
                        Text(L.s("share_tab_invite_description"))
                        InviteSection(
                            isPro: state.isPro,
                            isCheckingPro: state.isCheckingPro,
                            inviteLink: state.inviteLink,
                            isCreatingInvite: state.isCreatingInvite,
                            onCreateInvite: { viewModel.createInvite { link in Task { @MainActor in presentShareSheet(for: link) } } },
                            onGetPro: onGetPro
                        )
                    }
                }
                if let message = state.message {
                    Section {
                        if message.isError {
                            Label(L.message(message), systemImage: "exclamationmark.triangle").foregroundStyle(.red)
                        } else {
                            Text(L.message(message))
                        }
                    }
                }
                if state.showsPeople {
                    PeopleWithAccessSection(people: state.people, removing: state.removing, error: state.peopleError, onRetry: { viewModel.loadPeople() }) { viewModel.askToRemovePerson(uid: $0) }
                } else if state.showsLeave {
                    Section {
                        Text(L.s("description_leave_shared_tab"))
                        Button(L.s("action_leave_shared_tab"), role: .destructive) { viewModel.leave() }
                            .disabled(state.isLeaving)
                    }
                }
            }
            .navigationTitle(L.s("share_tab_dialog_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_close")) { dismiss() }
                }
            }
        }
        .onChange(of: state.showsPeople, initial: true) { _, showsPeople in
            if showsPeople { viewModel.loadPeople() }
        }
        .onChange(of: state.hasLeft) { _, hasLeft in
            if hasLeft { onLeft() }
        }
        .removePersonSheet(
            state.confirmingRemoval, isTab: true,
            onConfirm: { viewModel.onRemovePersonConfirmed(links: $0) { link in Task { @MainActor in presentShareSheet(for: link) } } },
            onDismiss: { viewModel.onRemovePersonDismissed() }
        )
        .onDisappear { viewModel.onMessageShown() }
    }
}

#if DEBUG
#Preview("Join") {
    JoinSheet(viewModel: SampleViewModelFactory.shared.join(target: .tab, id: SampleData.invitedTabId, secret: SampleData.inviteSecret))
        .environment(\.makeSignInPrompt, { SampleViewModelFactory.shared.signInPrompt() })
}

#Preview("Share private tab") {
    TabShareSheet(viewModel: SampleViewModelFactory.shared.tabSharing(tabId: SampleData.myPrivateTabId), onGetPro: {}, onLeft: {})
}
#endif
