import Shared
import StoreKit
import StoreKitTest
import UIKit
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
        try await listener.waitFor { $0.monthlyPrice != nil }
        XCTAssertEqual(listener.monthlyPrice, "$0.99")
        XCTAssertNil(listener.signedTransaction)
    }

    func testTheMonthlyPlanIsTheOneBought() async throws {
        let listener = RecordingStoreListener()
        let service = StoreKitService()
        service.start(listener: listener)
        try await listener.waitFor { $0.monthlyPrice != nil }

        XCTAssertTrue(service.purchase(appAccountToken: "abababab-abab-abab-abab-abababababab", plan: .monthly))

        try await listener.waitFor { $0.signedTransaction != nil }
        XCTAssertEqual(session.allTransactions().map(\.productIdentifier), [StoreKitService.monthlyProductId])
    }

    func testAPurchaseReportsItsSignedTransaction() async throws {
        let listener = RecordingStoreListener()
        let service = StoreKitService()
        service.start(listener: listener)
        try await listener.waitFor { $0.price != nil }

        XCTAssertTrue(service.purchase(appAccountToken: "abababab-abab-abab-abab-abababababab", plan: .yearly))

        try await listener.waitFor { $0.signedTransaction != nil }
        // a JWS: header, payload and signature
        XCTAssertEqual(listener.signedTransaction?.split(separator: ".").count, 3)
        XCTAssertFalse(listener.failed)
        XCTAssertEqual(listener.outcome, .success)
    }

    func testABadAccountTokenIsRefused() async throws {
        let listener = RecordingStoreListener()
        let service = StoreKitService()
        service.start(listener: listener)
        try await listener.waitFor { $0.price != nil }

        XCTAssertFalse(service.purchase(appAccountToken: "not a uuid", plan: .yearly))
    }

    func testTheProductIsLoadedAgainOnForeground() async throws {
        try await session.setSimulatedError(Self.offline, forAPI: .loadProducts)
        let listener = RecordingStoreListener()
        let service = StoreKitService()
        service.start(listener: listener)
        try await listener.waitFor { $0.productReports > 0 }
        XCTAssertNil(listener.price)

        try await session.setSimulatedError(nil, forAPI: .loadProducts)
        await MainActor.run {
            NotificationCenter.default.post(name: UIApplication.willEnterForegroundNotification, object: nil)
        }

        try await listener.waitFor { $0.price != nil }
        XCTAssertEqual(listener.price, "$8.99")
    }

    func testAPurchaseLoadsTheProductIfItWasMissing() async throws {
        try await session.setSimulatedError(Self.offline, forAPI: .loadProducts)
        let listener = RecordingStoreListener()
        let service = StoreKitService()
        service.start(listener: listener)
        try await listener.waitFor { $0.productReports > 0 }
        try await session.setSimulatedError(nil, forAPI: .loadProducts)

        XCTAssertTrue(service.purchase(appAccountToken: "abababab-abab-abab-abab-abababababab", plan: .yearly))

        try await listener.waitFor { $0.signedTransaction != nil }
        XCTAssertEqual(listener.price, "$8.99")
        XCTAssertFalse(listener.failed)
    }

    func testAPurchaseFailsIfTheProductStillCantBeLoaded() async throws {
        try await session.setSimulatedError(Self.offline, forAPI: .loadProducts)
        let listener = RecordingStoreListener()
        let service = StoreKitService()
        service.start(listener: listener)
        try await listener.waitFor { $0.productReports > 0 }

        XCTAssertTrue(service.purchase(appAccountToken: "abababab-abab-abab-abab-abababababab", plan: .yearly))

        try await listener.waitFor { $0.failed }
        XCTAssertNil(listener.signedTransaction)
    }

    private static let offline: SKTestFailures.LoadProducts = .generic(.networkError(URLError(.notConnectedToInternet)))
}

private final class RecordingStoreListener: NSObject, Shared.StoreListener {
    private let lock = NSLock()
    private var _price: String?
    private var _monthlyPrice: String?
    private var _signedTransaction: String?
    private var _failed = false
    private var _productReports = 0
    private var _outcome: Shared.UsageMetrics.Outcome?

    var price: String? { lock.withLock { _price } }
    var monthlyPrice: String? { lock.withLock { _monthlyPrice } }
    var signedTransaction: String? { lock.withLock { _signedTransaction } }
    var failed: Bool { lock.withLock { _failed } }
    /// How the last purchase that didn't fail went, or nil without one
    var outcome: Shared.UsageMetrics.Outcome? { lock.withLock { _outcome } }
    /// How many times the product (or that there's none) was reported
    var productReports: Int { lock.withLock { _productReports } }

    func onProduct(formattedPrice: String?) {
        lock.withLock {
            _price = formattedPrice
            _productReports += 1
        }
    }
    func onMonthlyProduct(formattedPrice: String?) { lock.withLock { _monthlyPrice = formattedPrice } }
    func onPurchase(signedTransaction: String?) { lock.withLock { _signedTransaction = signedTransaction } }
    func onPurchaseFailed() { lock.withLock { _failed = true } }
    func onPurchaseFinished(outcome: Shared.UsageMetrics.Outcome) { lock.withLock { _outcome = outcome } }
    func onRestoreFinished(result: Shared.StoreRestoreResult) {}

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
