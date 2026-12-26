// The platform services the fake ViewModels use, as Swift protocols with fakes. The app on the Kotlin code
// doesn't use these: its services implement the Kotlin interfaces (`TabsLite/Platform`). The one exception is
// `TabPdfRenderer`, which the app's `UIKitTabPdfRenderer` implements for both.
import Foundation

/// Sending feedback (Kotlin `FeedbackSender`)
public protocol FeedbackSender: AnyObject {
    func send(message: String, email: String?, tags: [String: String]) async
}

/// Whether the device's storage was full at launch (Kotlin `ui.home.StorageStatus`)
public protocol StorageStatus: AnyObject {
    var startedFull: Bool { get }
    func isFull() -> Bool
    func restartApp()
}

/// A credential from a sign-in provider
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

/// Google sign-in
public protocol GoogleSignInProvider: AnyObject {
    @MainActor func signIn() async throws -> SignInCredential
}

/// The Pro subscription in the App Store (Android: `PlayBilling`)
public protocol StoreBilling: AnyObject {
    /// The yearly Pro product's display price, or nil while loading or if the store isn't available
    var plusPrice: String? { get }
    /// As `plusPrice`, for the monthly product
    var plusMonthlyPrice: String? { get }
    /// Buy Pro. `appAccountToken` is the account's UUID, as Play's `obfuscatedAccountId` is on Android.
    func purchase(appAccountToken: UUID, monthly: Bool) async throws -> Bool
}

/// Writing exported files: Kotlin builds the bytes; iOS turns tab content into a PDF.
public protocol TabPdfRenderer: AnyObject {
    /// A paginated A4 PDF of the tab (Android: `TabPdf.kt`), with the chords above lines shown in `notation`. The
    /// iOS implementation draws with `UIGraphicsPDFRenderer`. `artist` is left empty when `title` already names it.
    func pdf(title: String, artist: String, content: [TabContentBlock], notation: ChordNotation) -> Data
}

/// The services the fake ViewModels are built with
public final class PlatformServices {
    public let feedback: FeedbackSender
    public let storage: StorageStatus
    public let googleSignIn: GoogleSignInProvider
    public let billing: StoreBilling
    public let pdf: TabPdfRenderer

    public init(feedback: FeedbackSender, storage: StorageStatus, googleSignIn: GoogleSignInProvider, billing: StoreBilling, pdf: TabPdfRenderer) {
        self.feedback = feedback
        self.storage = storage
        self.googleSignIn = googleSignIn
        self.billing = billing
        self.pdf = pdf
    }
}
