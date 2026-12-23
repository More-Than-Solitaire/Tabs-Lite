// Signing in, for the shared Kotlin code: the Swift side of `AuthBridge` (Firebase Auth) and
// `GoogleSignInBridge` (GoogleSignIn-iOS), shared/src/commonMain/.../data/firebase/BridgedAccount.kt.
// Sign in with Apple's sheet is SwiftUI's `SignInWithAppleButton` in AccountScreen; its ID token and nonce
// reach Firebase through `signInWithApple`. The Apple TV app only signs in with a custom token, once the code it shows is
// approved on another device: the other ways need a browser, a keyboard or a sheet.
import FirebaseAuth
import FirebaseCore
import Foundation
#if !os(tvOS)
import GoogleSignIn
#endif
import Shared
import UIKit

/// `AuthBridge` over Firebase Auth
final class FirebaseAuthBridge: NSObject, Shared.AuthBridge {
    private var auth: Auth? { FirebaseSetup.isConfigured ? Auth.auth() : nil }
    private var handles: [AuthStateDidChangeListenerHandle] = []

    func signedInUser() -> Shared.AccountUser? { auth?.currentUser.map(Self.accountUser) }

    func listen(listener: any Shared.AuthStateListener) {
        guard let auth else { return }
        handles.append(auth.addStateDidChangeListener { _, user in
            listener.onUserChanged(user: user.map(Self.accountUser))
        })
    }

    func signInWithCustomToken(token: String, callback: any Shared.AuthCallback) {
        guard let auth else { return callback.onError(error: FirebaseValues.notConfigured) }
        auth.signIn(withCustomToken: token) { _, error in
            Self.finish(error, callback)
        }
    }

    /// Whether the signed-in account uses Sign in with Apple
    static var usesApple: Bool {
        FirebaseSetup.isConfigured && Auth.auth().currentUser?.providerData.contains { $0.providerID == "apple.com" } == true
    }

    #if os(tvOS)
    private static let notOnTV = Shared.FirebaseBridgeError(code: "UNIMPLEMENTED", message: "An Apple TV signs in with a code")

    func signInWithGoogle(idToken: String, callback: any Shared.AuthCallback) { callback.onError(error: Self.notOnTV) }
    func signInWithApple(idToken: String, rawNonce: String, callback: any Shared.AuthCallback) { callback.onError(error: Self.notOnTV) }
    func sendSignInLinkToEmail(email: String, continueUrl: String, callback: any Shared.AuthCallback) { callback.onError(error: Self.notOnTV) }
    func isSignInWithEmailLink(link: String) -> Bool { false }
    func signInWithEmailLink(email: String, link: String, callback: any Shared.AuthCallback) { callback.onError(error: Self.notOnTV) }
    #else
    func signInWithGoogle(idToken: String, callback: any Shared.AuthCallback) {
        // Firebase's iOS SDK takes the access token from the same sign-in too
        let accessToken = GoogleSignInService.shared.takeAccessToken(forIdToken: idToken) ?? ""
        signIn(GoogleAuthProvider.credential(withIDToken: idToken, accessToken: accessToken), callback)
    }

    func signInWithApple(idToken: String, rawNonce: String, callback: any Shared.AuthCallback) {
        signIn(OAuthProvider.appleCredential(withIDToken: idToken, rawNonce: rawNonce, fullName: nil), callback)
    }

    func sendSignInLinkToEmail(email: String, continueUrl: String, callback: any Shared.AuthCallback) {
        guard let auth else { return callback.onError(error: FirebaseValues.notConfigured) }
        let settings = ActionCodeSettings()
        settings.url = URL(string: continueUrl)
        settings.handleCodeInApp = true
        settings.setIOSBundleID(Bundle.main.bundleIdentifier ?? "com.gbros.tabslite")
        // the link may be opened on an Android phone
        settings.setAndroidPackageName("com.gbros.tabslite", installIfNotAvailable: true, minimumVersion: nil)
        auth.sendSignInLink(toEmail: email, actionCodeSettings: settings) { error in
            Self.finish(error, callback)
        }
    }

    func isSignInWithEmailLink(link: String) -> Bool { auth?.isSignIn(withEmailLink: link) ?? false }

