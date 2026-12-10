package com.gbros.tabslite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementTest {

    @Test
    fun aPlaySubscriptionIsRead() {
        val expiresAt = System.currentTimeMillis() + 60_000
        val entitlement = AccountRepository.Entitlement.fromDocument(
            mapOf("active" to true, "expiresAt" to expiresAt, "tier" to "plus", "sources" to mapOf("google_play" to mapOf("active" to true))),
        )

        assertTrue(entitlement.isCurrent)
        assertEquals(expiresAt, entitlement.expiresAt?.time)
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
        assertFalse(AccountRepository.Entitlement.fromDocument(mapOf("active" to true, "expiresAt" to System.currentTimeMillis() - 1)).isCurrent)
        assertFalse(AccountRepository.Entitlement.fromDocument(mapOf("active" to false, "expiresAt" to System.currentTimeMillis() + 60_000)).isCurrent)
        val empty = AccountRepository.Entitlement.fromDocument(emptyMap())
        assertFalse(empty.isCurrent)
        assertNull(empty.expiresAt)
    }
}
