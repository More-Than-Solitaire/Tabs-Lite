package com.gbros.tabslite.data

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.test.Test

/** Tests of reading an [AccountRepository.Entitlement] from its document */
class EntitlementTest {

    @Test
    fun aPlaySubscriptionIsRead() {
        val expiresAt = Clock.System.now().toEpochMilliseconds() + 60_000
        val entitlement = AccountRepository.Entitlement.fromDocument(
            mapOf("active" to true, "expiresAt" to expiresAt, "tier" to "plus", "sources" to mapOf("google_play" to mapOf("active" to true))),
        )

        assertTrue(entitlement.grantsProAt(Clock.System.now()))
        assertEquals(expiresAt, entitlement.expiresAt?.toEpochMilliseconds())
        assertTrue(entitlement.hasPlaySubscription)
        assertFalse(entitlement.hasNoEndDate)
    }

    @Test
    fun anUnlimitedManualGrantHasNoEndDate() {
        val entitlement = AccountRepository.Entitlement.fromDocument(
            mapOf("active" to true, "expiresAt" to Long.MAX_VALUE / 2, "sources" to mapOf("manual" to mapOf("active" to true, "unlimited" to true))),
        )

        assertTrue(entitlement.hasNoEndDate)
        assertFalse(entitlement.hasPlaySubscription)
    }

    @Test
    fun aLapsedOrIncompleteEntitlementIsntCurrent() {
        assertFalse(AccountRepository.Entitlement.fromDocument(mapOf("active" to true, "expiresAt" to Clock.System.now().toEpochMilliseconds() - 1)).grantsProAt(Clock.System.now()))
        assertFalse(AccountRepository.Entitlement.fromDocument(mapOf("active" to false, "expiresAt" to Clock.System.now().toEpochMilliseconds() + 60_000)).grantsProAt(Clock.System.now()))
        val empty = AccountRepository.Entitlement.fromDocument(emptyMap())
        assertFalse(empty.grantsProAt(Clock.System.now()))
        assertNull(empty.expiresAt)
    }
}
