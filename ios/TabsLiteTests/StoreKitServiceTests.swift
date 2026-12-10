import Shared
import StoreKitTest
import XCTest
@testable import TabsLite

/// The App Store subscription against the local StoreKit configuration (ios/StoreKit/TabsLitePro.storekit), so
/// nothing is bought for real
final class StoreKitServiceTests: XCTestCase {
    private var session: SKTestSession!

    override func setUpWithError() throws {
        session = try SKTestSession(configurationFileNamed: "TabsLitePro")
        session.resetToDefaultState()
        session.disableDialogs = true
        session.clearTransactions()
    }

    func testLoadsThePrice() async throws {
        let listener = RecordingStoreListener()
        let service = StoreKitService()
        service.start(listener: listener)

        try await listener.waitFor { $0.price != nil }
        XCTAssertEqual(listener.price, "$8.99")
        XCTAssertNil(listener.signedTransaction)
    }

    func testAPurchaseReportsItsSignedTransaction() async throws {
        let listener = RecordingStoreListener()
        let service = StoreKitService()
        service.start(listener: listener)
        try await listener.waitFor { $0.price != nil }

        XCTAssertTrue(service.purchase(appAccountToken: "abababab-abab-abab-abab-abababababab"))

        try await listener.waitFor { $0.signedTransaction != nil }
        // a JWS: header, payload and signature
        XCTAssertEqual(listener.signedTransaction?.split(separator: ".").count, 3)
        XCTAssertFalse(listener.failed)
    }

    func testABadAccountTokenIsRefused() async throws {
        let listener = RecordingStoreListener()
        let service = StoreKitService()
        service.start(listener: listener)
        try await listener.waitFor { $0.price != nil }

        XCTAssertFalse(service.purchase(appAccountToken: "not a uuid"))
    }
}

private final class RecordingStoreListener: NSObject, Shared.StoreListener {
    private let lock = NSLock()
    private var _price: String?
    private var _signedTransaction: String?
    private var _failed = false

    var price: String? { lock.withLock { _price } }
    var signedTransaction: String? { lock.withLock { _signedTransaction } }
    var failed: Bool { lock.withLock { _failed } }

    func onProduct(formattedPrice: String?) { lock.withLock { _price = formattedPrice } }
    func onPurchase(signedTransaction: String?) { lock.withLock { _signedTransaction = signedTransaction } }
    func onPurchaseFailed() { lock.withLock { _failed = true } }

    func waitFor(timeout: TimeInterval = 20, _ condition: (RecordingStoreListener) -> Bool) async throws {
        let end = Date().addingTimeInterval(timeout)
        while !condition(self) {
            if Date() > end { throw TimedOut() }
            try await Task.sleep(nanoseconds: 100_000_000)
        }
    }
}

/// The StoreKit test session didn't answer in time
private struct TimedOut: Error {}
