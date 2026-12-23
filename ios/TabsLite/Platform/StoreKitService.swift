// The Tabs Lite Pro subscription in the App Store, for the shared Kotlin code: the Swift side of `StoreBridge`
// (shared/src/commonMain/.../data/BridgedProPurchases.kt), with StoreKit 2. Like Play Billing on Android, this
// never grants Pro: it reports the signed transaction, which `AccountRepository` sends to the backend's
// `linkAppStorePurchase` (ios/INTEGRATION.md, "App Store purchases"), and Pro follows the account's
// entitlement.
// The Apple TV app's edition without Pro has this file too, so it's left out of it here (project.yml leaves it out of the
// iPhone app's).
#if !FREE
import Foundation
import Shared
import StoreKit
import UIKit

/// Its state is only touched on the main actor; Kotlin may call `start` and `purchase` from any thread, so they
/// hop there.
@MainActor
final class StoreKitService: NSObject, Shared.StoreBridge {
    /// The yearly auto-renewing subscription in App Store Connect (ios/RELEASING.md)
    static let productId = "tabslite_pro_yearly"

    private var listener: (any Shared.StoreListener)?
    private var product: Product?
    /// The product request in flight, so loads that overlap share it
    private var productRequest: Task<Product?, Never>?
    nonisolated(unsafe) private var updates: Task<Void, Never>?
    nonisolated(unsafe) private var foregroundObserver: (any NSObjectProtocol)?

    nonisolated override init() {
        super.init()
    }

    deinit {
        updates?.cancel()
        if let foregroundObserver { NotificationCenter.default.removeObserver(foregroundObserver) }
    }

    nonisolated func start(listener: any Shared.StoreListener) {
        Task { @MainActor in self.begin(listener) }
    }

    /// - Returns: false if `appAccountToken` isn't a UUID. The product is loaded first if it hasn't been yet
    ///   (an earlier load failed); if it still can't be, the listener hears `onPurchaseFailed`.
    nonisolated func purchase(appAccountToken: String) -> Bool {
        guard let token = UUID(uuidString: appAccountToken) else { return false }
        Task { @MainActor in await self.buy(token) }
        return true
    }

    /// Asks the App Store again, which may ask the user to sign in to it
    nonisolated func restore() {
        Task { @MainActor in
            do {
                try await AppStore.sync()
                await self.reportCurrentSubscription()
                self.listener?.onRestoreFinished(result: .done)
            } catch StoreKitError.userCancelled {
                self.listener?.onRestoreFinished(result: .cancelled)
            } catch {
                self.listener?.onRestoreFinished(result: .failed)
            }
        }
    }

    /// Load the product (unless it's loaded already), then report it and the current subscription
    func load() async {
        let product = await loadProduct()
        listener?.onProduct(formattedPrice: product?.displayPrice)
        await reportCurrentSubscription()
    }

    private func begin(_ listener: any Shared.StoreListener) {
        self.listener = listener
        guard updates == nil else { return }
        // renewals, refunds, Ask to Buy approvals and purchases on other devices
        updates = Task.detached { [weak self] in
            for await result in Transaction.updates {
                await self?.finished(result)
            }
        }
        // like Play Billing on Android: try the product again if it couldn't be loaded (offline at launch), and
        // pick up what changed while the app was in the background
        foregroundObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.willEnterForegroundNotification, object: nil, queue: .main
        ) { [weak self] _ in
            Task { @MainActor in await self?.load() }
        }
        Task { await load() }
    }

    private func buy(_ token: UUID) async {
        let wasLoaded = product != nil
        guard let product = await loadProduct() else {
            listener?.onPurchaseFailed()
            return
        }
        if !wasLoaded { listener?.onProduct(formattedPrice: product.displayPrice) }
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

    /// The product, requesting it from the App Store unless it's been loaded already, or nil if it can't be
    private func loadProduct() async -> Product? {
        if let product { return product }
        if let productRequest { return await productRequest.value }
        let request = Task { try? await Product.products(for: [Self.productId]).first }
        productRequest = request
        let loaded = await request.value
        productRequest = nil
        product = loaded
        return loaded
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
#endif