    func signInWithEmailLink(email: String, link: String, callback: any Shared.AuthCallback) {
        guard let auth else { return callback.onError(error: FirebaseValues.notConfigured) }
        auth.signIn(withEmail: email, link: link) { _, error in
            Self.finish(error, callback)
        }
    }

    private func signIn(_ credential: AuthCredential, _ callback: any Shared.AuthCallback) {
        guard let auth else { return callback.onError(error: FirebaseValues.notConfigured) }
        auth.signIn(with: credential) { _, error in
            Self.finish(error, callback)
        }
    }
    #endif

    func signOut() {
        try? auth?.signOut()
    }

    private static func accountUser(_ user: User) -> Shared.AccountUser {
        Shared.AccountUser(uid: user.uid, email: user.email, displayName: user.displayName)
    }

    private static func finish(_ error: Error?, _ callback: any Shared.AuthCallback) {
        if let error {
            callback.onError(error: bridgeError(error))
        } else {
            callback.onDone()
        }
    }

    /// An Auth error as `AUTH_<code>`, except that not reaching the servers is `UNAVAILABLE`, which the shared
    /// code treats as offline (not reported, and the sign-in's outcome is OFFLINE), as Android's
    /// `SentryErrorReporter` treats `FirebaseNetworkException`
    static func bridgeError(_ error: Error) -> Shared.FirebaseBridgeError {
        let nsError = error as NSError
        // AuthErrorCode.networkError (17020) in Auth's error domain
        let offline = (nsError.domain == "FIRAuthErrorDomain" && nsError.code == 17020) || nsError.domain == NSURLErrorDomain
        return Shared.FirebaseBridgeError(code: offline ? "UNAVAILABLE" : "AUTH_\(nsError.code)", message: nsError.localizedDescription)
    }
}

#if !os(tvOS)
/// `GoogleSignInBridge` over GoogleSignIn-iOS, with the OAuth client ID from `GoogleService-Info.plist`
/// (`CLIENT_ID`, there once the iOS app is registered in Firebase with Google sign-in on)
final class GoogleSignInService: NSObject, Shared.GoogleSignInBridge {
    static let shared = GoogleSignInService()

    /// Each sign-in's access token, by its ID token, until `FirebaseAuthBridge.signInWithGoogle` takes it
    private var accessTokens: [String: String] = [:]
    private let lock = NSLock()

    private var clientID: String? {
        guard FirebaseSetup.isConfigured else { return nil }
        return FirebaseApp.app()?.options.clientID
    }

    var isAvailable: Bool { clientID != nil }

    /// The access token from the Google sign-in that returned `idToken`, which is forgotten once taken
    func takeAccessToken(forIdToken idToken: String) -> String? {
        lock.withLock { accessTokens.removeValue(forKey: idToken) }
    }

    func signIn(callback: any Shared.GoogleSignInCallback) {
        DispatchQueue.main.async {
            guard let clientID = self.clientID, let presenter = UIApplication.shared.topViewController else {
                return callback.onError(error: Shared.FirebaseBridgeError(code: "UNAVAILABLE", message: "Google sign-in isn't set up in this build"))
            }
            GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: clientID)
            GIDSignIn.sharedInstance.signIn(withPresenting: presenter) { result, error in
                if let error = error as NSError? {
                    if error.domain == kGIDSignInErrorDomain, error.code == GIDSignInError.canceled.rawValue {
                        return callback.onCancelled()
                    }
                    return callback.onError(error: Shared.FirebaseBridgeError(code: "GOOGLE_\(error.code)", message: error.localizedDescription))
                }
                guard let user = result?.user, let idToken = user.idToken?.tokenString else {
                    return callback.onError(error: Shared.FirebaseBridgeError(code: "UNKNOWN", message: "Google sign-in returned no ID token"))
                }
                self.lock.withLock { self.accessTokens[idToken] = user.accessToken.tokenString }
                callback.onToken(idToken: idToken)
            }
        }
    }

    func signOut() {
        lock.withLock { accessTokens.removeAll() }
        DispatchQueue.main.async { GIDSignIn.sharedInstance.signOut() }
    }

    /// The redirect back from Google's sign-in page
    @discardableResult
    func handle(_ url: URL) -> Bool { GIDSignIn.sharedInstance.handle(url) }
}
#endif
