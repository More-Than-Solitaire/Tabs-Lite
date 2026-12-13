// Adapters for the account and shared playlist screens (INTEGRATION.md, section 3)
import Foundation
import Observation
import Shared
import SharedStubs

@Observable
final class AccountAdapter: AccountViewModeling {
    private let kotlin: Shared.AccountViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.AccountUiState
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.AccountViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.AccountUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.AccountUiState(value)
        }
    }

    deinit { lifetime.clear() }

    func subscribe() { kotlin.subscribe(host: NoUiHost.shared) }
    func signInWithApple(idToken: String, rawNonce: String) { kotlin.signInWithApple(idToken: idToken, rawNonce: rawNonce) }
    func signInWithGoogle() { kotlin.signInWithGoogle(host: NoUiHost.shared) }
    func sendEmailLink(email: String) { kotlin.sendEmailLink(email: email) }
    func finishEmailSignIn(email: String) { kotlin.finishEmailSignIn(email: email) }
    func retryLink() { kotlin.retryLink() }
    func signOut() { kotlin.signOut() }
    func deleteAccount() { kotlin.deleteAccount() }
    func dismissError() { kotlin.dismissError() }
}

extension SharedStubs.AccountUiState {
    init(_ state: Shared.AccountUiState) {
        self.init()
        signedInEmail = state.signedInEmail
        isSignedIn = state.isSignedIn
        isPlus = state.isPlus
        plusExpiresAt = state.plusExpiresAt.map { Date(timeIntervalSince1970: Double($0.toEpochMilliseconds()) / 1000) }
        plusHasNoEndDate = state.plusHasNoEndDate
        hasStoreSubscription = state.hasAppStoreSubscription
        plusPrice = state.plusPrice
        purchaseFailed = state.purchaseFailed
        hasUnlinkedPurchase = state.hasUnlinkedPurchase
        linkState = SharedStubs.LinkState(state.linkState)
        emailLinkSentTo = state.emailLinkSentTo
        needsEmailToFinishSignIn = state.needsEmailToFinishSignIn
        isBusy = state.isBusy
        errorMessage = state.errorMessage
    }
}

extension SharedStubs.LinkState {
    init(_ state: Shared.AccountRepository.LinkState) {
        switch onEnum(of: state) {
        case .idle: self = .idle
        case .linking: self = .linking
        case .linked: self = .linked
        case .failed: self = .failed
        case .belongsToAnotherAccount: self = .belongsToAnotherAccount
        }
    }
}

@Observable
final class SharedPlaylistAdapter: SharedPlaylistViewModeling {
    private let kotlin: Shared.SharedPlaylistViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.SharedPlaylistUiState
    @ObservationIgnored private var collector: StateCollector?
    /// Called once with the copy the ViewModel saved (its `savedCopyPlaylistId`)
    @ObservationIgnored private var onSavedCopy: ((Int) -> Void)?

    init(_ kotlin: Shared.SharedPlaylistViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.SharedPlaylistUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            guard let self else { return }
            state = SharedStubs.SharedPlaylistUiState(value)
            if let playlistId = value.savedCopyPlaylistId, let onSaved = onSavedCopy {
                onSavedCopy = nil
                kotlin.onSavedCopyOpened()
                onSaved(Int(playlistId.intValue))
            }
        }
    }

    deinit { lifetime.clear() }

    func retry() { kotlin.retry() }

    func saveCopy(onSaved: @escaping (Int) -> Void) {
        onSavedCopy = onSaved
        kotlin.saveCopy()
    }
}

extension SharedStubs.SharedPlaylistUiState {
    init(_ state: Shared.SharedPlaylistUiState) {
        let status: SharedStubs.SharedPlaylistUiState.Status = switch onEnum(of: state.status) {
        case .loading: .loading
        case .notFound: .notFound
        case .error: .error
        case .loaded(let loaded):
            .loaded(
                playlist: SharedStubs.SharedPlaylist.Snapshot(
                    title: loaded.playlist.title,
                    description: loaded.playlist.description_,
                    entries: loaded.playlist.entries.map { entry in
                        SharedStubs.SharedPlaylist.Entry(tabId: entry.tabId, transpose: Int(entry.transpose), songName: entry.songName, artistName: entry.artistName)
                    },
                    isMember: loaded.playlist.isMember
                ),
                lockedTabIds: loaded.lockedTabIds,
                isJoiningTabs: loaded.isJoiningTabs
            )
        }
        self.init(
            status: status,
            isSaving: state.isSaving,
            accountsAvailable: state.accountsAvailable,
            showSharedByPro: state.showSharedByPro,
            notFoundMayBePrivate: state.notFoundMayBePrivate
        )
    }
}
