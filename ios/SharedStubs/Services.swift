// Platform services the iOS app supplies to the shared Kotlin code. Each is a Swift protocol now, with a fake;
// once `:shared` exists, the Kotlin interfaces sessions (b) and (c) add are implemented in Swift by these
// (see INTEGRATION.md for the planned implementations). Names follow the Kotlin counterparts on master where
// there is one (`AudioInput`, `FeedbackSender`, `StorageStatus`).
import Foundation

/// The microphone (Kotlin `com.gbros.tabslite.audio.AudioInput`): mono float samples in overlapping windows.
/// The iOS implementation taps `AVAudioEngine.inputNode`.
public protocol AudioInput: AnyObject {
    var sampleRate: Int { get }
    /// Sample windows of `windowSize`, each `hopSize` samples after the last, until the stream is cancelled
    func windows(windowSize: Int, hopSize: Int) -> AsyncThrowingStream<[Float], Error>
    /// Ask for microphone access if it hasn't been asked for yet
    func requestPermission() async -> Bool
}

/// Sending feedback (Kotlin `FeedbackSender`); Sentry user feedback on both platforms
public protocol FeedbackSender: AnyObject {
    func send(message: String, email: String?, tags: [String: String]) async
}

/// Whether the device's storage was full at launch (Kotlin `ui.home.StorageStatus`)
public protocol StorageStatus: AnyObject {
    var startedFull: Bool { get }
    func isFull() -> Bool
    func restartApp()
}

/// A credential from a sign-in provider, for Firebase Auth (session (b)'s auth interface signs in with it)
public struct SignInCredential: Hashable, Sendable {
    public enum Provider: String, Sendable { case apple = "apple.com", google = "google.com" }
    public var provider: Provider
    public var idToken: String
    public var rawNonce: String?
    public var accessToken: String?
    public init(provider: Provider, idToken: String, rawNonce: String? = nil, accessToken: String? = nil) {
        self.provider = provider
        self.idToken = idToken
        self.rawNonce = rawNonce
        self.accessToken = accessToken
    }
}

/// Google sign-in (Android uses Credential Manager). The iOS implementation uses the GoogleSignIn SDK.
public protocol GoogleSignInProvider: AnyObject {
    @MainActor func signIn() async throws -> SignInCredential
}

/// Sign in with Apple. The button is SwiftUI's `SignInWithAppleButton`; this makes the nonce for the request
/// and turns its result into a credential.
public protocol AppleSignInProvider: AnyObject {
    /// A new random nonce: the request gets its SHA-256 (`hashedNonce`), Firebase gets the raw one
    func newNonce() -> (raw: String, hashed: String)
}

/// The Pro subscription in the App Store (Android: `PlayBilling`). The iOS implementation uses StoreKit 2.
public protocol StoreBilling: AnyObject {
    /// The Pro product's display price, or nil while loading or if the store isn't available
    var plusPrice: String? { get }
    /// The current transaction's original ID, signed for the backend to verify, or nil without a subscription
    var purchaseToken: String? { get }
    /// Buy Pro. `appAccountToken` is the account's UUID, as Play's `obfuscatedAccountId` is on Android.
    func purchase(appAccountToken: UUID) async throws -> Bool
    /// Re-read current entitlements (Transaction.currentEntitlements) and finish unfinished transactions
    func refreshPurchases() async
    /// The App Store's subscription management sheet
    @MainActor func showManageSubscriptions() async
}

/// Writing exported files: Kotlin builds the bytes; iOS turns tab content into a PDF.
public protocol TabPdfRenderer: AnyObject {
    /// A paginated A4 PDF of the tab (Android: `TabPdf.kt`), with the chords above lines shown in `notation`. The
    /// iOS implementation draws with `UIGraphicsPDFRenderer`. `artist` is left empty when `title` already names it.
    func pdf(title: String, artist: String, content: [TabContentBlock], notation: ChordNotation) -> Data
}

/// All the platform services, in one place, as `AppContainer` holds the Android ones
public final class PlatformServices {
    public let audioInput: AudioInput
    public let feedback: FeedbackSender
    public let storage: StorageStatus
    public let googleSignIn: GoogleSignInProvider
    public let appleSignIn: AppleSignInProvider
    public let billing: StoreBilling
    public let pdf: TabPdfRenderer

    public init(audioInput: AudioInput, feedback: FeedbackSender, storage: StorageStatus, googleSignIn: GoogleSignInProvider, appleSignIn: AppleSignInProvider, billing: StoreBilling, pdf: TabPdfRenderer) {
        self.audioInput = audioInput
        self.feedback = feedback
        self.storage = storage
        self.googleSignIn = googleSignIn
        self.appleSignIn = appleSignIn
        self.billing = billing
        self.pdf = pdf
    }
}
