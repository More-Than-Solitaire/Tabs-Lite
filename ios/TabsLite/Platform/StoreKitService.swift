// The Tabs Lite Pro subscription in the App Store, for the shared Kotlin code: the Swift side of `StoreBridge`
// (shared/src/commonMain/.../data/BridgedProPurchases.kt), with StoreKit 2. Like Play Billing on Android, this
// never grants Pro: it reports the signed transaction, which `AccountRepository` sends to the backend's
// `linkAppStorePurchase` (ios/INTEGRATION.md, "App Store purchases"), and Pro follows the account's
// entitlement.
import Foundation
import Shared
import StoreKit

final class StoreKitService: NSObject, Shared.StoreBridge {
    /// The yearly auto-renewing subscription in App Store Connect (ios/RELEASING.md)
    static let productId = "tabslite_pro_yearly"

    private var listener: (any Shared.StoreListener)?
    private var product: Product?
    private var updates: Task<Void, Never>?

    deinit { updates?.cancel() }

    func start(listener: any Shared.StoreListener) {
        self.listener = listener
        // renewals, refunds, Ask to Buy approvals and purchases on other devices
        updates = Task.detached { [weak self] in
            for await result in Transaction.updates {
                await self?.finished(result)
            }
        }
        Task { await load() }
    }

    func purchase(appAccountToken: String) -> Bool {
        guard let product, let token = UUID(uuidString: appAccountToken) else { return false }
        Task {
            do {
                switch try await product.purchase(options: [.appAccountToken(token)]) {
                case .success(let result):
                    await finished(result)
                    if case .unverified = result { listener?.onPurchaseFailed() }
                case .userCancelled, .pending:
                    break
                @unknown default:
                    break
                }
            } catch {
                listener?.onPurchaseFailed()
            }
        }
        return true
    }

    /// Load the product, then report the current subscription
    func load() async {
        product = try? await Product.products(for: [Self.productId]).first
        listener?.onProduct(formattedPrice: product?.displayPrice)
        await reportCurrentSubscription()
    }

    private func finished(_ result: VerificationResult<Transaction>) async {
        if case .verified(let transaction) = result {
            await transaction.finish()
        }
        await reportCurrentSubscription()
    }

    /// The current Pro transaction as the App Store signed it, or nil without one
    private func reportCurrentSubscription() async {
        var current: VerificationResult<Transaction>?
        for await result in Transaction.currentEntitlements {
            if case .verified(let transaction) = result, transaction.productID == Self.productId, transaction.revocationDate == nil {
                current = result
            }
        }
        listener?.onPurchase(signedTransaction: current?.jwsRepresentation)
    }
}
