import Foundation
import Shared
import SharedStubs

/// Links that open the app to finish signing in, before `Router` gets the rest: Google's sign-in redirect, and
/// Firebase email sign-in links (`AccountRepository.completeEmailSignIn`, as `HomeActivity` handles them)
enum SignInLinks {
    /// - Returns: whether `url` was a sign-in link
    @MainActor
    static func handle(_ url: URL, router: Router) -> Bool {
        #if FOSS
        // no accounts to sign in to
        return false
        #else
        if GoogleSignInService.shared.handle(url) { return true }
        guard !ViewModelSource.useFakes else { return false }
        let account = SharedApp.shared.container.account
        let link = url.absoluteString
        guard account.isEmailSignInLink(link: link) else { return false }
        Task { @MainActor in
            // the account screen shows the outcome, or asks for the address if the link came from another device
            _ = try? await account.completeEmailSignIn(link: link)
            router.push(.account)
        }
        return true
        #endif
    }
}
