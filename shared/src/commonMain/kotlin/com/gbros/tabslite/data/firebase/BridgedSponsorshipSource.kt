package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.Sponsorship
import com.gbros.tabslite.data.SponsorshipSource
import kotlin.time.Instant

/** [SponsorshipSource] in Firestore's `sponsorships` */
class BridgedSponsorshipSource(private val firestore: FirestoreBridge) : SponsorshipSource {
    override suspend fun active(now: Instant): List<Sponsorship> {
        val active = FirestoreFilter.GreaterThan("proUntil", FirestoreFieldValue.Timestamp(now.toEpochMilliseconds()))
        return firestore.get(FirestoreQuery("sponsorships", active, limit = MAX_ACTIVE), serverOnly = true)
            .documents.mapNotNull { Sponsorship.fromDocument(it.id, it.fields) }
    }

    override suspend fun thank(sponsorshipId: String, uid: String) =
        firestore.set("sponsorships/$sponsorshipId/thanks/$uid", mapOf("uid" to uid, "createdAt" to FirestoreFieldValue.ServerTimestamp))

    private companion object {
        /** The rules refuse a query for more */
        const val MAX_ACTIVE = 10
    }
}
