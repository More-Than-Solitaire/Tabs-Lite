// Sharing private tabs and playlists with specific people: the parts of `data.sync.SharingRules` the screens
// and the router need, and the UI states of joining with an invite (`ui.common.JoinViewModel`) and of a private
// tab's share sheet (`ui.common.TabSharingViewModel`).
import Foundation

/// `com.gbros.tabslite.data.sync.SharingRules`: invite links, and the names people join with
public enum SharingRules {
    /// What an invite opens, named by the first part of its link's path
    public enum Target: String, CaseIterable, Hashable, Sendable {
        case tab, playlist
        public var path: String { rawValue }
    }

    /// How someone got access to a tab or playlist (`SharingRules.Access`)
    public struct Access: Identifiable, Hashable, Sendable {
        public var uid: String
        /// The name they chose when they joined
        public var name: String
        /// When they joined, in epoch milliseconds, or 0 if unknown
        public var joinedAtMs: Int64
        /// The playlist a tab was shared through, if it was
        public var playlist: String?
        public var id: String { uid }
        public init(uid: String, name: String, joinedAtMs: Int64 = 0, playlist: String? = nil) {
            self.uid = uid
            self.name = name
            self.joinedAtMs = joinedAtMs
            self.playlist = playlist
        }
    }

    /// The invite in a tab or playlist link
    public struct InviteLink: Hashable, Sendable {
        public var target: Target
        public var id: String
        public var secret: String
        public init(target: Target, id: String, secret: String) {
            self.target = target
            self.id = id
            self.secret = secret
        }
    }

    public static let maxNameLength = 100

    /// Whether `text` has the shape of an invite secret: 32 bytes, base64url without padding
    public static func isSecret(_ text: String) -> Bool {
        text.count == 43 && text.unicodeScalars.allSatisfy { scalar in
            scalar.isASCII && (CharacterSet.alphanumerics.contains(scalar) || scalar == "-" || scalar == "_")
        }
    }

    /// The `invite` secret in a tab or playlist link's query, if it has one that looks right
    public static func inviteSecret(in url: URL) -> String? {
        URLComponents(url: url, resolvingAgainstBaseURL: false)?
            .queryItems?
            .first { $0.name == "invite" }?
            .value
            .flatMap { isSecret($0) ? $0 : nil }
    }

    /// The link that opens `target` `id` with the invite `secret`
    public static func inviteLink(target: Target, id: String, secret: String) -> String {
        let encodedId = id.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed.subtracting(CharacterSet(charactersIn: "/"))) ?? id
        return "https://tabslite.com/\(target.path)/\(encodedId)?invite=\(secret)"
    }

    /// The name someone joining shows the owner, tidied: trimmed, single spaces, at most `maxNameLength`
    public static func normalizeName(_ name: String) -> String {
        let singleSpaced = name.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
        return String(singleSpaced.prefix(maxNameLength)).trimmingCharacters(in: .whitespaces)
    }

    /// Whether `name` can be used to join
    public static func isValidName(_ name: String) -> Bool { !normalizeName(name).isEmpty }
}

// MARK: - Joining with an invite

/// `ui.common.JoinStatus`: where joining something shared with an invite link stands
public enum JoinStatus: Hashable, Sendable {
    /// Waiting for the user to sign in, or to choose their name and join
    case idle
    /// Checking whether the user can already open it
    case checking
    case joining
    /// The user can open it now: they joined, or already had access
    case joined
    case failed(message: MessageKey)
}

/// `ui.common.JoinUiState`: the join sheet over a private tab or playlist opened from an invite link
public struct JoinUiState: Hashable, Sendable {
    public var target: SharingRules.Target = .tab
    /// Whether someone is signed in; joining needs an account
    public var isSignedIn = false
    /// The name the owner will see, as the user last typed it
    public var name = ""
    /// Goes up when the ViewModel changes `name` itself (to the account's name once someone signs in)
    public var nameRevision = 0
    public var status: JoinStatus = .idle
    /// Kotlin's: whether the Join button works (signed in, with a name, and not joining or joined already)
    public var canJoin = false
    /// Kotlin's: whether to say that a Pro user shared this; an edition without Pro doesn't mention it
    public var showSharedByPro = true
    public init(target: SharingRules.Target = .tab, isSignedIn: Bool = false, name: String = "", nameRevision: Int = 0, status: JoinStatus = .idle, canJoin: Bool = false, showSharedByPro: Bool = true) {
        self.target = target
        self.isSignedIn = isSignedIn
        self.name = name
        self.nameRevision = nameRevision
        self.status = status
        self.canJoin = canJoin
        self.showSharedByPro = showSharedByPro
    }
}

// MARK: - Removing someone

/// `ui.common.RemovePersonUiState`: asking before removing someone. Invite links that still work would let them come
/// back, so if there are any, the user picks what happens to them.
public struct RemovePersonUiState: Hashable, Sendable {
    /// Who would be removed
    public var person: SharingRules.Access
    /// Whether any invite links still work; nil until that's known
    public var hasLiveInvites: Bool?
    /// Checking for invite links failed (offline, say), so it can't go ahead
    public var checkFailed: Bool
    /// Whether the user has Pro, so they can replace the links with a new one
    public var canMakeNewLink: Bool
    public init(person: SharingRules.Access, hasLiveInvites: Bool? = nil, checkFailed: Bool = false, canMakeNewLink: Bool = false) {
        self.person = person
        self.hasLiveInvites = hasLiveInvites
        self.checkFailed = checkFailed
        self.canMakeNewLink = canMakeNewLink
    }
}

/// `ui.common.InviteLinksChoice`: what happens to the invite links that still work when someone is removed
public enum InviteLinksChoice: String, CaseIterable, Hashable, Sendable {
    case cancel, replace, keep
}

// MARK: - A private tab's share sheet

/// `ui.common.TabSharingUiState`
public struct TabSharingUiState: Hashable, Sendable {
    /// Whether the signed-in user wrote the tab, so sees who has access and can remove them
    public var isAuthor = false
    /// Whether the signed-in user has Tabs Lite Pro, which inviting people needs
    public var isPro = false
    public var readerCount = 0
    /// The invite link made in this sheet, once it's made
    public var inviteLink: String? = nil
    public var isCreatingInvite = false
    /// Who the tab is shared with (besides its author), for its author; nil until loaded
    public var people: [SharingRules.Access]? = nil
    public var isLoadingPeople = false
    /// Why `people` couldn't be loaded, or nil; `loadPeople` tries again
    public var peopleError: MessageKey? = nil
    /// The uids of the people being removed
    public var removing: Set<String> = []
    /// Asking before removing someone, or nil
    public var confirmingRemoval: RemovePersonUiState? = nil
    public var isLeaving = false
    /// Whether the user stopped having access to the tab (someone else's) from here
    public var hasLeft = false
    /// An error to show, cleared once shown
    public var message: UserMessage? = nil
    /// Whether Pro features are shown at all; an edition without Pro can't invite people
    public var proAvailable = true
    /// Whether the author has no Pro, so nobody they shared the tab with can open it until they have it again
    public var isPaused = false
    /// Whether to show who has access, and let the author remove them
    public var showsPeople: Bool { isAuthor && !isPaused }
    public init() {}
}
