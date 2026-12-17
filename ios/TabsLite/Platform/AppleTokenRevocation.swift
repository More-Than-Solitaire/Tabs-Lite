// Deleting an account made with Sign in with Apple also has to revoke its Apple tokens (App Review Guideline
// 5.1.1(v)), so the app is no longer listed under Sign in with Apple in the user's settings. Firebase can do that given
// a new authorization code, which only signing in with Apple again returns.
import AuthenticationServices
import FirebaseAuth
import Foundation
import Shared
import UIKit

@MainActor
final class AppleTokenRevocation: NSObject, ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding {
    private var continuation: CheckedContinuation<String?, any Error>?
    /// Kept while its sheet is showing
    private var controller: ASAuthorizationController?

    /// Whether the signed-in account uses Sign in with Apple
    nonisolated static var isNeeded: Bool {
        FirebaseSetup.isConfigured && Auth.auth().currentUser?.providerData.contains { $0.providerID == "apple.com" } == true
    }

    /// Asks the user to confirm with Apple, then revokes the account's tokens, while it's still signed in.
    ///
    /// A failure (no Apple key in Firebase yet, or no Apple Account on this device) is reported but doesn't stop the
    /// user from deleting their account.
    /// - Returns: false if the user cancelled, so the account shouldn't be deleted
    static func revoke() async -> Bool {
        do {
            guard let code = try await AppleTokenRevocation().authorizationCode() else { return true }
            try await Auth.auth().revokeToken(withAuthorizationCode: code)
        } catch let error as ASAuthorizationError where error.code == .canceled {
            return false
        } catch {
            let code = error is ASAuthorizationError ? "APPLE_\((error as NSError).code)" : FirebaseAuthBridge.bridgeError(error).code
            // offline, deleting the account fails next and says so
            if code != "UNAVAILABLE" {
                ErrorReports.shared.problem(
                    logTag: "tabslite.AppleTokenRevocation", message: "Couldn't revoke the Apple tokens (\(code))",
                    what: "account.revoke_apple", tags: ["code": code]
                )
            }
        }
        return true
    }

    private func authorizationCode() async throws -> String? {
        try await withCheckedThrowingContinuation { continuation in
            self.continuation = continuation
            let controller = ASAuthorizationController(authorizationRequests: [ASAuthorizationAppleIDProvider().createRequest()])
            controller.delegate = self
            controller.presentationContextProvider = self
            self.controller = controller
            controller.performRequests()
        }
    }

    private func finish(_ result: Result<String?, any Error>) {
        continuation?.resume(with: result)
        continuation = nil
        controller = nil
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization authorization: ASAuthorization) {
        let code = (authorization.credential as? ASAuthorizationAppleIDCredential)?.authorizationCode
        finish(.success(code.flatMap { String(data: $0, encoding: .utf8) }))
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: any Error) {
        finish(.failure(error))
    }

    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        KeyWindow.current ?? ASPresentationAnchor()
    }
}
