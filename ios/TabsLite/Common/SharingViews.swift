import SharedStubs
import SwiftUI
import UIKit

// Sharing private tabs and playlists with people: joining with an invite link (`JoinSheet.kt`), making invite
// links and seeing who has access (`TabShareDialog.kt`, `PeopleWithAccess.kt`).

// MARK: - Joining with an invite

/// Joins a private tab or playlist opened from an invite link (`JoinSheet.kt`): asks the user to sign in, then
/// for the name its owner sees
struct JoinSheet: View {
    let viewModel: any JoinViewModeling
    let onSignIn: () -> Void
    @Environment(\.dismiss) private var dismiss
    /// What the field shows, taking the ViewModel's name when it changes it (the account's name)
    @State private var name = ""
    @State private var nameRevision: Int?
    @FocusState private var nameFocused: Bool

    private var state: JoinUiState { viewModel.state }

    var body: some View {
        NavigationStack {
            Form {
                // only Pro subscribers can make invite links
                Section {
                    Text(L.s(state.target == .tab ? "join_shared_by_pro_tab" : "join_shared_by_pro_playlist"))
                }
                if !state.isSignedIn {
                    Section {
                        Text(L.s("join_sign_in_description"))
                        Button(L.s("action_sign_in"), action: onSignIn)
                    }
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
            .navigationTitle(L.s(state.target == .tab ? "join_title_tab" : "join_title_playlist"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_close")) { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .onChange(of: state.nameRevision, initial: true) { _, revision in
            guard revision != nameRevision else { return }
            nameRevision = revision
            name = state.name
        }
    }
}

/// Shows the join sheet over a screen opened from an invite link (`JoinWithInvite` on Android): open at first,
/// reopened by the screen's Join button after the user closes it, and gone once the user can open what was
/// shared. Signing in leaves for the account screen and reopens the sheet on the way back.
private struct JoinWithInviteModifier: ViewModifier {
    let viewModel: (any JoinViewModeling)?
    @Binding var isPresented: Bool
    let onJoined: () -> Void
    @Environment(Router.self) private var router
    @State private var reported = false
    @State private var reopenOnReturn = false

    private var joined: Bool { viewModel?.state.status == .joined }

    func body(content: Content) -> some View {
        content
            .sheet(isPresented: Binding(get: { isPresented && viewModel != nil && !joined }, set: { isPresented = $0 })) {
                if let viewModel {
                    JoinSheet(viewModel: viewModel) {
                        isPresented = false
                        reopenOnReturn = true
                        router.push(.account)
                    }
                }
            }
            .onChange(of: joined, initial: true) { _, joined in
                if joined && !reported {
                    reported = true
                    onJoined()
                }
            }
            .onAppear {
                if reopenOnReturn {
                    reopenOnReturn = false
                    isPresented = true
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

/// Making an invite link (Pro), and the link once it's made (`InviteSection` in `TabShareDialog.kt`). Rows of a
/// `Form` section.
struct InviteSection: View {
    let isPro: Bool
    let inviteLink: String?
    let isCreatingInvite: Bool
    var enabled = true
    let onCreateInvite: () -> Void
    let onGetPro: () -> Void

    var body: some View {
        if !isPro {
            Text(L.s("message_invite_pro_needed")).foregroundStyle(.secondary)
            HStack {
                Button(L.s("plus_action_get"), action: onGetPro)
                Spacer()
                ProBadge(isPlus: false)
            }
        } else {
            if let inviteLink {
                VStack(alignment: .leading, spacing: 6) {
                    Text(L.s("invite_link_created")).font(.subheadline)
                    Text(inviteLink)
                        .font(.footnote.monospaced())
                        .foregroundStyle(.tint)
                        .textSelection(.enabled)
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
/// remove each (`PeopleWithAccess.kt`). A `Form` section; `people` is nil while loading.
struct PeopleWithAccessSection: View {
    let people: [SharingRules.Access]?
    let removing: Set<String>
    let onRemove: (_ uid: String) -> Void

    var body: some View {
        Section(L.s("label_people_with_access")) {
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
                                    .foregroundStyle(.secondary)
                                    .imageScale(.large)
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel(L.s("action_remove_person", name))
                        }
                    }
                }
            } else {
                ProgressView().frame(maxWidth: .infinity)
            }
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
                Section {
                    Text(L.s("share_tab_invite_description"))
                    InviteSection(
                        isPro: state.isPro,
                        inviteLink: state.inviteLink,
                        isCreatingInvite: state.isCreatingInvite,
                        onCreateInvite: { viewModel.createInvite { LinkSender.send($0) } },
                        onGetPro: onGetPro
                    )
                }
                if let message = state.message {
                    Section {
                        Label(L.message(message), systemImage: "exclamationmark.triangle").foregroundStyle(.red)
                    }
                }
                if state.isAuthor {
                    PeopleWithAccessSection(people: state.people, removing: state.removing) { viewModel.removePerson(uid: $0) }
                } else {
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
        .onChange(of: state.isAuthor, initial: true) { _, isAuthor in
            if isAuthor { viewModel.loadPeople() }
        }
        .onChange(of: state.hasLeft) { _, hasLeft in
            if hasLeft { onLeft() }
        }
        .onDisappear { viewModel.onMessageShown() }
    }
}

// MARK: - Sending links

/// Opens the system share sheet with a link from code, once an invite link is made (`sendLink` on Android).
/// `ShareLink` covers links the screen already has.
@MainActor
enum LinkSender {
    static func send(_ link: String) {
        guard let url = URL(string: link) else { return }
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let scene = scenes.first { $0.activationState == .foregroundActive } ?? scenes.first
        guard var top = scene?.keyWindow?.rootViewController else { return }
        while let presented = top.presentedViewController, !presented.isBeingDismissed { top = presented }
        let activity = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        // iPad shows it as a popover
        activity.popoverPresentationController?.sourceView = top.view
        activity.popoverPresentationController?.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.midY, width: 0, height: 0)
        activity.popoverPresentationController?.permittedArrowDirections = []
        top.present(activity, animated: true)
    }
}

#Preview("Join") {
    JoinSheet(viewModel: FakeJoinViewModel(target: .tab, id: SampleData.invitedTabId, secret: SampleData.inviteSecret)) {}
}

#Preview("Share private tab") {
    TabShareSheet(viewModel: FakeTabSharingViewModel(tabId: SampleData.myPrivateTabId), onGetPro: {}, onLeft: {})
}
