package com.gbros.tabslite.data

/** The app store's in-app review sheet */
interface StoreReview {
    /** Whether this build can show it; when false, rating a tab never uses up the account's one prompt */
    val available: Boolean

    /** Asks the store to show its review sheet over [host]; the store decides whether it appears, and failures are only logged */
    suspend fun request(host: UiHost)
}

/** No review sheet: the foss edition, iOS for now, and tests */
object NoStoreReview : StoreReview {
    override val available = false

    override suspend fun request(host: UiHost) = Unit
}
