// Apart from the screens, as most of the Kotlin types have a Swift mirror of the same name, which the screens use
import Observation
import Shared
import SharedStubs

/// What the account page shows while nobody is signed in
enum TVSignInState: Equatable {
    /// Getting the first code
    case starting
    /// Waiting for `code` to be approved, on the page `site` or the one `link` opens with the code filled in
    case showCode(code: String, site: String, link: String)
    /// The backend can't be reached; trying again by itself
    case offline
    /// Nobody used the codes for a while, so no more are made until the user asks
    case paused
}

/// The account, and signing in to it with a code that's approved on another device
@MainActor
@Observable
final class TVAccountModel {
    let account: any AccountViewModeling
    private(set) var signIn = TVSignInState.starting
    @ObservationIgnored private let kotlin: Shared.AccountViewModel?
    @ObservationIgnored private var collector: StateCollector?

    /// Without `kotlin`, it shows a made-up code, for the fakes
    init(account: any AccountViewModeling, kotlin: Shared.AccountViewModel? = nil) {
        self.account = account
        self.kotlin = kotlin
        if kotlin == nil { signIn = Self.showing("BCDFGHJK") }
    }

    /// Gets codes until `stop`: it asks the backend for as long as it's collected
    func start() {
        guard let kotlin, collector == nil else { return }
        collector = StateCollector(kotlin.tvSignIn) { [weak self] state in
            self?.signIn = switch onEnum(of: state) {
            case .starting: .starting
            case .showCode(let shown): Self.showing(shown.userCode)
            case .offline: .offline
            case .paused: .paused
            }
        }
    }

    func stop() { collector = nil }

    func newCode() { kotlin?.onNewTvCode() }

    /// Whether deleting the account has to be confirmed with Apple, which the iPhone app does
    var isDeletedOnPhone: Bool { kotlin != nil && FirebaseAuthBridge.usesApple }

    private static func showing(_ userCode: String) -> TVSignInState {
        .showCode(
            code: Shared.TvSignIn.shared.formatCode(userCode: userCode),
            site: Shared.TvSignIn.shared.APPROVE_URL.replacingOccurrences(of: "https://", with: ""),
            link: Shared.TvSignIn.shared.approveLink(userCode: userCode)
        )
    }
}
