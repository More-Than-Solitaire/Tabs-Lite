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
        var state = JoinUiState(target: target, isSignedIn: store.isSignedIn, name: name, nameRevision: 1, status: status, showSharedByPro: store.proAvailable)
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
    private var removingUid: String?
    private var message: UserMessage?

    public init(store: FakeStore = .shared, tabId: String) {
        self.store = store
        self.tabId = tabId
    }

    private var tab: Tab? { store.tabs[tabId] }

    public var state: TabSharingUiState {
        var state = TabSharingUiState()
        state.isAuthor = tab?.isWrittenBy(store.uid) == true
        state.isPro = store.hasPro
        state.readerCount = tab?.readers.count ?? 0
        state.inviteLink = inviteLink
        state.people = peopleLoaded ? store.tabAccess[tabId] ?? [] : nil
        state.hasLeft = hasLeft
        state.confirmingRemoval = RemovePersonUiState.asking(about: removingUid, among: state.people, inviteLink: inviteLink, isPro: store.hasPro)
        state.message = message
        state.proAvailable = store.proAvailable
        return state
    }

    public func createInvite(onCreated: @escaping (_ link: String) -> Void) {
        guard store.hasPro else {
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

    public func askToRemovePerson(uid: String) { removingUid = uid }
    public func onRemovePersonDismissed() { removingUid = nil }
    public func onRemovePersonConfirmed(links: InviteLinksChoice, onNewLink: @escaping (_ link: String) -> Void) {
        guard let uid = removingUid else { return }
        removingUid = nil
        store.removeReader(tabId: tabId, uid: uid)
        if links != .keep { inviteLink = nil }
        if links == .replace { createInvite(onCreated: onNewLink) }
    }

    public func leave() {
        guard let uid = store.uid, !state.isAuthor else { return }
        store.removeReader(tabId: tabId, uid: uid)
        hasLeft = true
    }

    public func onMessageShown() { message = nil }
}

extension RemovePersonUiState {
    /// Asking before removing the person with `uid` among `people`, where the only invite that can still work is `inviteLink`
    static func asking(about uid: String?, among people: [SharingRules.Access]?, inviteLink: String?, isPro: Bool) -> RemovePersonUiState? {
        guard let person = people?.first(where: { $0.uid == uid }) else { return nil }
        return RemovePersonUiState(person: person, hasLiveInvites: inviteLink != nil, canMakeNewLink: isPro)
    }
}
