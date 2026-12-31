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
    static let yearlyProductId = "tabslite_pro_yearly"
    /// The monthly one, in the same subscription group, so the App Store lets a subscriber have only one of them
    static let monthlyProductId = "tabslite_pro_monthly"

    private var listener: (any Shared.StoreListener)?
    /// The subscriptions the App Store has, by product ID; empty until they load
    private var products: [String: Product] = [:]
    /// The products request in flight, so loads that overlap share it
    private var productsRequest: Task<[String: Product], Never>?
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

    /// - Returns: false if `appAccountToken` isn't a UUID. The products are loaded first if it hasn't been yet
    ///   (an earlier load failed); if it still can't be, the listener hears `onPurchaseFailed`.
    nonisolated func purchase(appAccountToken: String, plan: Shared.ProPlan) -> Bool {
        guard let token = UUID(uuidString: appAccountToken) else { return false }
        let productId = plan == .monthly ? Self.monthlyProductId : Self.yearlyProductId
        Task { @MainActor in await self.buy(productId, token) }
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

    /// Load the products (unless they're loaded already), then report them and the current subscription
    func load() async {
        reportPrices(await loadProducts())
        await reportCurrentSubscription()
    }

    private func reportPrices(_ products: [String: Product]) {
        listener?.onProduct(formattedPrice: products[Self.yearlyProductId]?.displayPrice)
        listener?.onMonthlyProduct(formattedPrice: products[Self.monthlyProductId]?.displayPrice)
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

    private func buy(_ productId: String, _ token: UUID) async {
        let wasLoaded = !products.isEmpty
        let loaded = await loadProducts()
        guard let product = loaded[productId] else {
            listener?.onPurchaseFailed()
            return
        }
        if !wasLoaded { reportPrices(loaded) }
        do {
            switch try await product.purchase(options: [.appAccountToken(token)]) {
            case .success(let result):
                if case .verified = result { listener?.onPurchaseFinished(outcome: .success) }
                await finished(result)
                if case .unverified = result { listener?.onPurchaseFailed() }
            case .userCancelled:
                listener?.onPurchaseFinished(outcome: .cancelled)
            case .pending:
                // Ask to Buy: once it's approved, `Transaction.updates` has it
                listener?.onPurchaseFinished(outcome: .pending)
            @unknown default:
                break
            }
        } catch {
            listener?.onPurchaseFailed()
        }
    }

    /// The products, requesting them from the App Store unless they've been loaded already; empty if they can't be
    private func loadProducts() async -> [String: Product] {
        if !products.isEmpty { return products }
        if let productsRequest { return await productsRequest.value }
        let request = Task {
            let found = (try? await Product.products(for: [Self.yearlyProductId, Self.monthlyProductId])) ?? []
            return Dictionary(uniqueKeysWithValues: found.map { ($0.id, $0) })
        }
        productsRequest = request
        let loaded = await request.value
        productsRequest = nil
        products = loaded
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
            if case .verified(let transaction) = result, [Self.yearlyProductId, Self.monthlyProductId].contains(transaction.productID), transaction.revocationDate == nil {
                current = result
            }
        }
        listener?.onPurchase(signedTransaction: current?.jwsRepresentation)
    }
}
#endif
