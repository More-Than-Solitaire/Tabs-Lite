import Foundation
import Shared
import SharedStubs
import SwiftUI
import UIKit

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
            let notice: SignInNotice?
            do {
                notice = SignInNotice(try await account.completeEmailSignIn(link: link))
            } catch {
                notice = SignInNotice(failure: error.localizedDescription)
            }
            // the account screen shows who's signed in, or asks for the address if the link came from another device
            router.openAccount()
            router.signInNotice = notice
        }
        return true
        #endif
    }
}

/// How finishing an email sign-in went, shown briefly over the window as Android shows a toast
struct SignInNotice: Equatable, Identifiable {
    let id = UUID()
    let text: String
    let isError: Bool

    /// nil when the account screen still needs the address, which it asks for itself
    init?(_ result: Shared.AccountRepository.EmailLinkResult) {
        switch onEnum(of: result) {
        case .signedIn: self.init(text: L.s("account_email_sign_in_succeeded"), isError: false)
        case .needsEmail: return nil
        case .failed(let failed): self.init(failure: failed.message)
        }
    }

    init(failure message: String) {
        self.init(text: L.s("account_email_sign_in_failed", message), isError: true)
    }

    private init(text: String, isError: Bool) {
        self.text = text
        self.isError = isError
    }
}

/// Shows the router's `SignInNotice` at the bottom of the window for a few seconds
struct SignInNoticeModifier: ViewModifier {
    @Environment(Router.self) private var router

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if let notice = router.signInNotice {
                    Label(notice.text, systemImage: notice.isError ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                        .font(.subheadline)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .background(.regularMaterial, in: Capsule())
                        .foregroundStyle(notice.isError ? AnyShapeStyle(.red) : AnyShapeStyle(.primary))
                        .padding(.bottom, 12)
                        .padding(.horizontal)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                        .onTapGesture { withAnimation { router.signInNotice = nil } }
                        .accessibilityAddTraits(.isStaticText)
                }
            }
            .animation(.default, value: router.signInNotice)
            .task(id: router.signInNotice?.id) {
                guard let notice = router.signInNotice else { return }
                UIAccessibility.post(notification: .announcement, argument: notice.text)
                try? await Task.sleep(nanoseconds: 4_000_000_000)
                if router.signInNotice?.id == notice.id { router.signInNotice = nil }
            }
    }
}
