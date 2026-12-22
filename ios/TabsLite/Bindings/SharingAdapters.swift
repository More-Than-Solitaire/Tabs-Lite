// Adapters for sharing private tabs and playlists with people: joining with an invite (`JoinViewModel`) and a
// private tab's share sheet (`TabSharingViewModel`). INTEGRATION.md, section 3.
import Foundation
import Observation
import Shared
import SharedStubs

@Observable
final class JoinAdapter: JoinViewModeling {
    private let kotlin: Shared.JoinViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.JoinUiState
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.JoinViewModel, target: SharedStubs.SharingRules.Target) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.JoinUiState(kotlin.state.value, target: target)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.JoinUiState(value, target: target)
        }
    }

    deinit { lifetime.clear() }

    func onNameChange(name: String) { kotlin.onNameChange(name: name) }
    func join() { kotlin.join() }
}

@Observable
final class TabSharingAdapter: TabSharingViewModeling {
    private let kotlin: Shared.TabSharingViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.TabSharingUiState
    @ObservationIgnored private var collector: StateCollector?
    /// Called once with the invite link the ViewModel made (its `linkToSend`), to send it
    private let onCreatedLink = OneShotCallback<String>()

    init(_ kotlin: Shared.TabSharingViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.TabSharingUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            guard let self else { return }
            state = SharedStubs.TabSharingUiState(value)
            onCreatedLink.deliver(value.linkToSend) { self.kotlin.onLinkSent() }
        }
    }

    deinit { lifetime.clear() }

    func createInvite(onCreated: @escaping (String) -> Void) {
        onCreatedLink.wait(onCreated)
        kotlin.createInvite()
    }
    func loadPeople() { kotlin.loadPeople() }
    func removePerson(uid: String) { kotlin.removePerson(uid: uid) }
    func leave() { kotlin.leave() }
    func onMessageShown() { kotlin.onMessageShown() }
}

// MARK: - Conversions

extension SharedStubs.SharingRules.Access {
    init(_ access: Shared.SharingRules.Access) {
        self.init(uid: access.uid, name: access.name, joinedAtMs: access.joinedAtMs, playlist: access.playlist)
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
        isAuthor = state.isAuthor
        isPro = state.isPro
        readerCount = Int(state.readerCount)
        inviteLink = state.inviteLink
        isCreatingInvite = state.isCreatingInvite
        people = state.people?.map(SharedStubs.SharingRules.Access.init)
        isLoadingPeople = state.isLoadingPeople
        peopleError = state.peopleError.map(SharedStubs.MessageKey.init)
        removing = state.removing
        isLeaving = state.isLeaving
        hasLeft = state.hasLeft
        message = state.message.map(SharedStubs.UserMessage.init)
        proAvailable = state.proAvailable
        isPaused = state.isPaused
    }
}
