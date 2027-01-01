import Foundation
import Shared
import SharedStubs
import SwiftUI
import UIKit

/// Links that open the app to finish signing in, before `Router` gets the rest: Google's sign-in redirect, and
/// Firebase email sign-in links (`AccountRepository.completeEmailSignIn`, as `HomeActivity` handles them)
enum SignInLinks {
    /// Whether the sheet to join with an invite is asking to sign in, and goes on by itself once someone has
    @MainActor static var isSigningInToJoin = false

    /// - Returns: whether `url` was a sign-in link
    @MainActor
    static func handle(_ url: URL, router: Router) -> Bool {
        if GoogleSignInService.shared.handle(url) { return true }
        guard !ViewModelSource.useFakes else { return false }
        let account = SharedApp.shared.container.account
        let link = url.absoluteString
        guard account.isEmailSignInLink(link: link) else { return false }
        // asked first, since the account screen may go back by itself before this hears that it worked
        let isSigningIn = router.isSigningIn || isSigningInToJoin
        Task { @MainActor in
            let notice: SignInNotice?
            do {
                notice = SignInNotice(try await account.completeEmailSignIn(link: link))
            } catch {
                notice = SignInNotice(failure: L.s("message_sign_in_failed"))
            }
            if isSigningIn && notice?.isError == false {
                router.finishSignIn()
            } else {
                // the account screen shows who's signed in, or asks for the address if the link came from another device
                router.openAccount()
            }
            router.signInNotice = notice
        }
        return true
    }
}

/// How finishing an email sign-in went, shown briefly over the window as Android shows a toast
struct SignInNotice: Equatable, Identifiable {
    let id = UUID()
    let text: String
    let isError: Bool

    /// Says that signing in worked
    static var signedIn: SignInNotice { SignInNotice(text: L.s("account_email_sign_in_succeeded"), isError: false) }

    /// nil when the account screen still needs the address, which it asks for itself
    init?(_ result: Shared.AccountRepository.EmailLinkResult) {
        switch onEnum(of: result) {
        case .signedIn: self = .signedIn
        case .needsEmail: return nil
        case .failed(let failed): self.init(failure: L.s(failed.error.key))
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

/// Shows the router's `SignInNotice` at the bottom of the window, or of the settings or the tab editor while they cover it, for a
/// few seconds
struct SignInNoticeModifier: ViewModifier {
    /// Whether this is the settings sheet's, which shows it instead of the window's while the sheet is open
    let inSettings: Bool
    /// Whether this is the tab editor's, which shows it while the editor is open
    var inEditor = false
    @Environment(Router.self) private var router

    private var notice: SignInNotice? { router.showingSettings == inSettings && (router.editor != nil) == inEditor ? router.signInNotice : nil }

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if let notice {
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
            .animation(.default, value: notice)
            .task(id: notice?.id) {
                guard let notice else { return }
                UIAccessibility.post(notification: .announcement, argument: notice.text)
                // cancelled when the settings open or close, where the other one shows it for its own few seconds
                do { try await Task.sleep(nanoseconds: 4_000_000_000) } catch { return }
                if router.signInNotice?.id == notice.id { router.signInNotice = nil }
            }
    }
}
