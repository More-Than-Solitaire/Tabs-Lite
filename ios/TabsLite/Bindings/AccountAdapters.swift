// Adapters for the account and shared playlist screens (INTEGRATION.md, section 3)
import Foundation
import Observation
import Shared
import SharedStubs

final class AccountAdapter: ViewModelAdapter<Shared.AccountViewModel, Shared.AccountUiState, SharedStubs.AccountUiState>, AccountViewModeling {
    #if !os(tvOS)
    /// Whether the user is confirming with Apple before their account is deleted, so a second tap doesn't ask again
    private var isRevokingApple = false
    #endif

    init(_ kotlin: Shared.AccountViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.AccountUiState($0) }
    }

    func subscribe(monthly: Bool) { kotlin.subscribe(host: NoUiHost.shared, plan: monthly ? .monthly : .yearly) }
    func restorePurchases() { kotlin.restorePurchases() }
    func signInWithApple(idToken: String, rawNonce: String) { kotlin.signInWithApple(idToken: idToken, rawNonce: rawNonce) }
    func onAppleSignInFailed(code: String?) { kotlin.onAppleSignInFailed(code: code) }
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
        // the sample account isn't the one Firebase has signed in
        if !ViewModelSource.useFakes && FirebaseAuthBridge.usesApple {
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
    func sendFeedback(message: String, email: String?) { kotlin.sendFeedback(message: message, email: email, screenshot: nil) }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
}

final class TvApprovalAdapter: ViewModelAdapter<Shared.TvApprovalViewModel, Shared.TvApprovalUiState, SharedStubs.TvApprovalUiState>, TvApprovalViewModeling {
    init(_ kotlin: Shared.TvApprovalViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.TvApprovalUiState($0) }
    }

    func onCodeChange(code: String) { kotlin.onCodeChange(code: code) }
    func approve() { kotlin.approve() }
}

final class SignInPromptAdapter: ViewModelAdapter<Shared.SignInPromptViewModel, Shared.SignInPromptUiState, SharedStubs.SignInPromptUiState>, SignInPromptViewModeling {
    init(_ kotlin: Shared.SignInPromptViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.SignInPromptUiState($0) }
    }

    func signInWithApple(idToken: String, rawNonce: String) { kotlin.signInWithApple(idToken: idToken, rawNonce: rawNonce) }
    func onAppleSignInFailed(code: String?) { kotlin.onAppleSignInFailed(code: code) }
    func signInWithGoogle() { kotlin.signInWithGoogle(host: NoUiHost.shared) }
    func signInWithPasskey() { kotlin.signInWithPasskey(host: NoUiHost.shared) }
    func sendEmailLink(email: String) { kotlin.sendEmailLink(email: email) }
    func onDismiss() { kotlin.onDismiss() }
}

extension SharedStubs.TvApprovalUiState {
    init(_ state: Shared.TvApprovalUiState) {
        self.init()
        formattedCode = Shared.TvSignIn.shared.formatCode(userCode: state.code)
        isSignedIn = state.isSignedIn
        signedInEmail = state.signedInEmail
        isBusy = state.isBusy
        result = state.result?.sameCase(in: SharedStubs.TvApproval.self)
        canApprove = state.canApprove
    }
}

extension SharedStubs.SignInPromptUiState {
    init(_ state: Shared.SignInPromptUiState) {
        self.init()
        isSignedIn = state.isSignedIn
        isPlus = state.isPlus
        isCheckingPro = state.isCheckingPro
        proSponsoredUntil = state.proSponsoredUntil.map { Date(timeIntervalSince1970: Double($0.toEpochMilliseconds()) / 1000) }
        arePasskeysAvailable = state.arePasskeysAvailable
        emailLinkSentTo = state.emailLinkSentTo
        isBusy = state.isBusy
        errorMessage = state.error.map { L.s($0.key) }
    }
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
        proSponsoredUntil = state.proSponsoredUntil.map { Date(timeIntervalSince1970: Double($0.toEpochMilliseconds()) / 1000) }
        proSponsors = state.proSponsors
        isProSponsoredForAccount = state.isProSponsoredForAccount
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
        errorMessage = state.error.map { L.s($0.key) }
        userMessage = state.userMessage.map(SharedStubs.UserMessage.init)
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

final class SharedPlaylistAdapter: ViewModelAdapter<Shared.SharedPlaylistViewModel, Shared.SharedPlaylistUiState, SharedStubs.SharedPlaylistUiState>, SharedPlaylistViewModeling {
    /// Called once with the copy the ViewModel saved (its `savedCopyPlaylistId`)
    private let onSavedCopy = OneShotCallback<Int>(keepsUnclaimed: true)

    init(_ kotlin: Shared.SharedPlaylistViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.SharedPlaylistUiState($0) }
    }

    override func received(_ value: Shared.SharedPlaylistUiState) {
        onSavedCopy.deliver(value.savedCopyPlaylistId.map { Int($0.intValue) }) { self.kotlin.onSavedCopyOpened() }
    }

    func retry() { kotlin.retry() }
    func downloadDetails() { kotlin.downloadDetails() }
    func sort(sortBy: SharedStubs.SortBy) { kotlin.sort(sortBy: sortBy.sameCase(in: Shared.SortBy.self)) }
    func onShown() { kotlin.onShown() }
    func openFilter() { kotlin.openFilter() }
    func closeFilter() { kotlin.closeFilter() }
    func setFilterText(text: String) { kotlin.setFilterText(text: text) }
    func toggleFilter(value: SharedStubs.FilterValue) { kotlin.toggleFilter(value: value.kotlin) }
    func clearFilter() { kotlin.clearFilter() }
    func onFilterTextButtonUsed(button: SharedStubs.SearchTextButton) {
        UsageMetrics.shared.searchTextButtonUsed(place: "shared_playlist", button: button.sameCase(in: Shared.SearchTextButton.self).metricName)
    }

    func saveCopy(onSaved: @escaping (Int) -> Void) {
        onSavedCopy.wait(onSaved)
        kotlin.saveCopy()
    }

    func onUserMessageShown() { kotlin.onUserMessageShown() }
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
            showSharedByPro: state.showSharedByPro,
            list: SharedStubs.SongListUiState(state.list),
            songDetails: state.songDetails.sameCase(in: SharedStubs.SongDetails.self),
            userMessage: state.userMessage.map(SharedStubs.UserMessage.init)
        )
    }
}
