package com.gbros.tabslite.data

import com.gbros.tabslite.data.firebase.BridgedSponsorshipSource
import com.gbros.tabslite.data.firebase.FakeFirestoreBridge
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** Tests of reading [Sponsorship]s and sponsored entitlements, and which names can be shown */
class SponsorshipModelTest {
    /** The time in these tests */
    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000)

    /** An entitlement document's source that ends in [days] days */
    private fun source(days: Int, active: Boolean = true) = mapOf("active" to active, "expiresAt" to (now + days.days).toEpochMilliseconds())

    /** An entitlement with [sources], as the backend adds them up */
    private fun entitlement(vararg sources: Pair<String, Map<String, Any>>) =
        AccountRepository.Entitlement.fromDocument(mapOf("active" to true, "expiresAt" to (now + 300.days).toEpochMilliseconds(), "sources" to mapOf(*sources)))

    @Test
    fun onlySponsoredMeansNoOtherActiveSource() {
        assertTrue(entitlement("sponsor" to source(300)).isOnlySponsoredAt(now))
        assertTrue(entitlement("sponsor" to source(300), "stripe" to source(10, active = false)).isOnlySponsoredAt(now))
        assertTrue(entitlement("sponsor" to source(300), "stripe" to source(-1)).isOnlySponsoredAt(now))
        assertFalse(entitlement("sponsor" to source(300), "stripe" to source(10)).isOnlySponsoredAt(now))
        assertFalse(entitlement("sponsor" to source(-1), "manual" to source(300)).isOnlySponsoredAt(now))
        assertFalse(entitlement("google_play" to source(300)).isOnlySponsoredAt(now))
    }

    @Test
    fun proSponsoredForTheAccountIsntItsOwn() {
        val sponsored = "account_sponsor" to source(100) + mapOf("id" to "a1", "name" to "Sam")
        assertEquals(AccountSponsorship("a1", "Sam", now + 100.days), entitlement(sponsored).accountSponsorshipAt(now))
        assertNull(entitlement(sponsored).accountSponsorshipAt(now + 100.days))
        assertTrue(entitlement(sponsored).isOnlySponsoredAt(now))
        assertFalse(entitlement(sponsored).isOnlySponsoredAt(now + 100.days))
        assertFalse(entitlement(sponsored, "manual" to source(300)).isOnlySponsoredAt(now))
        assertNull(entitlement("account_sponsor" to source(100, active = false) + ("id" to "a1")).accountSponsorship)
    }

    @Test
    fun theSponsorIsMarked() {
        assertFalse(entitlement("sponsor" to source(300)).isSponsor)
        assertTrue(entitlement("sponsor" to source(300) + ("isSponsor" to true)).isSponsor)
    }

    /** The same cases as the backend's cleanSponsorName tests */
    @Test
    fun namesTheBackendWouldRefuseArentUsable() {
        for (name in listOf("Sam", "J. R. Smith", "Zoë & the Band", "山田太郎", " Sam ", "x".repeat(40))) assertTrue(Sponsorship.isUsableName(name), name)
        for (name in listOf("", "   ", "x".repeat(41), "a\nb", "https://spam.example", "www.spam", "spam.com", "me@example.com", "\u202Eevil")) {
            assertFalse(Sponsorship.isUsableName(name), name)
        }
    }

    @Test
    fun anIncompleteDocumentIsSkipped() {
        assertNull(Sponsorship.fromDocument("s1", mapOf("name" to "Sam", "endsAt" to 1L)))
        assertEquals("Sam", Sponsorship.fromDocument("s1", mapOf("name" to "Sam", "endsAt" to 1L, "proUntil" to 2L))?.name)
    }

    @Test
    fun aLateRenewalShowsWhenProReallyEnds() {
        val sponsorship = Sponsorship("s1", "Sam", endsAt = now, proUntil = now + 3.days)
        assertEquals(now, sponsorship.shownEnd(now - 1.days))
        assertEquals(now + 3.days, sponsorship.shownEnd(now + 1.days))
    }

    @Test
    fun thanksAreWrittenForTheAccount() = runTest {
        val firestore = FakeFirestoreBridge()
        BridgedSponsorshipSource(firestore).thank("s1", "alice")
        assertEquals("sponsorships/s1/thanks/alice", firestore.sets.single().first)
        assertEquals(setOf("uid", "createdAt"), firestore.sets.single().second.keys)
    }

    @Test
    fun thanksForTheAccountsOwnSponsorshipAreKeptWithTheAccount() = runTest {
        val firestore = FakeFirestoreBridge()
        BridgedSponsorshipSource(firestore).thankForAccount("a1", "alice")
        assertEquals("accountSponsorships/alice/thanks/a1", firestore.sets.single().first)
        assertEquals(setOf("uid", "createdAt"), firestore.sets.single().second.keys)
    }

    @Test
    fun whoSponsorsProComesFromTheServerWithALimit() = runTest {
        val firestore = FakeFirestoreBridge()
        BridgedSponsorshipSource(firestore).active(now)
        val (query, serverOnly) = firestore.queries.single()
        // the rules refuse a query for more
        assertEquals(10, query.limit)
        assertTrue(serverOnly)
    }
}
