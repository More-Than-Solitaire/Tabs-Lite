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
    #if !os(tvOS)
    /// Whether the user is confirming with Apple before their account is deleted, so a second tap doesn't ask again
    @ObservationIgnored private var isRevokingApple = false
    #endif

    init(_ kotlin: Shared.AccountViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.AccountUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.AccountUiState(value)
        }
    }

    deinit { lifetime.clear() }

    func subscribe(monthly: Bool) { kotlin.subscribe(host: NoUiHost.shared, plan: monthly ? .monthly : .yearly) }
    func restorePurchases() { kotlin.restorePurchases() }
    func signInWithApple(idToken: String, rawNonce: String) { kotlin.signInWithApple(idToken: idToken, rawNonce: rawNonce) }
    func signInWithGoogle() { kotlin.signInWithGoogle(host: NoUiHost.shared) }
    func signInWithPasskey() { kotlin.signInWithPasskey(host: NoUiHost.shared) }
    func addPasskey() { kotlin.addPasskey(host: NoUiHost.shared) }
    func removePasskey(id: String) { kotlin.removePasskey(id: id) }
    func sendEmailLink(email: String) { kotlin.sendEmailLink(email: email) }
    func finishEmailSignIn(email: String) { kotlin.finishEmailSignIn(email: email) }
    func retryLink() { kotlin.retryLink() }
    func signOut() { kotlin.signOut() }
    func deleteAccount() {
        #if !os(tvOS)
        if FirebaseAuthBridge.usesApple {
            guard !isRevokingApple else { return }
            isRevokingApple = true
            Task { @MainActor in
                if await AppleTokenRevocation.revoke() { kotlin.deleteAccount() }
                isRevokingApple = false
            }
            return
        }
        #endif
        kotlin.deleteAccount()
    }
    func dismissError() { kotlin.dismissError() }
}

extension SharedStubs.AccountUiState {
    init(_ state: Shared.AccountUiState) {
        self.init()
        signedInEmail = state.signedInEmail
        isSignedIn = state.isSignedIn
        isPlus = state.isPlus
        proAvailable = state.proAvailable
        hasUnavailablePro = state.hasUnavailablePro
        plusExpiresAt = state.plusExpiresAt.map { Date(timeIntervalSince1970: Double($0.toEpochMilliseconds()) / 1000) }
        plusHasNoEndDate = state.plusHasNoEndDate
        hasStoreSubscription = state.hasAppStoreSubscription
        plusPrice = state.plusPrice
        plusMonthlyPrice = state.plusMonthlyPrice
        purchaseFailed = state.purchaseFailed
        hasUnlinkedPurchase = state.hasUnlinkedPurchase
        nothingToRestore = state.nothingToRestore
        linkState = SharedStubs.LinkState(state.linkState)
        emailLinkSentTo = state.emailLinkSentTo
        needsEmailToFinishSignIn = state.needsEmailToFinishSignIn
        arePasskeysAvailable = state.arePasskeysAvailable
        passkeys = state.passkeys?.map { passkey in
            SharedStubs.PasskeyItem(
                id: passkey.id,
                name: passkey.name,
                createdAt: Date(timeIntervalSince1970: Double(passkey.createdAt.toEpochMilliseconds()) / 1000),
                lastUsedAt: passkey.lastUsedAt.map { Date(timeIntervalSince1970: Double($0.toEpochMilliseconds()) / 1000) }
            )
        }
        passkeysFailed = state.passkeysFailed
        isBusy = state.isBusy
        errorMessage = state.error.map { L.s($0.message.key, $0.details ?? "") }
    }
}

extension SharedStubs.AccountUiState {
    /// What App Review asks for beside the buttons to subscribe: what each plan costs and that it renews; nil without a price
    var subscriptionTerms: String? {
        guard let plusPrice else { return nil }
        guard let plusMonthlyPrice else { return L.s("ios_subscription_terms", plusPrice) }
        return L.s("ios_subscription_terms_monthly", plusPrice, plusMonthlyPrice)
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
    private let onSavedCopy = OneShotCallback<Int>(keepsUnclaimed: true)

    init(_ kotlin: Shared.SharedPlaylistViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.SharedPlaylistUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            guard let self else { return }
            state = SharedStubs.SharedPlaylistUiState(value)
            onSavedCopy.deliver(value.savedCopyPlaylistId.map { Int($0.intValue) }) { self.kotlin.onSavedCopyOpened() }
        }
    }

    deinit { lifetime.clear() }

    func retry() { kotlin.retry() }

    func saveCopy(onSaved: @escaping (Int) -> Void) {
        onSavedCopy.wait(onSaved)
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
            showSharedByPro: state.showSharedByPro
        )
    }
}
