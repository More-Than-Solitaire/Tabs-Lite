import Foundation
import Observation

/// Joining a private tab or playlist with an invite, on the sample data. Signed in, it suggests the account's
/// name and joins at once; secrets starting with `expired` fail as an expired invite would.
@Observable
public final class FakeJoinViewModel: JoinViewModeling {
    private let store: FakeStore
    private let target: SharingRules.Target
    private let id: String
    private let secret: String
    private var name: String
    private var status: JoinStatus

    public init(store: FakeStore = .shared, target: SharingRules.Target, id: String, secret: String) {
        self.store = store
        self.target = target
        self.id = id
        self.secret = secret
        name = SharingRules.normalizeName(store.displayName ?? "")
        status = .idle
        if store.isSignedIn && hasAccess { status = .joined }
    }

    private var hasAccess: Bool {
        switch target {
        case .tab: store.tabs[id].map(store.canRead) ?? false
        case .playlist: store.joinedPlaylists.contains(id)
        }
    }

    public var state: JoinUiState {
        var state = JoinUiState(target: target, isSignedIn: store.isSignedIn, name: name, nameRevision: 1, status: status)
        state.fillDerivedValues()
        return state
    }

    public func onNameChange(name: String) { self.name = name }

    public func join() {
        guard state.canJoin else { return }
        if secret.hasPrefix("expired") {
            status = .failed(message: .messageInviteExpired)
            return
        }
        switch target {
        case .tab: store.joinTab(id)
        case .playlist: store.joinedPlaylists.insert(id)
        }
        status = .joined
    }
}

/// A private tab's share sheet on the sample data: invite links (Pro), and for its author, who has access
@Observable
public final class FakeTabSharingViewModel: TabSharingViewModeling {
    private let store: FakeStore
    private let tabId: String
    private var inviteLink: String?
    private var peopleLoaded = false
    private var hasLeft = false
    private var message: UserMessage?

    public init(store: FakeStore = .shared, tabId: String) {
        self.store = store
        self.tabId = tabId
    }

    private var tab: Tab? { store.tabs[tabId] }

    public var state: TabSharingUiState {
        var state = TabSharingUiState()
        state.isAuthor = tab?.isWrittenBy(store.uid) == true
        state.isPro = store.isPlus
        state.readerCount = tab?.readers.count ?? 0
        state.inviteLink = inviteLink
        state.people = peopleLoaded ? store.tabAccess[tabId] ?? [] : nil
        state.hasLeft = hasLeft
        state.message = message
        state.proAvailable = store.accountsAvailable
        state.fillDerivedValues()
        return state
    }

    public func createInvite(onCreated: @escaping (_ link: String) -> Void) {
        guard store.isPlus else {
            message = UserMessage(.messageInviteProNeeded, isError: true)
            return
        }
        let link = SharingRules.inviteLink(target: .tab, id: tabId, secret: SampleData.inviteSecret)
        inviteLink = link
        onCreated(link)
    }

    public func loadPeople() {
        if state.isAuthor { peopleLoaded = true }
    }

    public func removePerson(uid: String) { store.removeReader(tabId: tabId, uid: uid) }

    public func leave() {
        guard let uid = store.uid, !state.isAuthor else { return }
        store.removeReader(tabId: tabId, uid: uid)
        hasLeft = true
    }

    public func onMessageShown() { message = nil }
}
