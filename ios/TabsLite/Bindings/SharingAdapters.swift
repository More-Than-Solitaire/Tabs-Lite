// Adapters for sharing private tabs and playlists with people: joining with an invite (`JoinViewModel`) and a
// private tab's share sheet (`TabSharingViewModel`). INTEGRATION.md, section 3.
import Foundation
import Observation
import Shared
import SharedStubs

final class JoinAdapter: ViewModelAdapter<Shared.JoinViewModel, Shared.JoinUiState, SharedStubs.JoinUiState>, JoinViewModeling {
    init(_ kotlin: Shared.JoinViewModel, target: SharedStubs.SharingRules.Target) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.JoinUiState($0, target: target) }
    }

    func onNameChange(name: String) { kotlin.onNameChange(name: name) }
    func join() { kotlin.join() }
}

final class TabSharingAdapter: ViewModelAdapter<Shared.TabSharingViewModel, Shared.TabSharingUiState, SharedStubs.TabSharingUiState>, TabSharingViewModeling {
    /// Called once with the invite link the ViewModel made (its `linkToSend`), to send it
    private let onCreatedLink = OneShotCallback<String>()

    init(_ kotlin: Shared.TabSharingViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.TabSharingUiState($0) }
    }

    override func received(_ value: Shared.TabSharingUiState) {
        onCreatedLink.deliver(value.linkToSend) { self.kotlin.onLinkSent() }
    }

    func createInvite(onCreated: @escaping (String) -> Void) {
        onCreatedLink.wait(onCreated)
        kotlin.createInvite()
    }
    func loadPeople() { kotlin.loadPeople() }
    func askToRemovePerson(uid: String) { kotlin.askToRemovePerson(uid: uid) }
    func onRemovePersonDismissed() { kotlin.onRemovePersonDismissed() }
    func onRemovePersonConfirmed(links: SharedStubs.InviteLinksChoice, onNewLink: @escaping (String) -> Void) {
        if links == .replace { onCreatedLink.wait(onNewLink) }
        kotlin.onRemovePersonConfirmed(links: links.sameCase(in: Shared.InviteLinksChoice.self))
    }
    func leave() { kotlin.leave() }
    func onMessageShown() { kotlin.onMessageShown() }
}

// MARK: - Conversions

extension SharedStubs.SharingRules.Access {
    init(_ access: Shared.SharingRules.Access) {
        self.init(uid: access.uid, name: access.name, joinedAtMs: access.joinedAtMs, playlist: access.playlist)
    }
}

extension SharedStubs.RemovePersonUiState {
    init(_ state: Shared.RemovePersonUiState) {
        self.init(
            person: SharedStubs.SharingRules.Access(state.person),
            hasLiveInvites: state.hasLiveInvites?.boolValue,
            checkFailed: state.checkFailed,
            canMakeNewLink: state.canMakeNewLink
        )
    }
}

extension SharedStubs.JoinStatus {
    init(_ status: any Shared.JoinStatus) {
        switch onEnum(of: status) {
        case .idle: self = .idle
        case .checking: self = .checking
        case .joining: self = .joining
        case .joined: self = .joined
        case .failed(let failed): self = .failed(message: SharedStubs.MessageKey(failed.message))
        }
    }
}

extension SharedStubs.JoinUiState {
    /// `target` is the adapter's: what the ViewModel was made to join
    init(_ state: Shared.JoinUiState, target: SharedStubs.SharingRules.Target) {
        self.init(
            target: target,
            isSignedIn: state.isSignedIn,
            name: state.name,
            nameRevision: Int(state.nameRevision),
            status: SharedStubs.JoinStatus(state.status),
            canJoin: state.canJoin,
            showSharedByPro: state.showSharedByPro
        )
    }
}

extension SharedStubs.TabSharingUiState {
    init(_ state: Shared.TabSharingUiState) {
        self.init()
        isAuthor = state.isAuthor?.boolValue
        isPro = state.isPro
        isCheckingPro = state.isCheckingPro
        readerCount = Int(state.readerCount)
        inviteLink = state.inviteLink
        isCreatingInvite = state.isCreatingInvite
        people = state.people?.map(SharedStubs.SharingRules.Access.init)
        isLoadingPeople = state.isLoadingPeople
        peopleError = state.peopleError.map(SharedStubs.MessageKey.init)
        removing = state.removing
        confirmingRemoval = state.confirmingRemoval.map(SharedStubs.RemovePersonUiState.init)
        isLeaving = state.isLeaving
        hasLeft = state.hasLeft
        message = state.message.map(SharedStubs.UserMessage.init)
        proAvailable = state.proAvailable
        isPaused = state.isPaused
    }
}
